# SCRUM-244 — Remind Customer Success of the assignment end (HU-03)

Jira: [SCRUM-244](https://infosgroup-sucess.atlassian.net/browse/SCRUM-244) · Story: SCRUM-100
(HE-04-HU-03) · Epic: SCRUM-9 HE-04 Contract & Probation Expirations Tracking · Criteria HE-04-HU-03
CA-01 to CA-16 in `NPD_HU.xlsx` (sheet HE-04) · Uses: SCRUM-27 (notice job), SCRUM-28 (e-mail module),
SCRUM-194 (notice settings and links) · Tested by: SCRUM-270 (E2E notifications) · Related: SCRUM-194
(contract end to Sales, a different event), SCRUM-92 and SCRUM-213 (Arribos, «Vencidas · por
confirmar»).

Mockups: Figma "NPD-InfosGroup", page "09 · Avisos y correos", frame "Correos del sistema" ('Fin de
asignación'); HTML `notificaciones.html?regla=…`.

## User story

As a **Sales / Customer Success member**, I want to **receive a reminder before a collaborator's
assignment ends**, so that **I can plan service continuity before the assignment ends**.

## Context

- **The assignment end** is each collaborator's end date in their project (`employee.project_end_date`,
  «Fin en el proyecto»). Within a project each person can have a different end date, or none
  (indefinite) (RQ-12). It is a different event from the project's client contract end, which SCRUM-194
  sends to Sales (P-15, answered "Yes").
- **One project per person** (T-11): a collaborator has at most one current assignment, so moving them to
  another project replaces the end date.
- **Past end dates** without extension appear in «Vencidas · por confirmar» of Arribos (SCRUM-92) for the
  Operations administrator, who confirms or extends them (SCRUM-213). This story sends nothing for them.

### What already exists

- **The notice job (SCRUM-27)**: daily run, notifications log with a unique key per type, subject, end
  date and step, delivery, retries and the dev-mode manual run. It already guarantees CA-08 and CA-12.
  This story only adds the rule `ASSIGNMENT_END`.
- **The e-mail module (SCRUM-28)**: shared layout, sent from the Operations group account, in Spanish.
- **The settings of SCRUM-194**: the Operations addresses (`NOTICE_OPERATIONS_TO`) and the frontend link.
- **The data**: each employee has the status, the project with its client and the end date in the
  project; the `resource_v` view already joins them.

## Acceptance criteria

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Configurable threshold | When the daily run finds collaborators not on Baja whose assignment ends within the first threshold, it e-mails Customer Success with the assignment details. The thresholds are a setting. |
| CA-02 | Default threshold | Three reminders: 30, 15 and 7 calendar days before the assignment end date (decided by the team, 2026-12-05). |
| CA-03 | E-mail content | The e-mail shows, per person: collaborator, client, project, end date and days remaining. |
| CA-04 | Reminders per end date | Three reminders per client and end date, at 30, 15 and 7 days, each once; nothing more for that date after the third. If Operations changes a person's end date, the new date gets its own reminders when it reaches the thresholds. |
| CA-05 | Assignment without end date | An indefinite assignment (no end date) never gets a reminder. |
| CA-06 | Who receives it | Customer Success, without copy (see Q-1 for how the recipients are chosen). |
| CA-07 | Contract end and assignment end are different events | When a project's contract end and an assignment end fall on the same day, Sales gets the contract end notice (SCRUM-194) and Customer Success this reminder, each once: different rules, different log keys. |
| CA-08 | E-mail delivery failure | Already guaranteed by SCRUM-27 (log, retry, one e-mail). |
| CA-09 | Sent from the Operations group account | Sent from the shared Operations NPD account (SCRUM-28), in Spanish, with a subject that names the client and that assignments are about to end. |
| CA-10 | One e-mail per client and date | The people of one client whose assignments end on the same day go in one e-mail, with one table row each (see Q-2). |
| CA-11 | Pending confirmation | An end date already passed gets no reminder; those people are in «Vencidas · por confirmar» of Arribos, already built (SCRUM-92). |
| CA-12 | Daily job does not duplicate | Already guaranteed by SCRUM-27: the same client and date is never sent twice. |
| CA-13 | Baja or moved before the reminder | A person on Baja gets nothing. A person moved to another project gets nothing for the old assignment; the reminder follows the new end date. |
| CA-14 | No Customer Success recipient | **Replaced by [SCRUM-313](../SCRUM-313/spec.md) CA-05** (no ACTIVE Customer Success user instead of no address configured). Original text: if no Customer Success recipient is configured, the reminder goes to Operations, marked «sin destinatario de Customer Success» in the subject, and a warning is written to the log. |
| CA-15 | Threshold changed with reminders pending | A reminder already sent for a date is never sent again; the new thresholds apply to the reminders still to come. |
| CA-16 | Missed run catches up | A run missed on a threshold day and done later, before the end date, sends the reminder reached once, with the real days remaining; an earlier reminder is not sent afterwards. |

## Scope

**Included**

- The `ASSIGNMENT_END` notice rule: who is due each day, grouped by client and end date, the recipients
  and the content.
- The settings of the Customer Success recipients and the three thresholds, with defaults.
- Unit and integration tests.

**Out of scope**

- Editing thresholds, recipients or templates from «Avisos» (HE-04-HU-04).
- Confirming or extending past end dates (SCRUM-213, already built) and the alerts of Arribos (SCRUM-92).
- Reminders for indefinite assignments.

## Open questions

| # | Question | Assumption until answered |
|---|----------|---------------------------|
| Q-1 | CA-06: every user with the Sales / Customer Success role, or only the one in charge of the client? | **Answered (2026-12-14, [SCRUM-313](../SCRUM-313/spec.md)):** to every ACTIVE `customer-success` user, read from `app_user` (no Keycloak call). The fixed addresses in settings (`NOTICE_CUSTOMER_SUCCESS_TO`) were the assumption until then. |
| Q-2 | CA-10: one e-mail per client and date (as in the mockup) or one per person? | One per client and date. |
| Q-3 | A person who joins a client's end date after one of its reminders was sent (e.g. added to the project later) is only in the reminders still to come for that client and date, not in the ones already sent. Acceptable? | Yes: the reminders are for the client's date, and the person is in Arribos. |
| Q-4 | Do people on **Licencia** get reminded? | Yes: only Baja stops it; the assignment still ends. |
| Q-5 | Approved subject wording. | «Asignaciones por terminar: {cliente} · {fecha} ({n} días)». |
