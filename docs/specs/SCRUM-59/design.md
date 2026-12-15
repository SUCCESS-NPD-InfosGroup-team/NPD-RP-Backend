# SCRUM-59 — Design

Spec: [spec.md](spec.md). Plan: [plan.md](plan.md).

## Overview

Today the days of each notice are application settings (`app.notifications.*-days`), read once at startup,
and every ACTIVE user of the role receives the notice (SCRUM-313). This story moves the days to the database,
adds an exclusion list per notice, and gives the Operations administrator a page («Avisos») to change both,
with the fixed recipients and a preview of the e-mail.

```
Avisos page ──► /api/v1/notifications/settings ──► NoticeSettingsService ──► notice_setting, notice_exclusion
                                                         │                      (audit_log on save)
daily run ──► NoticeRule.dueOn ──► NoticeSettingsService.sendDays(type)
                     └──────────► NoticeRecipients.of(role, type) ── ACTIVE users of the role − excluded
```

## Decision 1 — Where the settings live

| Option | Pros | Cons |
|--------|------|------|
| Keep `application.properties`, change them through Railway | No new table | Needs a deployment (fails CA-01) |
| **Tables `notice_setting` and `notice_exclusion`** | Read on every run, audited like any other edit | A migration and two entities |

**Choice: tables.** The rules read them on every run (no cache), so a change is used by the next run (CA-01,
CA-04).

```sql
-- V24
CREATE TABLE notice_setting (
    id        bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type      varchar(40) NOT NULL UNIQUE,      -- NoticeType: CLIENT_CONTRACT_END, PROBATION_END, ASSIGNMENT_END
    send_days integer[]   NOT NULL              -- days before the end date, from the first notice to the last
);
-- seeded with the values of today: {30,15}, {15}, {30,15,7}

-- V25
CREATE TABLE notice_exclusion (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    notice_setting_id bigint       NOT NULL REFERENCES notice_setting (id),
    app_user_id       bigint       NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    excluded_by       varchar(150) NOT NULL,   -- preferred_username, as audit_log.actor
    excluded_at       timestamptz  NOT NULL,
    UNIQUE (notice_setting_id, app_user_id)
);
```

- `send_days` is a Postgres array mapped as `List<Integer>` (`@JdbcTypeCode(SqlTypes.ARRAY)`): the number of
  values is fixed per notice (2, 1, 3), so a child table adds nothing.
- An exclusion points to the user, not to an address: a user who changes e-mail stays excluded, and a deleted
  user leaves the list (`ON DELETE CASCADE`).
- `app.notifications.client-contract-end.*`, `app.notifications.assignment-end.*` and
  `app.notifications.probation-end.first-notice-days` are removed. `probation-end.resend-every-days` and
  `probation-end.form` stay settings (not editable, spec).

## Decision 2 — What each notice lets change

| Notice | `send_days` | Rule today |
|--------|-------------|------------|
| Client contract end | first, second (30, 15) | step 1 from the first, step 2 from the second (SCRUM-194) |
| Probation end | first (15) | step 1 from the first, then every `resend-every-days` (SCRUM-243) |
| Assignment end | first, second, third (30, 15, 7) | one step per value (SCRUM-244); the mockup shows one value, spec Q-1 |

Validation (CA-07), in the service, all errors of the form together (`ValidationException`, scope
`notice-setting`), each on `sendDays[i]`:

- the number of values is the one of the notice;
- each value is a whole number from 1 to 365 (`OUT_OF_RANGE`, «Debe ser un número entero entre 1 y 365.»),
  and for the probation from 1 to 89, inside the 90 days of the period;
- each value is lower than the previous one (`NOT_DESCENDING`, «Debe ser menor que el aviso anterior.»).

Decimals («7,5») are stopped by the page; the API reads whole numbers (`List<Integer>`).

The step of a notice is still its position, not its days (SCRUM-27 rule contract): moving the first notice
from 30 to 20 days never sends again a step already sent for that end date.

## Decision 3 — Applying the exclusions

`NoticeRecipients.of(Role role, NoticeType type)` returns the ACTIVE users of the role minus the users
excluded from that notice. It needs the user ids, so `UserQueryService` gets
`activeUsersWithRole(Role) → List<NoticeUser(id, fullName, email, role)>` (`access` service layer, as
SCRUM-313 Decision 1).

