# SCRUM-242 — Design

How the API registers, marks and counts NPD leads, as described in [spec.md](spec.md).

## Overview

```
Register NPD lead  -> POST /api/v1/planner/resources/npd-leads -> NpdLeadRegistrationService
                      -> ResourceRequestValidator.validateNew + ResourceRegistrationService (mark set)
Read / edit        -> GET, PUT /api/v1/planner/resources/{id}: npdLead, collaborators,
                      assignment.leaderNpdLead; UpdateResourceRequest.npdLead
Lead check         -> ResourceRequestValidator, MemberAssignmentValidator: NOT_NPD_LEADER always
"Sin proyecto"     -> V15 (resource_v.is_npd_lead), RosterGroupTotals, AssignmentCandidateService,
                      EmployeeRepository.countWithoutProject
Usuarios           -> UserEditService: no change to npd-leader, unlink on leaving the role
```

Nothing changes outside the repository (Keycloak, Railway) and there is no new setting or environment
variable. Every response change is additive, so the current frontend keeps working until SCRUM-248.

## Decision 1 — A dedicated endpoint to register an NPD lead

**Options considered**

- **A. `POST /api/v1/planner/resources` with a flag `npdLead = true`.** One endpoint, but its request
  requires `onProbation` and accepts a project, lead, termination and every optional field, which the
  spec says are not asked for (CA-18). The validator would need a second mode for the same body.
- **B. `POST /api/v1/planner/resources/npd-leads` with its own body (chosen).** The body has exactly the
  fields of the mockup, so OpenAPI documents CA-18 by itself, and the route sits next to
  `GET /npd-leads` (the selector), which lists what it creates.

```java
public record RegisterNpdLeadRequest(String employeeNumber, String name, String email, Short genderId,
        Long positionId, Short workModeId, LocalDate hireDate, String status) { }
```

Jakarta constraints as in `RegisterResourceRequest` (`@NotBlank` number and name, `@Email` email,
`@NotNull` gender, position, work mode and hire date, `@NotBlank` status). Response: **201** with the
`ResourceResponse` of the new record (`npdLead = true`, decision 3), as `POST /resources` does, and
`Location: /api/v1/planner/resources/{id}`. Only Operations administrators (same security as
`POST /resources`).

### The service

New `planner/service/NpdLeadRegistrationService.register(RegisterNpdLeadCommand)`, `@Transactional`:

1. **Existing person (CA-19)**, checked first: the form is about someone who may already exist, and in
   that case its other fields are not saved anyway. Looks up `EmployeeRepository.findFirstByCodeIgnoreCase`
   (number stripped, if not blank), then `findFirstByEmailIgnoreCase` (if not blank). If found →
   409 `NPD_LEAD_EMPLOYEE_EXISTS` (decision 2).
2. **Fields (CA-18):** builds a `RegisterResourceRequest` with `onProbation = false` and every field that
   is not asked for as `null` (project, lead, job title, level, UEN, talent review, termination), and
   calls `ResourceRegistrationService.register`. That reuses the validator (catalogs, "No especificado",
   status), the unique-number race (`EMPLOYEE_NUMBER_TAKEN`), the refresh and the audit of the creation.
   **Estado Baja** is rejected before, as `UNKNOWN_VALUE` on `status`, together with the other field
   errors (the same rule `NpdLeadEmployeeService.toResource` applies today).
3. **The mark:** `ResourceRegistrationService.register` gets an overload with a `boolean npdLead` that
   sets `Employee.setNpdLead(true)` **before** the insert, so the audited initial values include the mark
   (CA-20) in one `INSERT`, and the response returns it. The current `register(command)` calls it with
   `false`.

No user, Keycloak account or email: the service does not depend on `access` (CA-17).

## Decision 2 — One 409 for an existing person, with the reason

`ErrorCode.NPD_LEAD_EMPLOYEE_EXISTS` (409), ProblemDetails with properties:

