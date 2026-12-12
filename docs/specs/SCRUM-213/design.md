# SCRUM-213 — Design

How the backend extends an expired end date from the resource detail, described in [spec.md](spec.md).

> **Contract.** Shared with the frontend from day one. The route, the request and response bodies and the
> error codes below are the contract.

## Overview

One new request in the `planner` module. Only the Operations administrator; every other role gets 403.

| Request | What it does |
|---------|--------------|
| `POST /api/v1/planner/resources/{id}/end-date-extension` | Replaces the project end date of a person Pendiente de confirmación with a new date or "Indefinido" (CA-01). |

No migration: `employee.project_end_date` already exists (V2, `NULL` = INDEFINIDO), "Editar recurso"
already writes it, and `resource_v` already derives the situation from it.

## Decision 1 — A sub-resource action, `POST .../{id}/end-date-extension`

Same reasons as `POST .../{id}/termination` (SCRUM-220, Decision 1):

- **A. Reuse `PUT /resources/{id}`.** It needs the whole record to change one field, and it does not
  check that the person is Pendiente de confirmación.
- **B. `PATCH /resources/{id}`.** A generic partial update invites other fields in the same body.
- **C. `POST /resources/{id}/end-date-extension` (chosen).** A named action, like `/termination` and
  `/projects/{id}/deactivation`: the route says what it does, the body carries only the new date, and the
  security rule matches one path. It is a `POST` because it is an action on the resource, not a
  replacement of a sub-resource that could be read back with `GET`.

## Decision 2 — "Pendiente de confirmación" is read from `resource_v`

The service must reject anyone who is not Pendiente de confirmación (spec, CA-01). Two ways to know it:

- **A. Recompute it in Java** (`status ≠ BAJA`, project set, `projectEndDate` before `LocalDate.now(clock)`).
  A second copy of the rule that the view already has, which could drift from it.
- **B. Ask `resource_v` (chosen)** with `ResourceQueryService.isPendingConfirmation(id)`, a derived
  `existsByEmployeeIdAndSituation` of `ResourceSituationRepository`: the same `assignment_situation` the
  detail showed as the badge and the warning. One rule, in one place.

  It is an `exists` query and not `situationOf(id)` because `findById` keeps the row in the persistence
  context: the `situationOf` of the response, in the same transaction, would return that copy from before
  the write and still say `PENDIENTE_CONFIRMACION` (found by the integration test of PR 2).

Anything other than `PENDIENTE_CONFIRMACION` (`ASIGNADO`, `SIN_PROYECTO`) is a `409` (Decision 4).

The view does not look at the status: it gives `PENDIENTE_CONFIRMACION` to anyone with a project and a
past end date. Baja clears the project (BD-08), but a record imported from the Excel may still keep one, so
the service also rejects a person on Baja explicitly, with the same `409`, as the spec asks.

## Decision 3 — Same date rule as "Editar recurso", in `ResourceRequestValidator`

So both ways accept the same dates (spec, CA-01):

- The three checks of the end date in `checkAssignment` move to a private
  `checkEndDate(String field, LocalDate endDate, boolean indefinite, List<FieldProblem> problems)`:
  date and "Indefinido" together → `CONFLICTING_VALUES`; neither → `REQUIRED`; date before today
  (`LocalDate.now(clock)`) → `DATE_IN_PAST`. `checkAssignment` calls it with `assignment.endDate`; the
  behaviour of "Editar recurso" does not change.
- New public `validateExtension(ExtendEndDateCommand command)`: `version` missing → `REQUIRED`, then
  `checkEndDate("endDate", ...)`. Every problem in one `ValidationException` (scope `resource`).

The field is `endDate`, as in the body. Its messages are new keys with the same texts as
`assignment.endDate`:

```properties
validation.resource.endDate.REQUIRED=Indica la fecha final o marca indefinido.
validation.resource.endDate.DATE_IN_PAST=Ya pasó. Usa una fecha futura o marca indefinido.
validation.resource.endDate.CONFLICTING_VALUES=Indica la fecha final o marca indefinido, no ambos.
```

The project's client contract end is not compared, as in "Editar recurso" (spec, "Agreed details").

## Decision 4 — "Not Pendiente de confirmación" is a `409`

The body is valid; what makes it fail is the current state of the person, as with `RESOURCE_TERMINATED`.
New `ErrorCode.NOT_PENDING_CONFIRMATION(HttpStatus.CONFLICT)`:

```properties
error.NOT_PENDING_CONFIRMATION.title=La fecha final no está vencida
error.NOT_PENDING_CONFIRMATION.detail=Este recurso no está pendiente de confirmación. Para cambiar su fecha final, edita el recurso.
```

It also covers the second of two administrators extending the same person: if they read the same
`version`, the first save changes it and the second gets `CONCURRENT_MODIFICATION`; if the second read
after the first save, the person is already Asignado and gets this `409`.

