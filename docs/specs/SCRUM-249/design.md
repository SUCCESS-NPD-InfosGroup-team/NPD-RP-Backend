# SCRUM-249 — Design

How the API logs an evaluation in a collaborator's history, as described in [spec.md](spec.md). It follows
the incident operation of SCRUM-251 ([design](../SCRUM-251/design.md)) and reuses its shared helpers; this
document repeats only what changes.

## Overview

```
POST /api/v1/history/resources/{id}/evaluations   body: { talentReviewId, rating, comment, feedbackSource }
  EvaluationController -> EvaluationService -> HistoryEntryLogger.requireLoggable(id)    (404, Baja -> 409)
                                            -> EvaluationRequestValidator                (400, every field)
                                            -> kind: PROBATION or ADDITIONAL             (decision 3)
                                            -> HistoryEntryLogger.save(entry, names)     (today, saveAndFlush)
                                            -> ResourceUpdateService.updateTalentReview  (planner, audited)
  <- 201 TimelineEntryResponse (the entry as the timeline returns it)
```

Everything runs in **one transaction** (`EvaluationService.log`): the entry, the collaborator's Talent
Review and its audit row are saved together or not at all (CA-08).

The work lives in the `history` module, plus one method in `planner`, one migration, one security rule and
the Spanish messages. There are no new settings or environment variables, and nothing changes outside the
repository (Keycloak, Railway).

## Decision 1 — The endpoint

The same choice as SCRUM-196 and SCRUM-251: **one endpoint per entry kind**.

| | |
|---|---|
| Route | `POST /api/v1/history/resources/{id}/evaluations`, `version = "v1"` |
| Request | `{ "talentReviewId": 2, "rating": 4, "comment": "…", "feedbackSource": "…" }`; no date (CA-03), no kind (CA-06) |
| Success | `201 Created` with the saved entry as `TimelineEntryResponse` |
| `Location` | None: the timeline is the way to read the entries |

A `date` or a `kind` sent in the body is ignored: the date comes from the clock and the kind from decision 3.

## Decision 2 — Validation

`EvaluationRequestValidator` in `history/service/validator` uses the scope `evaluation` and collects **every**
invalid field in one `ValidationException` (CA-02).

| Field | Rule | Code |
|-------|------|------|
| `talentReviewId` | Required | `REQUIRED` |
| `talentReviewId` | An **active** value of the Talent Review catalog (`CatalogService.findActive`) | `UNKNOWN_ID` (missing or inactive) |
| `rating` | Required | `REQUIRED` |
| `rating` | A whole number from 1 to 5 | `UNKNOWN_VALUE` |
| `comment` | Optional; at most **200** characters after trimming; blank is stored as `null` | `TOO_LONG` |
| `feedbackSource` | Optional; at most **50** characters after trimming; blank is stored as `null` | `TOO_LONG` |

- **The rating arrives as `BigDecimal`, not `Integer`.** With `Integer`, Jackson accepts `4.5` and turns it
  into `4` without saying so (`ACCEPT_FLOAT_AS_INT` is on by default). With `BigDecimal`, any JSON number
  reaches the validator unchanged, and the validator refuses one that has decimals or is outside 1–5. It
  uses `UNKNOWN_VALUE` because the rating is a choice of five values, like the incident's codes.
- **An inactive Talent Review is reported as `UNKNOWN_ID`, the same code as one that does not exist.** The
  form only offers active values (the catalog endpoint lists only those), so either case means "choose
  from the list". `NOT_SPECIFIED_VALUE`, which the resource form uses, does not fit: it talks about «No
  especificado».
- **The optional texts use a new helper in `EntryTextRules`:** `checkOptionalText(field, value, max, problems)`,
  which only reports `TOO_LONG`. `strip` already exists; the validator turns an empty result into `null`.
- The validator returns a validated record with the trimmed texts and the rating as `short`
  (`ValidEvaluation(employeeId, talentReviewId, rating, comment, feedbackSource, actor)`), so the service
  does not parse anything again.
