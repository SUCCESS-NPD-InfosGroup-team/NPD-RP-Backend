# SCRUM-196 — Plan

PRs in merge order, all against `develop`. Each one compiles, passes "Validar ramas" and "Run Unit
Tests" (80% coverage on new code), stays under 400 changed lines (`git diff --shortstat
origin/develop...HEAD`) and keeps the current frontend working. What and why: [spec.md](spec.md). How:
[design.md](design.md).

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|------------|------------|--------|
| 1 | `docs/SCRUM-196-recognition-spec` | `spec.md`, `design.md` and this `plan.md`. | ~330 | — | Pending |
| 2 | `feature/SCRUM-196-recognition-validator` | Request and command records, `RecognitionRequestValidator` and its two messages (design decision 4). | ~200 | PR 1 | Pending |
| 3 | `feature/SCRUM-196-recognition-service` | `RecognitionService`, `ErrorCode.COLLABORATOR_TERMINATED` with its message, `@Generated` on `createdAt` (decisions 3, 5, 6, 7). | ~300 | PR 2 | Pending |
| 4 | `feature/SCRUM-196-recognition-endpoint` | `RecognitionController`, the `SecurityConfig` rule and the OpenAPI (decisions 1, 2). | ~280 | PR 3 | Pending |

Each code PR states "Part N of 3 code PRs. Jira: SCRUM-196 (SCRUM-60)". The service lands before the
controller, as in SCRUM-254: until PR 4 nothing is reachable through the API, and every class is covered
by its own tests from the first PR it appears in. From PR 3 on, each PR is stacked on the previous one.
When a PR changes a decision, it updates [design.md](design.md) in the same PR. The estimates are
approximate: if one passes 400 lines when it is written, it is split again and this table is updated.

## What already exists (not planned again)

Everything below was delivered by SCRUM-254 and SCRUM-253 and is reused as it is:

| Piece | Where | Used by this story for |
|-------|-------|------------------------|
| Table `history_entry`, type `RECOGNITION`, `CHECK` of title and description | V18 | Storage: **no migration** |
| `HistoryEntry` entity, `HistoryEntryType.RECOGNITION` | `history/persistence/entity` | The row to save |
| `HistoryEntryRepository` (`JpaRepository`) | `history/persistence/repository` | `saveAndFlush`; nothing new in it |
| `TimelineMapper.toEntry(entry, talentReviews)` and `TimelineEntryResponse` | `history/service/mapper`, `history/dto/response` | The response of the endpoint (`Map.of()` for the names) |
| The timeline, its counts and the summary ("Reconocimientos") | `TimelineQueryService`, `TimelineController` | Reading the recognition: it appears with no change |
| `GET /api/*/history/**` rule (Operations administrator and Sales / Customer Success) | `SecurityConfig` | CA-05, already in place |
| `RoleHistoryService` | `history/service` | The model to follow: a writer with `saveAndFlush` and the `Clock` |
| `ConstraintProblems`, `ValidationException`, `FieldProblem`, `FieldErrorCode.REQUIRED` / `TOO_LONG` | `planner/service/validator`, `shared/exception` | Field errors; `validation.REQUIRED` already has its message |
| `ResourceQueryService.get(id)` and `ResourceRequestValidator.TERMINATED` (`"BAJA"`) | `planner` | 404 for an unknown collaborator and the Baja check |
| `Clock`, `CurrentUser`, the 503 handler of `GlobalExceptionHandler` | `shared` | Today's date, the author and the save failure |
| `HistoryEntryFixture.recognition(...)`, `TestSecurityConfiguration`, `TimelineControllerTest` | `src/test` | Test data, tokens of each role and the model of the web test |

New outside the `history` module, only: one `ErrorCode`, one `SecurityConfig` rule and three messages.

## PR 1 — Documents

- `docs/specs/SCRUM-196/spec.md`, `design.md`, `plan.md`.
- Check: `git diff --shortstat origin/develop...HEAD` under 400. If the three documents do not fit, `plan.md`
  goes in its own `docs/` PR, as in SCRUM-254.

## PR 2 — Validator

**Files** (`history/…`)

- `dto/request/LogRecognitionRequest(title, description)` with `@Schema` descriptions in Spanish, and
  `dto/request/LogRecognitionCommand(employeeId, title, description, actor)`. No Javadoc (DTOs).
- `service/validator/RecognitionRequestValidator`: trims both texts; `REQUIRED` when null or blank,
  `TOO_LONG` over 50 (title) and 200 (description), counted after trimming; every problem in one
  `ValidationException`, scope `recognition`. Returns the trimmed values. The two limits are constants.
- `messages.properties`: `validation.recognition.title.TOO_LONG` and
  `validation.recognition.description.TOO_LONG`.

**Tests** (`RecognitionRequestValidatorTest`, unit)

- Null, empty and blank title and description give `REQUIRED`; both wrong at once come together.
- Title of 50 and description of 200 pass; 51 and 201 give `TOO_LONG`; spaces at the ends do not count.
- The returned texts are trimmed.
- The Spanish messages resolve for both fields (`ProblemDetailFactory`, as the other validators' tests).

## PR 3 — Service

**Files**

- `history/service/RecognitionService.log(LogRecognitionCommand)`, `@Transactional`:
  1. `ResourceQueryService.get(employeeId)` (404 `NotFoundException`);
  2. `status().code()` equal to `ResourceRequestValidator.TERMINATED` → `ApiException`
     `COLLABORATOR_TERMINATED` (409);
  3. the validator (400);
  4. a `HistoryEntry` of type `RECOGNITION`: title, description, `eventDate = LocalDate.now(clock)`,
     `createdBy = actor`; `saveAndFlush`;
  5. `TimelineMapper.toEntry(saved, Map.of())`.
- `shared/exception/ErrorCode.COLLABORATOR_TERMINATED(HttpStatus.CONFLICT)`.
- `messages.properties`: `error.COLLABORATOR_TERMINATED.title` and `.detail`.
- `HistoryEntry.createdAt`: `@Generated(event = EventType.INSERT)` (decision 3).

**Tests**

- `RecognitionServiceTest` (Mockito, fixed `Clock`): saved with today's Bogotá day (a clock just after
  midnight UTC still gives the Bogotá day), the actor and the trimmed texts; the response is the mapped
  entry; unknown collaborator propagates `NotFoundException` and saves nothing; Baja gives 409 and saves
  nothing; invalid fields give the validation error and save nothing; the check order (404, 409, 400);
  a repository failure propagates.
- `RecognitionIntegrationTest` (Testcontainers, like `RoleHistoryIntegrationTest`): the row is stored
  with `type RECOGNITION`; `createdAt` is filled and equals the stored value; the database `CHECK` is a
  second guard; a collaborator returned from Baja to Activo is accepted; the recognition shows in the
  timeline and its counts.

## PR 4 — Endpoint

**Files**

- `history/web/RecognitionController` (package-private, `@RequestMapping("/api/{version}/history")`,
  `version = "v1"`, `@Tag(name = "Historial")`): `POST /resources/{id}/recognitions`, 201 with the entry,
  `currentUser.username()` as actor; full OpenAPI in Spanish: summary, description (fields and limits, the
  date is the day of the request, Baja, the response), and 201, 400, 401, 403, 404, 409 and 503 with
  ProblemDetails. Javadoc of the class and the method.
- `SecurityConfig`: `POST /api/*/history/resources/*/recognitions` → Operations administrator only,
  before the default rule (decision 2).

**Tests** (`RecognitionControllerTest`, `@SpringBootTest(webEnvironment = RANDOM_PORT)` +
`TestcontainersConfiguration`, like `TimelineControllerTest`)

- 201 for the Operations administrator, with the entry in the body and today's date; a `date` in the body
  is ignored.
- 403 for Sales / Customer Success and Guest and nothing saved (the timeline stays empty); 401 without token.
- 404 for an unknown id; 400 `INVALID_REQUEST` for a bad id or an unreadable body; 400
  `VALIDATION_FAILED` with both fields and the Spanish messages; 409 `COLLABORATOR_TERMINATED` with its
  Spanish message.
- After the 201, `GET …/timeline` returns it to the Operations administrator and to Sales / Customer
  Success, and Guest gets 403 (CA-05).

**After the merge:** move SCRUM-196 to Done and tell the frontend (SCRUM-197) the endpoint is on
`develop`: the form sends only `title` and `description`, shows today's date read-only, limits the fields to
50 and 200 characters, and handles the `COLLABORATOR_TERMINATED` error (it can also hide the action for a
collaborator on Baja). Note for SCRUM-102 and SCRUM-61: their routes join the same `SecurityConfig`
matcher.
