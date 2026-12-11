# SCRUM-265 — PR plan

One PR, `feature/SCRUM-265-monthly-report` into `develop` (the developer's decision), with one commit per
part. Each commit is under 400 changed lines, compiles and brings its own tests, so it can be reviewed on
its own. What and why: [spec.md](spec.md). How: [design.md](design.md).

| # | Part | Content | Lines | Status |
|---|------|---------|-------|--------|
| 0 | `spec` | spec, design, plan | 374 | In review |
| 1 | `report-table` | V21, `MonthlyReport`, its repository | 297 | In review |
| 2 | `report-rows` | list and movement entities and repositories | 335 | In review |
| 3 | `monthly-roster` | `ResourceQueryService.monthlyRoster()`, `findPeople()` | 164 | In review |
| 4 | `project-exits` | `AuditQueryService.projectExits()` | 264 | In review |
| 5 | `departures` | `MonthlyDepartureFinder` | 198 | In review |
| 6 | `report-generator` | `MonthlyReportGenerator` | 397 | In review |
| 7 | `report-schedule` | settings, `MonthlyReportSchedule`, two months generated | 356 | In review |
| 8 | `report-job` | `MonthlyReportRunService`, `MonthlyReportJob` | 305 | In review |
| 9 | `report-queries` | months and detail: DTOs and `MonthlyReportQueryService` | 379 | In review |
| 10 | `report-movements` | `MonthlyMovementQueryService`, reason labels | 217 | In review |
| 11 | `report-endpoints` | `MonthlyReportController`, security rule | 337 | In review |
| 12 | `report-generation-endpoint` | `MonthlyReportRunController` (dev mode) | 152 | In review |

The frontend (SCRUM-266) works against the contract of `design.md` until this PR is merged.

## Parts

1. **Report table** (Data model). `V21__create_monthly_report.sql` with the three tables and their
   comments; `MonthlyReport` (`@Version`), `MonthlyReportStatus`, `MonthlyReportRepository`. Test:
   `MonthlyReportRepositoryTest` (the entity validates, unique period, figures of a generated report).
2. **Report rows** (Data model). `MonthlyReportMember`, `MonthlyReportMovement`, `MovementType`,
   `MovementReason` and their repositories. Test: `MonthlyReportRowsRepositoryTest` (movements page by
   date and name, rows deleted with their report).
3. **Monthly list** (Decision 2). `RosterEntryRepository.findMonthlyRoster` and `findByIdIn`;
   `ResourceQueryService.monthlyRoster()` and `findPeople(ids)` with the record `RosterPerson`. Test:
   `MonthlyRosterTest` (Testcontainers).
4. **Project exits** (Decision 1). `AuditEntryRepository.findFieldChanges`; `AuditQueryService.projectExits`
   with the record `ProjectExit`. Test: `ProjectExitQueryTest`, which writes the rows through the real
   removal and Baja services.
5. **Departures** (Decision 1). `MonthlyDepartureFinder.find(month)`: the exits of the month as movements,
   without NPD leads and inactive clients. Test: `MonthlyDepartureFinderTest`.
6. **Generator** (Decisions 1–3). `MonthlyReportGenerator.generate(month)` in one transaction (replaces a
   failed or early report) and `recordFailure(month, exception)`. Test: `MonthlyReportGeneratorTest`.
7. **Schedule and settings** (Decision 3, Settings). `MonthlyReportProperties` (cron, `generate-at`,
   `first-period`), `MonthlyReportConfig`, `MonthlyReportSchedule`; the properties, `.env.example` and `-`
   in the test configuration. Tests: `MonthlyReportScheduleTest`, `MonthlyReportGenerationTest`
   (Testcontainers, two months in a row).
8. **Hourly tick** (Decision 3). `MonthlyReportRunService.runDue()` and `run(month)`;
   `reports.job.MonthlyReportJob`. Tests: `MonthlyReportRunServiceTest` (due or not, first period, retry,
   early report, a second instance), `MonthlyReportJobTest`.
9. **Months and detail** (API 1–2). `MonthlyReportState`, `MonthlyReportSummaryResponse`,
   `MonthlyReportDetailResponse`, `MonthlySeriesPoint`; `MonthlyReportQueryService` (`months`, `detail`,
   `generatedReport`). Test: `MonthlyReportQueryServiceTest`.
10. **Movements** (API 3). `MonthlyMovementResponse`, `MovementReasonResponse`, `MovementEmployeeResponse`;
    `MonthlyMovementQueryService`; the reason labels in `messages.properties`. Test:
    `MonthlyMovementQueryServiceTest`.
11. **Endpoints** (API, Security). `MonthlyReportController` (three `GET` with full OpenAPI) and
    `/api/*/reports/**` only for the Operations administrator. Test: `MonthlyReportControllerTest`
    (random port: JSON, 400, 404, 401, 403 for every other role, no generation outside dev mode).
12. **Manual generation** (API 4). `MonthlyReportRunController`, only with `app.dev-mode`. Test:
    `MonthlyReportRunControllerTest`.
