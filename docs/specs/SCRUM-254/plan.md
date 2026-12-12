# SCRUM-254 — Plan

PRs in merge order, all against `develop`. Each one compiles, passes "Validar ramas" and "Run Unit
Tests" (80% coverage on new code), stays under 400 changed lines (`git diff --shortstat
origin/develop...HEAD`) and keeps the current frontend working. What and why: [spec.md](spec.md). How:
[design.md](design.md).

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|------------|------------|--------|
| 0 | `chore/remove-unused-modules` | Remove the empty `insights` and `export` modules (not part of SCRUM-254, see below). | 8 | — | Merged ([#150](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/150)) |
| 1 | `docs/SCRUM-254-timeline-spec` | `spec.md` and `design.md`. | 398 | — | Merged ([#148](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/148)) |
| 2 | `docs/SCRUM-254-timeline-plan` | This `plan.md`. | 163 | PR 1 | Merged ([#149](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/149)) |
| 3 | `feature/SCRUM-254-history-entry-table` | V18: table `history_entry` and the "Rol inicial" backfill (design decisions 1, 2). | 302 | PR 2 | Merged ([#151](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/151)) |
| 4a | `feature/SCRUM-254-history-entry-repository` | Entity, enums, repository with the whole history of a person (decision 1). | 399 | PR 3 | In review ([#152](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/152)) |
| 4b | `feature/SCRUM-254-timeline-filters` | Timeline filters and counts per type (decision 1). | 140 | PR 4a | In review ([#153](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/153)) |
| 5a | `feature/SCRUM-254-timeline-mapper` | Entry DTOs, `TimelineMapper` and `CatalogService.names` (decisions 3, 4). | 324 | PR 4b | In review ([#154](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/154)) |
| 5b | `feature/SCRUM-254-timeline-service` | Timeline read in the service layer (decision 3). | 372 | PR 5a | In review ([#155](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/155)) |
| 6 | `feature/SCRUM-254-timeline-summary-service` | Summary read in the service layer (decision 3, summary). | 285 | PR 5b | In review ([#156](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/156)) |
| 7 | `feature/SCRUM-254-timeline-endpoints` | `TimelineController` with both endpoints, OpenAPI and the new message (decisions 3, 5). | 311 | PR 6 | In review |

PRs 4 and 5 passed 400 lines, so each is split in two (a, b). From 4a on, each PR is stacked on the previous one.

Each code PR states "Part N of 7 code PRs. Jira: SCRUM-254 (SCRUM-63)". The services land before the
controller so each PR stays small: until PR 7 nothing is reachable through the API, and every class is
covered by its own tests from the first PR it appears in. When a PR changes a decision, it updates
[design.md](design.md) in the same PR.

## PR 0 — Remove the unused modules (chore, outside SCRUM-254)

Not part of this story; listed here because it goes first, by the developer's decision of 2026-12-03.

- Delete `src/main/java/com/npdinfosgroup/api/insights/` and `.../export/` (only `.gitkeep` files).
- `AGENTS.md`: remove both rows from the modules table, the ML line of "What this project is" and the
  `insights|export` names from the controller route rule.
- `shared/config/OpenApiConfig`: remove "exportaciones" from the API description.
- `docs/`: search for `insights` and `export` and remove the module references (not the CSV export of
  the roster, which belongs to `planner`).
- Check: `grep -ri "insights\|api/export" src docs AGENTS.md` returns nothing; `./mvnw verify` passes.

## PR 3 — Table and backfill

**Files**

- `src/main/resources/db/migration/V18__create_history_entry.sql`: the `CREATE TABLE`, the four `CHECK`
  constraints, the index and the `INSERT … SELECT` of design decisions 1 and 2, with `COMMENT ON` for the
  table and the non-obvious columns (`initial_role`, `created_by`, the role change text columns).
- `docs/database/README.md`: `history_entry` in the diagram and the tables list.

**Tests** (`src/test/.../history/persistence/HistoryEntryMigrationTest`, Testcontainers)

The backfill runs at migration time, when the test database has no employees, so the test runs Flyway
by hand on its own schema: migrate to `target = 17`, insert two employees (one with project and client
role, one without), migrate to 18, then check:

- each employee has exactly one `ROLE_CHANGE` entry, `initial_role = true`, dated on the hire date, with
  the role, level, client and project names (and `null` names for the one without project);
- an `EVALUATION` without `rating`, a `RECOGNITION` without `description`, an `INCIDENT` without
  `incident_severity` and a `rating` of 6 are refused (`DataIntegrityViolation` / SQL state `23514`);
- deleting an employee deletes their entries (`ON DELETE CASCADE`).

**Done when** the application starts on a database with the imported Excel (`docker compose up --build`)
and every employee has their "Rol inicial".

## PR 4a — Entity and repository

**Files** (`history/persistence/…`)

- `entity/HistoryEntry`: every column of V18, `@Enumerated(EnumType.STRING)` for `type`,
  `evaluationKind` and `incidentSeverity`; `employeeId` and `talentReviewId` as plain ids (no
  `@ManyToOne` to planner). No Javadoc (entity).
- `entity/HistoryEntryType`, `entity/EvaluationKind`, `entity/IncidentSeverity`: enums with Javadoc.
- `repository/HistoryEntryRepository`: `JpaRepository` + `JpaSpecificationExecutor` and
  `findByEmployeeIdOrderByEventDateDescIdDesc`.
- Test helper `history/HistoryEntryFixture`: a complete entry of each type, reused by the later PRs.

**Tests** (`HistoryEntryRepositoryTest`, Testcontainers, like `AuditEntryRepositoryTest`): a saved entry
reads back every column; the whole history of one person and not another's, newest first, then `id` desc.

## PR 4b — Timeline filters and counts

**Files** (`history/persistence/…`)

- `repository/HistoryEntryRepository.countByType` (JPQL with named parameters).
- `query/TypeCount`: projection (`type`, `total`).
- `query/HistoryEntrySpecifications`: `ofEmployee(long)`, `ofType(HistoryEntryType)`,
  `between(LocalDate from, LocalDate to)`, same style as `AuditEntrySpecifications`.

**Tests** (more cases in `HistoryEntryRepositoryTest`)

- Filters: by type, by range (both ends included), both combined, another employee's entries excluded,
  in timeline order.
- `countByType`: follows the range; a type without entries is absent.

## PR 5a — Entry cards and catalog names

**Files**

- `history/dto/response/`: `TimelineEntryResponse`, `EvaluationDetail`, `IncidentDetail`,
  `RoleChangeDetail`, with `@Schema` descriptions in Spanish.
- `history/service/mapper/TimelineMapper.toEntry(HistoryEntry, Map<Long, String> talentReviews)`: the
  common fields and only the detail of its type.
- `planner/service/CatalogService.names(Catalog)`: `Map<Long, String>` of every value, active or not
  (`findAll()` of the catalog's repository).

**Tests**

- `TimelineMapperTest`: one test per type (only its detail set); evaluation with an inactive Talent
  Review; initial role change without previous values.
- `CatalogServiceTest`: `names` includes inactive values.

## PR 5b — Timeline in the service layer

**Files**

- `history/dto/request/TimelineCriteria(type, from, to)`; `history/dto/response/`:
  `TimelineResponse(items, page, range, counts)`, `TimelineCounts`, `DateRange`.
- `history/service/TimelineQueryService.findTimeline(long employeeId, TimelineCriteria, Pageable)`,
  `@Transactional(readOnly = true)`:
  1. `ResourceQueryService.get(id)` (404 for an unknown employee, hire date);
  2. range: `from` or the hire date, `to` or `LocalDate.now(clock)` (or the hire date if later); `to`
     before `from` → `ValidationException` scope `timeline`, field `to`, `CONFLICTING_VALUES`;
  3. page of `findAll(spec, PageRequest.of(page, size, eventDate desc, id desc))` (the sort of the
     request is ignored);
  4. `countByType` into `TimelineCounts` (0 for missing types, `all` = the sum);
  5. Talent Review names from `CatalogService.names(Catalog.TALENT_REVIEWS)`.

**Tests**

- `TimelineQueryServiceTest` (Mockito, fixed `Clock`): default range hire date → today, and a hire still
  to come; given range kept; `to` before `from` rejected; unknown employee propagates
  `NotFoundException`; counts with missing types and `all`; empty history; the page and its `PageInfo`;
  the request's sort is replaced.

## PR 6 — Summary in the service layer

**Files**

- `history/dto/response/TimelineSummaryResponse` with its parts as nested records: `ProbationEvaluation`,
  `LastEvaluation`, `EvaluationTotals`, `Recognitions`, `Incidents`, `CurrentRole`.
- `TimelineQueryService.findSummary(long employeeId)`, `@Transactional(readOnly = true)`:
  `ResourceQueryService.get(id)`, then `findByEmployeeIdOrderByEventDateDescIdDesc` walked once
  (the list is already newest first, so the first match of each kind is the latest).
- `TimelineMapper`: the summary parts.

**Tests** (`TimelineSummaryTest`, Mockito)

- No entries: every total 0, `lastEvaluation` `null`, probation `done = false` with `dueDate` =
  `probationEndDate`, current role from the employee with `since` `null`.
- Probation evaluation done: `done`, date and Talent Review.
- Several evaluations: `lastEvaluation` is the newest; totals split probation / additional.
- Recognitions and incidents: totals, last date, severity of the last incident.
- Current role: role and level from the employee; `since`, `previousRole` and `previousLevel` from the
  latest role change; initial role only → previous values `null`.

## PR 7 — Endpoints

**Files**

- `history/web/TimelineController` (package-private, `@RequestMapping("/api/{version}/history")`,
  `version = "v1"`):
  - `GET /resources/{id}/timeline` with `type`, `from`, `to` (`@DateTimeFormat(iso = DATE)`) and
    `@ParameterObject Pageable`;
  - `GET /resources/{id}/timeline/summary`;
  - full OpenAPI in Spanish: summary, description (filters, defaults, order, counts, codes of `type`,
    `kind` and `severity`, the AI risk is not returned), 200, 400, 401, 403 and 404 with ProblemDetails.
- `messages.properties`: `validation.timeline.to.CONFLICTING_VALUES`.
- Javadoc of the controller and both methods.

**Tests** (`TimelineControllerTest`, `@SpringBootTest(webEnvironment = RANDOM_PORT)` +
`TestcontainersConfiguration`, like `AuditLogControllerTest`)

- 200 for the Operations administrator and for Sales / Customer Success on both endpoints.
- 403 for Guest, 401 without token.
- 404 for an unknown id; 400 `INVALID_REQUEST` for `type=OTHER` and a bad date; 400
  `VALIDATION_FAILED` with the Spanish message for `to` before `from`.
- Shape of the JSON: `range`, `counts`, one detail object per entry, page; the summary of an employee
  with entries.

**After the merge:** move SCRUM-254 to Done, tell the frontend (SCRUM-255) the endpoints are on
`develop`, and note in SCRUM-62 that its migration must repeat the "Rol inicial" backfill for employees
registered after V18 (design decision 2).
