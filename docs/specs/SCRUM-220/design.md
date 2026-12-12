# SCRUM-220 — Design

How the backend registers a departure from the resource detail, described in [spec.md](spec.md).

> **Contract.** Shared with the frontend from day one. The route, the request and response bodies and the
> error codes below are the contract.

## Overview

One new request in the `planner` module. Only the Operations administrator; every other role gets 403.

| Request | What it does |
|---------|--------------|
| `POST /api/v1/planner/resources/{id}/termination` | Puts one resource on Baja with its termination date and reason, and takes them out of their project (CA-01 to CA-03). |

No migration: `employee.status_id`, `termination_date` and `termination_reason_id` already exist (V2), and
"Editar recurso" already writes them.

## Decision 1 — A sub-resource action, `POST .../{id}/termination`

**Options considered**

- **A. Reuse `PUT /resources/{id}`.** It already handles Baja, but it needs the whole record: the detail
  would have to load and send every field to change three. It also lets any status be set, and the spec
  asks for an operation that only goes to Baja.
- **B. `PATCH /resources/{id}` with `{ "status": "BAJA", ... }`.** A generic partial update invites other
  fields and status changes in the same body, which the operation must then reject one by one.
- **C. `POST /resources/{id}/termination` (chosen).** A named action, like
  `POST /projects/{id}/deactivation` (HU-14): the route says what it does, the body carries only what the
  action needs, and the security rule matches one path.

## Decision 2 — Same rules and same write as "Editar recurso"

So that both ways give the same record (spec, "Agreed details"):

- **Validation** reuses `ResourceRequestValidator`: a new public method
  `validateTermination(TerminateResourceCommand, LocalDate hireDate)` requires the `version` and runs the
  existing private `checkTermination` on a `TerminationRequest` built from the command (required date and
  reason, date not before the hire date, active reason of `TERMINATION_REASONS`: unknown → `UNKNOWN_ID`,
  inactive, as "Cambio de rol" is → `NOT_SPECIFIED_VALUE`). It returns the id of the Baja status. Every
  problem comes back together in one `400`.
- **The write** reuses `ResourceFields`: status = Baja, the termination date and reason, and
  `leaveProject` (project, NPD lead, role in the client, laptop, client contact and project end date
  cleared, BD-08). A person Sin proyecto only changes status and termination.
- **The person's collaborators are not touched.** Their `leader_id` still points to the person, as after an
  edit to Baja (spec decision).

## Decision 3 — In `ResourceUpdateService`, not a new service

The departure is an edit of the resource limited to three fields. Adding a `terminate` method to
`ResourceUpdateService` reuses, without copying, its version check, its optimistic-lock save
(`save`), the `409` body (`concurrentModification`) and the audit and response steps. A separate
`ResourceTerminationService` would have to duplicate those private helpers or move them to a shared class
in the same PR (a refactor unrelated to the task).

Flow of `terminate(TerminateResourceCommand command)`, in one `@Transactional`:

1. Load with `findDetailedById`; missing → `404 NOT_FOUND`.
2. `version` sent ≠ current → `409 CONCURRENT_MODIFICATION` (same body as the edit). Checked first: a
   person put on Baja by someone else meanwhile reports the concurrent change, not a field error.
3. Already on Baja → `409 RESOURCE_TERMINATED` (Decision 4).
4. `validator.validateTermination(...)` → `400 VALIDATION_FAILED` with every problem.
5. Snapshot `mapper.auditValues`, write the fields (Decision 2), `save`, `refresh`.
6. `audit.recordChanges(...)` with the actor, then return `mapper.toResponse(...)` like the edit.

## Decision 4 — "Already on Baja" is a `409`, not a `400`

The body is valid; what makes it fail is the current state of the resource. That is a conflict, as
`PROJECT_HAS_TEAM` and `PROJECT_INACTIVE` are. It is not answered `200` without changes (as an already
inactive project is in HU-14) because a second departure with another date or reason would silently be
lost: the spec asks to reject it.

