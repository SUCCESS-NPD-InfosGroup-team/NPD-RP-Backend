# SCRUM-256 — PR plan

PRs in merge order, each under 400 changed lines with its own tests. What and why: [spec.md](spec.md).
How: [design.md](design.md).

| # | Branch | Depends on | Estimate | Status |
|---|--------|------------|----------|--------|
| 0 | `docs/SCRUM-256-client-metrics-spec` | — | 301 lines | Merged ([#179](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/179)) |
| 1 | `feature/SCRUM-256-client-headcount` | PR 0 | 266 lines | Merged ([#180](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/180)) |
| 2 | `feature/SCRUM-256-dashboard-counts` | PR 0 | 253 lines | Merged ([#181](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/181)) |
| 3 | `feature/SCRUM-256-dashboard-service` | PR 1, PR 2 | 190 lines | Merged ([#182](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/182)) |
| 4 | `feature/SCRUM-256-dashboard-endpoint` | PR 3 | 213 lines | Merged ([#183](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/183)) |
| 5 | `fix/SCRUM-256-exclude-unspecified-client` | PR 4 | 74 lines | In review |

PRs 1 and 2 are independent after PR 0; PR 3 needs both. The frontend (SCRUM-257) works against the
contract of `design.md` until PR 4 is merged. PR 5 was added after the frontend integration: the
imported «No especificado» client was counted as a client.

## 0. Spec, design and plan — docs

This folder.

## 1. Collaborators per client — part 1 of 4

Design: Decision 2.

- `ClientHeadcount` (projection) and the query in `RosterEntryRepository`.
- `ResourceQueryService.clientHeadcounts()` with its response record `ClientHeadcountResponse`.
- Tests: `RosterEntryRepositoryTest` (counts, Baja out, Licencia in, inactive project, people without a
  project out, internal flag, order, CA-03 against the Recursos filter by client) and the service method
  in `ResourceQueryServiceTest`.

## 2. Indicator counts — part 2 of 4

Design: Decision 3 and Decision 4.

- `EmployeeRepository.countByStatus_CodeNot` and `countByClientRoleIdIsNullAndStatus_CodeNot`;
  `ResourceQueryService.countCurrent()` and `countCurrentWithoutClientRole()`.
- `ProjectQueryService.countActive()` (uses the existing `ProjectRepository.countByActiveTrue()`).
- `UpcomingEventSpecifications.ofKinds(...)` and `UpcomingEventQueryService.countEndsWithin30Days()`.
- Tests: `CurrentResourceCountTest` (both employee counts against the database: Baja out, Licencia and
  people without a project in), `UpcomingEventSpecificationsTest` (the three end types; vacations and
  pending confirmations out), and `ResourceQueryServiceTest`, `ProjectQueryServiceTest` and
  `UpcomingEventQueryServiceTest` without database.

## 3. Dashboard service — part 3 of 4

Design: Decision 1 and Decision 4.

- First code of the `insights` module: `insights/dto` (`DashboardSummaryResponse`,
  `DashboardIndicators`, `ClientResources`) and `insights/service/DashboardService`.
- Tests: `DashboardServiceTest` with mocked planner services (indicators, internal clients, percentage
  rounding, zero collaborators).

## 4. Endpoint — part 4 of 4

Design: contract 1 and Security.

- `insights/web/DashboardController` with its OpenAPI description (200, 401, 403, 500).
- `SecurityConfig`: `GET /api/*/insights/**` only for the Operations administrator.
- Tests: `DashboardControllerTest` (JSON shape, the cards growing by the rows the test adds, 401, 403 for
  each other role).
- After merging, the frontend (SCRUM-257) can replace the local calculation of the Tablero.

## 5. Leave out «No especificado» — fix after part 4

Design: Decision 2 (`c.active = true`).

- The query of `RosterEntryRepository.countByClient` only counts active clients, and the OpenAPI
  description of the summary says so.
- Tests: `RosterEntryRepositoryTest` (an inactive client with current people is not in the chart) and
  `DashboardControllerTest` (it is not a client of the JSON nor of the «Clientes» card).