## Decision 5 — In `ResourceUpdateService`, next to `terminate`

Like the departure (SCRUM-220, Decision 3), the extension is an edit limited to one field. A new
`extendEndDate` method reuses the version check, `concurrentModification`, `save` and `saveAndAudit`
without copying them.

Flow of `extendEndDate(ExtendEndDateCommand command)`, in one `@Transactional`:

1. Load with `findDetailedById`; missing → `404 NOT_FOUND`.
2. `version` sent ≠ current → `409 CONCURRENT_MODIFICATION` (same body as the edit). Checked first, as in
   `terminate`: a person extended by someone else meanwhile reports the concurrent change.
3. On Baja, or `queries.isPendingConfirmation(id)` is false → `409 NOT_PENDING_CONFIRMATION`.
4. `validator.validateExtension(command)` → `400 VALIDATION_FAILED` with every problem.
5. Snapshot `mapper.auditValues`, `employee.setProjectEndDate(indefinite ? null : endDate)`.
6. `saveAndAudit(employee, before, actor)`: save, refresh, audit, response. The refresh and
   `situationOf` read after the write, so the response already says `ASIGNADO`.

## Contract

### `POST /api/v1/planner/resources/{id}/end-date-extension`

```json
{ "version": 7, "endDate": "2027-03-31", "indefinite": false }
```

```json
{ "version": 7, "indefinite": true }
```

| Field | Rules |
|-------|-------|
| `version` | Required. The one `GET /api/v1/planner/resources/{id}` returned. |
| `endDate` | Required unless `indefinite = true`; not with it. Not before today. |
| `indefinite` | `true` = "Indefinido" (no end date). `null` = `false`. |

New DTOs: `ExtendEndDateRequest(Integer version, LocalDate endDate, Boolean indefinite)` and
`ExtendEndDateCommand(long id, Integer version, LocalDate endDate, boolean indefinite, String actor)`.
As with `TerminateResourceCommand`, the command carries plain values.

Answer `200`: the same `ResourceResponse` as `GET`/`PUT /resources/{id}`, with `situation` `ASIGNADO`,
`assignment.endDate` (or `indefinite`), `assignment.daysToEndDate` and the new `version`.

Errors (ProblemDetails):

| Status | `code` | When |
|--------|--------|------|
| 400 | `VALIDATION_FAILED` | `version` missing (`REQUIRED`); `endDate` missing without `indefinite` (`REQUIRED`), with `indefinite` (`CONFLICTING_VALUES`) or before today (`DATE_IN_PAST`). All in `errors`. |
| 401 | `UNAUTHORIZED` | No token or invalid token. |
| 403 | `FORBIDDEN` | The role is not Operations administrator. |
| 404 | `NOT_FOUND` | The resource does not exist. |
| 409 | `CONCURRENT_MODIFICATION` | Someone saved the resource after it was read; with `currentVersion`, `updatedBy`, `updatedAt`, `updatedFields`. |
| 409 | `NOT_PENDING_CONFIRMATION` | The person is not Pendiente de confirmación: date not passed, Indefinido, Sin proyecto or Baja. |
| 503 | `SERVICE_UNAVAILABLE` | The database did not answer; nothing was saved. |

## Security

`SecurityConfig` adds `POST /api/*/planner/resources/*/end-date-extension` to the Operations administrator
`POST` rule, next to `/termination`. Without it, the final `anyRequest().hasAnyRole(...)` rule would let
every role in (CA-02).

## Audit

One `UPDATE` row through `AuditService.recordChanges`, field `assignment.endDate` ("Fecha final"), with
the old date and the new one, or `Indefinido`. The same row "Editar recurso" writes, so the history shows
the extension the same way whichever screen made it.

## Tests

- `ResourceUpdateServiceExtensionTest` (unit, Mockito): a date and Indefinido are written and audited;
  unknown resource → `404`; stale version → `CONCURRENT_MODIFICATION` before the situation check;
  `ASIGNADO`, `SIN_PROYECTO` or on Baja with a past date → `NOT_PENDING_CONFIRMATION`; validation errors
  stop the write.
- `ResourceRequestValidatorExtensionTest` (real Jakarta validator, fixed `Clock`): every field error at
  once; date and Indefinido together; yesterday rejected, today accepted.
- `ResourceExtensionControllerTest` (`@SpringBootTest`, Testcontainers, random port): `200` with
  `situation = ASIGNADO` and the audit row; the `400` errors; `409 NOT_PENDING_CONFIRMATION` for a date
  not passed yet; stale version; `403` for NPD lead, Customer Success and Guest; `401`; `404`.
- The existing `ResourceUpdateControllerTest` keeps covering `assignment.endDate` in "Editar recurso"
  after the `checkEndDate` extraction.

## Changes outside the repository

None (no Keycloak, Railway or environment variable changes).
