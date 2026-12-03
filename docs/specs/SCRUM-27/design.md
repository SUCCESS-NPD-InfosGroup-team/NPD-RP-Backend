# SCRUM-27 — Design

How the backend runs the e-mail notices, described in [spec.md](spec.md).

> **Contract.** The notice stories (SCRUM-194, SCRUM-243, SCRUM-244) implement `NoticeRule` and nothing
> else; the job does the rest. The manual-run endpoint is the contract of the E2E tests (SCRUM-270).

## Overview

```
@Scheduled(cron = notice-cron)        every app.notifications.retry-delay        ApplicationReadyEvent
        │                                         │                                      │
        ▼                                         ▼                                      ▼
NoticeJob.runDaily()  ──►  NoticeRunService.run(today)       NoticeRunService.retryPending()   catch-up (Decision 4)
                              │ 1. claim the day in job_run (Decision 3)
                              │ 2. for each NoticeRule: dueOn(today) → candidates
                              │ 3. record each candidate in notice (unique key, Decision 2)
                              ▼
                        NoticeDeliveryService.deliver(notice)  ──►  EmailSender (SCRUM-28)
                              PENDING → SENT | PENDING (retryable, attempts+1) | FAILED
```

| Class | Package | Role |
|-------|---------|------|
| `NoticeRule` | `notifications.service` | Extension point, one bean per notice story. |
| `NoticeCandidate` | `notifications.service` | A notice a rule says is due today. |
| `NoticeRunService` | `notifications.service` | Claims the run, asks the rules, records the notices. |
| `NoticeDeliveryService`, `NoticeDeliveryProperties` | `notifications.service` | Sends one notice and saves its outcome; retries. |
| `NoticeJob` | `notifications.job` | `@Scheduled` methods and the catch-up at startup. |
| `NoticeRunController` | `notifications.web` | `POST /api/v1/notifications/runs` (dev mode only). |
| `Notice`, `JobRun` | `notifications.persistence.entity` | The two tables (`notice` in PR 1, `job_run` in PR 3). |
| `NoticeRepository`, `JobRunRepository` | `notifications.persistence.repository` | Spring Data JPA. |
| `SchedulingConfig` | `shared.config` | `@EnableScheduling`, one scheduler thread. |

```java
public interface NoticeRule {
	NoticeType type();                                  // CLIENT_CONTRACT_END, PROBATION_END, ASSIGNMENT_END
	List<NoticeCandidate> dueOn(LocalDate today);       // only what is due today, see "Rule contract"
}

public record NoticeCandidate(String subjectKey, LocalDate dueDate, int step, List<String> to,
		List<String> cc, String subject, NoticeContent content, List<String> attachments) { }
```

**Rule contract** (what SCRUM-194/243/244 must respect):

- `subjectKey` names what the notice is about, stable over time: `project:12`, `employee:45`,
  `client:3` (HU-03 CA-10 groups by client and date).
- `step` is the position of the notice for that end date (1 = first, 2 = second…), **not** the number of
  days, so a changed threshold does not create a new notice (spec CA-06).
- A rule returns, for each subject and end date, only the **latest step already reached** whose end date
  has not passed. A run missed on the 30-day day and done on the 14-day day sends step 2 only, with the
  real days remaining (spec CA-03).
- `attachments` are classpath names under `mail/attachments/` (the probation evaluation form), so a retry
  can attach them again.

## Decision 1 — Spring's `@Scheduled`, no extra library

**Options considered**

- **A. Quartz (`spring-boot-starter-quartz`).** Persistent triggers and clustering, but 11 tables of its
  own and much more than one daily job needs.
- **B. ShedLock.** Prevents two instances from running the same job, but it is a new dependency and the
  no-duplicate guarantee still has to be in the data (a retry or a restart is not a second instance).
- **C. `@Scheduled` + a unique key in the database (chosen).** Railway runs one instance; the unique key
  of Decision 2 is what guarantees spec CA-02 in every case, including two instances.

