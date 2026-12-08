# SCRUM-256 — Design

How the backend serves the "Recursos por cliente" chart and the key indicators of the Tablero, described
in [spec.md](spec.md).

> **Contract.** Shared with the frontend (SCRUM-257) from day one, so it can work against a mock. The
> route, the response body and the error codes below are the contract.

## Overview

One request in the new `insights` module, only for the Operations administrator; every other role gets
403.

| # | Request | What it does |
|---|---------|--------------|
| 1 | `GET /api/v1/insights/dashboard/summary` | The collaborators of each client (CA-01 to CA-07) and the four indicators (CA-09). |

```
DashboardController (insights/web) -> DashboardService (insights/service)
  -> ResourceQueryService, ProjectQueryService, UpcomingEventQueryService (planner/service)
     -> RosterEntryRepository (resource_v), EmployeeRepository, ProjectRepository,
        UpcomingEventRepository (upcoming_event_v)
```

`insights` builds the answer and `planner`, the owner of the data, gives the counts through its services
(AGENTS.md: a module uses another one only through its `service` layer). No migration.

## Decision 1 — The endpoint lives in `insights`

**Options considered**

- **A. In `planner`** (`/api/v1/planner/dashboard`). Simple, but statistics are the purpose of `insights`
  (AGENTS.md), and SCRUM-258 and SCRUM-262 would keep growing `planner`.
- **B. In `insights`, with the counts from planner services (chosen).** The Tablero's charts (256, 258,
  262) share one home, and `insights` never touches planner persistence.
- **C. In `insights`, reading planner repositories.** Breaks the rule between modules.

`insights` has no code yet: this task creates `insights/web`, `insights/service` and `insights/dto`.

## Decision 2 — The chart counts come from `resource_v`

**Options considered**

- **A. JPQL over `Employee`, joining `project` and `client`.** Works, but it is a second definition of
  "the client of a person": if `resource_v` changes, CA-03 can break without notice.
- **B. JPQL over `RosterEntry` (`resource_v`), the view Recursos lists (chosen).** Same rows and same
  `clientId` as the Recursos filter by client, so CA-03 holds by construction. People on an inactive
  project keep their client, as agreed, unless the client itself is inactive.
- **C. Load the rows and count in Java.** Reads every person on each request for a number the database
  gives directly.

```sql
-- JPQL in RosterEntryRepository, named parameters only
SELECT new com.npdinfosgroup.api.planner.persistence.query.ClientHeadcount(
           r.clientId, r.clientName, c.internal, count(r))
FROM RosterEntry r JOIN Client c ON c.id = r.clientId
WHERE r.clientId IS NOT NULL AND r.statusCode <> :terminatedStatus AND c.active = true
GROUP BY r.clientId, r.clientName, c.internal
ORDER BY count(r) DESC, r.clientName ASC
```

- `resource_v` has no `is_internal` column, so the query joins `Client` on its id (an entity join, JPQL).
- Ties are sorted by name so the order is stable between loads.
- `terminatedStatus` is `ResourceRequestValidator.TERMINATED` ("BAJA"). Licencia is counted (CA-02).
- `c.active = true` leaves out the imported «No especificado» client (migration V3), the only inactive
  client: the application cannot deactivate clients. It is the same rule as the active clients of the
  status bar (`ClientRepository.countByActiveTrue`). Its people are not a bar, but they still count in
  «Recursos activos» and «Rol no especificado».

## Decision 3 — «Vencen en 30 días» counts only the ends

**Options considered**

- **A. The total of «Arribos próximos»** (`UpcomingEventQueryService.summary()`). It also counts vacation
  starts and pending confirmations (assignment ends already passed), which are not ends to come.
- **B. A new count over the same view and window, only the three end types (chosen).**

| Type | Counted |
|------|---------|
| `CONTRACT_END`, `ASSIGNMENT_END`, `PROBATION_END` between today and today + 30 | Yes |
| `PENDING_CONFIRMATION` (date before today) | No: it already ended |
| `VACATION_START` | No: it is not an end |

It reuses `UpcomingEventSpecifications.upcoming(today, lastDay)` plus a new `ofKinds(...)` filter, with
`SUMMARY_WINDOW_DAYS` and the Bogota clock the service already uses.

## Decision 4 — The indicators

