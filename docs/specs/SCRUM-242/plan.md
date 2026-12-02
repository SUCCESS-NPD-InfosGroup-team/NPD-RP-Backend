# SCRUM-242 — Plan

PRs in merge order, all against `develop`. Each one compiles, passes "Validar ramas" and "Run Unit
Tests", stays under 400 changed lines (`git diff --shortstat origin/develop...HEAD`) and keeps the current
frontend working. What and why: [spec.md](spec.md). How: [design.md](design.md).

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|------------|------------|--------|
| 1 | `docs/SCRUM-242-npd-lead-registration-spec` | `spec.md`, `design.md` and `plan.md` of this folder. | ~395 | — | In review |
| 2 | `feature/SCRUM-242-register-npd-lead` | `POST /resources/npd-leads` and the audited mark (decisions 1, 2, audit of 3). | ~350 | PR 1 | Pending |
| 3 | `feature/SCRUM-242-mark-npd-lead` | Read and write the mark, collaborators, `leaderNpdLead`, `NOT_NPD_LEADER` always (decisions 3, 4). | ~350 | PR 2 | Pending |
| 4 | `feature/SCRUM-242-sin-proyecto-counts` | V15 and the three "Sin proyecto" counts, row `npdLead` (decision 5). | ~250 | PR 1 | Pending |
| 5 | `feature/SCRUM-242-usuarios-npd-lead` | User edit without NPD lead registration or link, and removal of that code (decision 6, CA-U1 to CA-U3). | ~380 | PR 2 | Pending |
| 6 | `feature/SCRUM-242-role-change-baja` | A Baja by "Cambio de rol" can come back in Recursos (CA-U4). | ~100 | PR 5 | Pending |

PR 4 does not depend on PRs 2 and 3 and can be reviewed in parallel. PR 5 depends on PR 2 only because
both touch `NpdLeadEmployeeService`'s neighbours; if its diff passes 400 lines (most of it deletions of
code and tests), the removal of the dead code moves to its own PR before PR 6.

Each code PR states "Part N of 5 code PRs. Jira: SCRUM-242 (SCRUM-247)", carries the OpenAPI of the
endpoints it changes and the tests listed for its decisions in [design.md](design.md#tests).
