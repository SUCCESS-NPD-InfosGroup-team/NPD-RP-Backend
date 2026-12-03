# SCRUM-28 — PR plan

PRs in merge order, each under 400 changed lines with its own tests. What and why: [spec.md](spec.md).
How: [design.md](design.md).

| # | Branch | Depends on | Estimate | Status |
|---|--------|------------|----------|--------|
| 0 | `docs/SCRUM-28-email-module-spec` | — | docs (~270) | Merged |
| 1a | `feature/SCRUM-28-email-message` | PR 0 | 399 | Merged ([#137](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/137)) |
| 1b | `feature/SCRUM-28-smtp-mailpit` | PR 1a | 287 | Merged ([#139](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/139)) |
| 2 | `feature/SCRUM-28-resend-sender` | PR 1a | 350 | In review |
| 3 | `feature/SCRUM-28-notice-layout` | PR 1a | 300 | Merged ([#142](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/142)) |

PRs 1b, 2 and 3 are independent once PR 1a is merged. The notice job (SCRUM-27) can start after PR 1a: it
only needs `EmailSender` and `EmailMessage`.

## 0. Spec, design and plan — docs

This folder.

## 1a. Message and log sender — part 1 of 4

Design: overview, Decision 1 (`log`), Decision 3 (`app.mail.*`).

- `spring-boot-starter-mail` in `pom.xml` (Jakarta Mail validates the addresses).
- `EmailMessage`, `EmailAttachment`, `EmailSender`, `EmailDeliveryException`, `MailProvider`,
  `NoticeMailProperties`, `MailClientConfig`, `LogEmailSender`; `app.mail.*` in `application.properties`.
- Tests: `EmailMessageTest`, `MailClientConfigTest` (`log`, invalid settings).

## 1b. SMTP to Mailpit — part 2 of 4

Design: Decision 1 (`smtp`), Decision 3 (`spring.mail.*`).

- `SmtpEmailSender` and the `smtp` branch of `MailClientConfig`; `spring.mail.*` and
  `management.health.mail.enabled=false` (a mail outage must not mark the API as down).
- `mailpit` service in `compose.yaml`; `MAIL_*` / `SMTP_*` in the README table and `.env.example`.
- Tests: `SmtpEmailSenderTest`, `MailClientConfigTest` (`smtp`).

## 2. Resend provider — part 3 of 4

Design: Decision 1 (`resend`, failures, idempotency key).

- `ResendEmailSender`, `ResendProperties`; `resend` branch of `MailClientConfig` with the client and the
  startup check of the API key.
- Tests: `ResendEmailSenderTest`, `MailClientConfigTest` (`resend`).
- Outside the repo, after merge: Railway variables (design, "Outside the repository").

## 3. Shared notice layout — part 4 of 4

Design: Decision 2.

- `spring-boot-starter-thymeleaf` in `pom.xml`; `templates/mail/layout.html`; `NoticeContent`,
  `RenderedEmail`, `NoticeEmailRenderer`.
- Tests: `NoticeEmailRendererTest`, `NoticeContentTest`.
