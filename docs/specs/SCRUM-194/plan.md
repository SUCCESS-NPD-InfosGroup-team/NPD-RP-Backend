# SCRUM-194 — Plan

PRs of [design.md](design.md), in merge order. Every PR targets `develop`, has fewer than 400 changed
lines and brings its own tests (80% coverage on new code).

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|-----------:|------------|--------|
| 1 | `docs/scrum-194-notify-sales-spec` | `spec.md`, `design.md` and this `plan.md`. | ~290 | — | in review |
| 2 | `feature/scrum-194-contracts-ending-query` | Part 2 of 5. `ContractEndingProject` (`planner.dto.response`) and `ProjectQueryService.contractsEndingBetween(from, to)` (Decision 1), with `ProjectQueryServiceContractsTest` (Testcontainers): range limits included, inactive and no-end projects left out, order, team size without Baja. | ~180 | PR 1 | in review |
| 3 | `feature/scrum-194-notice-settings` | Part 3 of 5. `ClientContractEndProperties` and `NoticeLinkProperties` (Decision 3), registered in `NoticeScheduleConfig`; settings in `application.properties` and `.env.example`. Test: `ClientContractEndPropertiesTest`. | ~200 | PR 2 | pending |
| 4 | `feature/scrum-194-client-contract-end-rule` | Part 4 of 5. `ClientContractEndRule` (Decisions 2 and 4) and its texts in `messages.properties`; `NoticeRunControllerTest` no longer expects 0 notices now that a rule exists. Test: `ClientContractEndRuleTest`. | ~325 | PR 3 | pending |
| 5 | `test/scrum-194-client-contract-end-e2e` | Part 5 of 5. `ClientContractEndNoticeIntegrationTest` (Testcontainers): the rule through the real notice job and database (spec CA-01, CA-02, CA-03, CA-05, CA-07, CA-09). | ~150 | PR 4 | pending |

## After the merge

- Railway (backend): `NOTICE_SALES_TO`, `NOTICE_OPERATIONS_TO` if different from the default, and
  `NOTICE_CRON=0 0 7 * * *`.
- Infra (`NPM-Infra-dev`): the same variables in the compose file, Sales to a Mailpit address.
- Jira: SCRUM-194 to Done; SCRUM-98 stays open until the client answers Q-1 to Q-3 (`pending-client`).
- SCRUM-270 (E2E notifications) can check HU-01 with `POST /api/v1/notifications/runs?date=…`.

The rule was planned as one PR of ~380 lines; with its tests it was ~690, so it was split in three
(PRs 3 to 5). PRs 3 and 4 bring their own unit tests and coverage; PR 5 adds the end-to-end test.
