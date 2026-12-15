# SCRUM-262 — Drill-down and dashboard filters, backend (HE-07 HU-05)

Jira: [SCRUM-262](https://infosgroup-sucess.atlassian.net/browse/SCRUM-262) · Story: SCRUM-111
HE-07-HU-05 "Drill down into dashboard charts" · Frontend: SCRUM-263.

Mockups: Figma "NPD-InfosGroup", page "05 · Tablero": "Tablero · Resumen" (node `711:6`), with the filters
Cliente, Estado and Rol («Todos» by default), and "Tablero · Lista de un segmento (BLADEX)" (node `538:6`):
a side panel «BLADEX · 2 recursos» («Recursos activos de este cliente»), one row per person (employee
number, name, role · client, assignment end), paged («1–2 de 2»), and the button «Abrir en Recursos con
este filtro».

## User story

As an **Operations administrator**, I want to **filter the dashboard and drill down from a chart to the
collaborators behind it**, so that **I can move from a summary figure to the underlying list without
leaving the dashboard**.

The Tablero already has its charts, cards and panel (SCRUM-256, SCRUM-258, SCRUM-260) and the gender chart
(SCRUM-110), all calculated over the whole base. This task lets the user narrow them and see who is behind a bar.

## Acceptance criteria

Only the part the API serves. The side panel, the dropdowns and their empty states are frontend
(SCRUM-263).

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Drill-down to detail | The people behind a bar are a page of the Recursos search (`GET /api/v1/planner/resources`), with the rows Recursos shows. |
| CA-02 | Drill-down from any chart | Every bar of the charts by client, status, situation and role can be expressed with the Recursos filters: client, status, situation, a role, several roles («Otros roles») and «No especificado» (without a role). The gender chart has no list (SCRUM-110 CA-03). |
| CA-03 | Count matches the chart | The total of that page equals the number on the bar, with the same filters. |
| CA-04 | Open a resource from the list | Each row has the employee id, so the frontend opens its record. |
| CA-05 | Dashboard filters | The Tablero summary accepts a client, a status and a role (or «No especificado»); every chart (gender included), card and the panel are then counted only over the people that match. |
| CA-06 | Clear filters | Without filters the summary is the one of today, over the whole base. |
| CA-07 | Filters with no result | Filters nobody matches give a normal answer with every number in 0 and empty lists, not an error. An unknown status, or a role and «No especificado» at once, are a 400. |
| CA-08 | «Abrir en Recursos con este filtro» | The drill-down uses the same request and filters as the Recursos screen, so Recursos with those filters lists exactly the same people. |

## Scope

**Included**

- The two new Recursos filters the drill-down needs (several roles, «No especificado»).
- The three filters of the Tablero summary, applied to every figure of it.
- The OpenAPI description of both requests.

**Out of scope**

- A separate drill-down endpoint: the Recursos search is the list (CA-08).
- Drill-down from the «Vencimientos próximos» panel: its rows already name the person or project.
- A list behind the «Distribución por género» chart: SCRUM-110 shows only totals (its CA-03). Its counts do
  follow the filters (CA-05).
- The side panel, the dropdowns, the «Abrir en Recursos» navigation and the empty states: SCRUM-263.

## Decisions taken while writing this spec

Taken from the mockups and from the rules of SCRUM-256, SCRUM-258 and SCRUM-260:

- **A filter narrows the people; each figure keeps its own rule.** With a filter, every figure is the same
  figure counted only over the people that match it. The charts and cards of current collaborators still
  leave out Baja, so with Estado = Baja only the status chart has people (CA-07).
- **The Estado options are the catalog's** (Activo, Licencia, Baja), one at a time, as the status chart.
- **«Activos con proyecto» and the other subtitles keep their meaning**: the client chart with a Cliente
  filter has one bar, the status chart with an Estado filter has one bar with people.
- **The projects of the «Clientes» card** follow only the Cliente filter: a project has no status nor role.
- **A contract end** in «Vencimientos próximos» is a project, not a person: it follows the Cliente filter
  and is left out when Estado or Rol is chosen. Assignment and probation ends follow the three filters.

## Open questions

None.
