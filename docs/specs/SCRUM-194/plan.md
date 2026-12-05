# SCRUM-194 — Plan

PRs of [design.md](design.md), in merge order. Every PR targets `develop`, has fewer than 400 changed
lines and brings its own tests (80% coverage on new code).

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|-----------:|------------|--------|
| 1 | `docs/scrum-194-notify-sales-spec` | `spec.md`, `design.md` and this `plan.md`. | ~290 | — | pending |
| 2 | `feature/scrum-194-contracts-ending-query` | Part 1 of 2. `ContractEndingProject` (`planner.dto.response`) and `ProjectQueryService.contractsEndingBetween(from, to)` (Decision 1), with `ProjectQueryServiceContractsTest` (Testcontainers): range limits included, inactive and no-end projects left out, order, team size without Baja. | ~170 | PR 1 | pending |
| 3 | `feature/scrum-194-client-contract-end-rule` | Part 2 of 2. `ClientContractEndRule` (Decisions 2 and 4), `ClientContractEndProperties` and `NoticeLinkProperties` (Decision 3), settings in `application.properties` and `.env.example`, texts in `messages.properties`. Tests: `ClientContractEndRuleTest`, `ClientContractEndPropertiesTest` and `ClientContractEndNoticeIntegrationTest`. | ~380 | PR 2 | pending |

## After the merge

- Railway (backend): `NOTICE_SALES_TO`, `NOTICE_OPERATIONS_TO` if different from the default, and
  `NOTICE_CRON=0 0 7 * * *`.
- Infra (`NPM-Infra-dev`): the same variables in the compose file, Sales to a Mailpit address.
- Jira: SCRUM-194 to Done; SCRUM-98 stays open until the client answers Q-1 to Q-3 (`pending-client`).
- SCRUM-270 (E2E notifications) can check HU-01 with `POST /api/v1/notifications/runs?date=…`.

If PR 3 goes over 400 lines, it is split in two, each with its own tests: first the settings
(`ClientContractEndProperties`, `NoticeLinkProperties` and their test), then the rule, its texts and the
rest of the tests.
