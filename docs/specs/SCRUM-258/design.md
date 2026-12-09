# SCRUM-258 — Design

How the backend serves the charts by status, situation and role of the Tablero, described in
[spec.md](spec.md).

> **Contract.** Shared with the frontend (SCRUM-259) from day one, so it can work against a mock. The
> new fields of the response below are the contract; the fields of SCRUM-256 do not change.

## Overview

No new request: the Tablero summary of SCRUM-256 gains three lists. Same module (`insights`), same role
(Operations administrator) and same security rule.

| # | Request | What changes |
|---|---------|--------------|
| 1 | `GET /api/v1/insights/dashboard/summary` | Adds `statuses` (CA-01), `situations` (CA-06) and `roles` (CA-01, CA-04). |

```
DashboardController (insights/web) -> DashboardService (insights/service)
  -> ResourceQueryService (planner/service)
     -> ResourceStatusRepository (resource_status), RosterEntryRepository (resource_v)
```

`insights` builds the answer and `planner` gives the counts through its service, as in SCRUM-256. No
migration.

## Decision 1 — The charts go in the same summary

**Options considered**

- **A. A new request** (`GET /api/v1/insights/dashboard/composition`). Two loads for one screen, and two
  snapshots that can disagree (for example, the roles not adding up to «Recursos activos»).
- **B. Three new fields in the summary of SCRUM-256 (chosen).** One load and one read-only transaction
  for the whole Tablero, as the mockup has one «Datos guardados al» time. New fields do not break the
  frontend already reading the summary.

## Decision 2 — The counts come from `resource_v` and the catalogs

All are JPQL with named parameters. `terminatedStatus` is `ResourceRequestValidator.TERMINATED` ("BAJA").

**By status** (CA-01, CA-03): from the Estado catalog, so a status with nobody is a 0, not a missing bar.

```sql
-- ResourceStatusRepository
SELECT new com.npdinfosgroup.api.planner.persistence.query.CodeHeadcount(s.code, s.name, count(r))
FROM ResourceStatus s LEFT JOIN RosterEntry r ON r.statusCode = s.code
GROUP BY s.id, s.code, s.name
ORDER BY s.id
```

- Every status of the catalog, not only the active ones, so every record has its bar and the bars add up
  to the total (CA-02). The names are the catalog's (Activo, Licencia, Baja).

**By situation** (CA-06):

```sql
-- RosterEntryRepository
SELECT new com.npdinfosgroup.api.planner.persistence.query.CodeHeadcount(r.situation, r.situation, count(r))
FROM RosterEntry r
WHERE r.statusCode <> :terminatedStatus
GROUP BY r.situation
```

- `resource_v.assignment_situation` is the same column Recursos shows and filters by, so the counts match
  it. Its `CASE` gives each person exactly one value: an NPD lead without a project is `LIDER_NPD`, never
  `SIN_PROYECTO`.
- The situations are not a table. `ResourceQueryService.SITUATIONS` lists the four codes the view
  calculates (the same as the Recursos filter) in the chart order (ASIGNADO, PENDIENTE_CONFIRMACION,
  SIN_PROYECTO, LIDER_NPD), and the service returns them with 0 for the missing ones, and the labels of `messages.properties`
  (`resource.situation.<code>`, they exist) with `LocaleContextHolder.getLocale()`, as Recursos does.

**By role** (CA-01, CA-04):

```sql
-- RosterEntryRepository
SELECT new com.npdinfosgroup.api.planner.persistence.query.RoleHeadcount(r.clientRoleId, r.clientRole, count(r))
FROM RosterEntry r
WHERE r.clientRoleId IS NOT NULL AND r.statusCode <> :terminatedStatus
GROUP BY r.clientRoleId, r.clientRole
ORDER BY count(r) DESC, r.clientRole ASC
```

- Only roles with people: the catalog has many roles and a bar in 0 says nothing. Ties are sorted by name
  so the order is stable.
