# SCRUM-242 — Register and mark NPD leads in Recursos (HU-16)

Jira: [SCRUM-242](https://infosgroup-sucess.atlassian.net/browse/SCRUM-242) · Backend subtask: SCRUM-247 ·
Frontend subtask: SCRUM-248 · Epic: SCRUM-6 HE-01 · Criteria HE-01-HU-01 CA-15 to CA-20 and HE-01-HU-02
CA-10 to CA-13 in `NPD_HU.xlsx` (sheet HE-01) · Related: SCRUM-84 (HU-01), SCRUM-51 (HU-02), SCRUM-241
(NPD lead flag), SCRUM-53 (edit user name and role), SCRUM-216 (HU-15, the 30-day rule) · Replaces the
removed stories HU-10 (SCRUM-239) and HU-11 (SCRUM-240).

Mockups: Figma "NPD-InfosGroup", page "03 · Recursos": "Registrar recurso · 1 Proyecto" with the option
"Registrar Líder NPD" (node `988:77`), "Registrar Líder NPD · 2 Datos del Líder NPD" (node `1005:85`) and
"Editar · Lorena Batista" with "Es Líder NPD" and "Colaboradores a cargo" (node `1011:85`).

## User story

As an **Operations administrator**, I want to **register an NPD lead in Recursos as an employee only, and
mark or unmark an existing employee as NPD lead**, so that **I can choose them as the NPD lead of
collaborators even though NPD leads do not use the platform**.

## Context

### Decision T-21 (Nov-2026)

The NPD lead **does not use the platform**: no user, no password, no system emails. An NPD lead is only an
`employee` row with `is_npd_lead = true` (SCRUM-241). They are not counted as collaborators "Sin proyecto".

### What already exists

- **The mark** `employee.is_npd_lead` (SCRUM-241, V10) and the "Líder NPD" selector
  (`GET /api/v1/planner/resources/npd-leads`), which lists the marked employees not on Baja.
- **Register resource** (`POST /api/v1/planner/resources`, HU-01) and **edit resource**
  (`PUT /api/v1/planner/resources/{id}`, HU-02). Neither reads nor writes the mark.
- **The lead check** (SCRUM-241 CA-05): a lead that is not an NPD lead is rejected (`NOT_NPD_LEADER`) only
  when the lead **changes**; keeping the saved one is allowed.
- **NPD leads from Usuarios** (SCRUM-53, before T-21): changing a user's role to NPD Lead registers or
  links an employee record marked as NPD lead (`app_user.employee_id`); changing an NPD lead user to
  another role puts that record on **Baja** with the reason "Cambio de rol", and a record on that Baja
  cannot go back to Activo or Licencia in Recursos. "Crear usuario" already refuses `npd-leader`
  (SCRUM-241 CA-08).
- **"Sin proyecto" today** is any employee not on Baja without a project (`resource_v.assignment_situation
  = SIN_PROYECTO`). It is counted in three places: the "Colaboradores sin proyecto" KPI of Proyectos, the
  header of the "Sin proyecto" group of the roster, and `withoutProject` of "Agregar colaboradores", where
  they are also listed first.

## Acceptance criteria

### From HE-01-HU-01 (register)

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-15 | Who can be chosen as NPD lead | The "Líder NPD" selector lists the employees marked as NPD lead (registered with "Registrar Líder NPD" or marked in their record) who are not on Baja, and not those whose mark was removed. Same endpoint and shape as today. |
| CA-16 | Entry point | A dedicated operation registers an NPD lead with no project. (The option in step 1 of "Registrar recurso" is frontend.) |
| CA-17 | Registered as an employee only | Only an `employee` row is created, marked as NPD lead, without project, without a lead of their own and not on probation. No user, password or Keycloak account is created and no email is sent. They are listed at once in the selector (CA-15) and are not counted as "Sin proyecto" (see [Sin proyecto](#not-counted-as-sin-proyecto)). |
| CA-18 | Required data | N° de empleado, Nombre de empleado, Género, Posición en Infosgroup, Modalidad laboral, Fecha de inicio de contrato and Estado (Activo or Licencia) are required; Correo del recurso is optional (mockup). Every invalid field is reported at once in the usual field-error shape (the error summary of CA-09), with the same rules as registering a resource, and nothing is created. Client, project, lead, end date and any other field are not asked for. Estado Baja is rejected. |
| CA-19 | Existing person | If the N° de empleado or the email already belongs to an employee, nothing is created and the error says who it is, so the frontend can show the modal with "Ver su registro": whether that employee **is already an NPD lead**, **is not one** (they can be marked from their record, HU-02 CA-12) or **is on Baja** (rejected with an error). |
| CA-20 | Audited | The creation is recorded in `audit_log` with who, when, the initial values and the NPD lead mark. |

### From HE-01-HU-02 (edit)

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-10 | Who can be chosen as NPD lead (edit) | Same selector as CA-15. A lead on Baja is still invalid (CA-08, `INACTIVE_LEADER`). |
| CA-11 | Lead who is no longer an NPD lead | **Changed from SCRUM-241 CA-05:** a record whose saved lead is no longer marked as NPD lead cannot be saved until a current NPD lead is chosen (`NOT_NPD_LEADER` on `assignment.leaderId`), even if the lead does not change. Reading the record says that its lead is no longer an NPD lead, so the form can highlight the field when it opens. |
| CA-12 | Mark or unmark | The edit carries the mark ("Es Líder NPD"). **Marked:** the employee is listed in the selector at once. **Unmarked:** reading the record first gives how many collaborators they lead (Baja excluded), for the notice and "Ver sus colaboradores". An employee on Baja (or saved as Baja in the same edit) cannot be marked: field error on the mark. The change of the mark is audited as any other field. |
| CA-13 | Editing an NPD lead's record | The edit of an NPD lead is the same edit as any resource (CA-02 to CA-07 of HU-02), and reading it gives the mark and the number of collaborators they lead. No platform account is involved. |

### NPD leads in Usuarios (T-21, included by decision of 2026-12-02)

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-U1 | No change of role to NPD Lead | Editing a user (`PUT /api/v1/access/users/{id}`) with `role = npd-leader` when the user has another role is rejected with a field error on `role` (as "Crear usuario", SCRUM-241 CA-08) and nothing changes. The employee data of SCRUM-53 CA-10 is no longer accepted. |
| CA-U2 | An existing NPD lead user changes role | The NPD lead users created before T-21 can still be changed to another role. Their employee record is **unlinked** from the user and **keeps its status and its NPD lead mark**: it is no longer put on Baja. The collaborators keep their lead. |
| CA-U3 | Existing NPD lead users keep working | An NPD lead user who keeps the role can still be renamed (the linked record gets the name, as today) or deleted (SCRUM-217). The rule "NPD lead user without employee record cannot be edited" (SCRUM-53 CA-13) no longer applies: such a user can be renamed or changed to another role. |
| CA-U4 | Baja by "Cambio de rol" can come back in Recursos | Since a user can no longer become NPD Lead again, a record on Baja with the reason "Cambio de rol" can be put back to Activo or Licencia from Recursos like any other Baja (the SCRUM-53 guard is removed). "Cambio de rol" is still never offered as a reason. |

### Not counted as "Sin proyecto"

Decision of 2026-12-02 (changed the same day, after reviewing the first option): an NPD lead without a
project has a situation of their own, **Líder NPD** (`LIDER_NPD`), instead of Sin proyecto. So they are
left out of every "Sin proyecto" view and count, all consistent:

- the situation of the record, the list, the export and the situation filter;
- the "Sin proyecto" group of the roster and its total: NPD leads without project get a group of their own,
  after the projects;
- the KPI "Colaboradores sin proyecto" of Proyectos;
- `withoutProject` of "Agregar colaboradores", where they are no longer listed first (they stay
  candidates, with the others that already have a project).

An NPD lead with a project has the situation of any collaborator (Asignado, Pendiente de confirmación).

## Scope

**Included**

- The NPD lead registration operation (CA-16 to CA-20).
- The mark and the number of collaborators in reading and editing a resource (CA-11 to CA-13).
- The stricter lead check on edit (CA-11) and on "Agregar colaboradores", which uses the same rule.
- The situation `LIDER_NPD` and the "Sin proyecto" counts.
- Usuarios: CA-U1 to CA-U4.
- The OpenAPI description of the new and changed endpoints and the Spanish messages of the new errors.

**Out of scope**

- The frontend (SCRUM-248), with its own documents.
- The 30-day rule that deletes people "Sin proyecto" (SCRUM-216): it must skip NPD leads, and is done
  there.
- Deleting the NPD lead users that already exist, or migrating them: done by hand with "Eliminar usuario"
  if wanted.
- A lead of their own for an NPD lead: they can get a project and a lead later by editing their record,
  as any resource (mockup "Editar · Lorena Batista").
- Notifications to NPD leads (SCRUM-243 sends them to Operations).

## Open questions

None. Resolved while writing it (2026-12-02):

1. **"Sin proyecto"**: a situation of their own, `LIDER_NPD` (see above). The first option (keep
   `SIN_PROYECTO` and only leave them out of the counts) was dropped: the group total would not match its rows.
2. **Lead no longer marked (CA-11)**: always rejected on save, even if it does not change.
3. **Usuarios**: included in this story (CA-U1 to CA-U4).
