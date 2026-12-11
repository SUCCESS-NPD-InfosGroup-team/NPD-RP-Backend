# SCRUM-265 — Monthly movements report, backend (HE-06 HU-02, with HU-01 generation)

Jira: [SCRUM-265](https://infosgroup-sucess.atlassian.net/browse/SCRUM-265) · Story: SCRUM-104
HE-06-HU-02 "View monthly movements summary" · Frontend: SCRUM-266 · Also covers the backend of SCRUM-103
(HE-06-HU-01 "Generate monthly hires and departures report", subtask SCRUM-264) · Downloads: SCRUM-105
(HE-06-HU-03).

Mockup: Figma "NPD-InfosGroup", page "05 · Tablero": "Tablero · Reporte mensual" (node `712:6`, a generated
month) and "Tablero · Reporte no generado (octubre)" (node `713:6`). "Quién lo ve": only the Operations
administrator.

## User stories

As an **Operations administrator**, I want to **view a graphical summary of the month's personnel
movements**, so that **I can understand hiring and departure trends at a glance** (HU-02).

The summary needs the monthly report itself, which nobody generates yet: as an **Operations
administrator**, I want to **have the monthly hires-and-departures report generated automatically**, so
that **the month's movement figures are ready without manual compilation** (HU-01). This task builds both
in the backend (agreed with the developer on 11-12-2026, see [Decisions](#decisions-taken-while-writing-this-spec)).

## Definitions

From SCRUM-103 (question Q#7, answered Nov-2026) and the «Cómo se cuenta» note of the mockup:

- **Total of collaborators** of a month: the collaborators not on Baja with a project at the close of the
  month. NPD leads count, with or without a project (they are never Sin proyecto). People still on the
  imported «No especificado» project are Sin proyecto, not on a project. Each report keeps its own list of
  these collaborators.
- **Hire (Alta)**: a collaborator in this month's list who was not in the previous month's list. When
  there is no previous report (the first report), there are no hires.
- **Departure (Baja)**: a collaborator who became Sin proyecto during the month, for one of three reasons:
  removed from their project, their project was deactivated, or their Estado changed to Baja. NPD leads
  never count as Sin proyecto.
- **Net change (Variación neta)**: hires − departures.

## Acceptance criteria

Only the part the API serves. The tab, the selector, the chart, the table and their empty and error
states are frontend (SCRUM-266).

### HU-02 — View the report (SCRUM-104)

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Chart rendered | For a generated month: the total of collaborators, the hires, the departures and the net change, and the hires and departures of each of the last 12 months for the paired bar chart, oldest first. A month of the 12 without a generated report has no figures (no bar), not zeros. |
| CA-02 | Report status | Every month has one status: **generated** (with when it was generated), **not generated yet** (with when it will be generated; no figures, so the screen shows no empty chart) or **generation failed** (with when it is retried; it is retried automatically every hour until it succeeds). |
| CA-03 | Only Operations administrators | Every other role gets 403, also when the report URL is opened directly; a request without a session gets 401. |
| CA-04 | Month selector | The list of months the selector offers, newest first, each with its status: from the first month with a report to the current month (which is "not generated yet" until it closes). |
| CA-05 | Movements table | For a generated month: its movements, 25 per page, ordered by date. Each row has the date, the type (hire or departure), the reason, the collaborator (name and employee number), the client and project (for a departure, the ones they left) and the NPD lead. The total of rows is the hires plus the departures of the month. |

### HU-01 — Generate the report (SCRUM-103)

The criterion names come from Jira; their detail lives in the HU Excel (`NPD_HU.xlsx`, sheet HE-06).

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Monthly generation | When a month closes, its report is generated automatically with the definitions above, and kept: later changes to the data do not change a generated report. |
| CA-02 | Runs once per month | A month is generated once, even after a restart or with two instances running. |
| CA-03 | Month without movements | A month with no hires and no departures is a generated report with both in 0 and its total, not an error. |
| CA-04 | Generation failure | A failed generation is recorded as failed with its reason and retried every hour until it succeeds (HU-02 CA-02). |
| CA-05 | First report without a previous month | The first report has 0 hires (there is no previous list to compare with) and is marked as the first report. |

## Scope

**Included**

- The generation of the monthly report, its schedule and its hourly retry (HU-01 CA-01 to CA-05).
- The months, the summary with the 12-month series and the paginated movements of a month (HU-02 CA-01 to
  CA-05).
- The OpenAPI description, so the frontend (SCRUM-266) can work against the contract.

**Out of scope**

- The Excel and PDF downloads and their audit: SCRUM-105 (HE-06 HU-03). The table rows of CA-05 are the
  rows those files will hold.
- Rebuilding reports of months that closed before this task is deployed: the first report is the first
  month that closes after the deploy (see [Open questions](#open-questions), Q-02).
- Sending the report by e-mail.
- The tab, the month selector, the chart, the table, the status badge and the empty state: SCRUM-266.

## Decisions taken while writing this spec

Agreed with the developer (11-12-2026):

- **This task includes the generation (HU-01).** HU-02 cannot show a report nobody generates, and the
  backend has no monthly report yet. The assignee of SCRUM-264 is told, so the work is not done twice.
- **The API keeps the routes the frontend already calls** (`/api/v1/reports/monthly`, from SCRUM-275) and
  changes their shape where the mockup needs it: the "not generated yet" status, the 12-month series and
  one paginated table of movements with the NPD lead, instead of separate hire and departure lists. The
  frontend adapts in SCRUM-266.

Taken from the mockup:

- **The four figures** are the cards «Total de colaboradores» («al cierre de septiembre»), «Altas» («no
  estaban en el reporte de agosto»), «Bajas» («quedaron Sin proyecto en el mes») and «Variación neta»
  («altas − bajas»).
- **The 12-month chart** ends at the current month and highlights the selected one (node `712:6`: Nov
  2025 to Oct 2026, September selected, October still without bars).
- **The reasons** of the table are «Nuevo en el reporte» (hire), «Quitado del proyecto», «Proyecto
  desactivado» and «Estado Baja · <motivo de desvinculación>» (departures).
- **The not-generated month** says when it will be generated («Se genera solo el 01 nov 2026 a las
  06:00»): the 1st of the next month at 06:00 (America/Bogota).

Agreed with the developer on the open questions (11-12-2026):

- **Date of a hire row (Q-01).** A hire is found by comparing two lists, so it has no event date of its
  own. Its date is the day the collaborator got the project that put them in the list: the start of the
  assignment, or the hire date if later; if neither falls in the month, the first day of the month.
- **Months before the deploy (Q-02).** No backfill: the first month that closes after the deploy is the
  first report (its hires are 0, HU-01 CA-05). For the final presentation, the dev-mode manual run (as in
  SCRUM-27) can generate the current month on demand.
- **Licencia (Q-03).** Collaborators on Licencia keep their project, so they count in the total and going
  on Licencia is not a departure, as in «Recursos activos» (SCRUM-256). Only Baja removes them.

## Open questions

None.
