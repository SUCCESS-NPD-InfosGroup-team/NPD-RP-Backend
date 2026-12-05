# SCRUM-244 — Design

How the backend sends the assignment end reminder, described in [spec.md](spec.md).

> **Contract.** As SCRUM-194 and SCRUM-243, this story only adds one `NoticeRule` bean
> (`ASSIGNMENT_END`). The daily run, the notifications log, the delivery, the retries and the manual run
> are SCRUM-27's and SCRUM-28's and do not change.

## Overview

```
NoticeRunService.run(today)                                 (SCRUM-27, unchanged)
        │  asks every NoticeRule
        ▼
AssignmentEndRule.dueOn(today)                              notifications.service      (new)
        │  1. assignments ending between today and today + first reminder (30 days)
        ├─► ResourceSearchService.assignmentsEndingBetween(from, to)      planner.service (new method)
        │  2. group by client and end date (spec CA-10)
        │  3. step from the days left (Decision 2); recipients and content (Decisions 3 and 4)
        ▼
List<NoticeCandidate>  ──►  recorded once, rendered, sent and retried (SCRUM-27/28)
```

| Class | Package | Role |
|-------|---------|------|
| `AssignmentEndRule` | `notifications.service` | The `NoticeRule` of HU-03. |
| `AssignmentEndProperties` | `notifications.service` | Recipients and reminder days (`app.notifications.assignment-end`). |
| `AssignmentEndingResource` | `planner.dto.response` | What the rule needs of an assignment. |
| `ResourceSearchService.assignmentsEndingBetween` | `planner.service` | New public method. |

## Decision 1 — How the rule reads the assignments

Same reasoning as SCRUM-194 and SCRUM-243 Decision 1: `notifications` reads `planner` only through its
`service` layer. The `resource_v` view (`RosterEntry`) has, per employee, the end date in the project
(`projectEndDate`), the status, the client and the project, and whether the project is active.

```java
/** Assignments not on Baja, in an active project, ending between both days, included; by date, client, project, name. */
@Transactional(readOnly = true)
public List<AssignmentEndingResource> assignmentsEndingBetween(LocalDate from, LocalDate to)

public record AssignmentEndingResource(long id, String employeeCode, String fullName, long clientId,
		String clientName, long projectId, String projectName, String leaderName, LocalDate endDate) { }
```

- A new `RosterEntrySpecifications.assignmentsEndingBetween(from, to, terminatedStatus)`: a project,
  the project active, status not Baja (spec CA-13), `projectEndDate` between both days.
- An indefinite assignment has no `projectEndDate`, so `between` never matches it (spec CA-05). A past
  date is before `from` (spec CA-11). Licencia is included (spec Q-4).
- One project per person (T-11): a person moved to another project has only the new end date, so the
  reminder follows it (spec CA-13). Inactive projects are left out, as in `upcoming_event_v`.

## Decision 2 — Grouping and step

**Grouping (spec CA-10, Q-2).** The assignments are grouped by client and end date; each group is one
candidate:

- `subjectKey = "client:" + clientId`, `dueDate = endDate`. A moved end date is a new key, so the old date
  gets nothing more and the new one starts at step 1 (spec CA-04).
- The table lists the group's people ordered by project and name.
- A person who joins a client's date after a reminder was sent is in the reminders still to come (the
  next step renders the group again), not in the ones already sent (spec Q-3).

**Step.** With `reminderDays = [30, 15, 7]` (strictly decreasing) and `daysLeft = endDate - today`, the
step is how many reminder days have been reached:

```
step = count of d in reminderDays where daysLeft <= d          (1 … size)
```

| `daysLeft` | Step | Meaning |
|------------|------|---------|
| 30 … 16 | 1 | First reminder (spec CA-01). |
| 15 … 8 | 2 | Second reminder. |
| 7 … 0 | 3 | Third reminder; the end date itself still counts. |
| `< 0` or `> 30` | — | Not returned by the query. |

- Only the latest step reached is returned (SCRUM-27 contract): a run missed on day 30 and done on day 20
  sends step 1 with 20 days; a run first done on day 10 sends only step 2 (spec CA-16).
