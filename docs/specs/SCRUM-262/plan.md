# SCRUM-262 — PR plan

PRs in merge order, each under 400 changed lines with its own tests. What and why: [spec.md](spec.md).
How: [design.md](design.md).

| # | Branch | Depends on | Estimate | Status |
|---|--------|------------|----------|--------|
| 0 | `docs/SCRUM-262-drill-down-filters-spec` | — | 287 lines | Merged ([#215](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/215)) |
| 1 | `feature/SCRUM-262-search-role-filters` | PR 0 | 89 lines | Merged ([#216](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/216)) |
| 2 | `feature/SCRUM-262-filtered-headcounts` | PR 0 | 321 lines | Merged ([#217](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/217)) |
| 3 | `feature/SCRUM-262-filtered-projects-ends-genders` | PR 2 | 235 lines | Merged ([#218](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/218)) |
| 4 | `feature/SCRUM-262-dashboard-filters` | PR 2, PR 3 | 231 lines | In review |

PRs 1 and 2 are independent after PR 0; PR 3 uses the `ResourceCountFilter` of PR 2; PR 4 needs 2 and 3.
The frontend can build the drill-down as soon as PR 1 is merged.

## 0. Spec, design and plan — docs

This folder.

## 1. Recursos filters for the drill-down — part 1 of 4

Design: Decision 1.

- `ResourceSearchCriteria`, `ResourceSearchController` and `ResourceSearchService`: several roles and
  `withoutClientRole`, with the conflict 400; `RosterEntrySpecifications.isNull`; the message.
- Tests: the search with several roles, without role, and the conflict.

## 2. The Tablero counts with filters — part 2 of 4

Design: Decision 2 (people counts).

- `ResourceCountFilter`; the optional parameters in `RosterEntryRepository` and `ResourceStatusRepository`;
  `countCurrent` and `countCurrentWithoutClientRole` over `RosterEntry`; `ResourceQueryService` takes the
  filter.
- `DashboardService` passes `ResourceCountFilter.NONE` for now, so the summary does not change.
- Tests: each count with each filter and with `NONE`.

## 3. Projects, ends and genders with filters — part 3 of 4

Design: Decision 2 (projects, ends and the gender chart).

- `ProjectRepository.countByActiveTrueAndClient_Id`, `ProjectQueryService.countActive(clientId)`.
- The new `UpcomingEventSpecifications` and `UpcomingEventQueryService.endsWithin30Days(filter)`.
- The filter in `GenderRepository.activeHeadcounts`, `EmployeeRepository.countWithoutActiveGender` and
  `ResourceQueryService.genderHeadcounts(filter)`.
- Tests: the specifications against the view, the gender counts with each filter, and the service without
  database.

## 4. The filters of the Tablero summary — part 4 of 4

Design: Decision 3 and contract 2.

- `DashboardController` parameters and OpenAPI; `DashboardService` validation and the filter to every
  call; the two messages.
- Tests: `DashboardServiceTest` and `DashboardControllerTest` (a filtered summary, CA-03 against the search,
  the 400s).
- After merging, the frontend (SCRUM-263) can wire the dropdowns.
