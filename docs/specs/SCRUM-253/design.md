# SCRUM-253 — Design

How the `planner` operations that save a person's role or level write the role-change entries of the
history, as described in [spec.md](spec.md).

## Overview

```
Planner operation (same transaction)                         History module
-----------------------------------                          ---------------------------------
ResourceRegistrationService.register  ---------------------> RoleHistoryService.recordInitialRole
ResourceUpdateService.update / terminate / extendEndDate  --> RoleHistoryService.recordRoleChange
                                      (hire date changed) --> RoleHistoryService.moveInitialRole
ProjectMembershipService.assign / remove  -----------------> RoleHistoryService.recordRoleChange
                                                                      |
                                                              HistoryEntryRepository (table history_entry, V18)
```

- **No new endpoint, no migration, no setting or environment variable.** `history_entry` (V18) already has
  every column of a role change. The requests, responses, routes and permissions of the operations above do
  not change, so the current frontend is not affected.
- The `planner` module reaches the history **only through one public service of `history`**, the way it
  already uses `AuditService`. The history module does not know `planner`: the planner gives it plain values.

## Decision 1 — How the history entry is written

**Options considered**

- **A. React to the change** (a JPA entity listener on `Employee`, or a Spring event). The planner code would
  not change. But the actor (who made the change) and the names of the client and project are not on the
  entity at that moment; an event published after the commit would break CA-05 (the role change could be
  saved and the entry not); and the project does not use domain events (AGENTS.md: data-centric design).
- **B. A trigger in the database** on `employee`. Atomic, but it hides business logic in SQL, does not know
  the actor and the repository rule is "no handwritten SQL in the code that serves users".
- **C. The planner services call a `history` service in the same transaction.** One explicit line in each
  operation; the actor and the names are at hand; if the call fails, the whole operation rolls back (CA-05).
  The same pattern as `AuditService`, which `planner` already calls this way.

**Decision: C.** The cost is that every new planner operation that saves a role must remember to call the
service. The three places that exist today are listed in decision 3; a test per place keeps them honest.

## Decision 2 — What is compared, and what the entry says

The planner gives the history service two small values, a `RoleSnapshot(role, level, client, project)`
(`history/dto/RoleSnapshot`, text for the names): how the person was **before** the save and how they are
**after** it. The service decides.

`RoleHistoryService.recordRoleChange(employeeId, before, after, actor)`:

1. **Held role.** The role and level the person held are the `new_role` and `new_level` of their **latest**
   role-change entry (highest id; it includes the initial role). If they have none (a record loaded by the
   Excel import, see the spec), they are the ones in `before`.
2. **New role.** `after.role()`, unless it is empty (no project): then the held role stays. The level is
   always `after.level()`.
3. **No change, no entry** (CA-03): if the new role and level equal the held ones, nothing is written and the
   method returns `false`.
4. Otherwise one `ROLE_CHANGE` entry (`initial_role = false`) is written:
   - `previous_role`, `previous_level`: the held ones; `new_role`, `new_level`: the new ones.
   - `client_name`, `project_name`: those of `after`, **empty if the person has no project** (spec, open
     question 2).
   - `event_date`: today in the business time zone (`Clock`, America/Bogota) (open question 4).
   - `created_by`: the actor, the same `preferred_username` used by the audit (`CurrentUser.username()`).

| Case | Held → new | Entry |
|------|-----------|-------|
| Edit: role "Junior Developer" → "Developer" on Banesco | role changes | Yes: previous "Junior Developer", new "Developer", client and project "Banesco" |
| Edit: level 1 → 2, same role | level changes | Yes: previous level 1, new level 2 |
| Edit: end date, status, lead, position (cargo), equipment | nothing | No |
| Edit or assign to another project, same role and level | nothing | No |
| Remove from project, or Baja | role empty, level equal | No (role held kept) |
| Edit with no project (or to Baja) and a new level | role kept, level differs | Yes, with client and project empty |
| Assigned again, to the role held before | equal to the latest entry | No |
| Assigned again, to another role | differs | Yes: previous = the role held before leaving |

**Why "the latest entry" and not "the record before the save".** Comparing with the record would make a
person who leaves a project and returns with the same role create two meaningless entries, and would lose the
real "previous role" when the person had no project in between (open question 3).

## Decision 3 — Where each planner operation calls it

| Operation | Call | When |
|-----------|------|------|
| `ResourceRegistrationService.register` (also used by the NPD lead registration) | `recordInitialRole` | After `audit.recordCreation`, with the saved employee |
| `ResourceUpdateService.saveAndAudit` (used by `update`, `terminate` and `extendEndDate`) | `recordRoleChange` | After the audit, only if the audit found changes; `moveInitialRole` too if the hire date changed |
| `ProjectMembershipService.writeAndAudit` (used by `assign` and `remove`) | `recordRoleChange` | After the audit of each person |

- The `before` snapshot is taken where the audit's `before` values are taken today, and the `after` snapshot
  from the employee **after** `employees.refresh(...)`, so the names of the client, project and role are the
  ones the database saved. `ResourceMapper.roleOf(Employee)` builds it (client from the project, project, role
  from the client role, level).
