# SCRUM-249 — Plan

PRs in merge order, all against `develop`. Each one must compile, pass "Validar ramas" and "Run Unit Tests"
(80% coverage on new code), stay under 400 changed lines (`git diff --shortstat origin/develop...HEAD`)
and keep the current frontend working. What and why: [spec.md](spec.md). How: [design.md](design.md).

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|------------|------------|--------|
| 1 | `docs/SCRUM-249-evaluation-spec` | `spec.md` and `design.md`. | ~385 | — | Merged ([#196](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/196)) |
| 2 | `docs/SCRUM-249-evaluation-plan` | This `plan.md`. | ~110 | PR 1 | Merged ([#197](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/197)) |
| 3 | `feature/SCRUM-249-evaluation-validator` | `EntryTextRules.checkOptionalText`, the request and command records, `EvaluationRequestValidator` and its messages (design decision 2). | ~380 | PR 2 | Pending |
| 4 | `feature/SCRUM-249-talent-review-sync` | `ResourceUpdateService.updateTalentReview` and its tests (decision 4). | ~160 | PR 3 | Pending |
| 5 | `feature/SCRUM-249-evaluation-kind` | Migration V20, the `exists…` repository method, `HistoryEntryLogger` returning the resource and the `save(entry, talentReviews)` overload (decisions 3, 6). | ~235 | PR 4 | Pending |
| 6 | `feature/SCRUM-249-evaluation-service` | `EvaluationService` and its unit tests (decisions 3, 4, 6). | ~340 | PR 5 | Pending |
| 7 | `feature/SCRUM-249-evaluation-endpoint` | `EvaluationController`, the `SecurityConfig` rule, the OpenAPI, and the web and integration tests (decisions 1, 5). | ~400 | PR 6 | Pending |

Each code PR states "Part N of 5 code PRs. Jira: SCRUM-249 (SCRUM-102)". The PRs are stacked: each branch
starts from the previous one. The service lands before the controller, so nothing is reachable through the
API until PR 7. When a PR changes a decision, it updates [design.md](design.md) in the same PR. The
estimates are approximate: if a PR goes over 400 lines once written, it is split again and this table is
updated. PR 4 does not need PR 3's code, but it is stacked to keep one merge order.

## What already exists (not planned again)

Delivered by SCRUM-254, SCRUM-196, SCRUM-251 and SCRUM-243 and reused as it is:

| Piece | Where | Used for |
|-------|-------|----------|
| Table `history_entry` with the `EVALUATION` columns and the `history_entry_evaluation` `CHECK` | V18 | Storage; V20 only adds the index |
| `HistoryEntry`, `EvaluationKind`, `EvaluationDetail` | `history/persistence/entity`, `dto/response` | The row to save and the card returned |
| `TimelineMapper.toEntry`, the timeline and its summary | `history/service` | The response, and reading the evaluation with no change |
| `HistoryEntryLogger` (404, Baja, today's date, save) and `EntryTextRules` | `history/service` | The shared steps; PR 3 and PR 5 extend them |
| `IncidentService`, `IncidentRequestValidator`, `IncidentController` | `history` | The pattern of every new class |
| `CatalogService.findActive` and `names(TALENT_REVIEWS)` | `planner/service` | Checking the Talent Review and naming it in the response |
| `ResourceUpdateService.saveAndAudit` | `planner/service` | Saving and auditing the Talent Review copy |
| `findEmployeesWithEvaluation` and `ProbationEndRule` | `history`, `notifications` | The probation notice stops by itself |
| The `POST …/recognitions, …/incidents` rule | `SecurityConfig` | Who can log (one more path) |
| `ValidationException`, `FieldErrorCode.REQUIRED` / `UNKNOWN_ID` / `UNKNOWN_VALUE` / `TOO_LONG`, `ErrorCode.COLLABORATOR_TERMINATED` / `CONCURRENT_MODIFICATION` | `shared/exception` | Every error |
| `HistoryEntryFixture`, `TestSecurityConfiguration`, the incident tests | `src/test` | Test data, tokens of each role, the model of every test |

## PR 3 — Validator

- `service/validator/EntryTextRules.checkOptionalText(field, value, max, problems)`: only `TOO_LONG`.
- `dto/request/LogEvaluationRequest(Short talentReviewId, BigDecimal rating, String comment, String
  feedbackSource)` with Spanish `@Schema`, plus `LogEvaluationCommand` and `ValidEvaluation`. No Javadoc
  (DTOs).
- `service/validator/EvaluationRequestValidator`, scope `evaluation`: the table of design decision 2, with
  every problem in one `ValidationException`.
- `messages.properties`: the six `validation.evaluation.*` messages.
- Tests: `EntryTextRulesTest` (optional text); `EvaluationRequestValidatorTest` (each required field
  missing; unknown and inactive Talent Review with a mocked `CatalogService`; rating 0, 1, 5, 6, 4.5 and
  4.0; limits 200/201 and 50/51 after trimming; blank optional texts become `null`; all errors together;
  messages resolve).

## PR 4 — Talent Review sync

- `planner/service/ResourceUpdateService.updateTalentReview(long id, short talentReviewId, String actor)`:
  loads the employee (404), sets the value and calls `saveAndAudit`, with no version check.
- Tests (Testcontainers): the value is saved and the version increases; one audit row `talentReview` with
  the names and the actor; the same value leaves no audit row; no role-change entry is written; an unknown
  id gives 404.

## PR 5 — Evaluation kind and logger

- `V20__one_probation_evaluation.sql`, as in design decision 3.
- `HistoryEntryRepository.existsByEmployeeIdAndTypeAndEvaluationKind`.
- `HistoryEntryLogger`: `requireLoggable` returns the `ResourceResponse`; new `save(entry, talentReviews)`,
  and `save(entry)` delegates to it with `Map.of()`; the Javadoc names evaluations.
- Tests: `OneProbationEvaluationMigrationTest` (a second `PROBATION` row for the same employee is refused
  with `23505`; two `ADDITIONAL` rows and a `PROBATION` row for another employee are accepted); the
  repository method; the logger returns the resource and maps the Talent Review name. The incident and
  recognition tests pass unchanged.

## PR 6 — Evaluation service

- `service/EvaluationService.log(LogEvaluationCommand)`, `@Transactional`: logger check → validator → kind
  → entry of type `EVALUATION` → logger save (catching the index violation as 409) →
  `ResourceUpdateService.updateTalentReview`.
- Tests: `EvaluationServiceTest` (Mockito, with the real `HistoryEntryLogger` and a fixed `Clock`: kind for
  each case, Bogotá day, actor, trimmed texts, the order of the checks, nothing saved on 404/409/400, the
  index violation turned into `CONCURRENT_MODIFICATION` and any other one rethrown). The integration test
  moved to PR 7: with it, this PR measured 472 lines.

## PR 7 — Endpoint

- `web/EvaluationController` (package-private, `version = "v1"`, `@Tag(name = "Historial")`):
  `POST /resources/{id}/evaluations`, 201, `currentUser.username()` as the actor. Full OpenAPI in Spanish:
  the fields, the 1–5 rating, the Talent Review catalog endpoint, the kind decided by the system, the date
  being today, Baja, the response, and the statuses 201, 400, 401, 403, 404, 409 (both codes) and 503 with
  ProblemDetails.
- `SecurityConfig`: `…/evaluations` joins the `POST` matcher.
- Tests: `EvaluationControllerTest` (`@SpringBootTest(webEnvironment = RANDOM_PORT)` +
  `TestcontainersConfiguration`): 201 with today's date, with a `date` and a `kind` in the body ignored;
  403 for Sales / Customer Success and Guest with nothing saved; 401; 404; 400 `INVALID_REQUEST` and
  `VALIDATION_FAILED` with every field and the Spanish messages; 409 `COLLABORATOR_TERMINATED`.
  `EvaluationIntegrationTest` (Testcontainers): probation then additional, the employee's Talent Review
  updated, the summary's probation evaluation done, and a failure of the Talent Review update leaves no
  entry. The timeline reading and the audit row are already covered by `TimelineControllerTest` and PR 4.

**After the merge:** move SCRUM-249 to Done. Tell the frontend that SCRUM-250 sends `talentReviewId`,
`rating`, `comment` and `feedbackSource`; takes the options from `GET /api/v1/planner/catalogs/talent-reviews`;
shows today's date read-only; limits the texts to 200 and 50; shows the probation banner from the
resource's `onProbation` and the summary's `probationEvaluation.done`; and handles 409
`CONCURRENT_MODIFICATION` by asking the user to reload.
