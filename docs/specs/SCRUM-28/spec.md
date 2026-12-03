# SCRUM-28 — E-mail sending module

Jira: [SCRUM-28](https://infosgroup-sucess.atlassian.net/browse/SCRUM-28) · Epic: HE-04 Contract & Probation
Expirations Tracking · Used by: SCRUM-27 (notice job), SCRUM-194 (HU-01 Sales), SCRUM-243 (HU-02 probation),
SCRUM-244 (HU-03 Customer Success).

Mockups: Figma "NPD-InfosGroup", page "09 · Avisos y correos", frame "Correos del sistema".

## User story

\[Technical\] As the **development team**, we want **one e-mail sending module** connected to the account
provided by the client (with a shared layout, retries and a fake mail server in development), so that
**every notice story reuses one reliable mechanism** instead of each one talking to a mail server.

## Acceptance criteria

The criteria come from the notice stories of sheet HE-04 of the HU Excel; this task delivers the part that
does not depend on which notice is sent.

| ID | Origin | Criterion | What this module guarantees |
|----|--------|-----------|-----------------------------|
| CA-01 | HU-01 CA-10, HU-02 CA-09, HU-03 CA-09, HU-04 CA-10 | Sent from the Operations group account | Every e-mail goes out from one configured sender (the shared Operations NPD account, `operaciones.npd@infosgroup.com` in the mockup), never from a person's address. |
| CA-02 | HU-04 CA-11 | Shared layout | Every notice uses the same Spanish layout: orange header with the «NPD Planner» brand, a body with a table, an action button and the brown footer «Aviso automático…». Each notice only gives its title, text, table and button. |
| CA-03 | HU-01 CA-08, HU-02 CA-08, HU-03 CA-08 | Delivery failure | When the mail service is unavailable or rejects the message, the module reports the failure to its caller with the reason, so the caller can log it and retry. It never reports a message as sent when it was not. |
| CA-04 | HU-01 CA-08 ("only one e-mail arrives") | No duplicate on retry | Retrying the same notice after a failure never delivers it twice, even when the first attempt reached the provider but its answer was lost. |
| CA-05 | HU-01 CA-01, HU-02 CA-01 | Copy and attachment | A message can have several recipients, recipients in copy and attachments (the probation evaluation form, HU-02 CA-07). |
| CA-06 | Jira description | Fake mail server in development | In the local stack every e-mail lands in Mailpit (`http://localhost:8025`), the same inbox Keycloak already uses; nothing is delivered for real. |

## Agreed details

- **Spanish only.** The e-mails are written in Spanish, like every text users read (`AGENTS.md` >
  Language). The subject of each notice is decided by its own story.
- **The module does not decide who receives what.** Recipients, copies and the fallback «sin destinatario
  de Sales» (HU-04 CA-10) are decided by each notice story; this module sends what it is given.
- **Retries belong to the caller.** The module tries once and says whether it worked. The notice job
  (SCRUM-27) keeps the state of each notice and retries it, so a restart never loses a pending notice.
- **Nothing breaks without a mail account.** While no provider is configured (tests, a fresh environment),
  messages are written to the log instead of being sent, and the application starts.

## Scope

**Included**

- The message model, the sender with its providers (development and production), the shared layout and
  its settings.
- The Mailpit connection of the local stack of this repository.
- Tests and Javadoc.

**Out of scope**

- Deciding when to send and remembering what was sent: the notice job (SCRUM-27) and the notifications
  log.
- The content and recipients of each notice: SCRUM-194, SCRUM-243 and SCRUM-244.
- Editing templates, thresholds and recipients from «Avisos» (HE-04-HU-04): templates live in code for
  the MVP.
- The bell with the alerts (HE-04-HU-05).

## Open questions

| # | Question | Assumption until answered |
|---|----------|---------------------------|
| Q#10 | Which server or account sends the notices, and are there sending limits? | The same provider Keycloak already uses in production (Resend, API key in `RESEND_API_KEY`), with the sender `operaciones.npd@infosgroup.com` configurable by environment variable. |
| HU-04 CA-03 | Approved wording of the templates. | The texts of the Figma frame «Correos del sistema». |
