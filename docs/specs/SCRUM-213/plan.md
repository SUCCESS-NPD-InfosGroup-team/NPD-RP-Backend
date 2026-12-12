# SCRUM-213 — PR plan

PRs in merge order, each under 400 changed lines with its own tests. What and why: [spec.md](spec.md).
How: [design.md](design.md).

| # | Branch | Depends on | Estimate | Status |
|---|--------|------------|----------|--------|
| 0 | `docs/SCRUM-213-extend-end-date-spec` | — | 320 lines | Merged ([#124](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/124)) |
| 1 | `feature/SCRUM-213-extension-service` | PR 0 | 358 lines | Merged ([#125](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/125)) |
| 2 | `feature/SCRUM-213-extension-endpoint` | PR 1 | 333 lines | In review |

The frontend (SCRUM-227) works against the contract of `design.md` until PR 2 is merged.

Service and endpoint together come to about 610 lines (most of them tests), so they are split in two, as
in SCRUM-220.

## 0. Spec, design and plan — docs

This folder.

## 1. Extension service — part 1 of 2

Design: Decision 2, Decision 3, Decision 4, Decision 5 and "Audit". No endpoint yet.

- `ResourceRequestValidator`:
  - The end date checks of `checkAssignment` move to a private `checkEndDate(field, endDate, indefinite,
    problems)`; "Editar recurso" keeps the same behaviour.
  - New `validateExtension(ExtendEndDateCommand)`: requires the version and runs `checkEndDate("endDate",
    ...)`; every problem in one `ValidationException`.
- `ResourceUpdateService.extendEndDate(ExtendEndDateCommand)`: 404, version check (409
  `CONCURRENT_MODIFICATION`), on Baja or not `PENDIENTE_CONFIRMACION` in `resource_v` (409
  `NOT_PENDING_CONFIRMATION`), validation, `projectEndDate` written (`null` with Indefinido),
  `saveAndAudit` with the actor.
- `ExtendEndDateCommand` record.
- `ErrorCode.NOT_PENDING_CONFIRMATION` (409) and its Spanish `title` and `detail`, plus the three
  `validation.resource.endDate.*` messages, in `messages.properties`.
- Tests:
  - `ResourceUpdateServiceExtensionTest` (unit, mocks): a new date and Indefinido are written and audited
    with the actor; unknown resource; stale version reported before the situation check; `ASIGNADO`,
    `SIN_PROYECTO` and Baja rejected; a validation error writes nothing.
  - `ResourceRequestValidatorExtensionTest` (fixed `Clock`): missing version and date together, date and
    Indefinido together, yesterday rejected, today and Indefinido accepted.
  - The existing tests of "Editar recurso" cover `assignment.endDate` after the extraction.

## 2. Extension endpoint — part 2 of 2

Design: contract, "Security".

- `POST /api/v1/planner/resources/{id}/end-date-extension` in `ResourceController`, with its full
  OpenAPI description (summary, body, `200` and the `400`, `401`, `403`, `404`, `409` and `503` in
  ProblemDetails).
- `ExtendEndDateRequest` record (`version`, `endDate`, `indefinite`).
- Fix of PR 1 found by the integration test: the pending check uses
  `ResourceQueryService.isPendingConfirmation` (an `exists` query) instead of `situationOf`, so the
  response reads the new situation (design, Decision 2).
- `SecurityConfig`: the route only for the Operations administrator, next to `/termination`.
- Tests (`@SpringBootTest` with `TestcontainersConfiguration`, random port), new
  `ResourceExtensionControllerTest`:
  - `200` for a person whose end date passed: new date saved, `situation = ASIGNADO`, new `version`,
    the `assignment.endDate` audit row; the same with Indefinido.
  - `400` with the errors of `endDate` / `version`.
  - `409 NOT_PENDING_CONFIRMATION` for a date not passed yet, `409 CONCURRENT_MODIFICATION`; `404`;
    `403` for NPD lead, Customer Success and Guest; `401`.
