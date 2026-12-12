# SCRUM-258 — PR plan

PRs in merge order, each under 400 changed lines with its own tests. What and why: [spec.md](spec.md).
How: [design.md](design.md).

| # | Branch | Depends on | Estimate | Status |
|---|--------|------------|----------|--------|
| 0 | `docs/SCRUM-258-composition-metrics-spec` | — | 265 lines | Merged ([#198](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/198)) |
| 1 | `feature/SCRUM-258-composition-counts` | PR 0 | 355 lines | Merged ([#199](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/199)) |
| 2 | `feature/SCRUM-258-dashboard-composition` | PR 1 | 161 lines | In review |

The frontend (SCRUM-259) works against the contract of `design.md` until PR 2 is merged.

## 0. Spec, design and plan — docs

This folder.

## 1. Counts by status, situation and role — part 1 of 2

Design: Decision 2.

- `CodeHeadcount` and `RoleHeadcount` (projections), the query in `ResourceStatusRepository` and the two
  in `RosterEntryRepository`.
- `ResourceQueryService.statusHeadcounts()`, `situationHeadcounts()` and `roleHeadcounts()`, with their
  response records `CategoryHeadcountResponse` and `RoleHeadcountResponse`.
- Tests: `CompositionCountTest` (the three queries against the database) and the service methods in
  `ResourceQueryServiceTest`.

## 2. The charts in the Tablero summary — part 2 of 2

Design: Decision 1 and the contract.

- `insights/dto`: `CategoryResources`, `RoleResources` and the three new fields of
  `DashboardSummaryResponse`; `DashboardService` fills them.
- `DashboardController`: the OpenAPI description of the new fields.
- Tests: `DashboardServiceTest` and `DashboardControllerTest` (the new fields and the totals agreeing).
- After merging, the frontend (SCRUM-259) can draw the three charts with real data.
