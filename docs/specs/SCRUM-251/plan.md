# SCRUM-251 — Plan

PRs in merge order, all against `develop`. Each one compiles, passes "Validar ramas" and "Run Unit
Tests" (80% coverage on new code), stays under 400 changed lines (`git diff --shortstat
origin/develop...HEAD`) and keeps the current frontend working. What and why: [spec.md](spec.md). How:
[design.md](design.md).

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|------------|------------|--------|
| 1 | `docs/SCRUM-251-incident-spec` | `spec.md` and `design.md`. | ~380 | SCRUM-196 merged | Pending |
| 2 | `docs/SCRUM-251-incident-plan` | This `plan.md`. | ~110 | PR 1 | Pending |
| 3 | `feature/SCRUM-251-incident-type` | Migration V19, `IncidentType`, the entity and `IncidentDetail` with the enum (design decision 2). | ~200 | PR 2 | Pending |
| 4 | `feature/SCRUM-251-incident-validator` | `EntryTextRules`, `RecognitionRequestValidator` using it, the request and command records, `IncidentRequestValidator` and its messages (decisions 3, 4). | ~350 | PR 3 | Pending |
| 5 | `feature/SCRUM-251-entry-logger` | `HistoryEntryLogger`, `RecognitionService` using it, the general `COLLABORATOR_TERMINATED` message (decisions 3, 6). | ~130 | PR 4 | Pending |
| 6 | `feature/SCRUM-251-incident-service` | `IncidentService` and its tests (decision 6). | ~380 | PR 5 | Pending |
| 7 | `feature/SCRUM-251-incident-endpoint` | `IncidentController`, the `SecurityConfig` rule and the OpenAPI (decisions 1, 5). | ~290 | PR 6 | Pending |

Each code PR states "Part N of 5 code PRs. Jira: SCRUM-251 (SCRUM-61)". The PRs are stacked: each branch
starts from the previous one, and the service lands before the controller, so nothing is reachable through
the API until PR 7. When a PR changes a decision, it updates [design.md](design.md) in the same PR. The
estimates are approximate: if one passes 400 lines when it is written, it is split again and this table is
updated. The two documents PRs are separate because `spec.md` and `design.md` alone are ~380 lines. The
service was split in two when written (~510 lines): the shared logger first, then the incident service.

## What already exists (not planned again)

Delivered by SCRUM-254 and SCRUM-196 and reused as it is:

| Piece | Where | Used for |
|-------|-------|----------|
| Table `history_entry`, type `INCIDENT`, `incident_severity` with its `CHECK` | V18 | Storage; V19 only changes the type |
| `HistoryEntry` with the `@Generated` `createdAt`, `IncidentSeverity` | `history/persistence/entity` | The row to save and the moment it was saved |
| `HistoryEntryRepository.saveAndFlush` | `history/persistence/repository` | Saving; nothing new in it |
| `TimelineMapper.toEntry` and `TimelineEntryResponse` | `history/service/mapper`, `dto/response` | The response of the endpoint |
| The timeline, its counts and the summary ("Incidentes", last severity) | `TimelineQueryService` | Reading the incident: no change |
| `RecognitionService`, `RecognitionRequestValidator`, `RecognitionController` | `history` | The pattern, and the code the helpers are extracted from |
| `ErrorCode.COLLABORATOR_TERMINATED` | `shared/exception` | 409 for a collaborator on Baja |
| The `POST …/recognitions` rule and `GET /api/*/history/**` | `SecurityConfig` | Who can log (one more path) and who can read |
| `ValidationException`, `FieldProblem`, `FieldErrorCode.REQUIRED` / `TOO_LONG` / `UNKNOWN_VALUE` | `shared/exception` | Field errors |
| `HistoryEntryFixture`, `TestSecurityConfiguration`, the recognition tests | `src/test` | Test data, tokens of each role, the model of every test |

## PR 3 — Incident type

- `V19__incident_type_codes.sql` as in design decision 2.
- `persistence/entity/IncidentType` (`ATTENDANCE`, `CONDUCT`, `WORK_QUALITY`, `OTHER`), Javadoc with the
  Spanish labels.
- `HistoryEntry.incidentType` as `IncidentType` (`@Enumerated(EnumType.STRING)`, `length = 20`);
  `IncidentDetail.type` as `IncidentType` with the codes in its `@Schema`.
- Tests: `IncidentTypeMigrationTest` (labels to codes, free text and an incident without type or
  description refused), and the fixture, repository and mapper tests with the enum.

## PR 4 — Validator

- `service/validator/EntryTextRules`: `strip` and `checkText` (`REQUIRED`, `TOO_LONG`);
  `RecognitionRequestValidator` uses it, with no change in behaviour.
- `dto/request/LogIncidentRequest(title, type, severity, description)` with Spanish `@Schema`,
  `LogIncidentCommand` (texts) and `ValidIncident` (enums). No Javadoc (DTOs).
- `service/validator/IncidentRequestValidator`, scope `incident`: the table of design decision 4, every
  problem in one `ValidationException`.
- `messages.properties`: the six `validation.incident.*` messages.
- Tests: `EntryTextRulesTest`; `IncidentRequestValidatorTest` (each field missing, blank, too long, unknown
  or lower-case code; limits 50/51 and 200/201; trimming; all errors together; messages resolve); the
  recognition validator tests pass unchanged.

## PR 5 — Shared logger

- `service/HistoryEntryLogger`: `requireLoggable(employeeId)` (404, 409) and `save(entry)` (today's date,
  `saveAndFlush`, the card). `RecognitionService` uses it, with no change in behaviour.
- `messages.properties`: `error.COLLABORATOR_TERMINATED.detail` in general terms.
- Tests: `RecognitionServiceTest` builds the service with the real logger and passes unchanged, covering
  it; `RecognitionControllerTest` expects the general message.

## PR 6 — Incident service

- `service/IncidentService.log(LogIncidentCommand)`, `@Transactional`: logger check → validator → entry of
  type `INCIDENT` → logger save.
- Tests: `IncidentServiceTest`, with the real `HistoryEntryLogger` (Mockito, fixed `Clock`: Bogotá day, actor,
  trimmed texts and enums, check order, nothing saved on 404/409/400, repository failure propagates);
  `IncidentIntegrationTest` (Testcontainers: stored with codes and `createdAt`, the database `CHECK` as a
  second guard, accepted after returning from Baja, shown in the timeline, counts and summary).

## PR 7 — Endpoint

- `web/IncidentController` (package-private, `version = "v1"`, `@Tag(name = "Historial")`):
  `POST /resources/{id}/incidents`, 201, `currentUser.username()` as actor; full OpenAPI in Spanish
  (fields, codes and their labels, "Otro" explained in the description, the date is today, Baja, the
  response; 201, 400, 401, 403, 404, 409, 503 with ProblemDetails).
- `SecurityConfig`: `…/incidents` joins the `POST …/recognitions` matcher.
- Tests: `IncidentControllerTest` (`@SpringBootTest(webEnvironment = RANDOM_PORT)` +
  `TestcontainersConfiguration`): 201 with today's date and a `date` ignored; 403 for Sales / Customer
  Success and Guest with nothing saved; 401; 404; 400 `INVALID_REQUEST` and `VALIDATION_FAILED` with every
  field and the Spanish messages; 409; after the 201 the timeline returns it to Operations and Sales /
  Customer Success and Guest gets 403.

**After the merge:** move SCRUM-251 to Done, update SCRUM-61's CA-02 and CA-03 and the HU Excel, and tell
the frontend: SCRUM-252 sends `title`, `type`, `severity` and `description` (codes), shows today's date
read-only and limits the texts to 50 and 200; SCRUM-255 maps `incident.type` codes to labels.