- A person on a role later deactivated in the catalog still counts on it: it is their current role.
- People without a role are not here: they are `indicators.withoutClientRole` (SCRUM-256), which the
  frontend shows as the «No especificado» bar. Same people, so the roles plus it add up to
  `activeResources`.

**Why the totals agree** (CA-02): `activeResources` and `withoutClientRole` count `employee` rows that are
not Baja; `resource_v` has one row per employee (every join to it is by a key or a `LEFT JOIN`), so the
situations and the roles count the same people.

## Contract

### 1. Summary — `GET /api/v1/insights/dashboard/summary`

No parameters. `indicators` and `clients` as in SCRUM-256.

**200**

```json
{
  "indicators": { "activeResources": 161, "withoutClientRole": 46, "...": "as in SCRUM-256" },
  "clients": [ "... as in SCRUM-256" ],
  "statuses": [
    { "code": "ACTIVO", "label": "Activo", "resources": 160 },
    { "code": "LICENCIA", "label": "Licencia", "resources": 1 },
    { "code": "BAJA", "label": "Baja", "resources": 1 }
  ],
  "situations": [
    { "code": "ASIGNADO", "label": "Asignado", "resources": 151 },
    { "code": "PENDIENTE_CONFIRMACION", "label": "Pendiente de confirmación", "resources": 7 },
    { "code": "SIN_PROYECTO", "label": "Sin proyecto", "resources": 2 },
    { "code": "LIDER_NPD", "label": "Líder NPD", "resources": 1 }
  ],
  "roles": [
    { "id": 3, "name": "QA Funcional", "resources": 72 },
    { "id": 5, "name": "QA Automatizador", "resources": 20 }
  ]
}
```

- `statuses` and `situations` always have all their entries, in this order, with 0 when nobody is there.
- `roles` is not paginated and not grouped: every role with people, with its full name.
- Without records: statuses and situations in 0 and `"roles": []`, still 200 (CA-05).

**Errors**: the ones of SCRUM-256 (401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 500 `INTERNAL_ERROR`); no new
codes or `messages.properties` keys.

## Security

No change: `GET /api/*/insights/**` is already only for the Operations administrator (SCRUM-256).

## Classes

| Module / package | Class | Change |
|------------------|-------|--------|
| `insights/web` | `DashboardController` | The OpenAPI description of the three new fields. |
| `insights/service` | `DashboardService` | Fills the three lists in the same transaction. |
| `insights/dto` | `DashboardSummaryResponse` | Three new fields. |
| `insights/dto` | `CategoryResources`, `RoleResources` | New records. |
| `planner/service` | `ResourceQueryService` | `statusHeadcounts()`, `situationHeadcounts()`, `roleHeadcounts()`. The constructor adds `ResourceStatusRepository` and `MessageSource`. |
| `planner/dto/response` | `CategoryHeadcountResponse`, `RoleHeadcountResponse` | New records. |
| `planner/persistence/query` | `CodeHeadcount`, `RoleHeadcount` | New projection records. |
| `planner/persistence/repository` | `ResourceStatusRepository`, `RosterEntryRepository` | The queries of Decision 2. |

## Tests

| Test | What |
|------|------|
| `CompositionCountTest` (Testcontainers) | The three queries: Baja in the statuses and out of the rest, Licencia in, a status in 0, `LIDER_NPD` apart from `SIN_PROYECTO`, people without a role out of the roles, order and tie by name. |
| `ResourceQueryServiceTest` (mocked repositories) | The four situations in order with 0 for the missing ones and their labels; statuses and roles mapped. |
| `DashboardServiceTest` (mocked planner services) | The three lists in the response; without records. |
| `DashboardControllerTest` (Testcontainers, random port) | The new fields grow by the rows the test adds, and the totals agree: situations = `activeResources`, roles + `withoutClientRole` = `activeResources`. |

## Outside the repository

Nothing in Keycloak or Railway. The frontend (SCRUM-259) reads the three new fields of the summary.