- The step is a position, so changing the reminder days never resends a step already sent (spec CA-15).
- The contract end notice to Sales (SCRUM-194) has another type and key (`CLIENT_CONTRACT_END`,
  `project:N`), so both are sent when they fall on the same day (spec CA-07).

## Decision 3 — Recipients and settings

```java
@Validated
@ConfigurationProperties("app.notifications.assignment-end")
public record AssignmentEndProperties(
		List<@Email String> customerSuccess,        // may be empty: spec CA-14
		@NotEmpty List<@Email String> operations,
		@NotEmpty List<@Min(0) Integer> reminderDays) {
	// compact constructor: blank addresses dropped; reminder days strictly decreasing, or the app does not start
}
```

```properties
# Assignment end reminder to Customer Success (SCRUM-244). Comma-separated addresses; without them the
# reminder goes to Operations only, marked «sin destinatario de Customer Success». Reminder days before
# the end date, from the first to the last
app.notifications.assignment-end.customer-success=${NOTICE_CUSTOMER_SUCCESS_TO:}
app.notifications.assignment-end.operations=${NOTICE_OPERATIONS_TO:operaciones.npd@infosgroup.com}
app.notifications.assignment-end.reminder-days=30,15,7
```

| Case | `to` | `cc` | Subject |
|------|------|------|---------|
| Customer Success configured | Customer Success | — (spec CA-06) | normal |
| No Customer Success (spec CA-14) | Operations | — | prefixed «[Sin destinatario de Customer Success]», and a `WARN` log line with the client id |

Fixed addresses instead of the users with the role (spec Q-1), as SCRUM-194 Decision 3. The «Ver arribos
próximos» button links to `{frontend-url}/arribos-proximos`; `NoticeLinkProperties` gets an
`arrivalsUrl()` method.

## Decision 4 — Texts in `messages.properties`

```properties
notice.assignment-end.subject=Asignaciones por terminar: {0} · {1} ({2})
notice.assignment-end.subject.no-recipient=[Sin destinatario de Customer Success] {0}
notice.assignment-end.title=Asignaciones por terminar
notice.assignment-end.intro=Estas asignaciones de {0} terminan el {1} ({2}). Planea con el cliente la continuidad del servicio.
notice.assignment-end.days={0} días
notice.assignment-end.days.one=1 día
notice.assignment-end.days.today=hoy
notice.assignment-end.none=—
notice.assignment-end.column.employee=Colaborador
notice.assignment-end.column.code=N° de empleado
notice.assignment-end.column.project=Proyecto
notice.assignment-end.column.lead=Líder NPD
notice.assignment-end.column.end=Fin de asignación
notice.assignment-end.column.days=Días restantes
notice.assignment-end.action=Ver arribos próximos
```

- The subject names the client and the date (spec CA-09, Q-5). The client and the date are in the subject
  and intro; the table has one row per person (spec CA-03).
- Dates as `dd/MM/yyyy`, Spanish locale, as in SCRUM-194 and SCRUM-243.

## Data model and endpoints

No migration and no endpoint: `notice` already accepts `ASSIGNMENT_END`, and the data is in `resource_v`.

## Outside the repository

- **Railway:** `NOTICE_CUSTOMER_SUCCESS_TO` (Customer Success addresses, from the client). The rest
  (`NOTICE_OPERATIONS_TO`, `NOTICE_CRON`) is already set for SCRUM-194.

## Tests

- `AssignmentEndingQueryTest` (Testcontainers): inside the range, both ends included; Baja, no project,
  indefinite, inactive project, earlier and later left out; Licencia included; order.
- `AssignmentEndPropertiesTest`: blank addresses dropped, required Operations, invalid address, reminder
  days not decreasing or empty refused, `arrivalsUrl`.
- `AssignmentEndRuleTest` (unit, planner mocked, real texts): steps for 30, 16, 15, 8, 7, 0 days; one
  candidate per client and date with its people ordered; two dates of one client are two candidates;
  recipients with and without Customer Success; content and button; one bad group does not stop the
  others.
- `AssignmentEndNoticeIntegrationTest` (Testcontainers): steps 1, 2, 3 once each for a client and date
  with two people; a moved end date starts again; Baja and a move to another client stop the old one;
  same-day contract end and assignment end give two notices of different types.
