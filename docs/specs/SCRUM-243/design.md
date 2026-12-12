# SCRUM-243 — Design

How the backend sends the probation end notice, described in [spec.md](spec.md).

> **Contract.** As SCRUM-194, this story only adds one `NoticeRule` bean (`PROBATION_END`). The daily
> run, the notifications log, the delivery with attachments, the retries and the manual run are
> SCRUM-27's and SCRUM-28's and do not change.

## Overview

```
NoticeRunService.run(today)                                 (SCRUM-27, unchanged)
        │  asks every NoticeRule
        ▼
ProbationEndRule.dueOn(today)                               notifications.service      (new)
        │  1. people on probation, not on Baja, with day 90 between today and today + first-notice-days
        ├─► ResourceSearchService.probationEndingBetween(from, to)        planner.service (new method)
        │  2. leave out who already has a probation evaluation
        ├─► TimelineQueryService.withProbationEvaluation(employeeIds)     history.service (new method)
        │  3. step from the days left (Decision 3); recipients, content, attachment (Decisions 4 and 5)
        ▼
List<NoticeCandidate>  ──►  recorded once, rendered, sent with the form attached, retried (SCRUM-27/28)
```

| Class | Package | Role |
|-------|---------|------|
| `ProbationEndRule` | `notifications.service` | The `NoticeRule` of HU-02. |
| `ProbationEndProperties` | `notifications.service` | Recipients, thresholds and form (`app.notifications.probation-end`). |
| `ProbationEndingResource` | `planner.dto.response` | What the rule needs of a collaborator. |
| `ResourceSearchService.probationEndingBetween` | `planner.service` | New public method. |
| `TimelineQueryService.withProbationEvaluation` | `history.service` | New public method. |
| `formato-evaluacion-periodo-prueba.pdf` | `src/main/resources/mail/attachments/` | The form (placeholder, spec Q-2). |

## Decision 1 — How the rule reads the collaborators

Same reasoning as SCRUM-194 Decision 1: `notifications` reads `planner` only through its `service` layer.
The `resource_v` view (`RosterEntry`) already has, per employee, the probation checkbox, day 90
(`probation_end_date = hire_date + 90`, spec CA-02), the status, the client, the project and the NPD
lead's name.

```java
/** People on probation, not on Baja, whose day 90 is between both days, included; soonest first, then by name. */
@Transactional(readOnly = true)
public List<ProbationEndingResource> probationEndingBetween(LocalDate from, LocalDate to)

public record ProbationEndingResource(long id, String employeeCode, String fullName, String clientName,
		String projectName, String leaderName, LocalDate probationEndDate) { }
```

- Filters with `RosterEntrySpecifications.equalTo` (`onProbation = true`), a status not equal to
  `ResourceRequestValidator.TERMINATED` (Baja, spec CA-05) and `probationEndDate` between both days.
  Licencia is included (spec Q-1).
- Unchecking «En periodo de prueba» removes the person from the query, so no more notices (spec CA-13
  and the "unchecked" stop of CA-03).
- `clientName`, `projectName` and `leaderName` may be `null` (no project, no lead).

## Decision 2 — How the rule knows the evaluation was logged

**Options considered**

- **A. Read `HistoryEntryRepository` from `notifications`.** Breaks the module rule.
- **B. Call `TimelineQueryService.findSummary(id)` per person.** Already says "probation evaluation done",
  but it builds a whole summary per person: N queries for N people.
- **C. A new method that answers for a set of people in one query (chosen).**

```java
/** Of these collaborators, the ones with an evaluation of kind PROBATION in their history. */
@Transactional(readOnly = true)
public Set<Long> withProbationEvaluation(Collection<Long> employeeIds)

// HistoryEntryRepository
@Query("""
		SELECT DISTINCT e.employeeId FROM HistoryEntry e
		WHERE e.employeeId IN :ids AND e.type = :type AND e.evaluationKind = :kind""")
List<Long> findEmployeesWithEvaluation(@Param("ids") Collection<Long> ids,
		@Param("type") HistoryEntryType type, @Param("kind") EvaluationKind kind);
```

- Only `PROBATION` counts (spec Q-3). An empty input returns an empty set without querying.
- A person with the evaluation logged gets no candidate, so the resends stop the next day (spec CA-03).

## Decision 3 — Which step is due

With `first = first-notice-days` (15) and `every = resend-every-days` (7), and
`daysLeft = probationEndDate - today`:

```
step = 1 + (first - daysLeft) / every        (integer division, 0 <= daysLeft <= first)
```

| `daysLeft` | Step | Meaning |
|------------|------|---------|
| 15 … 9 | 1 | First notice (spec CA-01). |
| 8 … 2 | 2 | First resend, 8 days before (spec CA-03). |
| 1 … 0 | 3 | Second resend, 1 day before; day 90 itself still counts. |
| `< 0` or `> 15` | — | Not returned by the query. |

