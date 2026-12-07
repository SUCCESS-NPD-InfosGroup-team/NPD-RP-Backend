# SCRUM-196 — Design

How the API logs a recognition in a collaborator's history, as described in [spec.md](spec.md).

## Overview

```
POST /api/v1/history/resources/{id}/recognitions   body: { title, description }
  RecognitionController -> RecognitionService -> ResourceQueryService.get(id)   (404, Baja -> 409)
                                              -> RecognitionRequestValidator   (400, every field)
                                              -> HistoryEntryRepository.saveAndFlush
  <- 201 TimelineEntryResponse (the entry as the timeline returns it)
```

Everything lives in the `history` module, plus one security rule, one error code and the Spanish messages.
**No migration:** `history_entry` (V18) already has the `RECOGNITION` type, with `title` and `description`
required by its `CHECK`. No new setting or environment variable, and nothing changes outside the repository
(Keycloak, Railway). The endpoint is new: the current frontend is not affected.

## Decision 1 — The endpoint

**Options considered**

- **A. `POST /api/v1/history/resources/{id}/entries` with a `type`** in the body, one endpoint for the four
  kinds. But the fields, rules and permissions of each kind differ (an evaluation needs a Talent Review and a
  rating; an incident, a severity), so the body would be a union of optional fields validated by type.
- **B. One endpoint per kind (chosen):** `POST …/resources/{id}/recognitions`. Each logging story
  (SCRUM-102, SCRUM-61, this one) owns its route, its request record and its validator, and its OpenAPI is
  plain. The frontend's dialog already has one tab per kind.

The route sits in the `history` module next to the timeline (`/resources/{id}/timeline`), with
`version = "v1"` like the other controllers.

| | |
|---|---|
| Request | `{ "title": "…", "description": "…" }`; no date (spec CA-03) |
| Success | `201 Created` with the saved entry as `TimelineEntryResponse` (the same card the timeline returns) |
| `Location` | None: there is no endpoint to read one entry, the timeline is the way to read them |

Any other property in the body, such as a `date`, is ignored: Spring Boot's Jackson does not fail on unknown
properties, and the date is always taken from the clock, so a client cannot choose it even by sending one.

## Decision 2 — Who can call it

`SecurityConfig` has no rule for `POST` under `/history`: it would fall to the default
`anyRequest().hasAnyRole(all roles)` and **Sales / Customer Success would be allowed** (CA-04). A new rule,
before the default, closes it:

```java
.requestMatchers(HttpMethod.POST, "/api/*/history/resources/*/recognitions").hasRole(operationsAdministrator)
```

The rule answers 403 to Sales / Customer Success and Guest, and 401 without a token, before the controller
runs, so nothing is saved. SCRUM-102 and SCRUM-61 add their own routes to the same matcher list.
Reading stays as it is: `GET /api/*/history/**` already allows the Operations administrator and Sales /
Customer Success, and Guest gets 403 (CA-05).

## Decision 3 — The date and the author

**Date.** `LocalDate.now(clock)` with the application's `Clock` (business zone America/Bogota), set in the
service. The request has no date, so there is nothing to validate. `event_date` of the row is that day, and
the timeline's range filters work on it as on any other entry. (The comment of the column in V18 says "day the
event happened, not the day it was logged": for a recognition both are now the same day. No migration is
needed to change a comment.)

**Author.** `CurrentUser.username()` (the `preferred_username` of the token), read in the controller and
passed in the command, as the planner controllers do. It is stored in `created_by`, the same value as
`audit_log.actor`.

**Moment saved.** `created_at` is filled by the database (`DEFAULT now()`) and mapped `insertable = false`, so
a new entity would return it as `null`. The response needs it (`loggedAt`, spec CA-06). Options:

- **A. `Instant.now(clock)` in Java.** The response would show a moment slightly different from the one stored.
- **B. Re-read the row after saving** (`findById`). Inside the same transaction it returns the same managed
  entity, still `null`.
- **C. `@Generated(event = EventType.INSERT)` on `createdAt` (chosen).** Hibernate reads the value the database
  generated right after the insert, so the response and the row agree. It is one annotation on the entity,
  and a repository test checks it.

## Decision 4 — Validation

A `RecognitionRequestValidator` in `history/service/validator`, as `ProjectRequestValidator` does for projects:
it collects **every** invalid field in a single `ValidationException` (scope `recognition`), so the form can
highlight them all (CA-02).

| Field | Rule | Code |
|-------|------|------|
| `title` | Required: missing or blank | `REQUIRED` |
| `title` | At most **50** characters, after trimming | `TOO_LONG` |
| `description` | Required: missing or blank | `REQUIRED` |
| `description` | At most **200** characters, after trimming | `TOO_LONG` |

- **Trimming (spec Q-4):** the validator trims both texts, and the service saves the trimmed values; the length
  is counted on them. A text of spaces is blank, hence `REQUIRED`.
- **Why a validator and not only `@NotBlank` / `@Size` on the record:** the trimmed length and the "every error
  at once" response are the existing pattern (`ConstraintProblems`, `ValidationException`); with the
  annotations the untrimmed text would be measured.
- **The limits are API rules, not column sizes.** The column `title` is `varchar(150)` and `description` is
  `text`; the database accepts more than the API does, so the limits can change later without a migration.
  They live as two constants of the validator.

New messages in `messages.properties` (the default `validation.REQUIRED` already covers the required case):

```
validation.recognition.title.TOO_LONG=El título no puede superar los 50 caracteres.
validation.recognition.description.TOO_LONG=La descripción no puede superar los 200 caracteres.
```

## Decision 5 — A collaborator on Baja (CA-07)

**Options considered**