```java
@Scheduled(cron = "${app.notifications.notice-cron}", zone = "America/Bogota")
void runDaily() { runService.run(LocalDate.now(clock)); }

@Scheduled(fixedDelayString = "${app.notifications.retry-delay}", initialDelayString = "${app.notifications.retry-delay}")
void retryPending() { deliveryService.retryPending(); }
```

`-` in `notice-cron` is `Scheduled.CRON_DISABLED`, so `runDaily` stays off with the default (SCRUM-224
Decision 4). `retryPending` only finds work after a run, so it is harmless while disabled.

## Decision 2 — The notifications log and its unique key

Migration `V16__create_notice.sql` (PR 1):

```sql
CREATE TABLE notice (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type        varchar(40)   NOT NULL
        CHECK (type IN ('CLIENT_CONTRACT_END', 'PROBATION_END', 'ASSIGNMENT_END')),
    subject_key varchar(80)   NOT NULL,
    due_date    date          NOT NULL,
    step        integer       NOT NULL CHECK (step > 0),
    recipients  varchar(2000) NOT NULL,           -- "to" addresses, comma separated
    cc          varchar(2000),
    subject     varchar(200)  NOT NULL,
    html        text          NOT NULL,           -- rendered once: a retry sends exactly the same e-mail
    text_body   text          NOT NULL,
    attachments varchar(500),
    status      varchar(20)   NOT NULL CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    attempts    integer       NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_error  varchar(500),
    created_at  timestamptz   NOT NULL,
    sent_at     timestamptz,
    version     integer       NOT NULL DEFAULT 0,
    CONSTRAINT notice_uk UNIQUE (type, subject_key, due_date, step),
    CONSTRAINT notice_sent_at_ck CHECK ((status = 'SENT') = (sent_at IS NOT NULL))
);
CREATE INDEX notice_pending_ix ON notice (created_at) WHERE status = 'PENDING';
```

Migration `V17__create_job_run.sql` (PR 3, with the run that uses it):

```sql
CREATE TABLE job_run (
    job_name    varchar(60) NOT NULL,
    run_date    date        NOT NULL,
    started_at  timestamptz NOT NULL,
    finished_at timestamptz,
    notices     integer,
    CONSTRAINT job_run_pk PRIMARY KEY (job_name, run_date)
);
```

`step` and `attempts` are `integer`, not `smallint`, so they match the `Integer` fields Hibernate validates
(`ddl-auto=validate`).

- **`notice_uk` is the guarantee of spec CA-02.** Before inserting, `NoticeRunService` skips candidates
  that `NoticeRepository.existsByTypeAndSubjectKeyAndDueDateAndStep(...)`; if two runs race anyway, the
  second insert fails with `DataIntegrityViolationException`, which is caught and logged as "already
  recorded". Each candidate is inserted in its own transaction (`REQUIRES_NEW`), so one duplicate never
  rolls back the others.
- **`due_date` in the key is spec CA-05**: a new end date is a new key, and the old date's notices stay
  in the log but are never sent again.
- **`step` instead of days is spec CA-06** (see the rule contract).
- The rendered `html`, `text_body` and recipients are stored, so a retry the next hour sends the same
  e-mail even if the data changed in between, and the log shows what was sent.

## Decision 3 — One daily run per day

`NoticeRunService.run(today)` first saves `job_run('daily-notices', today)`. If the row already exists
(`existsById` or the primary-key violation), the run logs "already ran today" and stops. The id is assigned
(job and day), so `JobRun` implements `Persistable` and is always inserted as new: a plain `save()` would
merge into the existing day instead of failing on `job_run_pk`. The manual run
(Decision 5) skips this claim, because its purpose is to run again; the unique key of Decision 2 still
prevents duplicate e-mails. `finished_at` and `notices` are written at the end, for the logs and a future
status screen.

