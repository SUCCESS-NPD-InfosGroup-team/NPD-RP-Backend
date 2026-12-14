# SCRUM-262 — Design

How the backend serves the drill-down and the filters of the Tablero, described in [spec.md](spec.md).

> **Contract.** Shared with the frontend (SCRUM-263). The new parameters below are the contract; the
> responses do not change shape.

## Overview

No new endpoint and no migration. Two existing requests gain parameters.

| # | Request | What changes |
|---|---------|--------------|
| 1 | `GET /api/v1/planner/resources` (Recursos search, SCRUM-85) | `clientRoleId` can be repeated, and `withoutClientRole=true` (CA-02). |
| 2 | `GET /api/v1/insights/dashboard/summary` | `clientId`, `status`, `clientRoleId`, `withoutClientRole` (CA-05 to CA-07). |

```
Drill-down:  frontend -> ResourceSearchController -> ResourceSearchService -> RosterEntryRepository
Filters:     DashboardController -> DashboardService
               -> ResourceQueryService, ProjectQueryService, UpcomingEventQueryService (planner/service)
```

## Decision 1 — The drill-down is the Recursos search

**Options considered**

- **A. A new `insights` endpoint for the people of a bar.** A second definition of the same rows, and
  «Abrir en Recursos» could show a different list (CA-08).
- **B. The Recursos search with the filters of the bar (chosen).** The counts of SCRUM-256/258 are already
  built on `resource_v` with the same columns the search filters, so the page total is the bar (CA-03), and
  «Abrir en Recursos con este filtro» only moves the same parameters to the Recursos screen (CA-08).

How the frontend builds each drill-down (plus the active Tablero filters):

| Bar | Recursos parameters |
|-----|---------------------|
| Client X | `clientId=X&status=ACTIVO&status=LICENCIA` |
| Status S | `status=S` |
| Situation T | `situation=T&status=ACTIVO&status=LICENCIA` |
| Role R | `clientRoleId=R&status=ACTIVO&status=LICENCIA` |
| «Otros roles» | `clientRoleId=R1&clientRoleId=R2…&status=ACTIVO&status=LICENCIA` |
| «No especificado» (role) | `withoutClientRole=true&status=ACTIVO&status=LICENCIA` |

The search lacks only the last two. Changes in `ResourceSearchCriteria` and `ResourceSearchService`:

- `clientRoleId`: `Long` → `List<Long>`, filtered with `RosterEntrySpecifications.in("clientRoleId", …)`.
  One value works as today.
- `withoutClientRole` (`Boolean`): `true` adds `clientRoleId IS NULL` (new `RosterEntrySpecifications.isNull`).
- Both at once is a contradiction: 400 `VALIDATION_FAILED` on `withoutClientRole`
  (`validation.resourceSearch.withoutClientRole.CONFLICTING_VALUES`, new message; `CONFLICTING_VALUES` is
  the existing field code for two values that contradict each other).

## Decision 2 — The summary filters narrow the people, each figure keeps its rule

**Options considered**

- **A. Filter only the charts.** The cards and the panel would disagree with the charts under them.
- **B. Every figure, counted only over the people that match (chosen).** Same rule as the drill-down,
  so a filtered bar still equals its list.

New planner record `ResourceCountFilter(Long clientId, String status, Long clientRoleId,
boolean withoutClientRole)`, with `ResourceCountFilter.NONE` for no filters. Each planner count receives
it:

| Figure | Planner method | How the filter applies |
|--------|----------------|------------------------|
| Chart by client, «Clientes» | `ResourceQueryService.clientHeadcounts(filter)` | The three filters on the people. |
| «Recursos activos», «Rol no especificado» | `countCurrent(filter)`, `countCurrentWithoutClientRole(filter)` | The three filters. They move from `EmployeeRepository` to JPQL over `RosterEntry`, like the charts. |
| Chart by status | `statusHeadcounts(filter)` | The three filters inside the `LEFT JOIN … ON`, so every status stays, in 0 if needed. |
| Charts by situation and role | `situationHeadcounts(filter)`, `roleHeadcounts(filter)` | The three filters. |
| Chart by gender (SCRUM-110) | `genderHeadcounts(filter)` | `GenderRepository.activeHeadcounts` and `EmployeeRepository.countWithoutActiveGender` count `Employee`, which has no client column, so they keep only `e.id IN (SELECT r.id FROM RosterEntry r WHERE …)` with the same conditions as the other charts. Every active gender stays, in 0 if needed. |
| Projects of «Clientes» | `ProjectQueryService.countActive(clientId)` | Only the client (`countByActiveTrueAndClientId`). |
| «Vencimientos próximos», «Vencen en 30 días» | `UpcomingEventQueryService.endsWithin30Days(filter)` | Client: `ofClient` (exists). Status or role: only person rows (`employeeId` not null) whose employee has that status / role, by a subquery on `Employee`; contract ends left out. |