| Field | Rule | Planner method |
|-------|------|----------------|
| `activeResources` | Current collaborators (not Baja), with or without a project | `ResourceQueryService.countCurrent()` → `EmployeeRepository.countByStatus_CodeNot` |
| `clients` | Clients in the chart (clients with collaborators) | Size of the chart list, no extra query |
| `activeProjects` | Active projects, with or without a team | `ProjectQueryService.countActive()` → `ProjectRepository.countByActiveTrue()` (exists) |
| `internalClients` | Names of the chart's clients marked internal | Taken from the chart list |
| `dueIn30Days` | Decision 3 | `UpcomingEventQueryService.countEndsWithin30Days()` |
| `withoutClientRole` | Current collaborators without a role in the client, with or without a project | `ResourceQueryService.countCurrentWithoutClientRole()` → `EmployeeRepository.countByClientRoleIdIsNullAndStatus_CodeNot` |
| `withoutClientRolePercent` | `withoutClientRole * 100 / activeResources`, rounded half up to an integer; 0 without collaborators | Calculated in `DashboardService` |

- The percentage is calculated by the API, so the web and future reports show the same number.
- No cache (CA-04): every request runs the queries, all counts or one `GROUP BY` over a few hundred rows.
  `DashboardService.summary()` is `@Transactional(readOnly = true)`, so every figure comes from the same
  snapshot.

## Contract

### 1. Summary — `GET /api/v1/insights/dashboard/summary`

No parameters: the figures have no filters (SCRUM-262 adds them).

**200**

```json
{
  "indicators": {
    "activeResources": 161,
    "clients": 17,
    "activeProjects": 30,
    "internalClients": ["NPD-ADMINISTRACION"],
    "dueIn30Days": 5,
    "withoutClientRole": 46,
    "withoutClientRolePercent": 29
  },
  "clients": [
    { "id": 4, "name": "BLADEX", "internal": false, "resources": 24 },
    { "id": 1, "name": "NPD-ADMINISTRACION", "internal": true, "resources": 9 }
  ]
}
```

- `clients` is not paginated: one row per client with collaborators (17 today), all of them with their
  full names (CA-07).
- Without collaborators: `"clients": []`, `"internalClients": []` and every number in 0, still 200
  (CA-05).

**Errors** (ProblemDetails, existing handlers; no new codes or `messages.properties` keys)

| Status | Code | When |
|--------|------|------|
| 401 | `UNAUTHORIZED` | No token or an invalid one. |
| 403 | `FORBIDDEN` | Any role but Operations administrator (CA-08). |
| 500 | `INTERNAL_ERROR` | Unexpected failure, for example the database is down (CA-06). |

## Security

`SecurityConfig`: `GET /api/*/insights/**` → `hasRole(operationsAdministrator)`, before `anyRequest()`.

## Classes

| Module / package | Class | Change |
|------------------|-------|--------|
| `insights/web` | `DashboardController` | New. Package-private, OpenAPI described (summary, 200, 401, 403, 500). |
| `insights/service` | `DashboardService` | New. Builds the response from the planner counts. |
| `insights/dto` | `DashboardSummaryResponse`, `DashboardIndicators`, `ClientResources` | New records. |
| `planner/service` | `ResourceQueryService` | `clientHeadcounts()`, `countCurrent()`, `countCurrentWithoutClientRole()`. Returns a planner DTO (`ClientHeadcountResponse`), not the projection. |
| `planner/service` | `ProjectQueryService` | `countActive()`. |
| `planner/service` | `UpcomingEventQueryService` | `countEndsWithin30Days()`. |
| `planner/persistence/query` | `ClientHeadcount`, `UpcomingEventSpecifications` | New projection record; new `ofKinds(...)`. |
| `planner/persistence/repository` | `RosterEntryRepository`, `EmployeeRepository` | The query of Decision 2 and two derived counts. |
| `shared/security` | `SecurityConfig` | The rule above. |

## Tests

| Test | What |
|------|------|
| `RosterEntryRepositoryTest` (Testcontainers) | Counts per client, Baja out, Licencia in, inactive project on its client, people without a project out, internal flag, order and tie by name. CA-03: each count equals the Recursos search filtered by that client. |
| `CurrentResourceCountTest` (Testcontainers) | «Recursos activos» and «Rol no especificado»: Baja out, Licencia and people without a project in, only people without a role in the second one. |
| `UpcomingEventSpecificationsTest` (Testcontainers) | `ofKinds`: the three end types within 30 days; vacation starts and pending confirmations out. |
| `DashboardServiceTest` (mocked planner services) | Indicators, `internalClients`, percentage rounding, zero collaborators (no division by zero). |
| `DashboardControllerTest` (Testcontainers, random port) | JSON shape, and the cards growing by the rows the test adds (Baja out, Licencia in, internal client), 401 without a token, 403 for every other role. The answer without collaborators is covered by `DashboardServiceTest`. |

## Outside the repository

Nothing in Keycloak or Railway: the role already exists and there are no new variables. The frontend
(SCRUM-257) replaces the local calculation of `TableroPage.tsx` with this request.
