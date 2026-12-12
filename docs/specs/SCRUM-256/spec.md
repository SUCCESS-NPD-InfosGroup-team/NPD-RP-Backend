# SCRUM-256 — Resources by client metrics, backend (HE-07 HU-01)

Jira: [SCRUM-256](https://infosgroup-sucess.atlassian.net/browse/SCRUM-256) · Story: SCRUM-107
HE-07-HU-01 "View resources by client chart" · Frontend: SCRUM-257 · Client question to confirm: P-01.

Mockup: Figma "NPD-InfosGroup", page "05 · Tablero": "Tablero · Resumen" (node `711:6`), with the four
indicator cards and the "Recursos por cliente" chart («Activos con proyecto · cada colaborador está en un
solo proyecto»).

## User story

As an **Operations administrator**, I want to **view a chart of collaborators grouped by client, with the
key indicators**, so that **I can see at a glance how staffing is distributed across clients**.

Today the Tablero calculates its figures in the browser from local data. This task gives it the real
numbers from the API.

## Acceptance criteria

Only the part the API serves. The chart, the long-name handling on screen and the loading and error
states are frontend (SCRUM-257).

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Chart by client | The number of collaborators of each client, with the client's id and name, from the largest to the smallest. Each collaborator counts once, on the client of their only project (P-01, RQ-14). Only collaborators with a project are in the chart; the internal client (NPD-Administración) is a bar like any other. The imported «No especificado» client is not a bar. |
| CA-02* | Only current resources | Collaborators on Baja are not counted. Collaborators on Licencia are counted. |
| CA-03 | Chart matches the list | The count of a client is the number of collaborators Recursos lists when filtered by that client with the same rule (Baja excluded). |
| CA-04 | Reflects latest data | The figures are calculated on each request from the current data: a change saved in Recursos or Proyectos shows on the next load. |
| CA-05 | No data | Without collaborators the answer is a normal answer with no clients and every indicator in 0, not an error. |
| CA-06 | Loading error | A failure answers with the usual error format (ProblemDetails), so the screen can show its error state and retry. |
| CA-07 | Many clients, long names | Every client with collaborators is returned, with its full name; nothing is cut or grouped as "Otros" by the API. |
| CA-08 | Only Operations administrators | Every other role gets 403, and a request without a session gets 401. |
| CA-09 | Key indicators | The four cards of the mockup: **Recursos activos** (current collaborators, with the number of clients they are on), **Clientes** (clients with collaborators, «No especificado» excluded, with the number of active projects, with or without a team, and the internal clients), **Vencen en 30 días** (the contract, assignment and probation ends of «Arribos próximos» between today and the next 30 days, not vacation starts nor pending confirmations) and **Rol no especificado** (current collaborators without a role in the client, with their percentage of the total). |

## Scope

**Included**

- The figures of the "Recursos por cliente" chart and the key indicators of the Tablero (CA-01 to CA-09).
- The OpenAPI description, so the frontend (SCRUM-257) can work against the contract from day one.

**Out of scope**

- Charts by Estado, role, Situación and gender: SCRUM-258 (HE-07 HU-02).
- The list of collaborators behind a bar and the Tablero filters (Cliente, Estado, Rol): SCRUM-262
  (HE-07 HU-05). The figures of this task are calculated without filters.
- The «Vencimientos próximos» panel (the list): SCRUM-260 (HE-07 HU-03). This task only gives its count
  for the indicator card.
- Monthly hires and departures: SCRUM-264 (HE-06 HU-01).
- The chart itself, its empty and error states and the long-name display: SCRUM-257.

## Decisions taken while writing this spec

Taken from the mockup (page "05 · Tablero"):

- **The indicators of CA-09** are the four cards of the mockup.
- **Collaborators «Sin proyecto»** are not a bar («Activos con proyecto»), but they are counted in
  «Recursos activos».
- **The internal client** (NPD-Administración, where the NPD leads work) is a bar like any other, and the
  «Clientes» card names it as internal.

Agreed with the developer (04-12-2026):

- **People on an inactive project** count on the client of that project, as Recursos lists them, so
  CA-03 holds.
- **«Vencen en 30 días»** is part of this task: its count uses the contract, assignment and probation ends of
  «Arribos próximos» (SCRUM-179) in the next 30 days. The list of the panel stays in SCRUM-260.
- **The projects of the «Clientes» card** are every active project, with or without a team, like the
  «Proyectos» KPI of the projects page.

Agreed with the frontend (SCRUM-257) on 07-12-2026:

- **The imported «No especificado» client** (people imported without client or project, still to be
  corrected) is not a bar and is not counted in «Clientes», so «Clientes» and the projects of the card
  count the same real work. Its people still count in «Recursos activos» and «Rol no especificado».

## Open questions

None.
