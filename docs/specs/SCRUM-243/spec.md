# SCRUM-243 — Notify Operations of the probation end (HU-02)

Jira: [SCRUM-243](https://infosgroup-sucess.atlassian.net/browse/SCRUM-243) · Story: SCRUM-99
(HE-04-HU-02) · Epic: SCRUM-9 HE-04 Contract & Probation Expirations Tracking · Criteria HE-04-HU-02
CA-01 to CA-13 in `NPD_HU.xlsx` (sheet HE-04) and in SCRUM-99 · Uses: SCRUM-27 (notice job), SCRUM-28
(e-mail module), SCRUM-194 (notice settings and links) · Tested by: SCRUM-270 (E2E notifications) ·
Related: SCRUM-102 (log an evaluation in the history), SCRUM-241/242 (NPD leads).

Mockups: Figma "NPD-InfosGroup", page "09 · Avisos y correos", frame "Correos del sistema"; HTML
`notificaciones.html?regla=…`.

## User story

As an **Operations administrator**, I want to **receive an e-mail before a collaborator's 3-month
probation period ends**, so that **I can ask the collaborator's NPD lead for the evaluation and log it on
time**.

## Context

### Decisions that change the HU Excel

- **T-21 (Nov-2026):** NPD leads do not use the platform and receive no system e-mails. The notice goes
  to **Operations**, who ask the NPD lead for the evaluation and log it in the history (SCRUM-102). The
  e-mail names the NPD lead so Operations knows whom to ask. Where the Excel says "emails the NPD lead,
  with Operations in copy", this story sends to Operations only.
- **P-18 (answered):** the checkbox **«En periodo de prueba»** (`on_probation`) decides whether there is a
  notice; the date is **day 90 from the contract start date** (`hire_date + 90`, already stored as
  `employee.probation_end_date`). This answers CA-13.
- **CA-14 (alert in the bell)** was removed with the bell (Nov-2026).

### What already exists

- **The notice job (SCRUM-27)**: daily run, notifications log with a unique key per type, subject, end
  date and step, delivery, retries and the dev-mode manual run. It already guarantees CA-08 and CA-10.
  This story only adds the rule `PROBATION_END`.
- **The e-mail module (SCRUM-28)**: shared layout, sent from the Operations group account, in Spanish,
  with attachments read from `mail/attachments/` so a retry attaches them again.
- **The settings of SCRUM-194**: the Operations addresses (`NOTICE_OPERATIONS_TO`) and the frontend link.
- **The data**: each employee has the contract start date (required by the database and by the Excel
  import, so CA-06 is already met), the probation checkbox, day 90, the status (Activo, Licencia, Baja),
  the project with its client and the NPD lead. The history (SCRUM-102) records evaluations with their
  kind, `PROBATION` for this one.

## Acceptance criteria

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | 15 days before day 90 | When the daily run finds a collaborator **on probation**, not on Baja, whose day 90 is 15 calendar days away or less, it sends one e-mail to Operations naming the collaborator, the client and project, the NPD lead, day 90 and the days remaining, with the evaluation form attached. |
| CA-02 | Probation end calculation | Day 90 is the contract start date + 90 calendar days, weekends included (the stored `probation_end_date`). |
| CA-03 | Resend if not completed | While no probation evaluation is logged, the notice is sent again 8 days and 1 day before day 90 (every 7 days). It stops as soon as a probation evaluation is logged, the collaborator goes on Baja or is unchecked from probation, or day 90 passes. Changing the 7-day interval from «Avisos» is out of scope (HE-04-HU-04); it is a setting. |
| CA-04 | No lead assigned | If the collaborator has no NPD lead, the notice is still sent, and the e-mail and its subject say «sin líder asignado». |
| CA-05 | Collaborator already left | A collaborator on Baja gets no notice (see Q-1 for Licencia). |
| CA-06 | Contract start date missing | Already met: the contract start date is required by the database and the import rejects rows without it. Nothing to add. |
| CA-07 | Evaluation form attached | Every notice of this rule attaches the probation evaluation form, and a retry attaches it again. |
| CA-08 | E-mail delivery failure | Already guaranteed by SCRUM-27 (log, retry, one e-mail). |
| CA-09 | Sent from the Operations group account | Sent from the shared Operations NPD account (SCRUM-28), in Spanish, to Operations, with the form attached. |
| CA-10 | Daily job does not duplicate | Already guaranteed by SCRUM-27: the same collaborator, day 90 and step is never sent twice. |
| CA-11 | Missed run catches up | A run missed on the 15-day day and done later sends the step reached once, with the real days remaining; an older step is not sent afterwards. |
| CA-12 | Contract start date corrected | If Operations corrects the contract start date, day 90 moves: the old date gets no more notices and the steps apply again to the new date. |
| CA-13 | Collaborator not on probation | With «En periodo de prueba» unchecked there is no notice, whatever day 90 is (P-18). |

## Scope

**Included**

- The `PROBATION_END` notice rule: who is due each day, at which step, the content and the attachment.
- The setting of the resend interval (7 days) and the first threshold (15 days), with defaults.
- The probation evaluation form file under `mail/attachments/`.
- Unit and integration tests.

**Out of scope**

- Editing thresholds, interval, recipients or templates from «Avisos» (HE-04-HU-04).
- Logging the evaluation (SCRUM-102) and the evaluation form's content (Q#23, pending from the client).
- E-mails to NPD leads (T-21).
- The bell (CA-14, removed).

## Open questions

| # | Question | Assumption until answered |
|---|----------|---------------------------|
| Q-1 | CA-05 says "inactive": does a collaborator on **Licencia** get the notice? | Yes: only Baja stops it. On Licencia the person is still employed and the evaluation is still due. |
| Q-2 | CA-07 / Q#23: what is the evaluation form (file, fields, scale)? | A placeholder PDF named `formato-evaluacion-periodo-prueba.pdf` with the fields known so far, replaced when the client sends the official one. |
| Q-3 | CA-03: does any evaluation stop the resends, or only one of kind «periodo de prueba»? | Only `PROBATION`: an additional evaluation is not the probation one. |
| Q-4 | One e-mail per collaborator, or one per day grouping everyone? | One per collaborator, as in SCRUM-194 (one record, retry and log line each). |
| Q-5 | Approved subject wording. | «Fin de periodo de prueba: {colaborador} ({n} días)», with «· sin líder asignado» when there is no lead. |
