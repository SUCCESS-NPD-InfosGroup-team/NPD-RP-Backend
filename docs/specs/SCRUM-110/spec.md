# SCRUM-110 — Gender distribution (HE-07 HU-04)

Jira: [SCRUM-110](https://infosgroup-sucess.atlassian.net/browse/SCRUM-110) · Epic: SCRUM-12 HE-07
"Visualize Resource Metrics" · Client question: Q#28 (answered, Nov-2026).

Mockup: Figma "NPD-InfosGroup", page "05 · Tablero": the «Distribución por género» chart of "Tablero ·
Resumen" (node `711:6`), marked «Pendiente» until Q#28 was answered.

## User story

As an **Operations administrator**, I want to **view the distribution of collaborators by gender**, so
that **diversity-related reporting is supported**.

## Acceptance criteria

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Distribution chart | The number of current collaborators (not Baja, Licencia included) of each gender of the `gender` table (today Femenino and Masculino), in the catalog order, with 0 when nobody has it. |
| CA-02 | Not specified | Collaborators without a gender, or with an inactive gender value, are counted in «No especificado» and not dropped, so every entry adds up to «Recursos activos». |
| CA-03 | Aggregate only | The API returns only totals per gender: there is no list of people by gender, so a click on a segment has nothing to open. |

Only Operations administrators can read it (403 for every other role, 401 without a session), as the
rest of the Tablero.

## Scope

**Included**

- The figures of the «Distribución por género» chart, in the Tablero summary, with its OpenAPI
  description.

**Out of scope**

- The chart itself and its empty and error states: frontend (same Jira task).
- Filters of the Tablero and lists behind a chart: SCRUM-262 (HE-07 HU-05). Per CA-03 the gender chart
  never opens a list.
- Changing how gender is recorded: the field stays required in the forms and the import.

## Decisions taken while writing this spec

Q#28 (Vela, Nov-2026): the genders come from the table `gender` (F, M for now), referenced by each
employee; aggregate data only.

Agreed with the developer (12-12-2026):

- **«No especificado»** is the people with no gender or with an inactive gender value, the convention of
  the other catalogs for imported «No especificado» values (migration V3). `employee.gender_id` is
  required today, so the entry is 0 unless such a value is loaded; it is always returned, so the contract
  does not change when it appears.
- **Same people as the other «Activos» charts**: Baja out, Licencia in.

## Open questions

None.
