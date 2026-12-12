# SCRUM-251 — Log incident API (HU-03)

Jira: [SCRUM-61](https://infosgroup-sucess.atlassian.net/browse/SCRUM-61) · Backend subtask: SCRUM-251 ·
Frontend subtask: SCRUM-252 · Epic: SCRUM-10 HE-05 · Criteria HE-05-HU-03 CA-01 to CA-06 in `NPD_HU.xlsx`
(sheet HE-05, v2026-11) · Client question Q#6 (incident types and severity) · Related: SCRUM-63 / SCRUM-254
(HU-05, the timeline that shows the entries), SCRUM-60 / SCRUM-196 (HU-02, log recognition, same pattern),
SCRUM-102 (HU-01, log evaluation), SCRUM-62 / SCRUM-253 (HU-04, auto-log role changes).

Mockup: Figma "NPD-InfosGroup", dialog "Registrar entrada" (node `699:305`, tab "Incidente") and the
incident card of "Historial" (node `698:340`). The card shows a title, "Tipo", "Severidad", the
description and "Registrado por … · fecha · información restringida". The dialog's date reads
"Hoy, … Se registra con la fecha de hoy; no se puede cambiar", the same as in the other tabs.

## User story

As an **Operations administrator**, I want to **log an incident that an NPD lead reported for a
collaborator**, so that **issues that may affect future assignment decisions are on record**.

## Context

### Decision T-21 (Nov-2026)

NPD leads do not use the platform: they report by email and the **Operations administrator** logs the
entries. Sales / Customer Success only view. Guest has no access. The author of the entry is the user who
logs it; the NPD lead is not recorded (decision of 2026-12-03 in SCRUM-254).

### Decision of 2026-12-07: the date is the day of the request

The original criteria say the administrator **enters** the date of the incident and that the system
rejects a future date. We change it, as SCRUM-196 did for recognitions: **the system always takes as the
date of the incident the day on which the request is made** (business time, America/Bogota). The frontend
does not send a date.

Why:

- It removes a field and the rules around it (empty date, malformed date, future date, time zones between
  the browser and the server) and an unnecessary step for the administrator.
- The mockup already shows it that way: the date is read-only and says "Se registra con la fecha de hoy".
- All the logged entries (evaluation, recognition, incident) behave the same.

Consequence, accepted: an incident cannot be dated before the day it is logged. If the NPD lead's email
is older, the administrator can say so in the description. CA-02 and CA-03 of the Jira story change (see
the table below), and the Jira story and the HU Excel must be updated to match.

### Decision of 2026-12-07: the incident type is a fixed list with "Otro"

SCRUM-254 stored the incident type as free text while Q#6 was unanswered. This story turns it into a
**fixed list**: **Asistencia, Conducta, Calidad del trabajo and Otro**. "Otro" covers anything that does
not fit the other three; the administrator explains what it is in the description, which is required
anyway. A fixed list keeps the incidents comparable for the reports and the summary, and "Otro" keeps the
form usable until the client answers Q#6. If the client adds a type later, it is a new value of the list.

The severity was already a fixed list: **Baja, Media, Alta**.

### What already exists

- **The storage.** SCRUM-254 created the `history_entry` table with the type `INCIDENT` (title and
  severity required by the database, the type as text) and the timeline that reads it. **Nothing writes
  an incident yet**: this story is the writer.
- **The reading and its visibility.** `GET /api/v1/history/**` is already limited to the Operations
  administrator and Sales / Customer Success; Guest gets 403. A saved incident shows up in the timeline,
  the counts and the summary ("Incidentes", date and severity of the last one) without changes there.
- **The author.** The user of the token, stored the same way as in the audit log.
- **The recognition operation** (SCRUM-196): the same request, validation, author, date and Baja rules,
  for another entry type.

## Acceptance criteria

CA-03 keeps its number but changes meaning; the Jira "Date not in the future" criterion no longer applies.
CA-02 adds "Otro" to the types and the title the mockup shows. CA-07 is new, the same rule as SCRUM-196.

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Incident recorded | Given a collaborator, when the Operations administrator logs an incident with a title, a type, a severity and a description, the entry is saved in that collaborator's history, with **today's date** and the author, and it appears in their timeline. The response returns the saved entry. |
| CA-02 | Required fields | The title, the severity (Baja, Media, Alta), the type (Asistencia, Conducta, Calidad del trabajo, Otro) and the description are required (an empty or blank text is the same as missing). A severity or type outside its list is invalid. The title has at most **50 characters** and the description at most **200**, counted after trimming the spaces at both ends. When something is wrong nothing is saved, and the answer lists **every** invalid field at once, in the usual ProblemDetails shape and with Spanish messages, so the form can highlight each one. |
| CA-03 | Date set by the system | The request has no date. The entry is dated on the day the request is made, in business time (America/Bogota), and that date cannot be chosen, past or future. There is therefore no "empty date" or "future date" error. |
| CA-04 | Restricted visibility | A saved incident is returned by the timeline only to the roles that can read the history (Operations administrator and Sales / Customer Success). Guest gets 403 and never receives it. No other operation returns it. |
| CA-05 | Only the Operations administrator logs | Sales / Customer Success and Guest get 403 and nothing is saved; a request without a valid token gets 401. Any Operations administrator can log an incident for any collaborator who is not on Baja (see CA-07), NPD leads included, and Sales / Customer Success can only view them. |
| CA-06 | Author and audit | The entry stores who logged it (the user of the token) and the day and moment it was saved; the timeline returns both. The form shows a restricted-information notice (frontend); views are not audited (Q-1). If saving fails, the user gets an error in the usual ProblemDetails shape with a Spanish message, and **nothing is partially saved**. An unknown collaborator gets 404 and nothing is saved. |
| CA-07 | No incidents for a collaborator on Baja | A collaborator on Baja cannot receive incidents: the request is refused with a conflict error and a Spanish message, and nothing is saved. A collaborator who was on Baja and is active again can receive them. The entries a person already had before the Baja stay in their timeline. |

## Scope

**Included**

- The operation that logs an incident for a collaborator: validation, author and date, and the saved
  entry in `history_entry`.
- The incident type as a fixed list (Asistencia, Conducta, Calidad del trabajo, Otro), in the request and
  in the timeline's response.
- The permission rule: only the Operations administrator can use it, and the refusal for a collaborator on
  Baja.
- The Spanish messages of the new field errors.
- OpenAPI description of the new endpoint, and unit and integration tests.

**Out of scope**

- Reading the entries, the filters and the summary: done by SCRUM-254 (except the type becoming a list).
- Editing or deleting an incident. Nothing in the criteria asks for it.
- Logging evaluations (SCRUM-102) and recognitions (SCRUM-60); role changes are automatic (SCRUM-253).
- Notifying anyone of a new incident.
- The "Registrar entrada" dialog, its Incidente tab and the restricted-information notice: frontend
  (SCRUM-252).
- Choosing or correcting the date of an incident (decision of 2026-12-07).
- A free-text field for "Otro": the description holds that detail.

## Open questions

None. Resolved on 2026-12-07:

- **Q-1, auditing every view (CA-06):** not done. SCRUM-254 decided on 2026-12-03 that reads of the history
  are not audited, and that decision stands. The "información restringida" notice of the form and the card
  is frontend text, and CA-04 is what restricts the incidents. CA-06 is covered by the stored author and
  moment.
- **Q-2, title:** required, at most 50 characters, as in recognitions. The Jira criteria did not list it,
  but the mockup's card shows it and the database requires it.
- **Q-3, limits:** the same as recognitions: title 50 characters, description 200, counted after
  trimming.
- **Q-4, incidents already stored with a free-text type:** none exist in production, because nothing wrote
  them before this story. The migration converts any test data anyway (see the design).