| Property | Value |
|----------|-------|
| `existingResourceId`, `existingResourceName` | Who it is (same names as `EMPLOYEE_NUMBER_TAKEN`), for "Ver su registro". |
| `matchedBy` | `EMPLOYEE_NUMBER` or `EMAIL`. |
| `reason` | `ALREADY_NPD_LEAD`, `NOT_NPD_LEAD` or `TERMINATED`. |

`TERMINATED` wins over the mark (an NPD lead on Baja is `TERMINATED`): the frontend shows it as an error
and not as the modal. The detail comes from `error.NPD_LEAD_EMPLOYEE_EXISTS.<reason>` in
`messages.properties`:

```
NPD_LEAD_EMPLOYEE_EXISTS.ALREADY_NPD_LEAD={0} ya está registrado como líder NPD.
NPD_LEAD_EMPLOYEE_EXISTS.NOT_NPD_LEAD={0} ya tiene un registro de empleado. Ábrelo para marcarlo como líder NPD.
NPD_LEAD_EMPLOYEE_EXISTS.TERMINATED={0} está de Baja: no se puede registrar como líder NPD.
```

(the exact keys follow the pattern of the existing `ErrorCode` messages).

**Why not reuse `EMPLOYEE_NUMBER_TAKEN` / `EMAIL_TAKEN`:** they do not say whether the person is a lead
or on Baja, and the email one is a field error, not a modal.

## Decision 3 — The mark in the resource: read, write and audit

### Read (CA-11, CA-12, CA-13)

`ResourceResponse` gets two fields, and `AssignmentResponse` one:

| Field | Meaning |
|-------|---------|
| `npdLead` (boolean) | `employee.is_npd_lead`. |
| `collaborators` (long) | Employees whose lead is this one, Baja excluded (the people to reassign). `0` for a non-lead. |
| `assignment.leaderNpdLead` (boolean) | Whether the saved lead is still marked: `false` makes the form highlight "Líder NPD" when it opens (CA-11). |

`collaborators` needs a query: `EmployeeRepository.countByLeaderIdAndStatus_CodeNot(id, "BAJA")`.
`ResourceMapper.toResponse` gets it as a parameter from its three callers (`ResourceQueryService.get`,
registration, update), which already load the situation the same way. The audit path
(`auditValues(Employee)`) passes `0`: it does not audit the count.

### Write (CA-12)

`UpdateResourceRequest.npdLead` (`Boolean`): `null` keeps the saved mark, so the frontend that does not
send it yet does not unmark anyone. `ResourceUpdateService.update` sets it after `ResourceFields.copy`
(which still never touches the mark, SCRUM-241 decision 4).

Rule in `ResourceRequestValidator.validateUpdate`: **marking** (saved `false`, request `true`) an employee
whose status in the request is Baja → field error `npdLead`, new `FieldErrorCode.TERMINATED_NPD_LEAD`
(`"Una persona de Baja no se puede marcar como líder NPD."`). A lead already marked who goes to Baja
keeps the mark (SCRUM-241 CA-07). The method gets the saved mark from the caller, as it already gets the
saved lead and reason. `"npdLead"` is added to `FORM_ORDER` after `status`.

Unmarking does not touch the collaborators: they keep the lead until they are edited (decision 4).

### Audit (CA-12, CA-20)

`ResourceMapper.auditValues` adds `npdLead` = `audit.value.yes` **only when marked**, following "fields
without a value are left out". So the creation of an NPD lead records the mark, a normal resource records
nothing new, and marking or unmarking records `npdLead: — → Sí` or `Sí → —`. Its label in the history is
`audit.field.npdLead=Líder NPD` (same pattern as the other fields).

## Decision 4 — A lead who is not marked is always rejected (CA-11)

SCRUM-241 decision 6 accepted a lead that is not an NPD lead when it does not change. Now:

| Case | Code |
|------|------|
| The lead is the resource itself | `SELF_LEADER` |
| No employee with that id | `UNKNOWN_ID` |
| The lead is on Baja | `INACTIVE_LEADER` |
| Not marked as NPD lead | `NOT_NPD_LEADER` (**always**) |

- `ResourceRequestValidator.checkLeader` drops the `leaderChanges` argument, and `validateUpdate` no longer
  needs `currentLeaderId`.
