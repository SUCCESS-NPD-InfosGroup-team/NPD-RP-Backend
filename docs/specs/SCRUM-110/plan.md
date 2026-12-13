# SCRUM-110 — PR plan

PRs in merge order, each under 400 changed lines with its own tests. What and why: [spec.md](spec.md).
How: [design.md](design.md).

| # | Branch | Depends on | Estimate | Status |
|---|--------|------------|----------|--------|
| 0 | `docs/SCRUM-110-gender-distribution-spec` | — | 175 lines | In review ([#211](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/211)) |
| 1 | `feature/SCRUM-110-gender-distribution` | PR 0 | 287 lines | In review ([#212](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/212)) |

The frontend PR (same Jira task) reads `genders` from the summary once PR 1 is merged.

## 0. Spec, design and plan — docs

This folder.

## 1. Gender distribution — part 1 of 1

Design: Decision 2 and the contract.

- `GenderRepository.activeHeadcounts` and `EmployeeRepository.countWithoutActiveGender`;
  `ResourceQueryService.genderHeadcounts()` and the label `resource.gender.NO_ESPECIFICADO`.
- The `genders` field of `DashboardSummaryResponse`, filled by `DashboardService`, and its OpenAPI
  description in `DashboardController`.
- Tests: `GenderCountTest`, `ResourceQueryServiceTest`, `DashboardServiceTest`, `DashboardControllerTest`.