- `terminate`, `extendEndDate` and `remove` are covered without special code: they only empty the role, which
  decision 2 does not record. `NpdLeadEmployeeService.rename` does not touch role or level and is not hooked.
- `ResourceUpdateService` keeps the three values it needs from before the save (audit values, role snapshot
  and hire date) in a private record, so `saveAndAudit` keeps one signature.

## Decision 4 — The initial role and the hire date

- `recordInitialRole(employeeId, hireDate, role, actor)` writes the entry with `initial_role = true`, no
  previous values, `event_date` = the hire date, and the client and project text of the new person. A person
  registered without project or on Baja gets the entry with an empty role, the same as the migration did for
  existing employees.
- `moveInitialRole(employeeId, hireDate)` sets the `event_date` of the person's initial entry to the new hire
  date when it differs (open question 5). It is the only update ever made to an entry, it is done by the
  system and never by a user, and it does nothing if the person has no initial entry. It only runs from
  `ResourceUpdateService.update`, the only operation that edits the hire date.

## Decision 5 — Atomicity and the error (CA-05)

- `RoleHistoryService` methods are `@Transactional` with the default propagation: they **join the
  transaction of the planner operation**, like `AuditService`. They use `saveAndFlush`, so a failed insert
  throws inside the call and not later at the commit.
- Nothing catches the exception. A `RuntimeException` rolls the whole operation back (employee, audit and
  entry), and `GlobalExceptionHandler` answers `500 INTERNAL_ERROR` ("Ocurrió un error inesperado. No se
  guardó nada: intenta de nuevo."), which is the message CA-05 asks for. **No new error code or message.**
  A database outage is already answered `503` by the same handler.
- Concurrency does not add a case: two saves of the same person are already serialized by the version of the
  employee (`CONCURRENT_MODIFICATION`), and the history is written inside the winning transaction.

## Decision 6 — The entry cannot be edited (CA-04)

**Options considered**

- **A. Nothing to build now.** No endpoint edits or deletes history entries; the only update is the system's
  `moveInitialRole`.
- **B. A database trigger that rejects `UPDATE` and `DELETE` of role changes.** It would also block
  `moveInitialRole` and the `ON DELETE CASCADE` of an employee deleted by the 30-day rule (SCRUM-216).
- **C. A guard method in `history`, used by every future edit or delete.** Correct, but with no caller today
  it would be dead code that coverage and review have to carry.

**Decision: A.** The rule goes to the stories that could break it: if SCRUM-102, SCRUM-60 or SCRUM-61 add
an operation that edits or deletes entries, it must reject `ROLE_CHANGE` ones (a `409`-style `ApiException`
with its Spanish message, decided in that story). The lock in the screen is drawn by the frontend from the
type returned by the timeline, which needs no new field.

## Code layout

```
history/dto/RoleSnapshot                         (role, level, client, project: input of the service)
history/service/RoleHistoryService               (public: recordInitialRole, recordRoleChange, moveInitialRole)
history/persistence/repository/HistoryEntryRepository
    + Optional<HistoryEntry> findFirstByEmployeeIdAndTypeOrderByIdDesc(long employeeId, HistoryEntryType type)
    + Optional<HistoryEntry> findFirstByEmployeeIdAndTypeAndInitialRoleTrue(long employeeId, HistoryEntryType type)
planner/service/mapper/ResourceMapper           + roleOf(Employee): RoleSnapshot
planner/service/ResourceRegistrationService      + RoleHistoryService (constructor)
planner/service/ResourceUpdateService            + RoleHistoryService (constructor)
planner/service/ProjectMembershipService         + RoleHistoryService (constructor)
```

`RoleHistoryService` has Javadoc on every method; the DTO and the entity have none (AGENTS.md).

## Tests

- **`RoleHistoryServiceTest`** (Mockito, fixed clock in Bogotá): one test per row of the table of decision 2,
  plus: no previous entry (the previous values come from `before`), the entry's author and date, the initial
  role with and without project, `moveInitialRole` when it moves, when the date is the same and when there is
  no initial entry.
- **Existing tests** of `ResourceRegistrationService`, `ResourceUpdateService` (three classes) get the new
  constructor argument as a mock; one test each checks the call (or its absence).
- **`RoleHistoryIntegrationTest`** (`@SpringBootTest`, random port, Testcontainers, the real endpoints and
  the timeline of SCRUM-254 to read the result):
  - register a resource: its timeline has the initial role (CA-07);
  - edit the level, then the role: one entry each, with the text of the client and project (CA-01, CA-02, CA-06);
  - edit the end date: no new entry (CA-03);
  - assign to a project, move to another one with the same role (no entry), remove (no entry);
  - correct the hire date: the initial entry moves with it;
  - **atomicity (CA-05):** with the history repository forced to fail, editing the level answers `500`
    `INTERNAL_ERROR` and the level in the database is still the old one.
- Coverage of the new code stays above 80%.