- **A. A field error `TERMINATED` (400).** `FieldErrorCode.TERMINATED` exists ("the person is on Baja and
  cannot be assigned"), but it belongs to a field of the body. Here the collaborator is in the **path**, not in
  the form, so there is no field to highlight.
- **B. A new error code, `COLLABORATOR_TERMINATED`, 409 Conflict (chosen).** The request is well formed; the
  state of the collaborator forbids it, like `RESOURCE_TERMINATED` (a Baja cannot be terminated again) and
  `PROJECT_INACTIVE`. The frontend can switch on the code and show the message in the dialog.
- **C. Reuse `RESOURCE_TERMINATED`.** Its message tells the user to edit the resource to change the
  termination date: wrong here.

```
error.COLLABORATOR_TERMINATED.title=Colaborador de Baja
error.COLLABORATOR_TERMINATED.detail=El colaborador está de Baja: no se pueden registrar reconocimientos. No se guardó nada.
```

**Order of the checks:** unknown collaborator (404) → Baja (409) → fields (400). The state of the person does
not depend on what was typed, and an administrator who opened the dialog and finds the person on Baja should
see that instead of field errors. A collaborator that returns to Activo or Licencia is accepted again: the
check reads the current status, nothing is stored.

The status comes from `ResourceQueryService.get(id)` (planner's `service` layer, as the module rules require):
`status.code()` equal to `BAJA`. It already throws `NotFoundException` (404) for an unknown id, and it is the
call `TimelineQueryService` makes, so the history module already depends on it. NPD leads are ordinary
employees there and are accepted.

## Decision 6 — Saving: all or nothing (CA-06)

`RecognitionService.log(LogRecognitionCommand)` is `@Transactional` and writes **one row** with
`saveAndFlush`, so a failure on the insert rolls everything back and surfaces inside the request:

- Database unreachable: the existing handler answers 503 `SERVICE_UNAVAILABLE`, whose Spanish message already
  says «No se guardó nada» (no new code).
- Any other failure: 500 `INTERNAL_ERROR`, same message.
- The `CHECK` of V18 is a second guard: a recognition without title or description cannot be stored even if
  the validator were bypassed.

There is no second write (no audit, no counters), so nothing can be left half-saved. The summary and the
timeline counts are computed on read, so they include the recognition at once.

## Decision 7 — The response

The service maps the saved entity with the existing `TimelineMapper.toEntry(entry, Map.of())` (a recognition
has no Talent Review to name), so the frontend gets exactly the card it would later read from the timeline:

```json
{
  "id": 57, "type": "RECOGNITION", "date": "2026-12-07",
  "title": "Reconocimiento de Banesco",
  "description": "El cliente destacó su trabajo en la salida a producción.",
  "loggedBy": "mperez", "loggedAt": "2026-12-07T15:02:11Z",
  "evaluation": null, "incident": null, "roleChange": null
}
```

## Errors

Every error is ProblemDetails.

| Case | Status | Code |
|------|--------|------|
| Title or description missing, blank or too long | 400 | `VALIDATION_FAILED`, `errors[]` with `REQUIRED` / `TOO_LONG` per field |
| Body unreadable, or `id` not a number | 400 | `INVALID_REQUEST` |
| No token | 401 | `UNAUTHORIZED` |
| Sales / Customer Success or Guest | 403 | `FORBIDDEN` |
| Unknown collaborator | 404 | `NOT_FOUND` |
| Collaborator on Baja | 409 | `COLLABORATOR_TERMINATED` (new) |
| Database unreachable | 503 | `SERVICE_UNAVAILABLE` |

## Code layout

| Package (`history/…`) | New |
|-----------------------|-----|
| `web` | `RecognitionController` (package-private, `version = "v1"`, `@Tag(name = "Historial")`, OpenAPI in Spanish with every status above) |
| `service` | `RecognitionService` (`log`) |
| `service/validator` | `RecognitionRequestValidator` |
| `dto/request` | `LogRecognitionRequest(title, description)`, `LogRecognitionCommand(employeeId, title, description, actor)` |
| `persistence/entity` | `HistoryEntry.createdAt` gets `@Generated(event = EventType.INSERT)` |

Outside the module: `ErrorCode.COLLABORATOR_TERMINATED`, the `POST` matcher in `SecurityConfig`, and the three
messages above in `messages.properties`.

## Tests

| What | Test | Kind |
|------|------|------|
| Recognition recorded, with today's date and the author (CA-01, CA-03, CA-06) | A fixed `Clock` near midnight in Bogotá gives the Bogotá day; `createdBy` is the actor; the saved entry is returned and `createdAt` is filled | Service + repository, Testcontainers |
| Fields (CA-02) | Blank or missing title and description; 50 and 51 characters; 200 and 201; trimmed spaces count as nothing; every invalid field comes in one response | Validator, unit |
| Date cannot be chosen (CA-03) | A body with a `date` is accepted and ignored; the entry carries today | Web, `@SpringBootTest` (random port) |
| Roles (CA-04) | 201 for Operations administrator; 403 Sales / Customer Success and Guest, with nothing saved; 401 without token | Web, `@SpringBootTest` |
| Visibility (CA-05) | After saving, the timeline returns it to Operations and Sales / Customer Success; Guest gets 403 | Web, `@SpringBootTest` |
| Baja and unknown collaborator (CA-06, CA-07) | 409 `COLLABORATOR_TERMINATED` and 404, nothing saved; the same person accepted after returning to Activo | Service unit (Mockito) + web |
| Save failure (CA-06) | The repository fails: no row is left and the error is 503 / 500 ProblemDetails | Service, unit |
| `createdAt` generated | The value after `saveAndFlush` equals the stored one | Repository, Testcontainers |
