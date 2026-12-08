# SCRUM-251 — Design

How the API logs an incident in a collaborator's history, as described in [spec.md](spec.md). It follows
the recognition operation of SCRUM-196 ([design](../SCRUM-196/design.md)); this document repeats only what
changes and points to that design for the rest.

## Overview

```
POST /api/v1/history/resources/{id}/incidents   body: { title, type, severity, description }
  IncidentController -> IncidentService -> HistoryEntryLogger.requireLoggable(id)   (404, Baja -> 409)
                                        -> IncidentRequestValidator                 (400, every field)
                                        -> HistoryEntryLogger.save(entry)           (today, saveAndFlush)
  <- 201 TimelineEntryResponse (the entry as the timeline returns it)
```

Everything lives in the `history` module, plus one migration, one security rule and the Spanish messages.
No new setting or environment variable, and nothing changes outside the repository (Keycloak, Railway).

**Depends on SCRUM-196** being merged (PRs #186 and #187): this story reuses its error code
`COLLABORATOR_TERMINATED`, the `@Generated` `createdAt` of `HistoryEntry` and its `SecurityConfig` rule.

## Decision 1 — The endpoint

The same choice as SCRUM-196 decision 1: **one endpoint per entry kind**, next to the recognitions.

| | |
|---|---|
| Route | `POST /api/v1/history/resources/{id}/incidents`, `version = "v1"` |
| Request | `{ "title": "…", "type": "ATTENDANCE", "severity": "MEDIUM", "description": "…" }`; no date (spec CA-03) |
| Success | `201 Created` with the saved entry as `TimelineEntryResponse` |
| `Location` | None: the timeline is the way to read the entries |

A `date` sent in the body is ignored, as in SCRUM-196: the date always comes from the clock.

## Decision 2 — The incident type: an enum, stored as a code

The spec turns the type into a fixed list (decision of 2026-12-07). SCRUM-254 stored it as free text
(`incident_type varchar(100)`, `IncidentDetail.type` as `String`).

**Options considered**

- **A. Keep the column as text and validate the Spanish labels** ("Asistencia", …) in the API. Nothing in the
  database would stop another value, and the reports would compare labels that may be renamed.
- **B. A catalog table** (`incident_type`, with ids), like the planner catalogs. It lets an administrator add
  types without a deployment, but nothing asks for that, and it needs a repository, a catalog endpoint and
  seeds for four values.
- **C. An enum stored as its code, with a `CHECK` (chosen).** The same as the severity (`IncidentSeverity`,
  `LOW`/`MEDIUM`/`HIGH`): `IncidentType` with `ATTENDANCE` (Asistencia), `CONDUCT` (Conducta),
  `WORK_QUALITY` (Calidad del trabajo) and `OTHER` (Otro). The database refuses any other value, and the
  frontend maps codes to labels as it already does for the severity. A new type, if the client answers Q#6
  with one, is a new enum value and a migration of the `CHECK`.

### Migration `V19__incident_type_codes.sql`

```sql
-- Only test data can have incidents (nothing wrote them before SCRUM-251); known labels keep their meaning
UPDATE history_entry
SET incident_type = CASE incident_type
        WHEN 'Asistencia'          THEN 'ATTENDANCE'
        WHEN 'Conducta'            THEN 'CONDUCT'
        WHEN 'Calidad del trabajo' THEN 'WORK_QUALITY'
        ELSE 'OTHER' END
WHERE type = 'INCIDENT';

ALTER TABLE history_entry
    ALTER COLUMN incident_type TYPE varchar(20),
    ADD CONSTRAINT history_entry_incident_type
        CHECK (incident_type IN ('ATTENDANCE', 'CONDUCT', 'WORK_QUALITY', 'OTHER')),
    DROP CONSTRAINT history_entry_incident,
    ADD CONSTRAINT history_entry_incident CHECK (type <> 'INCIDENT'
        OR (title IS NOT NULL AND description IS NOT NULL
            AND incident_type IS NOT NULL AND incident_severity IS NOT NULL));

COMMENT ON COLUMN history_entry.incident_type IS 'INCIDENT only: ATTENDANCE, CONDUCT, WORK_QUALITY or OTHER (explained in the description)';
```

- The `UPDATE` also turns a `NULL` type into `OTHER`, so the new constraint can be added on any existing
  row. Spec Q-4: there are no real incidents in production; the migration is safe anyway.
- The incident `CHECK` now requires every field of CA-02, as `history_entry_recognition` does for
  recognitions: a second guard if the validator were bypassed.
- V18 is not edited (already applied).

### Code that changes with it

| Where | Change |
|-------|--------|
| `persistence/entity/IncidentType` | New enum, Javadoc with the Spanish label of each value |
| `HistoryEntry.incidentType` | `IncidentType`, `@Enumerated(EnumType.STRING)`, `length = 20` |
| `dto/response/IncidentDetail.type` | `IncidentType`; `@Schema` lists the four codes and their labels |
| `TimelineMapper` | No change in logic (it copies the value) |
| `HistoryEntryFixture.incident` and the tests that read `"Asistencia"` | `IncidentType.ATTENDANCE` |
| `IncidentTypeMigrationTest` | Inserts with codes; a free-text type and an incident without type or description are refused |

**Effect on the frontend (SCRUM-255):** the timeline returns `incident.type` as a code instead of a label.
It must map it as it maps `severity`. No real incident exists yet, so no stored data shows the change.

## Decision 3 — Reusing the recognition code

The incident operation is the recognition operation with two more fields. Copying `RecognitionService`
would duplicate the collaborator check, the date, the author and the save, and Sonar's quality gate counts
duplicated lines on new code.

**Options considered**

- **A. Copy and adapt.** Fastest, but two copies of the same rules (Baja, today's date) to keep in step, and
  a third one with the evaluations (SCRUM-102).
- **B. One generic service for every kind,** fed by a `type`. The kinds differ in fields and validation
  (SCRUM-196 decision 1), so it ends up as a switch on the type.
- **C. Extract the shared steps into two small helpers (chosen),** and keep one service and one validator
  per kind:
  - `history/service/HistoryEntryLogger` (`@Component`): `requireLoggable(employeeId)` (404 from
    `ResourceQueryService.get`, 409 `COLLABORATOR_TERMINATED` on Baja) and
    `save(HistoryEntry)` (sets `eventDate = LocalDate.now(clock)`, `saveAndFlush`, maps with
    `TimelineMapper.toEntry(entry, Map.of())`). It does not open its own transaction: it runs inside the
    caller's `@Transactional` method.
  - `history/service/validator/EntryTextRules`: the static `strip` and `checkText(field, value, max,
    problems)` (`REQUIRED` / `TOO_LONG`) now private to `RecognitionRequestValidator`.

  `RecognitionService` and `RecognitionRequestValidator` are changed to use them, with no change in
  behaviour; their existing tests are the proof. SCRUM-102 can reuse both.

## Decision 4 — Validation

`IncidentRequestValidator` in `history/service/validator`, scope `incident`, collects **every** invalid
field in one `ValidationException` (CA-02).

| Field | Rule | Code |
|-------|------|------|
| `title` | Required: missing or blank | `REQUIRED` |
| `title` | At most **50** characters, after trimming | `TOO_LONG` |
| `type` | Required: missing or blank | `REQUIRED` |
| `type` | One of `ATTENDANCE`, `CONDUCT`, `WORK_QUALITY`, `OTHER` | `UNKNOWN_VALUE` |
| `severity` | Required: missing or blank | `REQUIRED` |
| `severity` | One of `LOW`, `MEDIUM`, `HIGH` | `UNKNOWN_VALUE` |
| `description` | Required: missing or blank | `REQUIRED` |
| `description` | At most **200** characters, after trimming | `TOO_LONG` |

- **`type` and `severity` arrive as text, not as enums.** With an enum in the request record, an unknown
  value makes Jackson fail on the whole body (400 `INVALID_REQUEST`, no field), and the form could not
  highlight the field nor see the other errors. As text, the validator maps them to the enums and reports
  `UNKNOWN_VALUE` per field, the pattern of `CreateUserRequestValidator` (`role`). The match is exact
  (upper case codes), as the other code fields of the API.
- The validator returns a validated command with the trimmed texts and the two enums
  (`ValidIncident(employeeId, title, type, severity, description, actor)`), so the service does not parse
  again.
- The limits are API rules, as in SCRUM-196 (the columns accept more): two constants of the validator.
- With `OTHER` nothing else is required: the description is already mandatory (spec, decision of
  2026-12-07). The OpenAPI and the frontend's hint say the description must explain the type.

New messages in `messages.properties` (`validation.REQUIRED` and `validation.UNKNOWN_VALUE` exist, but the
form needs to say what to choose):

```
validation.incident.title.TOO_LONG=El título puede tener hasta 50 caracteres.
validation.incident.description.TOO_LONG=La descripción puede tener hasta 200 caracteres.
validation.incident.type.REQUIRED=Selecciona el tipo de incidente.
validation.incident.type.UNKNOWN_VALUE=Selecciona un tipo: Asistencia, Conducta, Calidad del trabajo u Otro.
validation.incident.severity.REQUIRED=Selecciona la severidad.
validation.incident.severity.UNKNOWN_VALUE=Selecciona una severidad: Baja, Media o Alta.
```

## Decision 5 — Who can call it

A new rule in `SecurityConfig`, next to the recognitions one and before the default rule (SCRUM-196
decision 2):

```java
.requestMatchers(HttpMethod.POST, "/api/*/history/resources/*/recognitions",
        "/api/*/history/resources/*/incidents").hasRole(operationsAdministrator)
```

403 for Sales / Customer Success and Guest and 401 without a token, before the controller runs, so nothing
is saved (CA-05). Reading stays as it is: `GET /api/*/history/**` allows the Operations administrator and
Sales / Customer Success, and Guest gets 403 (CA-04).

## Decision 6 — Date, author, Baja and saving

The same as SCRUM-196 decisions 3, 5 and 6, now done by `HistoryEntryLogger`:

- **Date:** `LocalDate.now(clock)`, business time America/Bogota (CA-03).
- **Author:** `CurrentUser.username()`, read in the controller and passed in the command; `createdAt`
  generated by the database and read back (`@Generated`) (CA-06).
- **Order of checks:** unknown collaborator (404) → Baja (409 `COLLABORATOR_TERMINATED`) → fields (400)
  (CA-07).
- **All or nothing:** one `@Transactional` method, one row, `saveAndFlush`; 503 `SERVICE_UNAVAILABLE` or
  500 `INTERNAL_ERROR`, both saying «No se guardó nada» (CA-06).

The message of `COLLABORATOR_TERMINATED` names recognitions; it becomes general, since it now serves both
operations (and SCRUM-102 later):

```
error.COLLABORATOR_TERMINATED.detail=El colaborador está de Baja: no se pueden registrar entradas en su historial. No se guardó nada.
```

## Decision 7 — Auditing the views (CA-06)

**Not done** (spec Q-1, resolved): SCRUM-254 decided on 2026-12-03 that reads of the history are not
audited. CA-06 is covered by the stored author and moment, and the "información restringida" notice is
text of the form and the card (frontend, SCRUM-252). Visibility is restricted by the existing `GET` rule
(CA-04). Nothing is added to `audit_log`.

## The response

The same mapping as recognitions; only `incident` is filled:

```json
{
  "id": 58, "type": "INCIDENT", "date": "2026-12-07",
  "title": "Ausencia sin aviso en jornada con el cliente",
  "description": "Se acordó avisar al líder y al contacto del cliente ante cualquier ausencia.",
  "loggedBy": "mperez", "loggedAt": "2026-12-07T15:02:11Z",
  "evaluation": null,
  "incident": { "type": "ATTENDANCE", "severity": "MEDIUM" },
  "roleChange": null
}
```

## Errors

Every error is ProblemDetails.

| Case | Status | Code |
|------|--------|------|
| A field missing, blank, too long or outside its list | 400 | `VALIDATION_FAILED`, `errors[]` with `REQUIRED` / `TOO_LONG` / `UNKNOWN_VALUE` per field |
| Body unreadable, or `id` not a number | 400 | `INVALID_REQUEST` |
| No token | 401 | `UNAUTHORIZED` |
| Sales / Customer Success or Guest | 403 | `FORBIDDEN` |
| Unknown collaborator | 404 | `NOT_FOUND` |
| Collaborator on Baja | 409 | `COLLABORATOR_TERMINATED` |
| Database unreachable | 503 | `SERVICE_UNAVAILABLE` |

## Code layout

| Package (`history/…`) | New or changed |
|-----------------------|----------------|
| `web` | `IncidentController` (package-private, `version = "v1"`, `@Tag(name = "Historial")`, OpenAPI in Spanish with every status above and the meaning of each code) |
| `service` | `IncidentService` (`log`); `HistoryEntryLogger` (new); `RecognitionService` uses the logger |
| `service/validator` | `IncidentRequestValidator`; `EntryTextRules` (new); `RecognitionRequestValidator` uses the rules |
| `dto/request` | `LogIncidentRequest(title, type, severity, description)`, `LogIncidentCommand(employeeId, title, type, severity, description, actor)` (texts), `ValidIncident` (enums) |
| `dto/response` | `IncidentDetail.type` becomes `IncidentType` |
| `persistence/entity` | `IncidentType` (new); `HistoryEntry.incidentType` becomes `IncidentType` |

Outside the module: `V19__incident_type_codes.sql`, the `SecurityConfig` matcher, and the messages above.

## Tests

| What | Test | Kind |
|------|------|------|
| Type codes in the database (decision 2) | Labels converted to codes; a free-text type, an incident without type or description refused (`23514`) | Migration, Testcontainers |
| Incident recorded with today's date and the author (CA-01, CA-03, CA-06) | Fixed `Clock` near midnight in Bogotá; `createdBy` is the actor; type and severity stored as codes; `createdAt` filled | Service + repository, Testcontainers |
| Fields (CA-02) | Each field missing or blank; 50/51 and 200/201 characters; trimmed spaces; unknown and lower-case codes give `UNKNOWN_VALUE`; every invalid field in one response; Spanish messages resolve | Validator, unit |
| Shared helpers (decision 3) | `HistoryEntryLogger`: 404, 409, today's date, save; `EntryTextRules`; the recognition tests still pass unchanged | Unit |
| Date cannot be chosen (CA-03) | A body with a `date` is accepted and ignored | Web, `@SpringBootTest` (random port) |
| Roles (CA-05) | 201 for Operations administrator; 403 Sales / Customer Success and Guest, nothing saved; 401 without token | Web, `@SpringBootTest` |
| Visibility (CA-04) | After saving, the timeline returns it to Operations and Sales / Customer Success, with the type code; Guest gets 403 | Web, `@SpringBootTest` |
| Baja and unknown collaborator (CA-06, CA-07) | 409 and 404, nothing saved; accepted again after returning to Activo | Service unit (Mockito) + web |
| Save failure (CA-06) | The repository fails: nothing left, 503 / 500 ProblemDetails | Service, unit |