New `ErrorCode.RESOURCE_TERMINATED(HttpStatus.CONFLICT)`, with `messages.properties`:

```properties
error.RESOURCE_TERMINATED.title=El recurso ya está de Baja
error.RESOURCE_TERMINATED.detail=Este recurso ya está de Baja. Para cambiar su desvinculación, edita el recurso.
```

## Contract

### `POST /api/v1/planner/resources/{id}/termination`

```json
{
  "version": 7,
  "termination": { "date": "2026-11-28", "reasonId": 2 }
}
```

| Field | Rules |
|-------|-------|
| `version` | Required. The one `GET /api/v1/planner/resources/{id}` returned. |
| `termination.date` | Required. Not before the resource's `hireDate`. |
| `termination.reasonId` | Required. Active value of `GET /api/v1/planner/catalogs/termination-reasons`. |

`termination` is the existing `TerminationRequest`, so the field names of the errors are the ones the
edit form already shows (`termination.date`, `termination.reasonId`). New DTOs: `TerminateResourceRequest
(Integer version, TerminationRequest termination)` and `TerminateResourceCommand(long id, Integer version,
LocalDate terminationDate, Short reasonId, String actor)`. The command carries plain values, not the
request record, like `ProjectActivationCommand`: the service does not depend on the shape of the JSON.

Answer `200`: the same `ResourceResponse` as `GET`/`PUT /resources/{id}`, with `status` Baja, the
`termination` filled, no project and the new `version`, so the detail can redraw itself without another
read.

Errors (ProblemDetails):

| Status | `code` | When |
|--------|--------|------|
| 400 | `VALIDATION_FAILED` | `version` missing (`REQUIRED`); `termination.date` / `termination.reasonId` missing (`REQUIRED`); `termination.date` before the hire date (`DATE_BEFORE_HIRE`); `termination.reasonId` unknown (`UNKNOWN_ID`) or inactive, "Cambio de rol" included (`NOT_SPECIFIED_VALUE`). All in `errors`. |
| 401 | `UNAUTHORIZED` | No token or invalid token. |
| 403 | `FORBIDDEN` | The role is not Operations administrator. |
| 404 | `NOT_FOUND` | The resource does not exist. |
| 409 | `CONCURRENT_MODIFICATION` | Someone saved the resource after it was read; with `currentVersion`, `updatedBy`, `updatedAt`, `updatedFields`. |
| 409 | `RESOURCE_TERMINATED` | The resource is already on Baja. |
| 503 | `SERVICE_UNAVAILABLE` | The database did not answer; nothing was saved. |

## Security

`SecurityConfig` adds `POST /api/*/planner/resources/*/termination` to the Operations administrator
rules, next to the other `POST` of the planner. Without it, the final `anyRequest().hasAnyRole(...)` rule
would let every role in.

## Audit

The same per-field rows as "Editar recurso" (`AuditService.recordChanges`, entity
`ResourceQueryService.AUDIT_ENTITY`, action `UPDATE`): `status`, `termination.date`,
`termination.reason` and, when the person had a project, `assignment.project` and the other cleared
fields. So the history shows a departure the same way whichever screen registered it, and the `409` of a
later edit lists these fields in `updatedFields`.

## Tests

- `ResourceUpdateServiceTest` (unit): Activo → Baja and Licencia → Baja write the status, the termination
  and clear the project; a person Sin proyecto; already on Baja → `RESOURCE_TERMINATED`; stale version →
  `CONCURRENT_MODIFICATION` before the Baja check; validation errors stop the write; audit called with the
  actor.
- `ResourceRequestValidatorTest`: `validateTermination` with missing fields, a date before the hire date,
  an unknown or inactive reason and "Cambio de rol".
- Controller / security (`@SpringBootTest` with `TestcontainersConfiguration`, random port): `200` for the
  Operations administrator, `403` for another role, `401` without token, and the ProblemDetails of `400`,
  `404` and `409`.

## Changes outside the repository

None (no Keycloak, Railway or environment variable changes).
