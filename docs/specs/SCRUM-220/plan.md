# SCRUM-220 — PR plan

PRs in merge order, each under 400 changed lines with its own tests. What and why: [spec.md](spec.md).
How: [design.md](design.md).

| # | Branch | Depends on | Estimate | Status |
|---|--------|------------|----------|--------|
| 0 | `docs/SCRUM-220-termination-spec` | — | 277 lines | Merged ([#121](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/121)) |
| 1 | `feature/SCRUM-220-termination-service` | PR 0 | 367 lines | Merged ([#122](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/122)) |
| 2 | `feature/SCRUM-220-termination-endpoint` | PR 1 | 290 lines | Pending |

The frontend works against the contract of `design.md` until PR 2 is merged.

Service and endpoint together come to about 560 lines (most of them tests), so they are split in two, as
in SCRUM-127.

## 0. Spec, design and plan — docs

This folder.

## 1. Termination service — part 1 of 2

Design: Decision 2, Decision 3, Decision 4 and "Audit". No endpoint yet.

- `ResourceRequestValidator.validateTermination(TerminateResourceCommand, LocalDate hireDate)`: requires the
  version, runs the existing `checkTermination` and returns the id of the Baja status; every problem in one
  `ValidationException`.
- `ResourceUpdateService.terminate(TerminateResourceCommand)`: 404, version check (409
  `CONCURRENT_MODIFICATION`), already on Baja (409 `RESOURCE_TERMINATED`), validation, status and
  termination written, `ResourceFields.leaveProject`, save, refresh, audit with the actor, response.
  The save, audit and response steps of `update` move to a private `saveAndAudit` that both use.
- `TerminateResourceCommand` record.
- `ErrorCode.RESOURCE_TERMINATED` (409) and its Spanish `title` and `detail` in `messages.properties`.
- Tests:
  - `ResourceUpdateServiceTest` (unit, mocks): Activo → Baja and Licencia → Baja clear the project, a
    person Sin proyecto, already on Baja, stale version reported before the Baja check, a validation error
    writes nothing, the audit gets the actor.
  - A validator unit test for `validateTermination`: missing date and reason, date before the hire date,
    unknown reason, inactive reason ("Cambio de rol").

## 2. Termination endpoint — part 2 of 2

Design: contract, "Security".

- `POST /api/v1/planner/resources/{id}/termination` in `ResourceController`, with its full OpenAPI
  description (summary, body, `200` and the `400`, `401`, `403`, `404`, `409` and `503` in ProblemDetails).
- `TerminateResourceRequest` record (`version`, `termination`).
- `SecurityConfig`: the route only for the Operations administrator.
- Tests (`@SpringBootTest` with `TestcontainersConfiguration`, random port), new
  `ResourceTerminationControllerTest`:
  - `200` from Activo with a project: Baja, termination saved, project fields cleared, new `version`,
    audit rows; the person's collaborators keep them as lead.
  - `400` with the errors of `termination.date` / `termination.reasonId` / `version`.
  - `409 RESOURCE_TERMINATED` and `409 CONCURRENT_MODIFICATION`; `404`; `403` for the other roles; `401`.
