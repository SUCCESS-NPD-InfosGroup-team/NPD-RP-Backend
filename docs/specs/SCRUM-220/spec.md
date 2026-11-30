# SCRUM-220 — Register a departure (Estado = Baja), backend (HU-09)

Jira: [SCRUM-220](https://infosgroup-sucess.atlassian.net/browse/SCRUM-220) · Story: SCRUM-210
HE-01-HU-09 "Register collaborator departure" · Acceptance criteria CA-01 to CA-03 in `NPD_HU.xlsx`
(sheet HE-01).

Mockup: Figma "NPD-InfosGroup", resource detail, project card with the "Quitar del proyecto" button
(node `593:1651`).

## User story

As an **Operations administrator**, I want to **register that a collaborator left the company from their
detail**, so that **the record shows them on Baja and they no longer count in their project's team**.

## Context: what already exists

- **"Editar recurso"** (`PUT /api/v1/planner/resources/{id}`, SCRUM-51) already accepts
  `status = BAJA`: it requires the termination date (not before the hire date) and reason, takes the person
  out of their project and audits every field that changed. So a departure can already be registered,
  but only by sending the whole record from the edit form.
- **The resource detail** has a **"Quitar del proyecto"** button in the project card (shown, for example,
  when the project end date passed and nobody extended it). It has no backend yet. For this task it
  means **the person leaves the company**: they go on Baja and out of their project.

What is missing is a **dedicated operation** that the detail can call with only the departure data,
without sending the whole record.

## Acceptance criteria

Only the part the API serves. The button, the confirmation dialog and its texts are frontend.

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Register the departure | A request with only the termination date and reason sets the person's status to Baja. It works only from Activo or Licencia: a person already on Baja is rejected and nothing changes. |
| CA-02 | Required data | The termination date and reason are required. The date is not before the hire date; the reason is an active value of the termination reasons catalog ("Cambio de rol" cannot be chosen). Every error comes back in one response. |
| CA-03 | Leaves the project | The person leaves their project in the same save, with the same effect as Baja in "Editar recurso": Sin proyecto, and the project fields cleared. |
| — | Audit | Every field that changes (status, termination date and reason, project and the cleared fields) gets an audit entry with who, when, the previous and the new value. |
| — | Concurrent changes | The request carries the `version` the detail showed. If someone else saved the person in the meantime, it is rejected like the 409 of "Editar recurso" and nothing is saved. |
| — | Only the Operations administrator | Every other role gets 403. |

## Agreed details

- **Only to Baja.** The operation does one thing: from a status that is not Baja to Baja. Going back from
  Baja to Activo or Licencia, or any other change of status, stays in "Editar recurso".
- **Same rules as "Editar recurso".** The date and reason checks and what leaving the project clears are
  the ones the edit form already applies on Baja, so both ways give the same result.
- **A person with no project** (Sin proyecto) can also be put on Baja with this operation: only the status
  and the termination change.
- **All or nothing.** If any check fails, nothing is saved.

## Scope

**Included**

- The new endpoint to put one resource on Baja (CA-01 to CA-03), with its audit and concurrency check.
- Its OpenAPI description, so the frontend can call it from the resource detail.
- Its tests (≥ 80% coverage on new code, the repository's Sonar gate; the Jira DoD asks ≥ 70%).

**Out of scope**

- The button, the dialog and its texts (frontend).
- Putting several people on Baja at once.
- Going back from Baja (it stays in "Editar recurso").
- "Quitar colaboradores del proyecto" of the project detail (SCRUM-127, `POST
  /api/v1/planner/projects/{projectId}/members/removal`): it leaves the person Sin proyecto and still
  Activo. It is not changed.
- "Extender fecha final", the other button of the same card.
- Notifications about the departure.

## Decisions taken while writing this spec

- **Same label, two meanings.** "Quitar del proyecto" in the project detail (SCRUM-127) leaves the person
  Sin proyecto; in the resource detail it registers a departure. The frontend shows a modal that explains
  that the person goes on Baja before it calls the API. No backend change.
- **An NPD lead on Baja.** If the person is the NPD lead of other collaborators, they keep them as their
  lead, as "Editar recurso" does today. The departure is not rejected and the collaborators are not
  changed.

## Open questions

None.
