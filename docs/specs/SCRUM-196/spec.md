# SCRUM-196 — Log recognition API (HU-02)

Jira: [SCRUM-60](https://infosgroup-sucess.atlassian.net/browse/SCRUM-60) · Backend subtask: SCRUM-196 ·
Frontend subtask: SCRUM-197 · Epic: SCRUM-10 HE-05 · Criteria HE-05-HU-02 CA-01 to CA-06 in `NPD_HU.xlsx`
(sheet HE-05, v2026-11) · Related: SCRUM-63 / SCRUM-254 (HU-05, the timeline that shows the entries),
SCRUM-102 (HU-01, log evaluation), SCRUM-61 (HU-03, log incident), SCRUM-62 / SCRUM-253 (HU-04, auto-log
role changes).

Mockup: Figma "NPD-InfosGroup", dialog "Registrar entrada" (node `699:305`) and "Historial · José Samudio"
(node `698:618`). The dialog is similar, not identical: it has one tab per entry type and its date reads
"Hoy, … Se registra con la fecha de hoy; no se puede cambiar."

## User story

As an **Operations administrator**, I want to **log a recognition that an NPD lead reported for a
collaborator**, so that **positive feedback is kept to support future development decisions**.

## Context

### Decision T-21 (Nov-2026)

NPD leads do not use the platform: they report by email and the **Operations administrator** logs the
entries. Sales / Customer Success only view. Guest has no access. The author of the entry is the user who
logs it; the NPD lead is not recorded (decision of 2026-12-03 in SCRUM-254).

### Decision of 2026-12-07: the date is the day of the request

The original criteria say the administrator **enters** the date of the recognition and that the system
rejects a future date. We change it: **the system always takes as the date of the recognition the day on
which the request is made** (business time, America/Bogota). The frontend does not send a date.

Why:

- It removes a field and the rules around it (empty date, malformed date, future date, time zones between
  the browser and the server).
- The mockup already shows it that way: the date is read-only and says "Se registra con la fecha de hoy".
- The date of the entry and the "Registrado por … · fecha" line of the card become the same day, so there
  is nothing to contradict.

Consequence, accepted: a recognition cannot be dated before the day it is logged. If the NPD lead's email
is older, the administrator can say so in the description. Consequently CA-02 and CA-03 of the Jira story
change (see the table below), and the Jira story and the HU Excel must be updated to match.

### What already exists

- **The storage.** SCRUM-254 created the `history_entry` table with the type `RECOGNITION` (title and
  description required by the database) and the timeline that reads it. **Nothing writes a recognition
  yet**: this story is the writer.
- **The reading and its visibility.** `GET /api/v1/history/**` is already limited to the Operations
  administrator and Sales / Customer Success; Guest gets 403. A saved recognition shows up in the timeline,
  the counts and the summary ("Reconocimientos", date of the last one) without changes there.
- **The author.** The user of the token, stored the same way as in the audit log.

## Acceptance criteria

CA-03 keeps its number but changes meaning; the Jira "Date not in the future" criterion no longer applies.
CA-07 is new, from the answer to Q-2 of the first draft. The limits of CA-02 are the ones updated in Jira and
the HU Excel on 2026-12-07.

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Recognition recorded | Given a collaborator, when the Operations administrator logs a recognition with a title and a description, the entry is saved in that collaborator's history, with **today's date** and the author, and it appears in their timeline. The response returns the saved entry. |
| CA-02 | Required fields and length | The title and the description are required (an empty or blank text is the same as missing). The title has at most **50 characters** and the description at most **200**, counted after trimming the spaces at both ends. When something is wrong nothing is saved, and the answer lists **every** invalid field at once, in the usual ProblemDetails shape and with Spanish messages, so the form can highlight each one. |
| CA-03 | Date set by the system | The request has no date. The entry is dated on the day the request is made, in business time (America/Bogota), and that date cannot be chosen, past or future. There is therefore no "empty date" or "future date" error. |
| CA-04 | Only the Operations administrator logs | Sales / Customer Success and Guest get 403 and nothing is saved; a request without a valid token gets 401. Any Operations administrator can log a recognition for any collaborator who is not on Baja (see CA-07), NPD leads included, and Sales / Customer Success can only view them. |
| CA-05 | Visible according to the matrix | A saved recognition is returned by the timeline only to the roles that can read the history (Operations administrator and Sales / Customer Success). Guest gets 403 and never receives it. No other operation returns it. |
| CA-06 | Author, date and save failure | The entry stores who logged it (the user of the token) and the day and moment it was saved; the timeline returns both. If saving fails, the user gets an error in the usual ProblemDetails shape with a Spanish message, and **nothing is partially saved**. An unknown collaborator gets 404 and nothing is saved. |
| CA-07 | No recognitions for a collaborator on Baja | A collaborator on Baja cannot receive recognitions: the request is refused with a conflict error and a Spanish message, and nothing is saved. A collaborator who was on Baja and is active again can receive them. The entries a person already had before the Baja stay in their timeline. |

## Scope

**Included**

- The operation that logs a recognition for a collaborator: validation, author and date, and the saved
  entry in `history_entry`.
- The permission rule: only the Operations administrator can use it, and the refusal for a collaborator on Baja.
- The Spanish messages of the new field errors.
- OpenAPI description of the new endpoint, and unit and integration tests.

**Out of scope**

- Reading the entries, the filters and the summary: done by SCRUM-254.
- Editing or deleting a recognition. Nothing in the criteria asks for it.
- Logging evaluations (SCRUM-102) and incidents (SCRUM-61); role changes are automatic (SCRUM-253).
- Notifying anyone of a new recognition.
- The "Registrar entrada" dialog and its Reconocimiento tab: frontend (SCRUM-197).
- Choosing or correcting the date of a recognition (decision of 2026-12-07).

## Open questions

None. Resolved on 2026-12-07:

- **Q-1, limits:** title 50 characters and description 200 (reduced from the first draft's 150 and 500).
- **Q-2, collaborators on Baja:** they cannot receive recognitions (that information is of no interest); this
  became CA-07.
- **Q-3, repeated recognition:** the same recognition logged twice is not an error and is not detected.
- **Q-4, spaces:** the texts are trimmed before saving, and the limits are counted after trimming.
