# SCRUM-249 — Log evaluation API (HU-01)

Jira: [SCRUM-102](https://infosgroup-sucess.atlassian.net/browse/SCRUM-102) · Backend subtask: SCRUM-249 ·
Frontend subtask: SCRUM-250 · Epic: SCRUM-10 HE-05 · Criteria HE-05-HU-01 CA-01 to CA-09 in `NPD_HU.xlsx`
(sheet HE-05, v2026-11) · Client question Q#23 (Talent Review options and rating scale) · Related:
SCRUM-63 / SCRUM-254 (HU-05, the timeline that shows the entries), SCRUM-60 / SCRUM-196 (HU-02, log
recognition) and SCRUM-61 / SCRUM-251 (HU-03, log incident), same pattern; HE-04-HU-02 / SCRUM-243 (the
probation end notice, which stops when the probation evaluation is logged).

Mockup: Figma "NPD-InfosGroup", dialog "Registrar entrada" (node `699:305`, tab "Evaluación"). It asks for
"Resultado Talent Review" (required), "Calificación" 1 to 5 (required), "Comentario del cliente" and "Quién
dio la retroalimentación". The date reads "Hoy, … Se registra con la fecha de hoy; no se puede cambiar".
When the probation evaluation is due, a banner says "Evaluación de periodo de prueba · obligatoria" and the
day 90 of the person; there is no field to choose the kind of evaluation. The Talent Review options and
the 1–5 scale are marked "Provisional … (Q#23)".

## User story

As an **Operations administrator**, I want to **log a performance evaluation that an NPD lead reported for
a collaborator**, so that **the client's periodic feedback on that person's work is recorded, even though
NPD leads do not use the platform**.

## Context

### Decision T-21 (Nov-2026)

NPD leads do not use the platform: they report by email and the **Operations administrator** logs the
entries. Sales / Customer Success only view. Guest has no access. The author of the entry is the user who
logs it; the NPD lead is not recorded (decision of 2026-12-03 in SCRUM-254).

### Decisions (Vela, Nov-2026)

The Talent Review result and the rating are required. The probation evaluation is due at 3 months (day 90
from the contract start date); later evaluations are optional and can be logged at any time.

### Decisions of 2026-12-08

- **The date is the day of the request**, as in SCRUM-196 and SCRUM-251: the frontend sends no date, and
  the system takes the day the request is made (business time, America/Bogota). It is what CA-03 already
  says.
- **The system decides the kind of evaluation.** The mockup has no field for it. An evaluation is the
  **probation evaluation** when the collaborator is on probation ("En periodo de prueba") and has no
  probation evaluation yet; any other evaluation is **additional**. This keeps the frontend form as drawn,
  and it is what stops the probation end notice (SCRUM-243), which is resent until a probation evaluation
  exists.
- **The Talent Review result comes from the existing catalog** ("Resultado de Talent Review": Futuro
  prometedor, Futuro líder, Estrella emergente, Dilema), the same list the resource form uses. The mockup's
  "Cumple expectativas" is a provisional example (Q#23). If the client answers Q#23 with other options, the
  catalog's values change; this operation does not.
- **The evaluation updates the collaborator's Talent Review result.** The resource record has its own
  "Resultado de Talent Review" field (the Excel column). To keep a single source of truth, each saved
  evaluation copies its result to that field: **the latest evaluation wins**. The change is audited like
  an edit of the resource, with the Operations administrator as its author.
- **Text limits:** "Comentario del cliente" up to **200** characters, the same as the descriptions of
  recognitions and incidents; "Quién dio la retroalimentación" up to **50**. Both are optional.

### What already exists

- **The storage.** SCRUM-254 created the `history_entry` table with the type `EVALUATION` (kind, Talent
  Review, rating 1 to 5, feedback source and the comment as description) and the timeline and summary that
  read it ("Evaluación de prueba" done or pending, last evaluation, counts). **Nothing writes an evaluation
  yet**: this story is the writer.
- **The reading and its visibility.** `GET /api/v1/history/**` is limited to the Operations administrator
  and Sales / Customer Success; Guest gets 403.
- **The shared logging steps** (SCRUM-251): the unknown collaborator and Baja checks, today's date, the
  author, and the text rules of the other entry types.
- **The probation end notice** (SCRUM-243): it already asks the history whether the probation evaluation is
  logged, and stops when it is.
- **The Talent Review catalog** and the endpoint that lists it (`GET /api/v1/planner/catalogs/talent-reviews`).

## Acceptance criteria

The Jira criteria keep their numbers. CA-10 is new, the same rule as SCRUM-196 and SCRUM-251. CA-09 is the
frontend panel; the backend's part is the fields the panel sends.

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Evaluation recorded | Given a collaborator, when the Operations administrator logs an evaluation with a Talent Review result and a rating, the entry is saved in that collaborator's history with **today's date**, the author and its kind (CA-06), and it appears in their timeline and summary. The response returns the saved entry. |
| CA-02 | Required fields | The Talent Review result (an **active** value of the catalog) and the rating (a whole number from **1 to 5**) are required. A Talent Review that does not exist or is inactive, or a rating outside 1–5, is invalid. The client comment (at most **200** characters) and who gave the feedback (at most **50**) are optional; lengths are counted after trimming the spaces at both ends, and a blank text is stored as empty (null). When something is wrong nothing is saved, and the answer lists **every** invalid field at once, in the usual ProblemDetails shape and with Spanish messages, so the form can highlight each one. |
| CA-03 | Date shown as information | The request has no date. The entry is dated on the day the request is made, in business time (America/Bogota), and that date cannot be chosen, past or future. |
| CA-04 | Talent Review stored with the evaluation | The Talent Review result and the rating are saved in the same entry and the timeline returns them together (result with its name). Saving the evaluation also sets the collaborator's "Resultado de Talent Review" to that result, in the same operation, and records that change in the audit log with the Operations administrator as author. |
| CA-05 | Only the Operations administrator logs | Sales / Customer Success and Guest get 403 and nothing is saved; a request without a valid token gets 401. Any Operations administrator can log evaluations for any collaborator who is not on Baja (see CA-10), NPD leads included; Sales / Customer Success can only view them. |
| CA-06 | Optional evaluations after probation | The system sets the kind: **probation** when the collaborator is on probation and has no probation evaluation yet, **additional** otherwise. A collaborator can have any number of additional evaluations, logged at any time; each one is a new entry and the previous ones are kept unchanged. Once the probation evaluation is logged, the probation end notice is no longer sent for that person. |
| CA-07 | Author and date recorded | The entry stores who logged it (the user of the token) and the day and moment it was saved; the timeline returns both. |
| CA-08 | Save failure | If saving fails, the user gets an error in the usual ProblemDetails shape with a Spanish message, and **nothing is partially saved**: not the entry, not the collaborator's Talent Review, not the audit record. An unknown collaborator gets 404 and nothing is saved. |
| CA-09 | 'Registrar entrada' panel — Evaluation | Frontend (SCRUM-250). The backend accepts exactly the panel's fields: Talent Review result, rating, client comment and who gave the feedback; no date and no kind. The panel gets the Talent Review options from the existing catalog endpoint, and can tell whether the probation evaluation is pending from the existing reads (the resource's "En periodo de prueba" and the history summary's probation evaluation). |
| CA-10 | No evaluations for a collaborator on Baja | A collaborator on Baja cannot receive evaluations: the request is refused with a conflict error and a Spanish message, and nothing is saved. A collaborator who was on Baja and is active again can receive them. |

## Scope

**Included**

- The operation that logs an evaluation for a collaborator: validation, kind, author and date, and the
  saved entry in `history_entry`.
- Copying the evaluation's Talent Review result to the collaborator's record, audited, in the same
  operation.
- The permission rule: only the Operations administrator can use it, and the refusal for a collaborator on
  Baja.
- The Spanish messages of the new field errors.
- OpenAPI description of the new endpoint, and unit and integration tests.

**Out of scope**

- Reading the entries, the filters and the summary: done by SCRUM-254.
- Editing or deleting an evaluation, or choosing its kind by hand. Nothing in the criteria asks for it.
- Changing the Talent Review options or the rating scale (Q#23): a change of catalog data if the client
  answers, not of this operation.
- Blocking the probation evaluation before day 90: the criteria do not ask for it, and the probation end
  notice already reminds Operations 15 days before.
- Logging recognitions (SCRUM-60) and incidents (SCRUM-61); role changes are automatic (SCRUM-253).
- Notifying anyone of a new evaluation.
- The "Registrar entrada" dialog, its Evaluación tab and its banner: frontend (SCRUM-250).

## Open questions

None. Resolved on 2026-12-08:

- **Q-1, the resource's Talent Review when an older evaluation exists:** the latest wins. It is the
  evaluation logged last, which is always dated today, so it is also the newest by date.
- **Q-2, an edit of the resource open at the same time:** accepted. The resource record has a version;
  copying the Talent Review changes it, so an "Editar recurso" form opened before the evaluation is refused
  with the usual conflict (409) and must be reloaded.
- **Q-3, the rating scale (Q#23):** it stays at 1 to 5. If the client changes the Talent Review options,
  the catalog is updated by a migration in a separate task.