- The limits are API rules, as in SCRUM-251: they are two constants of the validator. The
  `feedback_source` column (150) accepts more.

New messages in `messages.properties`, so the form can say what to fix:

```
validation.evaluation.talentReviewId.REQUIRED=Selecciona el resultado de Talent Review.
validation.evaluation.talentReviewId.UNKNOWN_ID=Selecciona un resultado de Talent Review de la lista.
validation.evaluation.rating.REQUIRED=Selecciona una calificación.
validation.evaluation.rating.UNKNOWN_VALUE=La calificación debe ser un número entero de 1 a 5.
validation.evaluation.comment.TOO_LONG=El comentario puede tener hasta 200 caracteres.
validation.evaluation.feedbackSource.TOO_LONG=Quién dio la retroalimentación puede tener hasta 50 caracteres.
```

## Decision 3 — The kind of evaluation

The spec says the system decides the kind (CA-06): **PROBATION** when the collaborator is on probation and
has no probation evaluation yet, **ADDITIONAL** otherwise.

- **On probation** is the resource's `onProbation` (`employee.on_probation`). `HistoryEntryLogger.requireLoggable`
  already reads the resource (`ResourceQueryService.get`) for the 404 and the Baja check. It now **returns**
  that `ResourceResponse` instead of `void`, so the service reads `onProbation` without a second query. The
  incident and recognition services ignore the return value and need no change.
- **Has a probation evaluation:** a new derived method,
  `HistoryEntryRepository.existsByEmployeeIdAndTypeAndEvaluationKind(id, EVALUATION, PROBATION)`.
- **The probation end notice** (SCRUM-243) already looks for a `PROBATION` evaluation
  (`findEmployeesWithEvaluation`), so it stops on its own once one is saved. Nothing changes there.

### Two probation evaluations at the same moment

Two administrators could log the first evaluation of the same person at the same time: both would see "no
probation evaluation yet" and save two. **Options considered:**

- **A. Ignore it.** It is rare, but then the summary and the counts would show two probation evaluations.
- **B. Lock the employee row** (`SELECT … FOR UPDATE`) before deciding. It works, but it adds a locking
  query to the planner only for this case.
- **C. A partial unique index (chosen).** The database allows only one `PROBATION` per employee. The second
  save fails on the index, the transaction is rolled back, and the API answers **409
  `CONCURRENT_MODIFICATION`** («Otra persona guardó cambios … recarga»). When the administrator retries,
  the evaluation is saved as additional, which is correct.

### Migration `V20__one_probation_evaluation.sql`

```sql
-- At most one probation evaluation per collaborator (SCRUM-249 design decision 3): the guard when two
-- administrators log the first evaluation of the same person at the same moment
CREATE UNIQUE INDEX history_entry_one_probation
    ON history_entry (employee_id)
    WHERE evaluation_kind = 'PROBATION';
```

Nothing wrote evaluations before this story, so no existing row can break the index. V18 is not edited.

**Where the 409 comes from.** The index fails at the `saveAndFlush` of the entry (PostgreSQL `23505`), which
Spring turns into `DataIntegrityViolationException`. `EvaluationService` catches it around
`HistoryEntryLogger.save`. If the violated constraint is `history_entry_one_probation`, it throws
`ApiException(CONCURRENT_MODIFICATION)`; any other violation is rethrown unchanged. The name is checked the
same way `ResourceFields.isCodeConflict` does for the employee number. The transaction is rolled back
either way.

## Decision 4 — Updating the collaborator's Talent Review

The spec says the latest evaluation sets the resource's "Resultado de Talent Review", audited, in the same
operation (CA-04, CA-08). The `employee` table belongs to `planner`, so `history` must go through a planner
**service** (module rule).

**Options considered**

- **A. Call `ResourceUpdateService.update` with the whole record.** It needs the full form and the version
  the user read. The evaluation form has neither, and building them in `history` would duplicate the
  planner's mapping.