- `MemberAssignmentValidator.leader` ("Agregar colaboradores", HU-08) drops the same exception
  (`!leaderId.equals(employee.getLeaderId())`), so both forms agree.
- A record on Baja is not checked: its project and lead are ignored on Baja, as today.
- The Javadoc of `validateUpdate` and the OpenAPI of `PUT /resources/{id}` say the lead must be marked even
  when it does not change.

## Decision 5 — NPD leads without project have the situation `LIDER_NPD`

As the spec decided, an NPD lead without project is not "Sin proyecto" anywhere.

**Options considered**

- **A. Keep `SIN_PROYECTO` and only change the counts.** Dropped: the "Sin proyecto" group would list rows
  its total does not count, and the situation filter and the KPI would disagree.
- **B. A situation of their own, calculated by the view (chosen).** One rule in `resource_v`, and every
  reader of the situation (record, roster, filter, export, candidates) agrees with it.

### V15: `resource_v`

`CREATE OR REPLACE VIEW` with the V7 columns in their order; two `CASE` expressions change and one column is
appended:

| Column | Change |
|--------|--------|
| `assignment_situation` | `project_id IS NULL AND is_npd_lead` → `LIDER_NPD`, before `SIN_PROYECTO`. |
| `roster_group` | `3` for the same rows: their own group, after the projects (2). |
| `is_npd_lead` | New, last: the mark, for the "Líder NPD" tag of any row (`RosterEntry.npdLead`). |

No view depends on `resource_v`. `messages.properties`: `resource.situation.LIDER_NPD=Líder NPD`.

### Readers

| Reader | Change |
|--------|--------|
| Roster (`GET /resources/search`) | `SITUATIONS` accepts `LIDER_NPD`. Groups are keyed by `RosterGroup(rosterGroup, projectId)` instead of the project id, so the two groups without project are apart; `RosterGroupTotals.countByGroup` groups by both. New group type `NPD_LEAD`. Row `npdLead`. |
| KPI "Colaboradores sin proyecto" (`GET /projects/kpis`) | `EmployeeRepository.countWithoutProject` adds `AND e.isNpdLead = false`. |
| "Agregar colaboradores" | `RosterEntrySpecifications.withoutProject()` and `withoutProjectFirst()` add `npdLead = false`: NPD leads are counted and ordered with the people who already have a project. |

## Decision 6 — Usuarios no longer creates or links NPD leads

### Edit user (CA-U1, CA-U2, CA-U3)

In `UserEditService`:

- **Changing to `npd-leader`** (the user has another role) → field error `role` `ROLE_NOT_ASSIGNABLE`, the
  same code "Crear usuario" already gives (SCRUM-241). Checked with the other field errors, before
  Keycloak, so nothing changes. Keeping `npd-leader` (an existing NPD lead user being renamed) is valid.
- **Leaving `npd-leader`**: `user.setEmployeeId(null)`; the employee record is not touched (no Baja, mark
  kept). The audit of the user records `employeeId: <id> → —`.
- **Renaming** a user who keeps `npd-leader` with a linked record still renames the record
  (`NpdLeadEmployeeService.rename`, HU-11 CA-04). Leaving the role and renaming at once only renames the
  user: the record no longer belongs to them.
- The rule `NPD_LEAD_WITHOUT_EMPLOYEE` (SCRUM-53 CA-13) is removed.

`UpdateUserRequest` loses `employee` and `linkEmployeeId`. A frontend that still sends them is not
rejected: Spring Boot's Jackson ignores unknown properties (checked by a test).

### Code that goes away

| Removed | Why |
|---------|-----|
| `NpdLeadEmployeeService.register`, `problemsOf`, `findLinkCandidate`, `link`, `notLinkable`, `leaveRole`, `returnToRole` and their constants | Only the user edit called them. `summaries` and `rename` stay (user list and CA-U3). |
| `NewNpdLeadCommand`, `NpdLeadEmployeeRequest`, `NpdLeadCandidate` | Their only users go. |
| `ErrorCode.NPD_LEAD_WITHOUT_EMPLOYEE`, `EXISTING_NPD_LEAD_EMPLOYEE`, `EMPLOYEE_NOT_LINKABLE` and messages (`employee.notLinkable.*`) | No longer thrown. |
| `FieldErrorCode.ROLE_CHANGE_TERMINATION` and its message | CA-U4. |