## Decision 4 — Delivery, retries and catch-up

`NoticeDeliveryService.deliver(notice)` builds the `EmailMessage` from the row, with
`idempotencyKey = "notice-" + id` (SCRUM-28 Decision 1), and calls `EmailSender.send`:

| Outcome | Saved |
|---------|-------|
| accepted | `SENT`, `sent_at = now`, `attempts + 1` |
| `EmailDeliveryException` with `retryable = true` | stays `PENDING`, `attempts + 1`, `last_error` |
| not retryable, or `attempts` reaches `app.notifications.max-attempts` (default 6) | `FAILED`, `last_error`, logged as `ERROR` |

- **Retry (spec CA-04):** `retryPending()` runs every `app.notifications.retry-delay` (default `PT30M`)
  and delivers every `PENDING` notice, oldest first. Six attempts every 30 minutes cover a three-hour
  outage. The `version` column makes two concurrent deliveries of the same row fail on the second save,
  and Resend's idempotency key stops the second e-mail.
- **Catch-up (spec CA-03):** on `ApplicationReadyEvent`, if the cron is enabled, today's run has not been
  claimed and today's cron time has already passed (`CronExpression.next(start of today) <= now`), the
  job runs once. Missed earlier days are covered by the rule contract (latest step reached).
- Every send, failure and skip is logged at `INFO`/`WARN` with the notice id, never with the e-mail body.

## Decision 5 — Manual run in dev mode

```
POST /api/v1/notifications/runs        → 200 { "recorded": 3, "sent": 3, "failed": 0, "pending": 0 }
```

- Only when `app.dev-mode=true` (the controller is `@ConditionalOnBooleanProperty("app.dev-mode")`), so
  it does not exist on Railway production; only the Operations administrator (403 for the rest, 401
  without a token), added to `SecurityConfig`.
- Optional `?date=2026-12-10` to run as if it were that day (E2E: "30 days before" without waiting).
- It runs the rules and delivers synchronously, so the test can read Mailpit right after the answer.

## Settings

```properties
# Already there (SCRUM-224): daily send, Spring cron in Bogota time, "-" = off
app.notifications.notice-cron=${NOTICE_CRON:-}
# Retry of the notices that could not be sent, and attempts before giving up
app.notifications.retry-delay=${NOTICE_RETRY_DELAY:PT30M}
app.notifications.max-attempts=6
```

`retryDelay` (`Duration`) and `maxAttempts` (`@Min(1)`) go in a record of their own,
`NoticeDeliveryProperties`, with the same `app.notifications` prefix: `NoticeScheduleProperties` keeps only
the schedule the status bar reads (SCRUM-224), so its tests do not change.

**Outside the repository:** Railway backend service `NOTICE_CRON=0 0 7 * * *` (07:00 Bogota) once
SCRUM-194 is merged; infra `docker-compose.yaml` the same value, or leave `-` and use the manual run.

## Tests

- `NoticeRunServiceTest` (unit, rules and repositories mocked): day already claimed → nothing; a
  candidate already recorded → skipped; the race (`DataIntegrityViolationException`) → the other
  candidates still recorded; the manual run does not claim the day.
- `NoticeDeliveryServiceTest` (unit, `EmailSender` mocked): sent, retryable failure, permanent failure,
  max attempts reached, idempotency key built from the id.
- `NoticePersistenceTest` (Testcontainers + Flyway): `notice_uk` rejects the duplicate, a new `due_date`
  or `step` is accepted, the pending query, `sent_at` only with `SENT`.
- `JobRunPersistenceTest` (Testcontainers): a second claim of the same day fails, a claimed day read back
  can be finished.
- `NoticeJobTest`: catch-up runs only when enabled, unclaimed and past today's time (fixed `Clock`).
- `NoticeRunControllerTest`: 200 for Operations administrator, 403 other roles, 401 without token, bean
  absent with `app.dev-mode=false`.
