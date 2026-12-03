# SCRUM-27 — Notice job scheduler

Jira: [SCRUM-27](https://infosgroup-sucess.atlassian.net/browse/SCRUM-27) · Epic: HE-04 Contract & Probation
Expirations Tracking · Uses: SCRUM-28 (e-mail module) · Used by: SCRUM-194 (HU-01 Sales), SCRUM-243
(HU-02 probation), SCRUM-244 (HU-03 Customer Success) · Related: SCRUM-195 (notifications migrations),
SCRUM-224 (status bar, «Próximo envío de avisos»).

## User story

\[Technical\] As the **development team**, we want **a job scheduler in the monolith** (daily, and later
biweekly and monthly jobs) **that never sends the same notice twice**, so that **alerts, reports and model
runs execute on time exactly once**.

## Acceptance criteria

The criteria come from the notice stories of sheet HE-04 of the HU Excel; this task delivers the part
every notice shares. Each notice story (SCRUM-194, SCRUM-243, SCRUM-244) only says which notices are due
on a day, to whom and with what content.

| ID | Origin | Criterion | What the job guarantees |
|----|--------|-----------|-------------------------|
| CA-01 | HU-01 CA-01, HU-02 CA-01, HU-03 CA-01 | Daily run | The notices run every day at the time of the setting `app.notifications.notice-cron` (America/Bogota), the same value the status bar shows as «Próximo envío de avisos» (SCRUM-224). |
| CA-02 | HU-01 CA-07, HU-02 CA-10, HU-03 CA-12 | No duplicate | A notice (a rule, its subject, its end date and its step, e.g. "30 days before") is e-mailed at most once, even if the job runs twice the same day (retry, restart, duplicate trigger, two instances). |
| CA-03 | HU-02 CA-11, HU-03 CA-16 | Missed run catches up | If a run is missed (the server was down at that time), the next run sends what is due once, with the real days remaining; if the application starts after today's time and today's run has not happened, it runs at startup. |
| CA-04 | HU-01 CA-08, HU-02 CA-08, HU-03 CA-08 | Delivery failure | A notice that could not be sent stays pending with the reason; it is retried automatically and arrives once when the mail service returns. A notice that can never be sent (invalid address) stops being retried and is marked failed. |
| CA-05 | HU-01 CA-03, HU-02 CA-12 | End date changes | A notice belongs to one end date: when the date changes, nothing more is sent for the old date and the steps apply again to the new one. |
| CA-06 | HU-03 CA-15 | Threshold changed with notices pending | Changing a threshold (e.g. 30 → 20 days) never sends again a step already sent for that end date. |
| CA-07 | HU-01 technical spec ("recorded in the notifications log") | Notifications log | Every notice is recorded with its rule, subject, end date, step, recipients, subject line, state, attempts, last error and send time, so the bell (HE-04-HU-05) and the tests can read it. |

## Agreed details

- **One job, several rules.** The three notice stories are rules of the same daily job, as the HU Excel
  says ("runs from the same daily scheduled job"). The vacation summary (HE-09, 1st and 15th) and the
  monthly report (HE-06) will add their own schedule on the same mechanism; they are not part of this
  task.
- **Default off.** While `NOTICE_CRON` is `-` (the default), nothing runs and the status bar shows «—»;
  no environment changes behaviour until it is set.
- **Manual run for testing.** In dev mode (`APP_DEV_MODE=true`) the Operations administrator can trigger
  a run through the API, so the E2E tests (SCRUM-270) do not wait for the clock. The no-duplicate rule
  still applies.

## Scope

**Included**

- The notifications log and the run record (migration), the daily job, the retry of failed notices, the
  catch-up at startup, the rule extension point and the manual run in dev mode.
- Tests and Javadoc.

**Out of scope**

- The rules themselves (who is due, recipients, content): SCRUM-194, SCRUM-243, SCRUM-244.
- Configuring thresholds, recipients and templates from «Avisos» (HE-04-HU-04): defaults in settings.
- The bell (HE-04-HU-05) and the biweekly / monthly jobs.

## Open questions

| # | Question | Assumption until answered |
|---|----------|---------------------------|
| SCRUM-195 | SCRUM-195 ("Migrations for notifications and due-dates tables") overlaps with the migration of this task. | This task creates the notifications log (`notice`) and the run record (`job_run`); SCRUM-195 is closed as covered, or keeps only a due-dates table if one is still needed (the upcoming events already come from the view `upcoming_event_v`, V9). To agree with its assignee. |
