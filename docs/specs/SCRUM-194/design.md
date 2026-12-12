# SCRUM-194 — Design

How the backend sends the client contract end notice, described in [spec.md](spec.md).

> **Contract.** This story only adds one `NoticeRule` bean (`CLIENT_CONTRACT_END`), as the SCRUM-27 rule
> contract asks. The daily run, the notifications log, the delivery, the retries and the manual run are
> SCRUM-27's and do not change.

## Overview

```
NoticeRunService.run(today)                         (SCRUM-27, unchanged)
        │  asks every NoticeRule
        ▼
ClientContractEndRule.dueOn(today)                  notifications.service   (new)
        │  1. projects ending between today and today + first-notice-days
        ▼
ProjectQueryService.contractsEndingBetween(from, to)  planner.service      (new method)
        │  ProjectSummaryRepository + ProjectSummarySpecifications (active, contractEndingBetween)
        ▼
        2. for each project: step from the days left (Decision 2)
        3. recipients from settings (Decision 3), content and subject from messages.properties (Decision 4)
        ▼
List<NoticeCandidate>  ──►  recorded once, rendered in the shared layout, sent and retried (SCRUM-27/28)
```

| Class | Package | Role |
|-------|---------|------|
| `ClientContractEndRule` | `notifications.service` | The `NoticeRule` of HU-01. |
| `ClientContractEndProperties` | `notifications.service` | Recipients and thresholds (`app.notifications.client-contract-end`). |
| `ContractEndingProject` | `planner.dto.response` | What the rule needs of a project. |
| `ProjectQueryService.contractsEndingBetween` | `planner.service` | New public method, the only entry point into `planner`. |

## Decision 1 — How the rule reads the projects

**Options considered**

- **A. Read `ProjectSummaryRepository` from `notifications`.** One query, but it breaks the module rule
  ("a module uses another one through its `service` layer, never through its `persistence`").
- **B. Reuse `ProjectQueryService.list(...)` with the `contractEnd` filter.** Already exists, but it is
  paged, returns the shape of the Proyectos screen (leads, KPIs) and its filter is relative to "today"
  of the clock, not the day of the run (the manual run uses `?date=`).
- **C. A new method `contractsEndingBetween(from, to)` in `ProjectQueryService` (chosen).** Reuses the
  existing specifications `active()` and `contractEndingBetween(from, to)` of `project_summary_v`, takes
  the day of the run explicitly and returns a small DTO.

```java
/** Active projects whose client contract ends between both days, included, ordered by end date and name. */
@Transactional(readOnly = true)
public List<ContractEndingProject> contractsEndingBetween(LocalDate from, LocalDate to)

public record ContractEndingProject(long id, String clientName, String projectName,
		LocalDate contractEndDate, long teamSize) { }
```

- Inactive projects and projects without a contract end are left out by the query itself (spec CA-05):
  `contractEndingBetween` compares the date, so `null` never matches.
- `teamSize` is the view's count of collaborators not on Baja, the same number Proyectos shows.
- Internal clients are included (spec Q-4).

## Decision 2 — Which step is due

With `first = first-notice-days` (30) and `second = second-notice-days` (15), and
`daysLeft = contractEndDate - today` in calendar days:

| `daysLeft` | Step | Meaning |
|------------|------|---------|
| `< 0` | — | Already ended: nothing (spec CA-09). Not even returned by the query. |
| `0 … second` | 2 | 15-day reminder (spec CA-02). Also the only step of a run missed until then. |
| `second+1 … first` | 1 | 30-day notice (spec CA-01). |
| `> first` | — | Not yet. Not returned by the query. |

- The rule returns **only the latest step reached**, as SCRUM-27 asks: on day 15 it returns step 2, never
  step 1 again. The log's unique key (`type, subject_key, due_date, step`) turns "step already sent" into
  "nothing to do", so CA-07 and CA-09 need no code here.
- `subjectKey = "project:" + id` and `dueDate = contractEndDate`. A new end date is a new key, so the old
  date's notices are never sent again and the new date starts at step 1 (spec CA-03).
- Changing a threshold in settings never resends a step, because the step is a position, not a number of
  days (SCRUM-27 CA-06).
- One candidate per project (spec CA-04, Q-1). If building one candidate fails, the rule logs it and goes
  on with the others, so one bad project never hides the rest.

## Decision 3 — Recipients and thresholds in settings

**Options considered**

- **A. Every user with the Sales / Customer Success role (Keycloak).** Needs a Keycloak call in the
  daily run and users with e-mail; open question Q-2.
- **B. Addresses in settings (chosen, spec Q-2 assumption).** No dependency on Keycloak; Operations
  changes them in Railway until «Avisos» (HE-04-HU-04) edits them.