- As the SCRUM-27 contract asks, only the latest step reached is returned: a run missed on day 15 and done
  on day 12 sends step 1 with 12 days (spec CA-11); a run first done on day 5 sends only step 2.
- `subjectKey = "employee:" + id`, `dueDate = probationEndDate`. A corrected contract start date moves
  day 90, so it is a new key and the steps start again; the old date gets nothing more (spec CA-12).
- With the defaults there are three steps; a different `every` gives more or fewer, and the step stays a
  position, so changing the setting never resends a step already sent.

## Decision 4 — Recipients, settings and the form

```java
@Validated
@ConfigurationProperties("app.notifications.probation-end")
public record ProbationEndProperties(
		@NotEmpty List<@Email String> operations,
		@Min(1) int firstNoticeDays,
		@Min(1) int resendEveryDays,
		@NotBlank String form) { }   // file name under mail/attachments/
```

```properties
# Probation end notice to Operations (SCRUM-243): first notice and resend interval, in calendar days, and
# the evaluation form attached (a file under mail/attachments/)
app.notifications.probation-end.operations=${NOTICE_OPERATIONS_TO:operaciones.npd@infosgroup.com}
app.notifications.probation-end.first-notice-days=15
app.notifications.probation-end.resend-every-days=7
app.notifications.probation-end.form=formato-evaluacion-periodo-prueba.pdf
```

- **To Operations only, no copy** (T-21). Same variable `NOTICE_OPERATIONS_TO` as SCRUM-194, so the
  group account is configured once.
- **The form** (spec CA-07) is a classpath file, so the notice stores only its name and every retry
  attaches it again (SCRUM-27 rule contract). `ProbationEndProperties` checks at startup that
  `mail/attachments/{form}` exists, so a wrong name stops the application instead of the first send.
- The placeholder PDF has the title, the collaborator's data and the evaluation sections known so far,
  marked «Formato provisional». Replacing it with the client's file needs no code (spec Q-2).
- The «Registrar evaluación» button links to `{frontend-url}/recursos/{id}/historial`, where Operations
  logs the evaluation (SCRUM-102); `NoticeLinkProperties` (SCRUM-194) gets a `historyUrl(id)` method.

## Decision 5 — Texts in `messages.properties`

```properties
notice.probation-end.subject=Fin de periodo de prueba: {0} ({1})
notice.probation-end.subject.no-lead={0} · sin líder asignado
notice.probation-end.title=Un periodo de prueba está por terminar
notice.probation-end.intro=El periodo de prueba de {0} termina el {1} ({2}). Pide la evaluación a su líder NPD, {3}, y regístrala en el historial.
notice.probation-end.intro.no-lead=El periodo de prueba de {0} termina el {1} ({2}). No tiene líder NPD asignado: define quién lo evalúa y registra la evaluación en el historial.
notice.probation-end.days={0} días
notice.probation-end.days.one=1 día
notice.probation-end.days.today=hoy
notice.probation-end.none=—
notice.probation-end.column.employee=Colaborador
notice.probation-end.column.code=N° de empleado
notice.probation-end.column.client=Cliente
notice.probation-end.column.project=Proyecto
notice.probation-end.column.lead=Líder NPD
notice.probation-end.column.end=Día 90
notice.probation-end.column.days=Días restantes
notice.probation-end.action=Registrar evaluación
```

- One e-mail per collaborator (spec Q-4), one table row; a missing client, project or lead shows «—».
- Dates as `dd/MM/yyyy`, Spanish locale, as in SCRUM-194.

## Data model and endpoints

No migration and no endpoint: `notice` already accepts `PROBATION_END`, and the data is in `employee`,
`resource_v` and `history_entry`.

## Outside the repository

- **Railway:** nothing new if `NOTICE_OPERATIONS_TO` and `NOTICE_CRON` are already set for SCRUM-194.
- **Client:** the official evaluation form (Q#23); when it arrives it replaces the placeholder file.

## Tests

- `ProbationEndingQueryTest` (Testcontainers): on probation inside the range, both ends included; Baja,
  unchecked, earlier and later left out; Licencia included; order; no project or no lead gives nulls.
- `ProbationEvaluationQueryTest` (Testcontainers): only `PROBATION` evaluations count; empty input.
- `ProbationEndPropertiesTest`: required Operations, valid addresses, thresholds, and a missing form file
  refused.
- `ProbationEndRuleTest` (unit, services mocked, real texts): steps for 15, 9, 8, 2, 1, 0 days; evaluated
  people left out; recipients and attachment; content with and without lead and project; button; one bad
  person does not stop the others; no history query when nobody is due.
- `ProbationEndNoticeIntegrationTest` (Testcontainers): steps 1, 2, 3 once each; stop after a probation
  evaluation is logged, after Baja and after unchecking; new day 90 after correcting the contract start
  date; the notice is sent with the form attached.
