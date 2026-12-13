# SCRUM-110 — Design

How the backend serves the «Distribución por género» chart of the Tablero, described in
[spec.md](spec.md).

## Overview

No new request: the Tablero summary (SCRUM-256, SCRUM-258) gains one list, `genders`. Same module
(`insights`), same role and same security rule. No migration.

```
DashboardController -> DashboardService (insights) -> ResourceQueryService.genderHeadcounts() (planner)
  -> GenderRepository.activeHeadcounts(), EmployeeRepository.countWithoutActiveGender()
```

## Decision 1 — In the summary, not a new request

**Options considered**

- **A. `GET /api/v1/insights/dashboard/genders`.** A second load and a second snapshot for one screen.
- **B. A new field of the summary (chosen).** Same reasons as SCRUM-258 Decision 1: one load, one
  read-only transaction, so the genders always add up to `activeResources`.

## Decision 2 — The counts

All JPQL with named parameters; `excludedStatus` is `ResourceRequestValidator.TERMINATED` ("BAJA").

**Per active gender** (CA-01), from the catalog so a gender with nobody is a 0:

```sql
-- GenderRepository.activeHeadcounts
SELECT new ...CodeHeadcount(g.code, g.name,
       (SELECT count(e) FROM Employee e JOIN e.status s
        WHERE e.genderId = g.id AND s.code <> :excludedStatus))
FROM Gender g WHERE g.active = true ORDER BY g.id
```

**«No especificado»** (CA-02):

```sql
-- EmployeeRepository.countWithoutActiveGender
SELECT count(e) FROM Employee e JOIN e.status s LEFT JOIN e.gender g
WHERE (g.id IS NULL OR g.active = false) AND s.code <> :excludedStatus
```

**Options considered for «No especificado»**

- **A. Only `gender_id IS NULL`.** The column is `NOT NULL`, so the entry could never be non-zero, and an
  inactive value (the catalogs' «No especificado» convention) would be a separate segment.
- **B. Null or inactive gender (chosen).** Active genders plus this entry are exactly the current
  collaborators, whatever is loaded later.
- **C. Make `gender_id` nullable.** A schema and form change the story does not ask for.

`ResourceQueryService.genderHeadcounts()` returns the active genders in catalog order and then always
`NO_ESPECIFICADO`, with its label from `messages.properties` (`resource.gender.NO_ESPECIFICADO`).

## Contract

`GET /api/v1/insights/dashboard/summary`, the fields of SCRUM-256 and SCRUM-258 unchanged, plus:

```json
{
  "genders": [
    { "code": "F", "label": "Femenino", "resources": 70 },
    { "code": "M", "label": "Masculino", "resources": 91 },
    { "code": "NO_ESPECIFICADO", "label": "No especificado", "resources": 0 }
  ]
}
```

- Always every active gender and then `NO_ESPECIFICADO`, with 0 when nobody is there; they add up to
  `indicators.activeResources`.
- Only totals (CA-03): no ids nor people.
- Errors: those of SCRUM-256 (401, 403, 500); no new codes.

## Classes

| Module / package | Class | Change |
|------------------|-------|--------|
| `insights/dto` | `DashboardSummaryResponse` | New field `genders` (`CategoryResources`). |
| `insights/service` | `DashboardService` | Fills `genders`. |
| `insights/web` | `DashboardController` | OpenAPI description of `genders`. |
| `planner/service` | `ResourceQueryService` | `genderHeadcounts()`; the constructor adds `GenderRepository`. |
| `planner/persistence/repository` | `GenderRepository`, `EmployeeRepository` | The two queries above. |
| resources | `messages.properties` | `resource.gender.NO_ESPECIFICADO=No especificado`. |

## Tests

| Test | What |
|------|------|
| `GenderCountTest` (Testcontainers) | F and M in order with their names, Baja out, Licencia in, an inactive gender counted in «No especificado», total = `countCurrent()`. |
| `ResourceQueryServiceTest` | Mapping, order and «No especificado» last, also with 0. |
| `DashboardServiceTest` | `genders` in the summary. |
| `DashboardControllerTest` | JSON codes and labels, Baja out, sum = `activeResources`. |

## Outside the repository

Nothing in Keycloak or Railway. The frontend reads `genders` from the summary.