The rules call it instead of `of(Role)`, so the fallback of SCRUM-313 works unchanged: no Customer Success
left after the exclusions → Operations, marked (CA-11). Exclusions of a user who no longer has a role of the
notice stay listed and do nothing.

## Decision 4 — API

All under the `notifications` module, Operations administrator only (`SecurityConfig`, CA-08). `{type}` is
`client-contract-end`, `probation-end` or `assignment-end`; another value answers 404.

| Method and path | Answer |
|-----------------|--------|
| `GET /api/v1/notifications/settings` | `{ items: [{ type, sendDays, excludedCount }] }`, the three notices |
| `GET /api/v1/notifications/settings/{type}` | the detail below |
| `PUT /api/v1/notifications/settings/{type}` | body `{ sendDays, excludedUserIds }`; 200 with the detail, 400 `VALIDATION_FAILED` |
| `GET /api/v1/notifications/settings/{type}/preview` | the preview (Decision 6) |

Detail:

```json
{
  "type": "client-contract-end",
  "sendDays": [30, 15],
  "resendEveryDays": null,
  "from": "noreply@npdinfos.com",
  "to": { "role": "customer-success", "count": 3 },
  "cc": { "role": "operations-administrator", "count": 2 },
  "recipients": [{ "userId": 7, "fullName": "Kathya Solís", "email": "…", "role": "customer-success" }],
  "exclusions": [{ "userId": 9, "fullName": "Natalia Rivera", "email": "…", "role": "customer-success",
                   "excludedBy": "María Pérez", "excludedAt": "2026-12-02T14:00:00Z" }],
  "lastChange": { "by": "María Pérez", "at": "2026-12-02T14:00:00Z" }
}
```

- `recipients` are the ACTIVE users of the `to` and `cc` roles: the people the page searches to exclude (CA-03).
- `count` is the ACTIVE users of the role, before exclusions.
- `PUT` replaces the list: a new id must be in `recipients` (`UNKNOWN_ID` on `excludedUserIds`); an id already
  excluded may stay. The page saves the days and the list together («Guardar cambios», «Descartar»).
- `excludedBy` and `lastChange.by` are full names (`UserQueryService.displayNameOf`).

## Decision 5 — Audit

`AuditService.recordChanges("notice_setting", setting.id, before, after, actor)` in the same transaction as
the save (CA-09), with two fields: `sendDays` («30, 15») and `excluded` (the excluded e-mails in alphabetical
order, comma separated). Only changed fields leave rows. `lastChange` is `AuditService.findLastChange`.

## Decision 6 — Preview with real data

| Option | Pros | Cons |
|--------|------|------|
| Fixed sample data in the page | Simple | Not real data (fails CA-06), drifts from the real e-mail |
| **The rule builds the notice of the soonest real case, rendered by `NoticeEmailRenderer`** | The exact e-mail that would be sent | A method more in each rule |

**Choice: the rule.** `NoticeRule.preview(LocalDate today)` returns the candidate of the soonest end date in
the next 365 days (project, probation without evaluation, client and date), built as on the day of its first
notice, so the subject reads «30 días». The answer:

```json
{ "available": true, "subject": "…", "to": [{ "fullName": "…", "email": "…", "excluded": false }],
  "cc": [], "html": "<!DOCTYPE html>…" }
```

`to` and `cc` list the ACTIVE users of the roles with `excluded` marked, so the page strikes them through;
with nothing ending in the next year `available` is `false`. The page shows `html` in a sandboxed `iframe`.

## Frontend (NPD-RP-frontend)

The current «Avisos» page is a mock (`AvisosContext`, `AvisoEditor`) with editable templates and a vacation
notice. It is replaced by one reading the API (`apiFetch('notifications', '/settings')`):

- left: the three notices with their summary («A Customer Success con copia a Operaciones · 30 y 15 días ·
  1 excluido») and the «Activo» badge;
- form: the days with the timeline of the mockup, the fixed recipients, the exclusion list with its search
  among `recipients`, «Último cambio», «Descartar» and «Guardar cambios» (disabled while a field is wrong);
- right: the preview.

## Settings and environment variables

No new environment variable. Removed settings (Decision 1) were never set in Railway.

## Tests

- Persistence: the seed rows and the array mapping (Testcontainers).
- Rules: days read from the settings, exclusions applied before the fallback, preview of the soonest case.
- Service: validation errors, replacing the exclusion list, audit rows.
- Controller: 200/400/403/404, OpenAPI documented.
- Frontend: Vitest for the service, the validation and the page.

## Changes outside the repository

None.
