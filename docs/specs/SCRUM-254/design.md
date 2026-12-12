# SCRUM-254 — Design

How the API stores the history entries and reads a collaborator's timeline and summary, as described in
[spec.md](spec.md).

## Overview

```
Storage   -> V18: table history_entry (one row per entry, four types) + "Rol inicial" of every employee
Timeline  -> GET /api/v1/history/resources/{id}/timeline?type=&from=&to=&page=&size=
             TimelineController -> TimelineQueryService -> HistoryEntryRepository (Specification + count)
Summary   -> GET /api/v1/history/resources/{id}/timeline/summary
             TimelineController -> TimelineQueryService -> HistoryEntryRepository (all entries of one person)
Employee  -> planner ResourceQueryService.get(id): 404, hire date, current role and level
```

Everything lives in the `history` module. Nothing changes outside the repository (Keycloak, Railway), no
new setting or environment variable, and both endpoints are new: the current frontend is not affected.

## Decision 1 — One table for the four entry types

**Options considered**

- **A. One table per type** (`evaluation`, `recognition`, `incident`, `role_change`). Each table only has
  its own columns, all `NOT NULL` where needed. But the timeline mixes the four types in one ordered,
  paginated list with counts: that needs a `UNION`, which JPQL and Specifications do not offer, so it would
  break the "JPA repositories only" rule or force four queries merged and paginated in memory.
- **B. JPA inheritance `JOINED`** (a base table plus one table per type). One polymorphic query, but every
  read joins five tables, and the mapping (`@Inheritance`, `@DiscriminatorColumn`, subclasses) is more than
  the four small types need.
- **C. One table `history_entry` with a `type` column (chosen).** The common data (person, date, title,
  description, author) is in every row; the few type-specific columns are nullable, and a `CHECK` per type
  makes the database refuse a row that misses what its card needs. One entity, one repository, and
  filtering, ordering, paging and counting are plain Specification and JPQL queries.

### Table (V18)

```sql
CREATE TABLE history_entry (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id        bigint       NOT NULL REFERENCES employee (id) ON DELETE CASCADE,
    type               varchar(20)  NOT NULL
                       CHECK (type IN ('EVALUATION', 'RECOGNITION', 'INCIDENT', 'ROLE_CHANGE')),
    event_date         date         NOT NULL,
    title              varchar(150),
    description        text,

    -- EVALUATION
    evaluation_kind    varchar(20)  CHECK (evaluation_kind IN ('PROBATION', 'ADDITIONAL')),
    talent_review_id   smallint     REFERENCES talent_review (id),
    rating             smallint     CHECK (rating BETWEEN 1 AND 5),
    feedback_source    varchar(150),

    -- INCIDENT
    incident_type      varchar(100),
    incident_severity  varchar(10)  CHECK (incident_severity IN ('LOW', 'MEDIUM', 'HIGH')),

    -- ROLE_CHANGE (text, as it was at the time of the change: SCRUM-62 RQ-13)
    initial_role       boolean,
    previous_role      varchar(150),
    new_role           varchar(150),
    previous_level     smallint,
    new_level          smallint,
    client_name        varchar(150),
    project_name       varchar(150),

    created_by         varchar(150) NOT NULL,
    created_at         timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT history_entry_evaluation CHECK (type <> 'EVALUATION'
        OR (evaluation_kind IS NOT NULL AND talent_review_id IS NOT NULL AND rating IS NOT NULL)),
    CONSTRAINT history_entry_recognition CHECK (type <> 'RECOGNITION'
        OR (title IS NOT NULL AND description IS NOT NULL)),
    CONSTRAINT history_entry_incident CHECK (type <> 'INCIDENT'
        OR (title IS NOT NULL AND incident_severity IS NOT NULL)),
    CONSTRAINT history_entry_role_change CHECK (type <> 'ROLE_CHANGE' OR initial_role IS NOT NULL)
);

CREATE INDEX history_entry_timeline_idx ON history_entry (employee_id, event_date DESC, id DESC);
```

