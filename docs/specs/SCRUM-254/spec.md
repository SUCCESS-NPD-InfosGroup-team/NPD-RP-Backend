# SCRUM-254 — Collaborator timeline API (HU-05)

Jira: [SCRUM-63](https://infosgroup-sucess.atlassian.net/browse/SCRUM-63) · Backend subtask: SCRUM-254 ·
Frontend subtask: SCRUM-255 · Epic: SCRUM-10 HE-05 · Criteria HE-05-HU-05 CA-01 to CA-10 in `NPD_HU.xlsx`
(sheet HE-05) · Related: SCRUM-102 (HU-01, log evaluation), SCRUM-60 (HU-02, log recognition), SCRUM-61
(HU-03, log incident), SCRUM-62 (HU-04, auto-log role changes), HE-04-HU-02 (probation email).

Mockup: Figma "NPD-InfosGroup", "Historial · José Samudio" (node `698:76`).

## User story

As an **Operations administrator**, I want to **view a collaborator's history on a filterable timeline**,
so that **I can review their evaluations, recognitions, incidents and role changes in chronological order**.

## Context

### Decision T-21 (Nov-2026)

NPD leads do not use the platform: they report by email and the **Operations administrator** logs the
entries. Sales / Customer Success only view. Guest has no access. CA-09 ("Another lead's collaborator") was
removed and its ID is not reused.

### What already exists

- **The audit log** (`audit_log`, HU-04 "Auditoría"): field-by-field changes of a record. It is not the
  timeline: the timeline shows business events (an evaluation, a recognition), not field edits.
- **Access to `/history`**: `GET /api/v1/history/**` is already limited to the Operations administrator and
  Sales / Customer Success; Guest gets 403.
- **Nothing stores the entries yet.** Evaluations, recognitions, incidents and role changes are logged by
  four stories still to do (SCRUM-102, SCRUM-60, SCRUM-61, SCRUM-62). Decision of 2026-12-03: **this story
  creates the storage of the four entry types**, so the timeline can be built and tested now; those stories
  only add the operations that write them.

### The four entry types (mockup)

| Type | What the card shows |
|------|---------------------|
| Evaluación | Kind (probation evaluation, mandatory at 3 months, or additional), Talent Review result, rating 1 to 5, who gave the feedback (client area · client), comment. |
| Reconocimiento | Title and description. |
| Incidente | Title, type (e.g. Asistencia), severity (e.g. Media) and description. |
| Cambio de rol | Role and level before and after, the client and project **as text** at the time of the change (SCRUM-62 RQ-13), and a note. Created automatically, cannot be edited. The first one is the initial role at hire. |

Every card also shows the date of the event, who logged it and when it was logged. The author is always
the user who logged the entry (the Operations administrator, or the user whose edit caused a role change):
NPD leads do not use the platform and are not recorded as authors (decision of 2026-12-03).

## Acceptance criteria

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Type filters with counts | The timeline can be filtered by one entry type. The response gives the count of each type and the total ("Todos") **within the date range**, ignoring the type filter, so every chip shows how many entries it would show. |
| CA-02 | Most recent first, grouped by year | Entries come ordered by event date, most recent first (ties: last logged first). Each entry carries its full detail, author and dates; the year grouping is drawn by the frontend from the event date. |
| CA-03 | Date range and combined filters | The timeline is filtered by a date range (from, to; both inclusive) together with the type. By default the range goes from the collaborator's contract start (hire date) to today; each end can be changed. The response says which range was applied, for the "Desde" and "Hasta" fields. Only the entries matching every filter are returned. A range whose start is after its end is rejected with a field error. |
| CA-04 | Empty history | A collaborator without entries returns an empty list with every count at 0, not an error, so the frontend shows "Aún no hay historial". |
| CA-05 | Visibility by role | The Operations administrator and Sales / Customer Success can read the timeline and summary of any employee, including those on Baja and NPD leads. Guest gets 403. (Logging entries is not part of this story.) |
| CA-06 | Entry detail | Each entry in the list carries everything its card shows (see [the four entry types](#the-four-entry-types-mockup)), so selecting it needs no other request. |
| CA-07 | Load error and long history | The list is paginated, so every entry of a long history can be reached. Errors come in the usual ProblemDetails shape, so the frontend can show the error and retry. An unknown collaborator returns 404. |
| CA-08 | Summary panel | A separate read gives the side summary, which does not change with the filters: the probation evaluation (done or pending, result, date), the last evaluation (result, rating, date, kind), the number of evaluations (probation and additional), recognitions and incidents (each with the date of the last one, and the severity of the last incident), and the current role and level with the date since when and the previous level. The AI risk is shown as "Próximamente" by the frontend: the backend returns nothing for it. |
| CA-10 | Entry points | The timeline is read by the collaborator's employee id, the same id the resource detail ("Historial" button) and the "Ver ficha del colaborador" link of the probation email use. |

## Scope

**Included**

- The storage of the four entry types (schema), with the data the mockup shows.
- A "Rol inicial" entry for every existing employee, dated on their hire date, with the role and level they
  have today (decision of 2026-12-03). From then on, SCRUM-62 creates the role changes.
- The timeline read: filters by type and date range, counts per type, pagination (CA-01 to CA-07).
- The summary read (CA-08).
- The OpenAPI description of both endpoints and the Spanish messages of any new error.

**Out of scope**

- Logging entries: evaluations (SCRUM-102), recognitions (SCRUM-60), incidents (SCRUM-61) and the
  automatic role changes (SCRUM-62). Until they are done, the timeline only shows test data.
- Auditing who reads incidents: decision of 2026-12-03, not needed.
- The AI turnover risk ("Próximamente"): no model exists yet.
- The header of the screen (code, position, level, client, lead): it comes from the existing resource
  detail (`GET /api/v1/planner/resources/{id}`).
- The "Ver ficha del colaborador" link of the probation email (HE-04-HU-02): it belongs to that email; this
  story only keeps the employee id as the way in (CA-10).
- The frontend (SCRUM-255), with its own documents.
- Removing the unused `insights` and `export` modules: a separate `chore` PR, before this story's PRs.

## Open questions

None. Resolved on 2026-12-03:

- **Author:** only the user who logged the entry; the NPD lead is not recorded.
- **Initial role of existing collaborators:** one "Rol inicial" entry each, dated on the hire date.
- **Counts:** they follow the date range, not the type filter. The range defaults to hire date → today.
- **Baja and NPD leads:** their timeline can be read like any other.
- **Field formats:** the incident type is free text (waiting for the client's answer to Q#6 is too risky
  this late in the project); the incident severity is a fixed list (Baja, Media, Alta); who gave the
  evaluation feedback is free text; the Talent Review result uses its existing catalog.
