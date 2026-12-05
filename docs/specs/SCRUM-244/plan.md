# SCRUM-244 — Plan

PRs of [design.md](design.md), in merge order. Every PR targets `develop`, has fewer than 400 changed
lines and brings its own tests (80% coverage on new code).

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|-----------:|------------|--------|
| 1 | `docs/scrum-244-assignment-end-spec` | Part 1 of 5. `spec.md`, `design.md` and this `plan.md`. | ~265 | — | pending |
| 2 | `feature/scrum-244-assignments-ending-query` | Part 2 of 5. `AssignmentEndingResource`, `RosterEntrySpecifications.assignmentsEndingBetween` and `ResourceSearchService.assignmentsEndingBetween` (Decision 1), with `AssignmentEndingQueryTest` (Testcontainers). | ~200 | PR 1 | pending |
| 3 | `feature/scrum-244-assignment-end-settings` | Part 3 of 5. `AssignmentEndProperties`, `NoticeLinkProperties.arrivalsUrl`, settings in `application.properties` and `.env.example` (Decision 3). Test: `AssignmentEndPropertiesTest`. | ~170 | PR 1 | pending |
| 4 | `feature/scrum-244-assignment-end-rule` | Part 4 of 5. `AssignmentEndRule` (Decision 2) and its texts (Decision 4). Test: `AssignmentEndRuleTest`. | ~370 | PRs 2 and 3 | pending |
| 5 | `test/scrum-244-assignment-end-e2e` | Part 5 of 5. `AssignmentEndNoticeIntegrationTest` (Testcontainers): the rule through the real notice job and database. | ~200 | PR 4 | pending |

PRs 2 and 3 do not depend on each other and can be reviewed in parallel.

## After the merge

- Railway: `NOTICE_CUSTOMER_SUCCESS_TO` (Customer Success addresses, from the client).
- Jira: SCRUM-244 to Done; SCRUM-100 stays open while Q-1 to Q-5 are pending (`pending-client`).
- SCRUM-270 (E2E notifications) can check HU-03 with `POST /api/v1/notifications/runs?date=…`; with it
  the three notices of HE-04 are done.
