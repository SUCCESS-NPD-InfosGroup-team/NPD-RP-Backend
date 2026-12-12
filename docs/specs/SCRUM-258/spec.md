# SCRUM-258 — Resources by status, role and situation metrics, backend (HE-07 HU-02)

Jira: [SCRUM-258](https://infosgroup-sucess.atlassian.net/browse/SCRUM-258) · Story: SCRUM-108
HE-07-HU-02 "View resources by status and role charts" · Frontend: SCRUM-259 · Client question to
confirm: P-10.

Mockup: Figma "NPD-InfosGroup", page "05 · Tablero": "Tablero · Resumen" (node `711:6`), with the charts
«Recursos por estado» («Todos los registros»), «Recursos por situación» («Activos · calculada con el
proyecto y la fecha fin») and «Recursos por rol» («Activos · rol actual en cliente»).

## User story

As an **Operations administrator**, I want to **view charts of collaborators grouped by status, situation
and role**, so that **I understand the workforce composition beyond client distribution**.

The client chart and the indicator cards of the Tablero already come from the API (SCRUM-256). This task
adds the figures of the other three charts to the same answer.

## Acceptance criteria

Only the part the API serves. The charts, the top 5 roles plus «Otros roles», and the loading and error
states are frontend (SCRUM-259).

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01* | Status and role charts | **By status:** every record, Baja included, counted on its Estado (Activo, Licencia, Baja). **By role:** the current collaborators (not Baja, Licencia included), counted on their role in the client, with or without a project. |
| CA-02 | Counts per category | Each collaborator counts once in each chart. The statuses add up to every record; the situations add up to «Recursos activos»; the roles plus «No especificado» add up to «Recursos activos». |
| CA-03 | Categories come from catalogs | The statuses and their names come from the Estado catalog, in its order, even with 0 people. The roles and their names come from the client role catalog: only the roles with someone are returned. The situations are the four the application calculates, in a fixed order, even with 0 people. |
| CA-04 | Missing value | A collaborator without a role in the client counts in «No especificado» (the «Rol no especificado» card of SCRUM-256), not in a role. Estado and situation always have a value. |
| CA-05 | Empty and error states | Without records the answer is a normal answer: every status and situation in 0 and no roles. A failure answers with the usual error format (ProblemDetails), so the screen can show its error state and retry. |
| CA-06* | Chart by situation | The current collaborators, counted on the situation Recursos shows: Asignado, Pendiente de confirmación, Sin proyecto and Líder NPD. |

## Scope

**Included**

- The figures of the charts by status, situation and role (CA-01 to CA-06), in the Tablero summary.
- The OpenAPI description, so the frontend (SCRUM-259) can work against the contract from day one.

**Out of scope**

- The chart by client and the indicator cards: SCRUM-256 (done).
- The «Distribución por género» chart of the mockup: it is not in HU-02 and the planner has no valid gender
  data yet (the mockup marks it «Pendiente»).
- The list of collaborators behind a bar and the Tablero filters (Cliente, Estado, Rol): SCRUM-262
  (HE-07 HU-05). The figures of this task are calculated without filters.
- The top 5 roles and the «Otros roles (N)» bar: SCRUM-259 groups them on screen.
- The charts themselves and their empty and error states: SCRUM-259.

## Decisions taken while writing this spec

Taken from the mockup (page "05 · Tablero"):

- **The status chart counts every record** («Todos los registros»), Baja included. The situation and role
  charts count only current collaborators («Activos»), as «Recursos activos» does.
- **«No especificado» in the role chart** is the «Rol no especificado» card: same people, same number.

Agreed with the developer (08-12-2026):

- **NPD leads without a project** are a bar of their own, «Líder NPD», as Recursos shows them since
  SCRUM-242 (T-21). The view gives each person exactly one situation, so nobody counts twice and the four
  bars add up to «Recursos activos».
- **The API returns every role with people**; the frontend picks the top 5 and groups the rest in «Otros
  roles», the same rule as the client chart (SCRUM-256, CA-07: the API does not group).

## Open questions

- P-10 is still to be confirmed by the client. The decisions above follow the mockup; a change from P-10
  would be a new decision in this folder.
