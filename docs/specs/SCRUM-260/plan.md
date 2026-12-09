# SCRUM-260 — PR plan

PRs in merge order, each under 400 changed lines with its own tests. What and why: [spec.md](spec.md).
How: [design.md](design.md).

| # | Branch | Depends on | Estimate | Status |
|---|--------|------------|----------|--------|
| 0 | `docs/SCRUM-260-upcoming-ends-spec` | — | 235 lines | Merged ([#201](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/201)) |
| 1 | `feature/SCRUM-260-upcoming-ends` | PR 0 | 148 lines | In review |

The frontend (SCRUM-261) works against the contract of `design.md` until PR 1 is merged.

## 0. Spec, design and plan — docs

This folder.

## 1. The ends in the Tablero summary — part 1 of 1

Design: Decisions 1 to 3, the query and the contract.

- `UpcomingEventQueryService.endsWithin30Days()`; `countEndsWithin30Days()` removed.
- `DashboardSummaryResponse.upcomingEnds`; `DashboardService` fills it and takes `dueIn30Days` from its
  size; `DashboardController` describes it in OpenAPI.
- Tests: `UpcomingEventQueryServiceTest`, `DashboardServiceTest` and `DashboardControllerTest`.
- After merging, the frontend (SCRUM-261) can draw the panel with real data.
