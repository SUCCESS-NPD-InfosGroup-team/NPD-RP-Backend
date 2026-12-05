# SCRUM-243 — Plan

PRs of [design.md](design.md), in merge order. Every PR targets `develop`, has fewer than 400 changed
lines and brings its own tests (80% coverage on new code). They build on SCRUM-194 (notice settings,
`NoticeLinkProperties`), so PR 2 starts once SCRUM-194 PR 3 is merged.

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|-----------:|------------|--------|
| 1 | `docs/scrum-243-probation-notice-spec` | Part 1 of 6. `spec.md`, `design.md` and this `plan.md`. | ~295 | — | pending |
| 2 | `feature/scrum-243-probation-ending-query` | Part 2 of 6. `ProbationEndingResource` and `ResourceSearchService.probationEndingBetween` (Decision 1), with `ProbationEndingQueryTest` (Testcontainers). | ~200 | PR 1 | pending |
| 3 | `feature/scrum-243-probation-evaluation-query` | Part 3 of 6. `HistoryEntryRepository.findEmployeesWithEvaluation` and `TimelineQueryService.withProbationEvaluation` (Decision 2), with `ProbationEvaluationQueryTest` (Testcontainers). | ~140 | PR 1 | pending |
| 4 | `feature/scrum-243-probation-notice-settings` | Part 4 of 6. `ProbationEndProperties` with the form check, `NoticeLinkProperties.historyUrl`, the placeholder form PDF, settings in `application.properties` (Decision 4). Test: `ProbationEndPropertiesTest`. | ~170 | SCRUM-194 PR 3 | pending |
| 5 | `feature/scrum-243-probation-end-rule` | Part 5 of 6. `ProbationEndRule` (Decision 3) and its texts (Decision 5). Test: `ProbationEndRuleTest`. | ~360 | PRs 2, 3, 4 | pending |
| 6 | `test/scrum-243-probation-end-e2e` | Part 6 of 6. `ProbationEndNoticeIntegrationTest` (Testcontainers): the rule through the real notice job and database. | ~180 | PR 5 | pending |

PRs 2, 3 and 4 do not depend on each other and can be reviewed in parallel.

## After the merge

- Railway: nothing new if `NOTICE_OPERATIONS_TO` and `NOTICE_CRON` are set for SCRUM-194.
- Client: send the official evaluation form (Q#23); it replaces
  `src/main/resources/mail/attachments/formato-evaluacion-periodo-prueba.pdf` in a small `chore` PR.
- Jira: SCRUM-243 to Done; SCRUM-99 stays open while Q-1 to Q-5 are pending (`pending-client`).
- SCRUM-270 (E2E notifications) can check HU-02 with `POST /api/v1/notifications/runs?date=…`.
