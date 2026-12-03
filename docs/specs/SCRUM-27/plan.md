# SCRUM-27 — PR plan

PRs in merge order, each under 400 changed lines with its own tests. What and why: [spec.md](spec.md).
How: [design.md](design.md).

| # | Branch | Depends on | Estimate | Status |
|---|--------|------------|----------|--------|
| 0 | `docs/SCRUM-27-notice-job-spec` | — | docs (~330) | Pending |
| 1 | `feature/SCRUM-27-notice-log` | PR 0 | 309 | Pending |
| 2 | `feature/SCRUM-27-notice-delivery` | PR 1, SCRUM-28 PR 1a | ~300 | Pending |
| 3 | `feature/SCRUM-27-notice-run` | PR 2, SCRUM-28 PR 3 | ~390 | Pending |
| 4 | `feature/SCRUM-27-manual-run` | PR 3 | ~220 | Pending |

After PR 3 the notice stories (SCRUM-194, SCRUM-243, SCRUM-244) only add a `NoticeRule` bean each. PR 4
is needed by the E2E notifications test (SCRUM-270).

## 0. Spec, design and plan — docs

This folder.

## 1. Notifications log — part 1 of 4

Design: Decision 2 (`notice`).

- `V16__create_notice.sql` (`notice`).
- `Notice`, `NoticeStatus`, `NoticeType` entities; `NoticeRepository`
  (`existsByTypeAndSubjectKeyAndDueDateAndStep`, `findByStatusOrderByCreatedAtAscIdAsc`).
- Tests: `NoticePersistenceTest` (Testcontainers).

## 2. Delivery and retries — part 2 of 4

Design: Decision 4 (delivery, retries).

- `NoticeDeliveryService` (`deliver`, `retryPending`); `retryDelay` and `maxAttempts` in
  `NoticeScheduleProperties` and `application.properties`.
- Tests: `NoticeDeliveryServiceTest`.

## 3. Daily run — part 3 of 4

Design: overview, rule contract, Decisions 1, 2 (`job_run`), 3 and 4 (catch-up).

- `V17__create_job_run.sql`; `JobRun` (`Persistable`), `JobRunId`, `JobRunRepository`.
- `NoticeRule`, `NoticeCandidate`, `NoticeRunService`, `NoticeJob`, `SchedulingConfig`.
- Tests: `JobRunPersistenceTest`, `NoticeRunServiceTest`, `NoticeJobTest`.

## 4. Manual run in dev mode — part 4 of 4

Design: Decision 5.

- `NoticeRunController`, `NoticeRunResponse`, the route in `SecurityConfig`, its OpenAPI description.
- Tests: `NoticeRunControllerTest`.
