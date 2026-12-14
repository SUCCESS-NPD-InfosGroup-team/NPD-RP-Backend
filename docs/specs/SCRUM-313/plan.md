# SCRUM-313 — Plan

PRs in merge order, all into `develop`. Each one under 400 changed lines, with its own tests.

PR 0 is not part of this bug: it lets the local stack send through Resend (SCRUM-28), which is how the bug
was found, and PR 3 builds on it.

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|-----------:|------------|--------|
| 0 | infra repo: `chore/SCRUM-28-resend-local-stack` | The `backend` service of the root `docker-compose.yaml` receives `MAIL_FROM` and `RESEND_API_KEY`; both documented in `.env.example`. | 10 | — | In review: [NPM-Infra-dev#21](https://github.com/SUCCESS-NPD-InfosGroup-team/NPM-Infra-dev/pull/21) |
| 1 | `docs/SCRUM-313-notice-recipients-spec` | `docs/specs/SCRUM-313/` (spec, design, plan); answers to SCRUM-194 Q-2 and SCRUM-244 Q-1, and the replaced criteria marked in their specs. | ~250 | — | In review |
| 2 | `fix/SCRUM-313-notice-recipients-by-role` | `AppUserRepository` derived query and `UserQueryService.activeEmailsWithRole`; `NoticeRecipients`; the three rules and their properties without recipient lists; renamed subject key; `EmailMessage` 50-recipient limit; migration `V23__notice_recipients_text.sql`; `application.properties` and `.env.example` without `NOTICE_*_TO`; tests. | ~350 | 1 | Pending |
| 3 | infra repo: `fix/SCRUM-313-notice-recipients-by-role` | Root `docker-compose.yaml`, `.env.example` and `DEPLOYMENT.md` without `NOTICE_*_TO`; the E2E of SCRUM-270 create the Customer Success and Operations users they read from Mailpit; submodule pointer. | ~120 | 0, 2 | Pending |

If PR 2 goes over 400 lines once the tests are written, it is split in two: (2a) `access` query and
`EmailMessage` limit with the migration, (2b) `NoticeRecipients` and the rules.

After PR 2 is deployed: remove the `NOTICE_*_TO` variables from the `backend` service in Railway and check
that the Operations and Customer Success users are ACTIVE.
