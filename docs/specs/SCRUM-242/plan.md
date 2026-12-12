# SCRUM-242 — Plan

PRs in merge order, all against `develop`. Each one compiles, passes "Validar ramas" and "Run Unit
Tests", stays under 400 changed lines (`git diff --shortstat origin/develop...HEAD`) and keeps the current
frontend working. What and why: [spec.md](spec.md). How: [design.md](design.md).

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|------------|------------|--------|
| 1 | `docs/SCRUM-242-npd-lead-registration-spec` | `spec.md`, `design.md` and `plan.md` of this folder. | ~395 | — | Merged ([#127](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/127)) |
| 2 | `feature/SCRUM-242-register-npd-lead` | `POST /resources/npd-leads`, `ResourceResponse.npdLead` and the audited mark (decisions 1, 2, audit of 3). | ~350 | PR 1 | Merged ([#128](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/128)) |
| 3 | `feature/SCRUM-242-mark-npd-lead` | Write the mark, collaborators, `leaderNpdLead`, `NOT_NPD_LEADER` always (decisions 3, 4). | ~350 | PR 2 | In review ([#129](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/129)) |
| 4 | `feature/SCRUM-242-npd-lead-situation` | V15 with the situation `LIDER_NPD`, its roster group and the "Sin proyecto" counts, row `npdLead` (decision 5). | ~300 | PR 3 | In review ([#130](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/130)) |
| 5a | `feature/SCRUM-242-usuarios-no-link` | User edit no longer links an existing employee (`linkEmployeeId`, `EXISTING_NPD_LEAD_EMPLOYEE`), with that code and its tests (decision 6). | ~300 | PR 4 | In review ([#131](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/131)) |
| 5b | `feature/SCRUM-242-usuarios-npd-lead` | Nobody changes to `npd-leader`; leaving it unlinks the record without Baja (decision 6, CA-U1 to CA-U3). | ~300 | PR 5a | In review ([#132](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/132)) |
| 5c | `feature/SCRUM-242-npd-lead-dead-code` | Removal of the registration code left unused by PR 5b. | ~300 | PR 5b | In review ([#133](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/133)) |
| 6 | `feature/SCRUM-242-role-change-baja` | A Baja by "Cambio de rol" can come back in Recursos (CA-U4). | ~100 | PR 5c | In review ([#134](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/134)) |

PRs 3 to 6 are stacked, each on the previous one, so they merge in order without conflicts. PR 5 passed
400 lines (most of it deletions of code and tests), so it is split in three: 5a, 5b and 5c.

Each code PR states "Part N of 7 code PRs. Jira: SCRUM-242 (SCRUM-247)", carries the OpenAPI of the
endpoints it changes and the tests listed for its decisions in [design.md](design.md#tests).

`ResourceResponse.npdLead` moved from PR 3 to PR 2: the audit of a creation reads its values from the
response, so the mark has to be there for CA-20.