- **B. Write `employee.talent_review_id` from `history` with a repository.** This breaks the module rule,
  and the change would skip the audit and the version.
- **C. A small planner method (chosen):** `ResourceUpdateService.updateTalentReview(long id, short
  talentReviewId, String actor)`. It loads the employee (`findDetailedById`), sets the value and calls the
  existing private `saveAndAudit`, which flushes, audits the field (`talentReview`, with names, action
  `UPDATE`) and returns the response, which this caller ignores. It reuses the same audit, the same
  version handling and the same "no change, no audit row" rule as "Editar recurso".
  - It has **no version check**: the evaluation form does not read the resource's version (spec Q-2,
    accepted). An "Editar recurso" form opened before the evaluation will get the usual 409 on its next
    save.
  - If another save happens between the load and the flush, the optimistic lock answers 409
    `CONCURRENT_MODIFICATION`, and the whole evaluation is rolled back (CA-08).
  - The role does not change, so `RoleHistoryService` writes no role-change entry (it compares role and
    level).
  - The evaluation validator already checked the catalog value (decision 2), so this method does not
    check it again.

**Module dependency:** `history → planner` already exists (`ResourceQueryService`, `CatalogService`), and
`planner → history` too (`AuditService`, `RoleHistoryService`). Both go service to service, as the
module rules allow. This adds no cycle between beans: `ResourceUpdateService` does not depend on
`EvaluationService`.

**Order inside `EvaluationService.log`:** the entry is saved first, then the Talent Review is updated. If
either step fails, the transaction rolls back both.

## Decision 5 — Who can call it

The new path joins the existing matcher in `SecurityConfig`:

```java
.requestMatchers(HttpMethod.POST, "/api/*/history/resources/*/recognitions",
        "/api/*/history/resources/*/incidents",
        "/api/*/history/resources/*/evaluations").hasRole(operationsAdministrator)
```

Sales / Customer Success and Guest get 403 and a request without a token gets 401, before the controller
runs, so nothing is saved (CA-05). Reading stays as it is.

## Decision 6 — Date, author, Baja, saving and the response

These are the same as SCRUM-251 decision 6, through `HistoryEntryLogger`:

- **Date:** `LocalDate.now(clock)`, business time America/Bogota (CA-03).
- **Author:** `CurrentUser.username()`, read in the controller and passed in the command; `createdAt` is
  generated by the database and read back (CA-07). The same actor goes to the audit row (decision 4).
- **Order of checks:** unknown collaborator (404) → Baja (409 `COLLABORATOR_TERMINATED`, the message is
  already general) → fields (400) (CA-10).
- **All or nothing:** one `@Transactional` method and `saveAndFlush`. A database failure gives 503
  `SERVICE_UNAVAILABLE` or 500 `INTERNAL_ERROR`, both saying «No se guardó nada» (CA-08).

**The name of the Talent Review in the response.** `HistoryEntryLogger.save` maps the entry with an empty
map of Talent Review names (`Map.of()`), which is enough for recognitions and incidents. An evaluation needs
the name. `save` gets an overload, `save(entry, talentReviews)`, and the existing `save(entry)` calls it with
`Map.of()`. `EvaluationService` passes `CatalogService.names(Catalog.TALENT_REVIEWS)`, the map the timeline
uses.

## The response

The same mapping as the timeline; only `evaluation` is filled, and the comment is the `description`:

```json
{
  "id": 61, "type": "EVALUATION", "date": "2026-12-08",
  "title": null,
  "description": "Se adaptó rápido al equipo y ya ejecuta las pruebas de regresión sin apoyo.",
  "loggedBy": "mperez", "loggedAt": "2026-12-08T15:02:11Z",
  "evaluation": {
    "kind": "PROBATION",
    "talentReview": { "id": 2, "name": "Futuro líder" },
    "rating": 4,
    "feedbackSource": "Coordinación de QA · Tigo"
  },
  "incident": null,
  "roleChange": null
}
```

