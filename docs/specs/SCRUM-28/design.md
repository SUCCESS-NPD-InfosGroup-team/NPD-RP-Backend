# SCRUM-28 — Design

How the backend sends e-mails, described in [spec.md](spec.md).

> **Contract.** The notice stories (SCRUM-194, SCRUM-243, SCRUM-244) and the notice job (SCRUM-27) only
> use `EmailSender`, `EmailMessage` and `NoticeEmailRenderer` below. Nothing outside `notifications`
> knows which provider is behind them.

## Overview

All the code lives in the `notifications` module:

| Class | Package | Role |
|-------|---------|------|
| `EmailMessage`, `EmailAttachment` | `notifications.dto` | What to send: recipients, copy, subject, HTML and plain text, attachments, and an idempotency key. |
| `EmailSender` | `notifications.client` | Interface: `void send(EmailMessage)`; throws `EmailDeliveryException`. |
| `ResendEmailSender` | `notifications.client` | Production: Resend HTTP API (Decision 1). |
| `SmtpEmailSender` | `notifications.client` | Local stack: SMTP to Mailpit (Decision 1). |
| `LogEmailSender` | `notifications.client` | Default: writes the message to the log, sends nothing. |
| `EmailDeliveryException` | `notifications.client` | The failure with its reason and whether a retry can work (`retryable`). |
| `NoticeMailProperties` | `notifications.client` | `app.mail.*` settings (Decision 3). |
| `MailClientConfig` | `notifications.client` | Creates the one `EmailSender` bean for the configured provider. |
| `NoticeEmailRenderer` | `notifications.service` | Builds the HTML and text of the shared layout (Decision 2). |

```java
public record EmailMessage(List<String> to, List<String> cc, String subject, String html, String text,
		List<EmailAttachment> attachments, String idempotencyKey) { }

public record EmailAttachment(String fileName, String contentType, byte[] content) { }

public interface EmailSender {
	/** Sends one message, once. @throws EmailDeliveryException if it was not accepted */
	void send(EmailMessage message);
}
```

`EmailMessage` checks in its compact constructor that there is at least one recipient, a subject, and an
HTML body; the addresses are validated with `jakarta.mail.internet.InternetAddress` (strict). The sender
is not part of the message: it is always `app.mail.from` (spec CA-01).

## Decision 1 — Resend in production, SMTP to Mailpit locally

Railway blocks outgoing SMTP outside its Pro plan. Keycloak already hit this: in production it sends its
e-mails through the Resend HTTP API (`NPM-Infra-dev/keycloak/email-resend`) and locally through SMTP to
Mailpit.

**Options considered**

- **A. SMTP only (`spring-boot-starter-mail`).** Simplest, and Mailpit works with it, but it does not work
  on Railway.
- **B. Resend only.** Works on Railway, but the local stack would need a real API key and would send real
  e-mails, breaking spec CA-06.
- **C. One interface, a provider per environment (chosen).** The same split Keycloak uses: Resend on
  Railway, SMTP to Mailpit in the local stack, and the log when nothing is configured.

Providers, chosen by `app.mail.provider`:

| Value | Bean | Used in |
|-------|------|---------|
| `log` (default) | `LogEmailSender` | tests, any environment without mail settings |
| `smtp` | `SmtpEmailSender` (`JavaMailSender` of `spring-boot-starter-mail`) | local stack → `mailpit:1025` |
| `resend` | `ResendEmailSender` (`RestClient`) | Railway |

**Resend call.** `POST https://api.resend.com/emails` with `Authorization: Bearer ${RESEND_API_KEY}` and
the JSON fields `from`, `to`, `cc`, `subject`, `html`, `text`, `attachments` (`filename` + Base64
`content`). Timeouts: 2 s to connect, 10 s to read. A `RestClient` bean of its own (`resendRestClient`),
like `keycloakAdminRestClient`.

**Failures (spec CA-03).** Each provider turns its failures into `EmailDeliveryException`:

| Cause | `retryable` |
|-------|-------------|
| Resend 429 or 5xx, timeout or connection error; SMTP `MailSendException` / connection refused | `true` |
| Resend 400/401/403/422 (invalid address, unverified domain, bad API key); SMTP `MailParseException` / `MailAuthenticationException` | `false` |

The message of the exception keeps the provider's reason (Resend explains it in the body), never the API
key.