### Baja by "Cambio de rol" in Recursos (CA-U4)

`ResourceRequestValidator.validate` drops the branch that rejected Activo/Licencia for a record whose saved
reason is `CAMBIO_DE_ROL`. It keeps accepting that inactive reason while the record stays on Baja
(`keepsRoleChange`), so an untouched record can still be saved. The reason stays inactive: it is never
offered and cannot be chosen. V12's reason and the existing Bajas are not migrated.

## Endpoints

New: `POST /api/v1/planner/resources/npd-leads` (201, 400 `VALIDATION_FAILED`, 409
`NPD_LEAD_EMPLOYEE_EXISTS` / `EMPLOYEE_NUMBER_TAKEN`, 401, 403). Changed, as described above: `GET`, `PUT`
and `POST /resources`, the roster search, the assignment candidates and members of a project, the project
KPIs and `PUT /access/users/{id}`.

## Data model

| Object | Change |
|--------|--------|
| `resource_v` | `is_npd_lead` appended (V15). |

No table changes. `docs/database/` adds the view column.

## Error codes

| Code | Where | When |
|------|-------|------|
| `NPD_LEAD_EMPLOYEE_EXISTS` (new, 409) | `POST /resources/npd-leads` | Number or email of an existing employee; `reason` says which case. |
| `TERMINATED_NPD_LEAD` (new field code) | `npdLead`, `PUT /resources/{id}` | Marking someone on Baja. |
| `NOT_NPD_LEADER` (changed) | `assignment.leaderId`, `leaderId` | Lead not marked, even if unchanged. |
| `ROLE_NOT_ASSIGNABLE` (wider) | `role`, `PUT /access/users/{id}` | Change to `npd-leader`. |
| `NPD_LEAD_WITHOUT_EMPLOYEE`, `EXISTING_NPD_LEAD_EMPLOYEE`, `EMPLOYEE_NOT_LINKABLE`, `ROLE_CHANGE_TERMINATION` | — | Removed. |

## Tests

| Test | What |
|------|------|
| `NpdLeadControllerTest` (new, Testcontainers) | 201 with the mark, no project, no lead, not on probation, audit with `npdLead`; listed at once by `GET /npd-leads`; 400 with every missing field and with Baja; 409 for each `reason` by number and by email; 403 for other roles. No call to Keycloak (no `access` bean involved). |
| `ResourceControllerTest` / `ResourceUpdateControllerTest` | Read `npdLead`, `collaborators`, `leaderNpdLead`; mark and unmark with audit; `npdLead = null` keeps it; marking on Baja → `TERMINATED_NPD_LEAD`; unchanged unmarked lead → `NOT_NPD_LEADER`; Activo again after "Cambio de rol". |
| `ProjectMembershipControllerTest` | Unchanged unmarked lead → `NOT_NPD_LEADER`; candidates `withoutProject` without leads. |
| `ResourceSearchControllerTest`, `ProjectControllerTest` (KPIs) | Group total and KPI without NPD leads; the lead's row is still listed with `npdLead = true`. |
| `UserEditServiceTest`, `UserControllerTest` | Change to `npd-leader` → 400, Keycloak not called; leaving the role unlinks and keeps status and mark; renaming a kept NPD lead renames the record; old body with `employee` accepted. The removed cases are deleted. |

Coverage of the new code ≥ 80% (Sonar gate).

## Rollout

- **Developers:** pull `develop` and start the API; V15 only replaces the view.
- **Production:** V15 runs with the release. Existing NPD lead users keep working (CA-U3); whether to
  delete them is a manual decision.
- **Frontend (SCRUM-248):** the backend is compatible with today's frontend at every PR. The frontend
  adopts `POST /npd-leads`, `npdLead`, `collaborators`, `leaderNpdLead` and the row tag, and removes the
  NPD Lead role change from Usuarios.