- The `CHECK`s only require what the card needs to be drawn (the Talent Review and the rating are required
  by SCRUM-102's decisions). Lengths and other required fields are rules of the logging stories, checked by
  their validators; they may add stricter constraints in their own migrations.
- **`ON DELETE CASCADE`:** when an employee is deleted (SCRUM-216, the 30-day rule), their history goes
  with them, like the rest of their record. `audit_log` keeps the trace of the deletion.
- **`created_by`** is the `preferred_username` of the token (`CurrentUser.username()`), the same value as
  `audit_log.actor` and `ResourceResponse.updatedBy`, so the screens show authors the same way. The rows
  created by this migration use `system`, as the audit log does for automatic deletions.
- **Talent Review by id** (not as text): it is a catalog and the reports may group by it. Its name is read
  through `planner`'s service (decision 4).
- **Role and project as text:** required by SCRUM-62 RQ-13; the entry keeps saying where the change
  happened after the person moves.

### Entity and repository

`history/persistence/entity/HistoryEntry` maps every column (`ddl-auto=validate`). Its enums, in the
same package: `HistoryEntryType`, `EvaluationKind`, `IncidentSeverity` (`@Enumerated(EnumType.STRING)`).
No `@ManyToOne` to `employee` or `talent_review`: they belong to `planner`, and a module does not use
another one's persistence; the entity keeps `employeeId` and `talentReviewId`.

`HistoryEntryRepository extends JpaRepository<HistoryEntry, Long>, JpaSpecificationExecutor<HistoryEntry>`:

```java
@Query("""
        select e.type as type, count(e) as total from HistoryEntry e
        where e.employeeId = :employeeId and e.eventDate between :from and :to
        group by e.type""")
List<TypeCount> countByType(long employeeId, LocalDate from, LocalDate to);

List<HistoryEntry> findByEmployeeIdOrderByEventDateDescIdDesc(long employeeId);
```

`TypeCount` (type, total) is a projection in `history/persistence/query`, next to
`HistoryEntrySpecifications` (`ofEmployee`, `ofType`, `between`).

## Decision 2 — "Rol inicial" of the existing employees in the same migration

V18 adds one `ROLE_CHANGE` entry with `initial_role = true` for every employee, dated on their hire date,
with the role and level they have today and the client and project names:

```sql
INSERT INTO history_entry (employee_id, type, event_date, initial_role, new_role, new_level,
                           client_name, project_name, created_by)
SELECT e.id, 'ROLE_CHANGE', e.hire_date, true, cr.name, e.level, c.name, p.name, 'system'
FROM employee e
LEFT JOIN client_role cr ON cr.id = e.client_role_id
LEFT JOIN project p      ON p.id = e.project_id
LEFT JOIN client c       ON c.id = p.client_id;
```

**Why in the migration and not in Java:** it is a one-time backfill of data that already exists, Flyway
runs it once in every environment (local, tests, Railway), and no code that serves users writes SQL.

**Gap until SCRUM-62:** employees registered after V18 and before SCRUM-62 is merged get no "Rol inicial".
SCRUM-62 (which creates the entry on every registration, its CA-07) repeats this `INSERT` with
`WHERE NOT EXISTS (… initial_role …)` in its own migration, so nobody is left without one.

## Decision 3 — Two endpoints: the timeline and the summary

**Options considered**

- **A. One endpoint** that returns the page, the counts and the summary. But the summary does not change
  with the filters (spec CA-08): it would be recalculated on every filter change and page.
- **B. Two endpoints (chosen).** The frontend reads the summary once when the screen opens and the
  timeline every time a filter or page changes. Each one is simpler to test.

Both under the existing `/api/{version}/history` mapping, in a new `history/web/TimelineController`
(`version = "v1"`, package-private, `@Tag(name = "Historial")`), with full OpenAPI in Spanish as
`AuditController` (parameters with the range defaults, codes, 400/401/403/404). Security needs no change: the existing
rule `GET /api/*/history/**` already allows only the Operations administrator and Sales / Customer Success,
and Guest gets 403 (CA-05).

### `GET /api/v1/history/resources/{id}/timeline`

| Parameter | Type | Default | Notes |
|-----------|------|---------|-------|
| `type` | `EVALUATION`, `RECOGNITION`, `INCIDENT`, `ROLE_CHANGE` | all ("Todos") | Another value → 400 `INVALID_REQUEST` (Spring's type conversion). |
| `from` | `yyyy-MM-dd` | the employee's hire date | Included. |
| `to` | `yyyy-MM-dd` | today (business time zone, `Clock`), or the hire date if it is later | Included. |
| `page`, `size` | int | `0`, `25` (max 100) | The application's pageable defaults. `sort` is ignored. |

Order (CA-02): `eventDate` desc, then `id` desc (last logged first). The dates are whole days, so the
range compares `event_date` directly, with no time-zone conversion.

```json
{
  "items": [ { "...": "TimelineEntryResponse" } ],
  "page": { "number": 0, "size": 25, "totalElements": 8, "totalPages": 1 },
  "range": { "from": "2024-11-04", "to": "2026-12-03" },
  "counts": { "all": 8, "evaluation": 3, "recognition": 2, "incident": 1, "roleChange": 2 }
}
```

- `range` is the range applied (the defaults when not sent), for "Desde" and "Hasta".
- `counts` uses the range and ignores `type` (spec CA-01): a type absent from `countByType` is 0.
- An employee without entries in the range: `items` empty, every count 0 (CA-04).

`TimelineEntryResponse`: the common fields plus **one** detail object for its type, the others `null`.

```json
{
  "id": 41, "type": "EVALUATION", "date": "2026-08-14", "title": null,
  "description": "El cliente destaca la cobertura de pruebas…",
  "loggedBy": "mperez", "loggedAt": "2026-08-14T15:02:11Z",
  "evaluation": { "kind": "ADDITIONAL", "talentReview": { "id": 2, "name": "Cumple expectativas" },
                  "rating": 4, "feedbackSource": "Gerencia de QA · Caja de Ahorros" },
  "incident": null,
  "roleChange": null
}
```

| Detail | Fields |
|--------|--------|
| `evaluation` | `kind`, `talentReview` (`IdName`), `rating`, `feedbackSource` |
| `incident` | `type` (text), `severity` (`LOW`, `MEDIUM`, `HIGH`) |
| `roleChange` | `initial`, `previousRole`, `newRole`, `previousLevel`, `newLevel`, `client`, `project` |

A recognition only uses `title` and `description`. The evaluation and role change cards have no title of
their own: the frontend draws "Evaluación de periodo de prueba", "Evaluación adicional", "Rol inicial" or
"Cambio de rol" from `kind` and `initial`.

**Why nullable detail objects and not polymorphic JSON** (`@JsonTypeInfo` with a subtype per type): the
frontend reads `type` anyway, the OpenAPI schema is one plain object, and there is no Jackson subtype
configuration to maintain.

**Why codes and not labels** (`EVALUATION`, `MEDIUM`): the values are fixed and few, the frontend already
has the texts of the chips and badges, and the codes are stable for filters. `ResourceResponse.status`
uses `CodeLabel` because its labels come from a catalog; these do not.

### `GET /api/v1/history/resources/{id}/timeline/summary`

No parameters. Always the whole history (CA-08).

```json
{
  "probationEvaluation": { "done": true, "dueDate": "2025-02-02", "date": "2025-01-28",
                           "talentReview": { "id": 2, "name": "Cumple expectativas" } },
  "lastEvaluation": { "date": "2026-08-14", "kind": "ADDITIONAL",
                      "talentReview": { "id": 2, "name": "Cumple expectativas" }, "rating": 4 },
  "evaluations": { "total": 3, "probation": 1, "additional": 2 },
  "recognitions": { "total": 2, "lastDate": "2026-06-20" },
  "incidents": { "total": 1, "lastDate": "2026-02-10", "lastSeverity": "MEDIUM" },
  "currentRole": { "role": "QA Funcional", "level": 3, "since": "2026-03-02", "previousLevel": 2,
                   "previousRole": "QA Funcional" }
}
```

- `probationEvaluation`: the latest `PROBATION` evaluation. Without one, `done = false` and only `dueDate`
  (the employee's `probationEndDate`, the 3-month mark) is set.
- `lastEvaluation`: the latest evaluation of any kind; `null` without evaluations.
- `currentRole.role` and `level` come from the employee (planner), the truth today; `since`,
  `previousRole` and `previousLevel` from the latest `ROLE_CHANGE` entry (`null` values for an initial
  role: there is nothing before).
- The AI risk is not in the response: the frontend shows "Próximamente".

**How it is calculated:** one query loads all the entries of the person
(`findByEmployeeIdOrderByEventDateDescIdDesc`) and the service walks the list once. A person has tens of
entries, not thousands; one query is cheaper than six `findFirst` and count queries, and the calculation
is plain Java that unit tests cover without a database.

## Decision 4 — What the history module asks `planner`

Both endpoints first call `ResourceQueryService.get(id)` (planner's service layer, as the module rules
require):

- **404 for an unknown employee** (CA-07): `get` already throws `NotFoundException`. Any employee, Baja
  and NPD leads included, is found (spec CA-05).
- **Hire date** for the default `from`, **probation end date** for `dueDate`, **role and level** for
  `currentRole`.

**Why `get` and not a new, lighter method:** it already exists and is tested; its extra queries
(situation, last actor, collaborators) are a few indexed lookups per screen opening. A smaller method can
replace it later without changing the API.

**The Talent Review name:** `CatalogService.list` only returns active values, and an old evaluation may
point to a value deactivated since. New method `CatalogService.names(Catalog catalog)` returns
`Map<Long, String>` of **all** values of a catalog (active or not), read once per request.

Planner already depends on history (`AuditQueryService` for "Último cambio"); this adds the opposite
direction between **services**, not between beans in a cycle: `TimelineQueryService` → `ResourceQueryService`
→ `AuditQueryService`, and `AuditQueryService` does not depend on planner.

## Decision 5 — Errors

No new error codes. Every error is ProblemDetails, so the frontend can show it with "Reintentar" (CA-07):

| Case | Status | Code |
|------|--------|------|
| Unknown employee | 404 | `NOT_FOUND` |
| `type`, `from`, `to` or `id` with a wrong format | 400 | `INVALID_REQUEST` |
| `to` before `from` | 400 | `VALIDATION_FAILED`, field `to`, `CONFLICTING_VALUES` (as the audit log) |
| No token / Guest | 401 / 403 | `UNAUTHORIZED` / `FORBIDDEN` |

One new key in `messages.properties`, with the text the audit log uses:
`validation.timeline.to.CONFLICTING_VALUES=La fecha «Hasta» no puede ser anterior a «Desde».`

## Code layout

| Package (`history/…`) | New |
|-----------------------|-----|
| `persistence/entity` | `HistoryEntry`, `HistoryEntryType`, `EvaluationKind`, `IncidentSeverity` |
| `persistence/repository` | `HistoryEntryRepository` |
| `persistence/query` | `HistoryEntrySpecifications`, `TypeCount` |
| `service` | `TimelineQueryService` (`findTimeline`, `findSummary`, both `@Transactional(readOnly = true)`) |
| `service/mapper` | `TimelineMapper` (entry → `TimelineEntryResponse`, the summary parts) |
| `dto/request` | `TimelineCriteria(type, from, to)` |
| `dto/response` | `TimelineResponse`, `TimelineEntryResponse`, `EvaluationDetail`, `IncidentDetail`, `RoleChangeDetail`, `TimelineCounts`, `DateRange`, `TimelineSummaryResponse` and its parts |
| `web` | `TimelineController` |

Plus `planner/service/CatalogService.names` and `V18__create_history_entry.sql`.

## Tests

| What | Test | Kind |
|------|------|------|
| V18: table, `CHECK`s and "Rol inicial" backfill | A row missing its type's required columns is refused; every employee has one initial entry dated on the hire date | Repository, Testcontainers |
| Filters, order and counts (CA-01 to CA-04) | Type, range and both combined; order with equal dates; counts follow the range and ignore the type; empty history | Repository + service, Testcontainers |
| Default range and `to` before `from` (CA-03) | `range` = hire date → today with a fixed `Clock`; `VALIDATION_FAILED` on `to` | Service, unit (Mockito) |
| Entry detail (CA-06) | One detail object per type, the others `null`; Talent Review name of an inactive value | Mapper, unit |
| Summary (CA-08) | With and without probation evaluation; last evaluation, totals, last incident severity; current role with and without a previous change | Service, unit |
| `CatalogService.names` | Includes inactive values | Unit |
| Endpoints and roles (CA-05, CA-07) | 200 for Operations and Sales / CS; 403 Guest; 401 without token; 404 unknown id; 400 bad `type` | Web, `@SpringBootTest` (random port) |
