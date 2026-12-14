# SCRUM-313 — Plan

PRs in merge order, all into `develop`. Each one under 400 changed lines, with its own tests.

PR 0 is not part of this bug: it lets the local stack send through Resend (SCRUM-28), which is how the bug
was found, and PR 3 builds on it.

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|-----------:|------------|--------|
| 0 | infra repo: `chore/SCRUM-28-resend-local-stack` | The `backend` service of the root `docker-compose.yaml` receives `MAIL_FROM` and `RESEND_API_KEY`; both documented in `.env.example`. | 10 | — | In review: [NPM-Infra-dev#21](https://github.com/SUCCESS-NPD-InfosGroup-team/NPM-Infra-dev/pull/21) |
| 1 | `docs/SCRUM-313-notice-recipients-spec` | `docs/specs/SCRUM-313/` (spec, design, plan); answers to SCRUM-194 Q-2 and SCRUM-244 Q-1, and the replaced criteria marked in their specs. | 246 | — | In review: [#220](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/220) |
| 2a | `fix/SCRUM-313-recipients-query-and-limits` | `AppUserRepository.findByRoleAndStateOrderByEmailAsc` and `UserQueryService.activeEmailsWithRole`; `EmailMessage` 50-recipient limit; `NoticeCandidate` accepts an empty `to`; migration `V23__notice_recipients_text.sql` and `Notice` mapping; tests. No behaviour change yet. | 163 | 1 | In review: [#221](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/221) |
| 2b | `fix/SCRUM-313-contract-end-recipients` | `NoticeRecipients`; `ClientContractEndRule` and its properties read the users by role; subject key `no-sales` → `no-recipient`; `client-contract-end.sales/operations` settings removed; `NoticeTestUsers` and the tests of the rule. | 294 | 2a | In review: [#222](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/222) |
| 2c | `fix/SCRUM-313-probation-assignment-recipients` | `ProbationEndRule`, `AssignmentEndRule` and their properties read the users by role; the remaining `NOTICE_*_TO` settings removed from `application.properties` and `.env.example`; their tests. | 252 | 2b | In review: [#223](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/223) |
| 3 | infra repo: `fix/SCRUM-313-notice-recipients-by-role` | Root `docker-compose.yaml`, `.env.example` and `DEPLOYMENT.md` without `NOTICE_*_TO`; the E2E of SCRUM-270 create the Customer Success and Operations users they read from Mailpit; submodule pointer. | ~120 | 0, 2c | Pending |

PR 2 was estimated at ~350 lines; with its tests it came to 705, so it is split in three (2a, 2b, 2c), each
under 400 lines and passing on its own.

After PR 2c is deployed: remove the `NOTICE_*_TO` variables from the `backend` service in Railway and check
that the Operations and Customer Success users are ACTIVE.