The JPQL takes optional named parameters, for example:

```sql
WHERE r.statusCode <> :terminatedStatus
  AND (:clientId IS NULL OR r.clientId = :clientId)
  AND (:status IS NULL OR r.statusCode = :status)
  AND (:clientRoleId IS NULL OR r.clientRoleId = :clientRoleId)
  AND (:withoutClientRole = false OR r.clientRoleId IS NULL)
```

- `ResourceCountFilter.NONE` gives the numbers of today (CA-06); the existing tests keep passing with it.
- No cache, one read-only transaction, as before.

## Decision 3 — The filters are validated as in Recursos

- `status` must be a code of the catalog (`CatalogService.findStatusId`), else 400 `VALIDATION_FAILED`
  on `status` (`validation.dashboard.status.UNKNOWN_VALUE`, new message).
- `clientRoleId` with `withoutClientRole=true`: 400 on `withoutClientRole`
  (`validation.dashboard.withoutClientRole.CONFLICTING_VALUES`, new message).
- An id that does not exist is not an error: nobody matches, so every number is 0 (CA-07).

## Contract

### 1. Recursos search — `GET /api/v1/planner/resources`

New or changed parameters; the rest and the response as in SCRUM-85.

| Parameter | Type | Meaning |
|-----------|------|---------|
| `clientRoleId` | `long`, repeatable | Only these roles in the client (any of them). |
| `withoutClientRole` | `boolean` | `true`: only people without a role in the client. |

### 2. Summary — `GET /api/v1/insights/dashboard/summary`

| Parameter | Type | Meaning |
|-----------|------|---------|
| `clientId` | `long` | Only the people of this client (on its projects). |
| `status` | `string` | Only people with this status: `ACTIVO`, `LICENCIA` or `BAJA`. |
| `clientRoleId` | `long` | Only people with this role in the client. |
| `withoutClientRole` | `boolean` | `true`: only people without a role in the client. |

The response is the same as today (SCRUM-260 and SCRUM-110), counted over the people that match. Without parameters, the
same numbers as today.

**Errors** (ProblemDetails)

| Status | Code | When |
|--------|------|------|
| 400 | `VALIDATION_FAILED` | Unknown `status`, or `clientRoleId` with `withoutClientRole=true` (detail in `errors`). |
| 401 | `UNAUTHORIZED` | No token or an invalid one. |
| 403 | `FORBIDDEN` | Any role but Operations administrator. |
| 500 | `INTERNAL_ERROR` | Unexpected failure. |

## Security

No change: the search is open to every role (SCRUM-85) and `insights` only to the Operations
administrator (SCRUM-256).

## Classes

| Module / package | Class | Change |
|------------------|-------|--------|
| `planner/web` | `ResourceSearchController` | `clientRoleId` as a list, `withoutClientRole`, OpenAPI. |
| `planner/dto/request` | `ResourceSearchCriteria` | `List<Long> clientRoleIds`, `Boolean withoutClientRole`. |
| `planner/dto/request` | `ResourceCountFilter` | New record. |
| `planner/service` | `ResourceSearchService` | The two filters and the conflict check. |
| `planner/service` | `ResourceQueryService`, `ProjectQueryService`, `UpcomingEventQueryService` | The filter on every count of the Tablero. |
| `planner/persistence/query` | `RosterEntrySpecifications`, `UpcomingEventSpecifications` | `isNull`; `ofEmployeeStatus`, `ofEmployeeRole`, `withoutEmployeeRole`, `ofPeople`. |
| `planner/persistence/repository` | `RosterEntryRepository`, `ResourceStatusRepository`, `GenderRepository`, `EmployeeRepository`, `ProjectRepository` | Optional parameters in the queries; `countByActiveTrueAndClientId`. |
| `insights/web` | `DashboardController` | The four parameters, OpenAPI, 400. |
| `insights/service` | `DashboardService` | Validates and passes the filter. |
| `resources` | `messages.properties` | Three messages of Decisions 1 and 3. |

## Tests

| Test | What |
|------|------|
| `ResourceSearchServiceTest` / search integration test | Several roles, «No especificado», the conflict 400. |
| `RosterEntryRepositoryTest`, `CompositionCountTest`, `CurrentResourceCountTest`, the gender count test | Each count with each filter, and `NONE` giving today's numbers. |
| `UpcomingEventSpecificationsTest` | The status and role filters keep only person rows. |
| `DashboardServiceTest` | The filter reaches every planner call; the 400s. |
| `DashboardControllerTest` | With a client filter every figure shrinks to that client; CA-03: a filtered role bar equals the total of the Recursos search with the drill-down parameters; 400s. |

## Outside the repository

Nothing in Keycloak or Railway. The frontend (SCRUM-263) sends the filters and builds the drill-down
parameters of Decision 1.