**No duplicate on retry (spec CA-04).** `EmailMessage.idempotencyKey` is sent as Resend's
`Idempotency-Key` header: Resend accepts the same key again for 24 h without sending a second e-mail, so
a retry after a lost answer is safe. The notice job builds the key from the notice id
(`notice-<id>`). SMTP has no such header; it is only used locally, where a duplicate in Mailpit is
harmless.

## Decision 2 — Shared layout with Thymeleaf templates

**Options considered**

- **A. HTML built with Java text blocks and `String.formatted`.** No dependency, but every value must be
  escaped by hand (names come from the Excel import), which is where injection bugs come from.
- **B. Thymeleaf (`spring-boot-starter-thymeleaf`) (chosen).** Escapes every value by default, keeps
  the layout in one HTML file a non-developer can read, and is the template engine Spring Boot supports
  out of the box. The API serves no HTML pages, so it is used only to render e-mails.

Files under `src/main/resources/templates/mail/`:

- `layout.html` — the frame of spec CA-02: orange header «NPD Planner», title, intro paragraph, a table
  (columns and rows given by the caller), an action button (text + URL) and the brown footer «Aviso
  automático de NPD Planner. No respondas a este correo.». Inline CSS only (e-mail clients drop
  `<style>`), table-based, 600 px wide.

```java
public record NoticeContent(String title, String intro, List<String> columns, List<List<String>> rows,
		String actionText, String actionUrl) { }

// notifications.service
public RenderedEmail render(NoticeContent content);   // html + plain-text version
```

The plain-text version (for clients that block HTML) is built from the same `NoticeContent` without a
template: title, intro, one line per row, and the link. `actionUrl` is built by the caller from
`app.mail.frontend-url` (Decision 3) so it points to the right environment.

## Decision 3 — Settings

```properties
# E-mail notices (SCRUM-28). log = only written to the log; smtp = local stack (Mailpit); resend = Railway
app.mail.provider=${MAIL_PROVIDER:log}
# Shared Operations account the notices are sent from (HE-04 CA-10); pending client confirmation (Q#10)
app.mail.from=${MAIL_FROM:operaciones.npd@infosgroup.com}
app.mail.from-name=NPD Planner
# Base of the links in the e-mails (button «Ver en NPD Planner»)
app.mail.frontend-url=${APP_FRONTEND_URL:}
# Resend (only with provider=resend); base URL and timeouts have defaults in ResendProperties
app.mail.resend.api-key=${RESEND_API_KEY:}
# SMTP (only with provider=smtp): Spring Boot's own settings
spring.mail.host=${SMTP_HOST:localhost}
spring.mail.port=${SMTP_PORT:1025}
```

`NoticeMailProperties` is a `@Validated` record: with an invalid `from` address the application does not
start. The Resend settings are a record of their own, `ResendProperties` (`app.mail.resend.*`: API key,
base URL, connect and read timeouts with defaults), so the SMTP provider and its tests do not change; with
`provider=resend` and an empty API key the application does not start (same rule as the Keycloak secret).

**Outside the repository**

| Where | Change |
|-------|--------|
| Railway, backend service | `MAIL_PROVIDER=resend`, `RESEND_API_KEY` (the one Keycloak uses), `MAIL_FROM` (an address of the domain verified in Resend until the client gives the Operations account). |
| `NPM-Infra-dev/docker-compose.yaml`, backend service | `MAIL_PROVIDER=smtp`, `SMTP_HOST=mailpit`, `SMTP_PORT=1025`, `depends_on: mailpit`. |
| `compose.yaml` of this repository | a `mailpit` service (`axllent/mailpit:v1.27`, ports 1025 and 8025), as in the infra repo. |

## Tests

- `ResendEmailSenderTest` — `MockRestServiceServer`: JSON body and headers (including
  `Idempotency-Key`), attachments in Base64, 2xx accepted, 422 → not retryable, 503 and timeout →
  retryable, the API key never in the exception message.
- `SmtpEmailSenderTest` — `JavaMailSender` mocked: recipients, copy, both bodies and the attachment
  reach the `MimeMessage`; `MailSendException` → retryable.
- `EmailMessageTest` — no recipient, invalid address or empty subject rejected.
- `NoticeEmailRendererTest` — every value escaped (`<script>` in a name stays text), the table and the
  button rendered, the text version complete.
- `MailClientConfigTest` — `ApplicationContextRunner`: the right bean for each provider, and startup
  failure with `resend` and no API key.
