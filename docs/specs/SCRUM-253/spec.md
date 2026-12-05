# SCRUM-253 — Auto-log role changes (HU-04)

Jira: [SCRUM-62](https://infosgroup-sucess.atlassian.net/browse/SCRUM-62) · Backend subtask: SCRUM-253 ·
Epic: SCRUM-10 HE-05 · Criteria HE-05-HU-04 CA-01 to CA-07 in `NPD_HU.xlsx` (sheet HE-05) · Related:
SCRUM-63 / SCRUM-254 (HU-05, the timeline that shows these entries), RQ-13 (client and project stored as
text), P-16 (client question to confirm).

## User story

As an **Operations administrator**, I want to **have every role change added automatically to the
collaborator's history**, so that **the role trajectory is complete without relying on manual entry**.

## Context

### What already exists

- **The storage and the reading.** SCRUM-254 created the `history_entry` table (type "Cambio de rol"
  included) and the timeline that shows it. Every existing employee already has a "Rol inicial" entry,
  dated on their hire date. **Nothing writes a role change yet**: this story is the writer.
- **Where a person's role and level are saved.** Both belong to the resource record, not to the history:
  the level is a field of the person, and the role is the role they hold at their client (set together
  with the project). Several operations of the `planner` module can save them (see the next section).
- **The author.** Role changes are made by whoever saves the edit (decision of 2026-12-03 in SCRUM-254): the
  Operations administrator, or whoever else is allowed to edit that record.

### What counts as a role (CA-06)

A role change is a change of **the role at the client or of the level**. Changing the role from "Junior
Developer" to "Developer", or the level from 1 to 2, creates an entry; the entry has the role and level
before and after (a part that did not change is shown with the same value on both sides).

Nothing else counts: the end date, the status, the lead, the equipment, the contact, the position (cargo)
or a move to another project **with the same role and level** do not create an entry (CA-03).

### Operations that save a role or a level today

This story **does not add endpoints**. The entry is written by the operations that already save the
record, in the same save. Reviewed in the code on 2026-12-04:

| Existing operation (`planner`) | Can it change the role or level? | Effect of this story |
|---|---|---|
| Register a resource ("Registrar recurso") | Sets the first role and level | Creates the initial entry (CA-07) |
| Register an NPD lead as a resource | Same record, same rule | Creates the initial entry (CA-07) |
| Edit a resource ("Editar recurso") | Yes: level, project and role at the client | Creates a role change if the role or level changed (CA-01, CA-03, CA-06) |
| Assign people to a project | Yes: sets the project and the role at the client | Creates a role change for each person whose role changed |
| Remove people from a project | The role becomes empty | See open question 3 |
| Register a departure ("Baja") | The person leaves the project, the role becomes empty | See open question 3 |
| Extend the project end date | No | Nothing |
| Rename an NPD lead user | No | Nothing |
| Excel import (`planner/importer`) | Creates people | Out of scope, see open question 6 |

So the feeling is right: **the story changes the behavior of operations in another module**. It changes no
request, response, route or permission of those operations; the only visible difference is the new error
of CA-05. How the `planner` module reaches the history is a design matter (`planner` may only use
`history` through its `service` layer, as it already does with the audit).

## Acceptance criteria

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Automatic entry | When a saved edit changes a person's role, a "Cambio de rol" entry is added to their history by the same operation, without any request from the user. It stores, **as text**, the client and the project the person is on after the change, so it keeps saying where the change happened if they later move (RQ-13). |
| CA-02 | Entry content | The entry has the previous role and the new role, the previous and the new level, the client and project (text), the date of the change and who made it. The timeline (SCRUM-254) already returns these fields; the date is the day the change was saved, in business time (America/Bogota). |
| CA-03 | No role change, no entry | A save that changes neither the role nor the level creates no entry, whatever else it changes. A save that changes nothing creates nothing. |
| CA-04 | The entry cannot be edited | No operation lets anyone edit or delete a role-change entry, from this story or from the others that write entries (SCRUM-102, SCRUM-60, SCRUM-61): if one is ever given a way to edit or delete entries, it must refuse these with an error. There is no field to say "locked": the frontend draws the lock and "no se puede editar" from the entry type. |
| CA-05 | No partial saves | The role change and its history entry are saved together or not at all. If the entry cannot be written, the role change is not saved either and the user gets an error in the usual ProblemDetails shape, with a Spanish message (the existing «no se guardó nada» one). |
| CA-06 | What counts as a role change | A change of the role at the client or of the level creates an entry (see [above](#what-counts-as-a-role-ca-06)). A change of level from 1 to 2 gives an entry with level 1 before and level 2 after. |
| CA-07 | Initial role at hire | Registering a person creates their "Rol inicial" entry, dated on the hire date, with the first role and level (no previous values), the same as the entries created for the existing employees. |

## Scope

**Included**

- Creating the role-change entry from every operation of the table above that can change the role or level,
  in the same save (CA-01 to CA-06).
- Creating the initial entry when a person is registered (CA-07).
- The error of CA-05, in the usual ProblemDetails shape and with an existing Spanish message.
- Keeping the data of other operations (audit, versions, responses) as they are today.

**Out of scope**

- Reading the entries: done by SCRUM-254.
- Editing or deleting entries (CA-04 only forbids it); the lock in the screen belongs to the frontend
  (SCRUM-255).
- The "Rol inicial" of the people that existed before SCRUM-254: already created by its migration.
- The manual entries (evaluation, recognition, incident): SCRUM-102, SCRUM-60, SCRUM-61.
- Notifying anyone of a role change.

## Open questions

None. Resolved on 2026-12-04: the developer accepted the recommendation of each one.

1. **What is "role"?** Recommendation: the role at the client (the one the timeline and its summary
   already show) plus the level. Changing the person's position (cargo) does not create an entry. The
   example of the criteria ("Junior Developer to Developer on the Banesco project") fits the role at the
   client.
2. **Which client and project does the entry store when an edit moves the person and changes their role
   at once?** Recommendation: the ones **after** the save, where the new role is held. A change of level
   with no project stores them empty.
3. **What happens when the role becomes empty** (the person is removed from the project, or goes on
   Baja)? Recommendation: no entry, because there is no new role to record, and the next role is compared
   with the last one the person held: a new entry is created only if it differs from it in role or level.
   So leaving a project and coming back to the same role does not fill the timeline.
4. **Is the entry dated on the day it is saved?** The screens have no "effective date" field. Recommendation:
   yes, today in Bogotá, as in CA-02. A change that took effect earlier is not recorded earlier.
5. **If the hire date is later corrected, does the "Rol inicial" move with it?** Recommendation: yes, it is
   the only system change allowed on it; otherwise it could fall before the default start of the timeline
   range and not be shown.
6. **The Excel import and the initial role.** The import is a one-time load already run, and the people it
   loaded have their initial entry from the SCRUM-254 migration. Recommendation: do not change the import;
   a developer who runs it again on a clean database gets people without an initial entry.
