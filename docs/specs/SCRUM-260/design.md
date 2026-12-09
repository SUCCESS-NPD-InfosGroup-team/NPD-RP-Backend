# SCRUM-260 — Design

How the backend serves the rows of the «Vencimientos próximos» panel of the Tablero, described in
[spec.md](spec.md).

> **Contract.** Shared with the frontend (SCRUM-261). The new field of the response below is the
> contract; the other fields of the summary do not change.

## Overview

No new request: the Tablero summary (SCRUM-256, SCRUM-258) gains one list. Same module (`insights`),
same role (Operations administrator) and same security rule. No migration: `upcoming_event_v`
(SCRUM-179) already has every event.

| # | Request | What changes |
|---|---------|--------------|
| 1 | `GET /api/v1/insights/dashboard/summary` | Adds `upcomingEnds` (CA-01 to CA-07). `indicators.dueIn30Days` becomes its size. |

```
DashboardController (insights/web) -> DashboardService (insights/service)
  -> UpcomingEventQueryService (planner/service)
     -> UpcomingEventRepository (upcoming_event_v)
```

## Decision 1 — The rows go in the Tablero summary

**Options considered**

- **A. The frontend calls «Arribos próximos»** (`GET /api/v1/planner/upcoming-events?windowDays=30`).
  It mixes vacation starts and pending confirmations, filters one type at a time and pages by 25, so the
  panel would not match the card.
- **B. A list in the Tablero summary (chosen).** One load for the whole Tablero, in the same read-only
  transaction, so the card and the panel come from the same snapshot.
- **C. A new endpoint in `planner`.** A second load for one screen, for a list only the Tablero uses.

## Decision 2 — Every end of the window, and the card is its size

**Options considered**

- **A. The nearest N and a link for the rest.** The card would say a number the panel does not show.
- **B. Every end of the window (chosen).** The list is small by nature: at most one assignment end and
  one probation end per current person plus one contract end per active project, a few hundred at the
  most and a few tens in practice. The panel scrolls (CA-06).

`indicators.dueIn30Days` is now `upcomingEnds.size()`, so the card and the panel cannot disagree.
`UpcomingEventQueryService.countEndsWithin30Days()` has no other caller and is removed.

## Decision 3 — The rows reuse the «Arribos próximos» row

**Options considered**

- **A. A new `insights` record per row.** A copy of a ten-field record with nested parts, for the same
  data.
- **B. `UpcomingEventResponse` of `planner`, the row of «Arribos próximos» (chosen).** Same id, type, days
  left, person, team size, client, project, lead and notice (CA-07), and the frontend can reuse its row.
  `insights` receives it from the `planner` service, as AGENTS.md allows.

## The query

`UpcomingEventQueryService.endsWithin30Days()`, with the specifications, the order and the Bogota clock
the service already uses:

```java
LocalDate today = LocalDate.now(clock);
events.findBy(UpcomingEventSpecifications.upcoming(today, today.plusDays(SUMMARY_WINDOW_DAYS))
        .and(UpcomingEventSpecifications.ofKinds(END_TYPES)),
    query -> query.sortBy(LIST_ORDER).all())
```

- `upcoming(today, lastDay)`: dates from today to today + 30, both included; no pending confirmations
  (dates before today).
- `ofKinds(END_TYPES)`: `CONTRACT_END`, `ASSIGNMENT_END`, `PROBATION_END`; no `VACATION_START`.
- `LIST_ORDER`: by date and then id, the order of «Arribos próximos».
- Baja is already out of `upcoming_event_v` (CA-04). Each row is mapped with the existing `toResponse`, so
  it is the same as in «Arribos próximos».

## Contract

### 1. Summary — `GET /api/v1/insights/dashboard/summary`

No parameters. The other fields as in SCRUM-256 and SCRUM-258.

**200**

```json
{
  "indicators": { "dueIn30Days": 2, "...": "as in SCRUM-256" },
  "upcomingEnds": [
    {
      "id": "PROBATION_END-41",
      "type": "PROBATION_END",
      "date": "2026-10-18",
      "daysRemaining": 11,
      "resource": { "id": 41, "employeeNumber": "1088", "name": "Iván Castrellón", "clientRole": "QA Funcional" },
      "resourceCount": 1,
      "client": { "id": 7, "name": "TIGO" },
      "project": { "id": 15, "name": "Tigo" },
      "leader": { "id": 3, "name": "Abdiel Pinzón" },
      "notice": { "status": "NONE", "audience": null, "stage": null, "date": null }
    },
    {
      "id": "CONTRACT_END-22",
      "type": "CONTRACT_END",
      "date": "2026-10-31",
      "daysRemaining": 24,
      "resource": null,
      "resourceCount": 2,
      "client": { "id": 2, "name": "BANESCO" },
      "project": { "id": 22, "name": "Programa de automatización (DEYEL)" },
      "leader": null,
      "notice": { "status": "NONE", "audience": null, "stage": null, "date": null }
    }
  ]
}
```

- The row is exactly the one of «Arribos próximos» (SCRUM-179): same fields and meaning.
- Not paginated (Decision 2). Without ends: `"upcomingEnds": []` and `dueIn30Days` 0, still 200 (CA-05).

**Errors**: the ones of SCRUM-256 (401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 500 `INTERNAL_ERROR`); no new
codes or `messages.properties` keys.

## Security

No change: `GET /api/*/insights/**` is already only for the Operations administrator (SCRUM-256).

## Classes

| Module / package | Class | Change |
|------------------|-------|--------|
| `insights/web` | `DashboardController` | The OpenAPI description of `upcomingEnds` and of `dueIn30Days`. |
| `insights/service` | `DashboardService` | Fills `upcomingEnds` and takes `dueIn30Days` from its size. |
| `insights/dto` | `DashboardSummaryResponse` | New field `upcomingEnds`. |
| `planner/service` | `UpcomingEventQueryService` | New `endsWithin30Days()`; `countEndsWithin30Days()` removed. |

## Tests

| Test | What |
|------|------|
| `UpcomingEventQueryServiceTest` (mocked repository) | `endsWithin30Days()` maps every row in order with its type and days left; the test of the removed count goes. |
| `UpcomingEventSpecificationsTest` (Testcontainers, exists) | Already covers the window and `ofKinds`: ends in, vacations and pending confirmations out. |
| `DashboardServiceTest` (mocked planner services) | `upcomingEnds` as planner gives it and `dueIn30Days` equal to its size; without ends. |
| `DashboardControllerTest` (Testcontainers, random port) | A probation end in 10 days and a vacation start are added: the end is in `upcomingEnds` with its fields, the vacation is not, someone on Baja gives no row, and `dueIn30Days` equals the number of rows. |

## Outside the repository

Nothing in Keycloak or Railway. The frontend (SCRUM-261) reads `upcomingEnds` from the summary.