## Errors

Every error is ProblemDetails.

| Case | Status | Code |
|------|--------|------|
| A field missing, outside its values or too long | 400 | `VALIDATION_FAILED`, `errors[]` with `REQUIRED` / `UNKNOWN_ID` / `UNKNOWN_VALUE` / `TOO_LONG` per field |
| Body unreadable (for example a text as `rating`), or `id` not a number | 400 | `INVALID_REQUEST` |
| No token | 401 | `UNAUTHORIZED` |
| Sales / Customer Success or Guest | 403 | `FORBIDDEN` |
| Unknown collaborator | 404 | `NOT_FOUND` |
| Collaborator on Baja | 409 | `COLLABORATOR_TERMINATED` |
| Another probation evaluation or another save of the resource at the same moment | 409 | `CONCURRENT_MODIFICATION` |
| Database unreachable | 503 | `SERVICE_UNAVAILABLE` |

## Code layout

| Where | New or changed |
|-------|----------------|
| `history/web` | `EvaluationController` (package-private, `version = "v1"`, `@Tag(name = "Historial")`, OpenAPI in Spanish with every status above, the kind rule, and the date being today) |
| `history/service` | `EvaluationService` (`log`); `HistoryEntryLogger`: `requireLoggable` returns the resource, `save(entry, talentReviews)` overload, Javadoc names evaluations |
| `history/service/validator` | `EvaluationRequestValidator`; `EntryTextRules.checkOptionalText` |
| `history/dto/request` | `LogEvaluationRequest(talentReviewId, rating, comment, feedbackSource)` (`Short`, `BigDecimal`, texts), `LogEvaluationCommand(employeeId, …, actor)`, `ValidEvaluation` |
| `history/persistence/repository` | `HistoryEntryRepository.existsByEmployeeIdAndTypeAndEvaluationKind` |
| `planner/service` | `ResourceUpdateService.updateTalentReview` |

Outside the modules: `V20__one_probation_evaluation.sql`, the `SecurityConfig` matcher and the messages
above.

## Tests

| What | Test | Kind |
|------|------|------|
| Fields (CA-02) | Each required field missing; unknown and inactive Talent Review; rating 0, 6, 4.5; comment 200/201 and feedback source 50/51 after trimming; blank optional texts become `null`; every invalid field in one response; Spanish messages resolve | Validator, unit |
| Kind (CA-06) | On probation without one → PROBATION; on probation with one → ADDITIONAL; not on probation → ADDITIONAL; previous evaluations kept | Service unit (Mockito) + integration |
| One probation only (decision 3) | A second `PROBATION` row for the same employee is refused by the index | Migration, Testcontainers |
| Recorded with today's date and author (CA-01, CA-03, CA-07) | Fixed `Clock` near midnight in Bogotá; `createdBy` is the actor; `createdAt` filled; the response has the Talent Review name | Service + repository, Testcontainers |
| Talent Review copied and audited (CA-04) | The employee's `talentReviewId` is the evaluation's; one audit row `talentReview` with the actor; same value → no audit row; version increased | Planner service, Testcontainers |
| All or nothing (CA-08) | The entry save fails → the employee is unchanged; the Talent Review update fails (optimistic lock) → no entry, 409 | Service unit + integration |
| Probation notice (CA-06) | After a probation evaluation, `ProbationEndRule` no longer returns the person | Integration |
| Roles and date (CA-03, CA-05) | 201 for the Operations administrator and a `date`/`kind` in the body ignored; 403 for Sales / Customer Success and Guest with nothing saved; 401 | Web, `@SpringBootTest(RANDOM_PORT)` |
| Baja and unknown collaborator (CA-08, CA-10) | 409 and 404, nothing saved; accepted again after returning to Activo | Service unit + web |
| Shared helpers | `EntryTextRules.checkOptionalText`; the recognition and incident tests pass unchanged | Unit |
