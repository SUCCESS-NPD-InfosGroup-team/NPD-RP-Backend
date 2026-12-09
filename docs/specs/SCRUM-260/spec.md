# SCRUM-260 — Upcoming expirations data, backend (HE-07 HU-03)

Jira: [SCRUM-260](https://infosgroup-sucess.atlassian.net/browse/SCRUM-260) · Story: SCRUM-109
HE-07-HU-03 "View upcoming expirations panel" · Frontend: SCRUM-261.

Mockup: Figma "NPD-InfosGroup", page "05 · Tablero": "Tablero · Resumen" (node `711:6`), panel
«Vencimientos próximos» («Próximos 30 días», link «Ver arribos»). Each row shows the days left (D-11), the
person or, for a contract end, the team size and the project («2 recursos · Programa de automatización
(DEYEL)»), the client and the date, and the type («Fin de contrato», «Fin de asignación», «Fin de
probatoria»).

## User story

As an **Operations administrator**, I want to **view a panel of the expirations due in the next 30
days**, so that **I can anticipate which contracts, assignments or probation periods need attention
soon**.

The «Vencen en 30 días» card of the Tablero already counts these ends (SCRUM-256). This task gives the
rows behind that number.

## Acceptance criteria

Only the part the API serves. The panel, its scroll and the link are frontend (SCRUM-261).

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Panel with near-term items | Every contract, assignment and probation end between today and today + 30 days, from the nearest to the farthest. The same ends as «Arribos próximos» (SCRUM-179) and as the «Vencen en 30 días» card, which is the number of rows. |
| CA-02 | Item type is visible | Each row has its type (`CONTRACT_END`, `ASSIGNMENT_END`, `PROBATION_END`), its date, the days left and what the row shows: the person, or the team size for a contract end, with the client and the project. |
| CA-03 | Extension removes the item | The rows are calculated on each request: once the end date of an assignment, contract or probation is moved beyond 30 days, or the probation is closed, the row is gone on the next load. |
| CA-04 | Inactive resources excluded | People on Baja give no rows and are not counted in a contract's team, as in «Arribos próximos». |
| CA-05 | Nothing upcoming | Without ends in the next 30 days the answer is a normal answer with no rows and the card in 0, not an error. |
| CA-06 | Long list | Every end of the window is returned, none cut: the panel scrolls. |
| CA-07 | Link to Arribos | The rows are the same events, with the same ids and fields, as «Arribos próximos» with a 30-day window, so «Ver arribos» lands on a list that contains them. |

## Scope

**Included**

- The rows of the «Vencimientos próximos» panel in the Tablero summary (CA-01 to CA-07).
- The OpenAPI description, so the frontend (SCRUM-261) can work against the contract.

**Out of scope**

- Vacation starts: they are not ends (same rule as the «Vencen en 30 días» card).
- Pending confirmations (assignment ends already passed): they already ended and are seen in «Arribos
  próximos».
- The «Arribos próximos» list itself and its filters: SCRUM-179 (done).
- The e-mail notices of these events: the notifications stories. The rows carry the same notice as in
  «Arribos próximos».
- The panel, its empty state and the «Ver arribos» link: SCRUM-261.

## Decisions taken while writing this spec

Taken from the mockup and from SCRUM-256:

- **The panel shows the same ends the «Vencen en 30 días» card counts**: contract, assignment and probation
  ends, no vacations, no pending confirmations. So the card is the number of rows.
- **A contract end is one row for the whole team** (the team size and the project), as in «Arribos
  próximos».

## Open questions

None.
