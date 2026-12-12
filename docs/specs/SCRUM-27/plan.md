# SCRUM-27 — PR plan

PRs in merge order, each under 400 changed lines with its own tests. What and why: [spec.md](spec.md).
How: [design.md](design.md).

| # | Branch | Depends on | Estimate | Status |
|---|--------|------------|----------|--------|
| 0 | `docs/SCRUM-27-notice-job-spec` | — | docs (~330) | Merged ([#136](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/136)) |
| 1 | `feature/SCRUM-27-notice-log` | PR 0 | 309 | Merged ([#140](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/140)) |
| 2 | `feature/SCRUM-27-notice-delivery` | PR 1, SCRUM-28 PR 1a | 354 | Merged ([#141](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/141)) |
| 3a | `feature/SCRUM-27-run-record` | PR 2, SCRUM-28 PR 3 | 280 | Merged ([#143](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/143)) |
| 3b | `feature/SCRUM-27-notice-run` | PR 3a | 356 | Merged ([#144](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/144)) |
| 3c | `feature/SCRUM-27-notice-job` | PR 3b | 203 | Merged ([#145](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/145)) |
| 4 | `feature/SCRUM-27-manual-run` | PR 3b | ~250 | In review |

After PR 3c the notice stories (SCRUM-194, SCRUM-243, SCRUM-244) only add a `NoticeRule` bean each. PR 4
is needed by the E2E notifications test (SCRUM-270).

## 0. Spec, design and plan — docs

This folder.

## 1. Notifications log — part 1 of 6

Design: Decision 2 (`notice`).

- `V16__create_notice.sql` (`notice`).
- `Notice`, `NoticeStatus`, `NoticeType` entities; `NoticeRepository`
  (`existsByTypeAndSubjectKeyAndDueDateAndStep`, `findByStatusOrderByCreatedAtAscIdAsc`).
- Tests: `NoticePersistenceTest` (Testcontainers).

## 2. Delivery and retries — part 2 of 6

Design: Decision 4 (delivery, retries).

- `NoticeDeliveryService` (`deliver`, `retryPending`); `NoticeDeliveryProperties` (`retryDelay`,
  `maxAttempts`) and `application.properties`.
- Tests: `NoticeDeliveryServiceTest`.

## 3a. Run record and rule contract — part 3 of 6

Design: rule contract, Decisions 2 (`job_run`) and 3.

- `V17__create_job_run.sql`; `JobRun` (`Persistable`), `JobRunId`, `JobRunRepository`.
- `NoticeRule`, `NoticeCandidate`.
- Tests: `JobRunPersistenceTest`.

## 3b. Daily run — part 4 of 6

Design: overview, Decisions 2, 3 and 4 (delivery after recording).

- `NoticeRunService` (`run`, `runNow`, `ranOn`), `NoticeRunResult`.
- Tests: `NoticeRunServiceTest`.

## 3c. Schedule and catch-up — part 5 of 6

Design: Decisions 1 and 4 (catch-up).

- `NoticeJob` (`@Scheduled` daily run and retry, catch-up on `ApplicationReadyEvent`), `SchedulingConfig`.
- Tests: `NoticeJobTest`.

## 4. Manual run in dev mode — part 6 of 6

Design: Decision 5.

- `NoticeRunController`, `NoticeRunResponse`, the route in `SecurityConfig`, its OpenAPI description.
- Tests: `NoticeRunControllerTest`, `NoticeRunControllerDisabledTest`.
