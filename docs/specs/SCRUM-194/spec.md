# SCRUM-194 — Notify Sales of the client contract end (HU-01)

Jira: [SCRUM-194](https://infosgroup-sucess.atlassian.net/browse/SCRUM-194) · Story: SCRUM-98
(HE-04-HU-01) · Epic: SCRUM-9 HE-04 Contract & Probation Expirations Tracking · Criteria HE-04-HU-01
CA-01 to CA-10 in `NPD_HU.xlsx` (sheet HE-04) · Uses: SCRUM-27 (notice job), SCRUM-28 (e-mail module) ·
Tested by: SCRUM-270 (E2E notifications) · Related: SCRUM-244 (HU-03, assignment end to Customer Success),
SCRUM-109 (upcoming expirations panel).

Mockups: Figma "NPD-InfosGroup", page "09 · Avisos y correos", frame "Correos del sistema"; HTML
`notificaciones.html?regla=…`.

## User story

As a **Sales / Customer Success member**, I want to **receive an e-mail, with Operations in copy, when a
client contract is 30 days or less from its end**, so that **I have time to negotiate a renewal before the
contract ends**.

## Context

### Redesign Oct-2026 (RQ-11) and client answers

- The date is the **Fin de contrato con el cliente** of each project (`project.contract_end_date`). A
  project without that date gets no notice (P-04, answered "Yes").
- This notice (to Sales) and the assignment-end reminder (to Customer Success, SCRUM-244) are **different
  events** (P-15, answered "Yes"): this story never looks at the end dates of the collaborators.
- Two notices per end date, at **30** and at **15** calendar days (confirmed by the client, 18-Sep).

### What already exists

- **The notice job (SCRUM-27).** A daily run asks every `NoticeRule` what is due, records each notice once
  in the notifications log (unique per type, subject, end date and step), sends it and retries failures.
  It already guarantees CA-07 (no duplicates), CA-08 (retries) and the "only new end dates" part of
  CA-03. This story only adds the rule `CLIENT_CONTRACT_END`.
- **The e-mail module (SCRUM-28).** Shared layout (title, intro, table, action button), sent from the
  shared Operations NPD account (`app.mail.from`), in Spanish. It sends what it is given; who receives
  what is decided here.
- **The project data.** Each project has its client, its name, its contract end and the size of its team
  (collaborators not on Baja), already used by Proyectos and by "Arribos próximos" (`CONTRACT_END`).
- **The manual run** `POST /api/v1/notifications/runs` (dev mode only) runs the notices of any day, which
  is how the E2E tests (SCRUM-270) check this story with the fake SMTP.

## Acceptance criteria

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | 30-day threshold | When the daily run finds an **active** project whose client contract ends in 30 calendar days or less (and not yet in 15 or less), it sends one e-mail to Sales with Operations in copy. The e-mail names the client, the project, the contract end date, the days remaining and how many collaborators the project has. |
| CA-02 | 15-day reminder | When the project's contract ends in 15 calendar days or less, a second e-mail is sent with the same content and the real days remaining. |
| CA-03 | End date changes | If Operations changes the contract end, nothing more is sent for the old date, and the 30- and 15-day notices apply again to the new date. A date moved to the past or removed sends nothing. |
| CA-04 | Several clients the same day | Every project that reaches a threshold that day gets its notice; none is lost, and one project failing to render does not stop the others. **One e-mail per project** until the client says otherwise (open question Q-1). |
| CA-05 | Project without client contract end | A project without a contract end (or an inactive project) sends nothing and causes no error. |
| CA-06 | Recipients missing | **Replaced by [SCRUM-313](../SCRUM-313/spec.md) CA-05:** with no ACTIVE Customer Success user, the notice goes to Operations only, marked «[Sin destinatario de Customer Success]». Original text: if no Sales recipient is configured, the notice goes to Operations only, its subject is marked «sin destinatario de Sales», and a warning is written to the log. The notice is still recorded like any other. |
| CA-07 | Daily job does not duplicate | Already guaranteed by SCRUM-27: the same project, end date and step is never sent twice, even after a retry, a restart or a manual run. |
| CA-08 | E-mail delivery failure | Already guaranteed by SCRUM-27: the failure is logged and retried, and one e-mail arrives once the service is back. |
| CA-09 | Only two notices per end date | After step 2 (15 days), nothing else is sent for that end date, on any later day, including the end date itself and after it. |
| CA-10 | Sent from the Operations group account | Sent from the shared Operations NPD account (SCRUM-28), written in Spanish, with a subject that identifies the client, the project and that its contract is about to end. |

### Missed runs

As every rule of SCRUM-27, if the run of the 30-day day is missed (the API was down), a later run before
the 15-day day sends step 1 with the real days remaining; a run on or after the 15-day day sends only
step 2. Nothing is sent once the end date has passed.

## Scope

**Included**

- The `CLIENT_CONTRACT_END` notice rule: which projects are due each day, at which step, to whom, and the
  e-mail content.
- The settings for the Sales and Operations recipients and the two thresholds (30 and 15 days), with
  defaults, read at startup.
- Unit and integration tests of the rule.

**Out of scope**

- Editing thresholds, recipients or templates from «Avisos» (HE-04-HU-04).
- The bell and the notifications list in the frontend (HE-04-HU-05).
- Notices to Customer Success for the end of each assignment (SCRUM-244) and probation (SCRUM-243).
- What happens to the collaborators' end dates when the project's contract end changes (HE-01-HU-01
  CA-04, still "POR DEFINIR").
- The production mail credentials of the group account (Q#10, pending from the client).

## Open questions

| # | Question | Assumption until answered |
|---|----------|---------------------------|
| Q-1 | CA-04: one e-mail per project, or one e-mail per day grouping every client? | One per project: each notice has its own record, retry and log line, as SCRUM-27 expects. |
| Q-2 | CA-06: does the notice go to every user with the Sales / Customer Success role, or to specific addresses? | **Answered (2026-12-14, [SCRUM-313](../SCRUM-313/spec.md)):** to every ACTIVE `customer-success` user, with every ACTIVE `operations-administrator` in copy; Sales and Customer Success are the same role. The fixed addresses in settings were the assumption until then. |
| Q-3 | CA-10: approved subject wording. | «Fin de contrato próximo: {cliente} · {proyecto} ({n} días)». |
| Q-4 | Does an internal client (Infosgroup's own projects) get the notice? | Yes: the rule does not distinguish internal clients. |
