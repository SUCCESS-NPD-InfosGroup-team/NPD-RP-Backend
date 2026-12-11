# SCRUM-265 — Design

How the backend generates and serves the monthly movements report described in [spec.md](spec.md).

> **Contract.** The frontend (SCRUM-266) works against the three `GET` endpoints of
> [API](#api) from day one. The downloads (SCRUM-105) read the same stored rows as the movements table.

## Overview

```
@Scheduled hourly tick (app.reports.monthly.cron)          POST /reports/monthly/{period}/generation (dev mode)
        │                                                              │
        ▼                                                              ▼
MonthlyReportJob.tick() ──► MonthlyReportRunService.runDue()        MonthlyReportRunService.run(period)
                              │ 1. the last closed month, if due and not generated after its close (Decision 3)
                              │ 2. list   ← ResourceQueryService.monthlyRoster()        (planner, Decision 2)
                              │ 3. hires  ← list − previous report's list
                              │ 4. departures ← AuditQueryService.projectExits(month)  (history, Decision 1)
                              │ 5. MonthlyReportGenerator: report + list + movements in one transaction, or FAILED
                              ▼
                        monthly_report · monthly_report_member · monthly_report_movement
                              ▲
MonthlyReportController ──► MonthlyReportQueryService (months, detail with 12-month series)
                        └─► MonthlyMovementQueryService (movements page)
```

## Decision 1 — Departures come from the audit log

A departure needs its date, its reason and the client, project and NPD lead the person left. A month-end
snapshot alone cannot give them.

**Options considered**

- **A. Compare the two month-end lists.** No date, no reason, and someone removed and given a new project
  in the same month is lost.
- **B. A new `project_exit` table written by the planner** each time someone leaves a project (edit,
  Baja, "Quitar del proyecto"). Exact, but it touches the three write paths of the planner, and only
  counts from its deploy.
- **C. Read the `audit_log`** (chosen). Every write path already records, in one `recordChanges` call, one
  row per changed field with the same `occurred_at`: `assignment.project` goes from a name to `NULL`, and
  the rows of the same instant hold the old `assignment.client` and `assignment.leader` and, for a Baja,
  the new `termination.reason`. No planner change, and no new writes on the hot paths.

**Rule.** A departure of month M is an `employee` row of field `assignment.project` with an old value and
no new value, `occurred_at` inside M (America/Bogota). Its rows of the same `entity_id` and `occurred_at`
give:

| Field | Becomes |
|-------|---------|
| `termination.reason` (new value) | reason `TERMINATED`, label «Estado Baja · <reason>»; without it, `REMOVED_FROM_PROJECT` («Quitado del proyecto») |
| `assignment.client`, `assignment.project`, `assignment.leader` (old values) | client, project and NPD lead of the row, as text |
| `occurred_at` | the date of the row |

Left out: people who are NPD leads today (they become Líder NPD, never Sin proyecto, Q#7), and exits from
an inactive client (the imported «No especificado»: the person was already Sin proyecto). Each exit is one
row, so a person removed twice in a month is two departures, as the definition says.

`PROJECT_DEACTIVATED` stays in the contract but is never produced: a project can only be deactivated with
no team left (`ProjectUpdateService.deactivate`, `PROJECT_HAS_TEAM`), so nobody becomes Sin proyecto that
way.

**Cost.** The values are text as the user saw them, not ids: the table shows names, which is all the
mockup needs. The query uses `audit_log_entity_idx` after filtering by `entity_type` and the period.

## Decision 2 — The list is `resource_v`, saved with the report

`ResourceQueryService.monthlyRoster()` returns, from `RosterEntry` (`resource_v`), every person not on
Baja who is an NPD lead or whose project belongs to an active client (the same rule as the Tablero
chart by client, SCRUM-256): id, employee number, name, client, project, NPD lead
and `assignmentStartDate`. Licencia is included (Q-03). The rows are copied to `monthly_report_member`
with their names as text, so a later rename or edit does not change a generated report (HU-01 CA-01) and
the next month compares against what this report really held.

**Hires** are the members whose id is not in the previous report's members; none in the first report
(HU-01 CA-05). Their date is `assignmentStartDate` (the later of the project creation and the hire date,
as the roster bar) if it falls inside the month, otherwise the first day of the month (Q-01).

## Decision 3 — One hourly tick generates, retries and catches up

**Options considered.** A. A monthly cron, a retry loop and a startup catch-up, as SCRUM-27: three entry
points for one report a month. B. **One tick every hour** (chosen): at each tick, if the last closed month M is due (now ≥ the 1st of
  M+1 at `generate-at`), not before `first-period`, and has no report generated after its close, generate
it. A failure is recorded as `FAILED` and the next tick (one hour later) retries it (spec CA-02); a
restart is caught up at the next tick. No `job_run` row is needed.

**Once only (HU-01 CA-02).** `monthly_report.period` is unique. The report, its members and its movements
are written in one transaction; a second instance that generates the same month at the same time fails on
the unique key or on the `version` of the `FAILED` row, rolls back and logs it. A report generated early
(the dev-mode run) has `generated_at` before the close, so the tick regenerates it once the month closes.

**Failure (HU-01 CA-04).** The exception is logged and, in its own transaction, the row is saved as
`FAILED` with the error class and message (`failure_reason`, never returned by the API) and
`attempts + 1`. A retry deletes the members and movements of the row and writes them again.

The tick takes the state at the moment it runs, not at midnight: a change saved between 00:00 and 06:00 on
the 1st would be counted in the closed month. The mockup fixes 06:00, so this is accepted.

## Data model

Migration `V21__create_monthly_report.sql` (number checked at merge time: SCRUM-249 is adding `V20`).

| Table | Columns |
|-------|---------|
| `monthly_report` | `id`; `period` (date, the 1st of the month, unique); `status` (`GENERATED`, `FAILED`); `generated_at`; `first_report`; `total`, `hire_count`, `departure_count` (required when `GENERATED`, by a `CHECK`); `attempts`; `last_attempt_at`; `failure_reason` (text); `version`. |
| `monthly_report_member` | `id`; unique (`report_id`, `employee_id`); `employee_number`, `full_name`, `client_name`, `project_name`, `npd_lead_name`. |
| `monthly_report_movement` | `id`; `report_id`; `type` (`HIRE`, `DEPARTURE`); `reason` (`NEW_IN_REPORT`, `REMOVED_FROM_PROJECT`, `PROJECT_DEACTIVATED`, `TERMINATED`); `termination_reason`; `movement_date`; `employee_id` and the same five text columns as the member. Index (`report_id`, `movement_date`, `full_name`) for the page. |

Members and movements are deleted with their report (`ON DELETE CASCADE`). Text columns take the sizes
of `employee` (`code` 20, `full_name` 150) and of the catalogs (150).

`employee_id` has no foreign key: the report keeps its rows as they were, like the audit log. The column
sizes are checked against `employee` and the catalogs in the migration PR. A month without a row is
`NOT_GENERATED`; that status is never stored.

## API

Module `reports`, version `v1`, only the Operations administrator (Security). JSON in camelCase; `period`
is `yyyy-MM`; times are ISO-8601 with offset, dates `yyyy-MM-dd`.

**1. `GET /api/v1/reports/monthly?page=0&size=12`** — the months of the selector (spec CA-04), newest
first, from the current month back to the first one with a report (`first-period` if there is none yet).
`PageResponse` as everywhere (`items`, `page`).

```json
{ "items": [
    { "period": "2026-10", "status": "NOT_GENERATED", "generatedAt": null,
      "nextAttemptAt": "2026-11-01T06:00:00-05:00", "firstReport": false,
      "total": null, "hires": null, "departures": null },
    { "period": "2026-09", "status": "GENERATED", "generatedAt": "2026-10-01T06:00:04-05:00",
      "nextAttemptAt": null, "firstReport": false, "total": 161, "hires": 3, "departures": 3 } ],
  "page": { "number": 0, "size": 12, "totalElements": 2, "totalPages": 1 } }
```

`nextAttemptAt`: for `NOT_GENERATED`, the 1st of the next month at `generate-at`; for `FAILED`, the next
tick. `null` for `GENERATED`.

**2. `GET /api/v1/reports/monthly/{period}`** — one month (spec CA-01, CA-02): the fields of an item plus
`netChange` and `series`, the 12 months ending at the current month (or at `period`, if older), oldest
first. A month of the series without a generated report has `hires` and `departures` in `null`.

```json
{ "period": "2026-09", "status": "GENERATED", "generatedAt": "2026-10-01T06:00:04-05:00",
  "nextAttemptAt": null, "firstReport": false, "total": 161, "hires": 3, "departures": 3, "netChange": 0,
  "series": [ { "period": "2025-11", "hires": 2, "departures": 1 }, "…",
              { "period": "2026-10", "hires": null, "departures": null } ] }
```

A `NOT_GENERATED` or `FAILED` month answers 200 with its status and the figures in `null`, so the screen
shows its state and no empty chart.

**3. `GET /api/v1/reports/monthly/{period}/movements?page=0&size=25`** — the table (spec CA-05), by
`movementDate`, then name. `size` defaults to 25, at most 100.

```json
{ "items": [
    { "date": "2026-09-11", "type": "DEPARTURE",
      "reason": { "code": "REMOVED_FROM_PROJECT", "label": "Quitado del proyecto" },
      "employee": { "id": 902, "employeeNumber": "902", "name": "Martín Solano" },
      "client": "TIGO", "project": "Tigo", "npdLead": "Abdiel Pinzón" } ],
  "page": { "number": 0, "size": 25, "totalElements": 6, "totalPages": 1 } }
```

Reason labels come from `messages.properties`: «Nuevo en el reporte», «Quitado del proyecto», «Proyecto
desactivado», «Estado Baja · {0}».

**4. `POST /api/v1/reports/monthly/{period}/generation`** — only with `APP_DEV_MODE=true` (the bean does
not exist otherwise, so 404). Generates the month now, even if open or already generated, for the E2E
tests and the final presentation. The period is checked first (404 out of range). 200 with the body of
endpoint 2.

**Errors** (ProblemDetails, existing codes): `period` not `yyyy-MM` → 400 (`INVALID_REQUEST`), and a
`size` over 100 is cut to 100, as every page of the API; a period after the current month or before
`first-period` → 404 (`NOT_FOUND`); movements of a month that is not `GENERATED` → 404; 401 without a token; 403 for every other role.

**Change for the frontend (SCRUM-266).** Same routes as the page of SCRUM-275; the detail loses the
`hires`/`departures` lists (now endpoint 3) and `hireCount`/`departureCount` become `hires`/`departures`,
as in the list. `error` is gone: a failure is shown by its status and `nextAttemptAt`. The download stays
for SCRUM-105.

## Security

`SecurityConfig`: `/api/*/reports/**`, any method, only `OPERATIONS_ADMINISTRATOR` (spec CA-03), next to
the `insights` rule.

## Settings

| Property | Variable | Default | Meaning |
|----------|----------|---------|---------|
| `app.reports.monthly.cron` | `MONTHLY_REPORT_CRON` | `0 0 * * * *` | The tick, America/Bogota. `-` turns it off (tests). |
| `app.reports.monthly.generate-at` | — | `06:00` | Time of the 1st from which a closed month is due (mockup). |
| `app.reports.monthly.first-period` | `MONTHLY_REPORT_FIRST_PERIOD` | `2026-12` | First month ever generated (Q-02). |

`MonthlyReportProperties` is a validated `@ConfigurationProperties` record. Railway: nothing to add if
the defaults hold; `MONTHLY_REPORT_FIRST_PERIOD` only if the deploy slips past December. Keycloak: no
change.

The tests of each part are listed in [plan.md](plan.md).