```java
@Validated
@ConfigurationProperties("app.notifications.client-contract-end")
public record ClientContractEndProperties(
		List<@Email String> sales,                 // may be empty: CA-06
		@NotEmpty List<@Email String> operations,  // always in copy, or the only recipient
		@Min(1) int firstNoticeDays,
		@Min(0) int secondNoticeDays) {
	// compact constructor: secondNoticeDays < firstNoticeDays, or the application does not start
}
```

```properties
# Client contract end notice to Sales (SCRUM-194). Comma-separated addresses; without Sales addresses
# the notice goes to Operations only, marked «sin destinatario de Sales»
app.notifications.client-contract-end.sales=${NOTICE_SALES_TO:}
app.notifications.client-contract-end.operations=${NOTICE_OPERATIONS_TO:operaciones.npd@infosgroup.com}
app.notifications.client-contract-end.first-notice-days=30
app.notifications.client-contract-end.second-notice-days=15
# Base URL of the frontend, for the "Ver proyecto" button of the notices; empty = no button
app.notifications.frontend-url=${APP_FRONTEND_URL:}
```

| Case | `to` | `cc` | Subject |
|------|------|------|---------|
| Sales configured | Sales | Operations | normal |
| No Sales (spec CA-06) | Operations | — | prefixed «[Sin destinatario de Sales]», and a `WARN` log line with the project id |

`frontend-url` goes in its own small record, `NoticeLinkProperties` (`app.notifications`), because
SCRUM-243 and SCRUM-244 will use it too. The button links to `{frontend-url}/proyectos/{id}`; with an
empty value there is no button (`NoticeContent` requires both or neither).

## Decision 4 — Texts in `messages.properties`

The e-mail is user-facing text, so it lives in `messages.properties` in Spanish (AGENTS.md, Language),
read with `MessageSource` and `Locale.forLanguageTag("es-CO")`:

```properties
notice.client-contract-end.subject=Fin de contrato próximo: {0} · {1} ({2})
notice.client-contract-end.subject.no-sales=[Sin destinatario de Sales] {0}
notice.client-contract-end.title=Un contrato con cliente está por terminar
notice.client-contract-end.intro=El contrato de {0} para el proyecto {1} termina el {2} ({3}). Revisa la renovación con el cliente.
notice.client-contract-end.days={0} días
notice.client-contract-end.days.one=1 día
notice.client-contract-end.days.today=hoy
notice.client-contract-end.column.client=Cliente
notice.client-contract-end.column.project=Proyecto
notice.client-contract-end.column.end=Fin de contrato
notice.client-contract-end.column.days=Días restantes
notice.client-contract-end.column.team=Colaboradores
notice.client-contract-end.action=Ver proyecto
```

- The subject names client and project (spec CA-10, Q-3 assumption). The days left are one text used in
  the subject, the intro and the table: «N días», «1 día» or «hoy» (`days`, `days.one`, `days.today`).
- Dates as `dd/MM/yyyy`. One table row: client, project, end date, days left, team size (spec CA-01).
- The rendering into the shared layout, the sender (`app.mail.from`, the Operations group account) and the
  plain-text body are SCRUM-28's.

## Data model and endpoints

No migration and no new endpoint. The `notice` table already accepts `CLIENT_CONTRACT_END`
(`V16__create_notice.sql`), and SCRUM-195 (notifications/due-dates migrations) is not needed by this
story. The E2E tests use the existing manual run `POST /api/v1/notifications/runs?date=…` (dev mode).

## Outside the repository

- **Railway (backend):** `NOTICE_SALES_TO` (addresses given by the client), `NOTICE_OPERATIONS_TO` (the
  group account, if different from the default) and `NOTICE_CRON=0 0 7 * * *` (SCRUM-27 left it for
  this story). `APP_FRONTEND_URL` already exists.
- **Infra (`NPM-Infra-dev`):** the same variables in the compose file, Sales pointing to a Mailpit
  address, so SCRUM-270 can read both mailboxes.

## Tests

- `ClientContractEndRuleTest` (unit, `ProjectQueryService` mocked, fixed dates): 31 days → nothing;
  30 → step 1; 16 → step 1; 15 → step 2; 0 → step 2 with «hoy»; recipients with and without Sales
  (to, cc, subject prefix, warning); one candidate per project with two projects the same day; a
  project that fails to build does not stop the other; the content table and the action URL, and no
  action with an empty frontend URL.
- `ClientContractEndPropertiesTest`: second threshold not below the first, empty Operations or an
  invalid address → the record refuses to build.
- `ProjectQueryServiceContractsTest` (Testcontainers + Flyway): only active projects with a contract end
  inside the range, both ends included, ordered; project without end date and inactive project left out;
  `teamSize` excludes collaborators on Baja.
- `ClientContractEndNoticeIntegrationTest` (Testcontainers, `LogEmailSender`): `runNow` on day −30 and
  again → one notice; on day −15 → step 2; date moved → new key at step 1, old date silent; after the
  end date → nothing (spec CA-03, CA-07, CA-09 end to end).
