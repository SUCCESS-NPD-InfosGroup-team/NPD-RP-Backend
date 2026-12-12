# SCRUM-213 — Extend an expired end date, backend (HU-12)

Jira: [SCRUM-213](https://infosgroup-sucess.atlassian.net/browse/SCRUM-213) · Backend subtask:
SCRUM-226 · Epic: SCRUM-6 HE-01 · Split from SCRUM-85 HU-05 (CA-05 "Extender fecha final").
HE-01-HU-12 "Extend or confirm an expired end date" · Acceptance criteria CA-01 to CA-03 in
`NPD_HU.xlsx` (sheet HE-01).

Mockup: Figma "NPD-InfosGroup", resource detail, project card of a person Pendiente de confirmación
with the "Extender fecha final" button (node `593:1533`).

## User story

As an **Operations administrator**, I want to **extend the end date of a collaborator whose end date
has passed (Pendiente de confirmación)**, so that **no assignment stays in an unknown situation after its
end date**.

## Context: what already exists

- **Pendiente de confirmación** is derived, not stored: a person not on Baja whose project end date
  (`project_end_date`) is before today (`resource_v.assignment_situation`). The detail shows it with
  "Venció hace N días" and the warning "La fecha final pasó y nadie la extendió".
- **"Editar recurso"** (`PUT /api/v1/planner/resources/{id}`) can already change the end date, but only
  by sending the whole record from the edit form. Its rule for the end date: a date not before today,
  or "Indefinido" (no end date), never both.
- **"Quitar del proyecto"**, the other button of the same card, was done in SCRUM-220
  (`POST /api/v1/planner/resources/{id}/termination`).

What is missing is a **dedicated operation** that the detail can call with only the new end date.

## Acceptance criteria

As written in Jira:

- **CA-01 – Extend the end date.** *Given* I am logged in as an Operations administrator on Recursos, the
  collaborator Michael Peña is Pendiente de confirmación because his end date passed and nobody extended
  it, and I open his detail. *When* I choose "Extender fecha final" and enter a new end date or
  "Indefinido". *Then* the new end date is saved, his Situación returns to Asignado, the alert disappears
  and the change is in the audit log.
- **CA-02 – Only Operations administrators.** *Given* I am a Sales / Customer Success member or a Guest.
  *When* I open the detail of a person Pendiente de confirmación. *Then* I do not see "Extender fecha
  final" and a direct call is denied (403).
- **CA-03 – Confirm the end without extending.** It is "Quitar del proyecto", already served by SCRUM-220:
  the person goes on Baja and leaves the project.

What the backend guarantees for each one (hiding the button, the date picker and the texts are
frontend):

| ID | Backend guarantee |
|----|-------------------|
| CA-01 | **The date is saved.** A request with only the new end date, or "Indefinido", replaces the person's project end date (`Indefinido` = no end date). Nothing else of the record changes: project, NPD lead, client role, contact, laptop and status stay as they are. |
| CA-01 | **Situación returns to Asignado.** The response is the updated resource: its `situation` is `ASIGNADO` and its `assignment` shows the new date and the days left, so the detail redraws itself without the warning and without another request. Every other screen (Recursos, Arribos, the project team) reads it from the same record, so the person leaves "Pendiente de confirmación" there too. |
| CA-01 | **A valid new date.** The date is required unless "Indefinido" is chosen, cannot come together with "Indefinido", and cannot be before today: the same rule as "Editar recurso". Every error comes back in one `400` and nothing is saved. |
| CA-01 | **Only a person Pendiente de confirmación.** Anyone else is rejected with a `409` and nothing changes: a date that has not passed yet, "Indefinido", Sin proyecto or on Baja. Those dates are changed in "Editar recurso". |
| CA-01 | **In the audit log.** The change gets an entry (field "Fecha final") with who, when, the previous date and the new one (`Indefinido` when there is no end date), the same entry "Editar recurso" writes. |
| CA-01 | **No silent overwrite.** The request carries the `version` the detail showed. If someone saved the person in the meantime, it is rejected with the `409` of "Editar recurso" and nothing is saved. |
| CA-02 | **Only the Operations administrator.** NPD lead, Sales / Customer Success and Guest get `403`, and nothing changes. Without a token, `401`. |

## Agreed details

- **Only the end date.** The project, NPD lead, client role, contact and laptop stay as they are.
  Moving the person to another project ("Cambiar de proyecto") is not part of this story.
- **Same rule as "Editar recurso".** The date checks are the ones the edit form already applies, so both
  ways give the same result. The project's client contract end ("Fin de contrato") is not checked
  against, as in "Editar recurso".
- **The response** is the updated resource with its new `version`, as "Editar recurso" and "Registrar
  baja" return, so the detail refreshes without another request.

## Scope

**Included**

- The new endpoint to extend the end date of one person Pendiente de confirmación (CA-01, CA-02), with
  its audit and concurrency check.
- Its OpenAPI description, so the frontend can call it from the resource detail.
- Its tests (≥ 80% coverage on new code, the repository's Sonar gate; the Jira DoD asks ≥ 70%).

**Out of scope**

- The button, the date picker and its texts (SCRUM-227, frontend).
- CA-03 "Confirm the end without extending": it is the "Quitar del proyecto" button, already served by
  SCRUM-220.
- Extending several people at once, and extending from Arribos (group "Vencidas · por confirmar"): that
  screen calls this same endpoint when it exists.
- Changing a date that has not expired yet: "Editar recurso".
- Notifications about the extension.

## Decisions taken while writing this spec

- **CA-03 follows SCRUM-220.** The story first said "Quitar del proyecto" left the person Sin proyecto
  and deleted them after 30 days. The developer changed it in Jira to what SCRUM-220 built: the person
  goes on Baja.

## Open questions

None.
