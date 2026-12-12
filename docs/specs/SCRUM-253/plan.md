# SCRUM-253 — Plan

PRs in merge order, all against `develop`. Each one compiles, passes "Validar ramas" and "Run Unit
Tests" (80% coverage on new code), stays under 400 changed lines (`git diff --shortstat
origin/develop...HEAD`) and keeps the current frontend working. What and why: [spec.md](spec.md). How:
[design.md](design.md).

| # | Branch | Content | Est. lines | Depends on | Status |
|---|--------|---------|------------|------------|--------|
| 1 | `docs/SCRUM-253-auto-log-role-changes-spec` | `spec.md`. | 110 | — | In review ([#158](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/158)) |
| 2 | `docs/SCRUM-253-auto-log-role-changes-design` | `design.md`, this `plan.md` and two lines of the spec (the error of CA-05 needs no new message). | 223 | PR 1 | In review ([#159](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/159)) |
| 3 | `feature/SCRUM-253-role-history-service` | `RoleHistoryService`, `RoleSnapshot` and the two repository methods (decisions 2, 4, 5). | 349 | PR 2 | In review ([#160](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/160)) |
| 4 | `feature/SCRUM-253-role-history-register-edit` | Registration and edit (and Baja, end-date extension) write the entries; `ResourceMapper.roleOf`; the CA-05 rollback test (decisions 1, 3, 4, 5). | 391 | PR 3 | In review ([#161](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/161)) |
| 5 | `feature/SCRUM-253-role-history-membership` | Assigning and removing people from a project write the entries (decision 3). | 53 | PR 4 | In review |

Each code PR states "Part N of 3 code PRs. Jira: SCRUM-253 (SCRUM-62)". From PR 3 on, each PR is stacked
on the previous one. The service lands first and alone so the planner changes that use it stay small; until
PR 4 nothing calls it. When a PR changes a decision, it updates [design.md](design.md) in the same PR. If
PR 4 passes 400 lines, the existing-test updates go to their own PR before it.

## PR 3 — The history service

- `history/dto/RoleSnapshot` (role, level, client, project).
- `HistoryEntryRepository`: `findFirstByEmployeeIdAndTypeOrderByIdDesc` and
  `findFirstByEmployeeIdAndInitialRoleTrue`.
- `history/service/RoleHistoryService` with `recordInitialRole`, `recordRoleChange` and `moveInitialRole`
  (`@Transactional`, `saveAndFlush`, `Clock`), with Javadoc.
- `RoleHistoryServiceTest`: every row of the table of design decision 2, the initial role with and without
  project, and the three cases of `moveInitialRole`.
- Check: `./mvnw verify`; nothing calls the service yet, so no behavior changes.

## PR 4 — Register, edit, Baja and end-date extension

- `ResourceMapper.roleOf(Employee)` builds the snapshot.
- `ResourceRegistrationService`: `recordInitialRole` after the audit.
- `ResourceUpdateService`: the private "before" record (audit values, role, hire date); `recordRoleChange`
  and `moveInitialRole` in `saveAndAudit`.
- The four existing service tests get the new constructor argument and one check of the call each.
- `RoleHistoryIntegrationTest` (first part): initial role on registration, level and role edits with the
  client and project text, no entry for an end-date edit, hire-date correction, and the CA-05 rollback with
  the history repository forced to fail. Baja is covered by the service tests (an empty role is not recorded).
- Check: the planner tests of `register`, `update`, `terminate` and `extendEndDate` still pass.

## PR 5 — Assigning and removing people

- `ProjectMembershipService.writeAndAudit`: `recordRoleChange` per person after its audit.
- Its tests (and the integration test, second part): assign gives an entry for a changed role, moving to
  another project with the same role gives none, removing gives none, assigning again to another role gives
  one with the role held before as previous.
- Check: `./mvnw verify`; with the three PRs merged, walk through the criteria CA-01 to CA-07 against the
  timeline of SCRUM-254.
