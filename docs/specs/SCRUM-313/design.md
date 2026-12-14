# SCRUM-313 — Design

How the notices find their recipients in `app_user`, described in [spec.md](spec.md).

> **Contract.** Only where the recipients come from changes. The daily run, the notifications log, the
> delivery, the retries, the catch-up and the manual run (SCRUM-27/28) do not change, nor do the
> thresholds and contents of the three rules.

## Overview

```
ClientContractEndRule / ProbationEndRule / AssignmentEndRule     notifications.service   (changed)
        │  recipients of the candidate
        ▼
NoticeRecipients.of(Role)                                        notifications.service   (new)
        │
        ▼
UserQueryService.activeEmailsWithRole(Role)                      access.service          (new method)
        │
        ▼
AppUserRepository.findByRoleAndStateOrderByEmail(role, ACTIVE)   access.persistence      (new method)
```

| Class | Package | Change |
|-------|---------|--------|
| `AppUserRepository` | `access.persistence.repository` | New derived query. |
| `UserQueryService` | `access.service` | New public method `activeEmailsWithRole(Role)`. |
| `NoticeRecipients` | `notifications.service` | New: the addresses of a role for a notice. |
| `ClientContractEndRule`, `ProbationEndRule`, `AssignmentEndRule` | `notifications.service` | Read the recipients from `NoticeRecipients`. |
| `ClientContractEndProperties`, `ProbationEndProperties`, `AssignmentEndProperties` | `notifications.service` | Lose the recipient lists; keep thresholds and form. |
| `NoticeCandidate` | `notifications.service` | Accepts an empty `to` (Decision 4). |
| `EmailMessage` | `notifications.dto` | Rejects more than 50 recipients. |
| `V23__notice_recipients_text.sql` | migration | `notice.recipients` and `notice.cc` become `text`. |

## Decision 1 — How `notifications` reads the users

| Option | For | Against |
|--------|-----|---------|
| **A. New method in `access.service`** | Follows AGENTS.md: a module uses another only through its `service` layer. One query, no Keycloak call. | One more public method in `access`. |
| B. Ask Keycloak for the users of each realm role | Keycloak owns the roles. | The daily run would depend on Keycloak being up; `app_user` already mirrors the role and the state. |
| C. `notifications` reads `AppUserRepository` directly | Fewer lines. | Breaks the rule between modules. |

**Chosen: A.**

```java
/** Addresses of the ACTIVE users with a role, in alphabetical order, for the e-mail notices (SCRUM-313). */
@Transactional(readOnly = true)
public List<String> activeEmailsWithRole(Role role)
```

It uses a derived query, `findByRoleAndStateOrderByEmail(String role, AppUserState state)`, with
`role.realmName()` and `AppUserState.ACTIVE` (spec CA-04). No handwritten SQL. `app_user.email` is already
stored in lower case and unique, so there are no duplicates to remove.

The addresses are read on every run, never cached, so a role change counts on the next run (spec CA-08).

## Decision 2 — Where the recipients are resolved

| Option | For | Against |
|--------|-----|---------|
| **A. When the candidate is built (in the rule), stored in `notice`** | The log keeps who actually got it (spec CA-09); a retry goes to the same people; the rules already work this way. | A user who becomes ACTIVE after a notice was recorded does not get that notice. |
| B. When the e-mail is delivered | A retry reaches the latest users. | The log would not say to whom the e-mail went; the HTML is already rendered for a given recipient set. |

**Chosen: A.** Nothing changes in `NoticeRunService` or `NoticeDeliveryService`.

`NoticeRecipients` is a small `@Component` so the three rules share the lookup and the tests can replace it:

```java
List<String> of(Role role)   // delegates to UserQueryService.activeEmailsWithRole
```

## Decision 3 — Recipients of each rule

| Rule | To | Cc | No `customer-success` user |
|------|----|----|----------------------------|
| `ClientContractEndRule` | `CUSTOMER_SUCCESS` | `OPERATIONS_ADMINISTRATOR` | To = Operations, no Cc, subject `subject.no-recipient` + warning (spec CA-05) |
| `ProbationEndRule` | `OPERATIONS_ADMINISTRATOR` | — | — |
| `AssignmentEndRule` | `CUSTOMER_SUCCESS` | — | To = Operations, subject `subject.no-recipient` + warning (spec CA-05) |

The message key `notice.client-contract-end.subject.no-sales` («[Sin destinatario de Sales]») is renamed
to `notice.client-contract-end.subject.no-recipient` with the text «[Sin destinatario de Customer
Success] {0}», the same as the assignment end (Sales and Customer Success are one role, spec).

## Decision 4 — No recipient, and more than 50

Both are checked in one place, `EmailMessage`, which already rejects an empty `to` with
`IllegalArgumentException`. `NoticeDeliveryService.deliver` already turns that exception into `FAILED`
with the reason in `last_error` and an `ERROR` log line, without retries. So:

- **No recipient (spec CA-06).** When there is no Operations user, the rule still returns the candidate
  with an empty `to` (so `NoticeCandidate` no longer rejects it); it is recorded with `recipients = ''`, and
  its delivery fails with «An e-mail needs at least one recipient».
  Not recording it would hide the problem: the bell and the log would show nothing. The rule also writes a
  warning naming the notice.
- **More than 50 (spec CA-07).** New check in the `EmailMessage` constructor:

  ```java
  static final int MAX_RECIPIENTS = 50;   // Resend's limit, to and cc together
  if (to.size() + cc.size() > MAX_RECIPIENTS) {
      throw new IllegalArgumentException("An e-mail can have at most 50 recipients, it has " + n);
  }
  ```

  It holds for every provider (SMTP and the log too), so the local stack behaves like Railway.

A failed notice of either kind is not sent again by the daily run (its key is already in the log). Once the
users are fixed, the next step of the same notice is sent normally.

## Decision 5 — Room for the addresses

`notice.recipients` and `notice.cc` are `varchar(2000)`. Up to 50 addresses of up to 254 characters do
not fit, and a value too long fails the insert with a `DataIntegrityViolationException`, which
`NoticeRunService.record` takes as «already recorded by another run»: the notice would be lost without a
trace. The migration changes both columns to `text`:

```sql
-- V23__notice_recipients_text.sql
ALTER TABLE notice ALTER COLUMN recipients TYPE text;
ALTER TABLE notice ALTER COLUMN cc TYPE text;
```

`ALTER ... TYPE text` from `varchar` does not rewrite the table in PostgreSQL.

## Settings and environment variables

Removed from `application.properties`, `.env.example`, the root `docker-compose.yaml` and `.env.example`,
and `DEPLOYMENT.md`:

| Removed | Was |
|---------|-----|
| `NOTICE_SALES_TO` | `app.notifications.client-contract-end.sales` |
| `NOTICE_OPERATIONS_TO` | `app.notifications.{client-contract-end,probation-end,assignment-end}.operations` |
| `NOTICE_CUSTOMER_SUCCESS_TO` | `app.notifications.assignment-end.customer-success` |

Thresholds, resend interval and the probation form stay. A leftover variable in Railway is ignored by
Spring; it is removed by hand (no change needed for the service to start).

## Tests

| Test | What it checks |
|------|----------------|
| `UserQueryServiceTest` (or integration) | Only ACTIVE users of the role, alphabetical; PENDING and other roles left out. |
| `ClientContractEndNoticeIntegrationTest` | To = Customer Success, Cc = Operations; no Customer Success → Operations with the marked subject. |
| `AssignmentEndNoticeIntegrationTest` | To = Customer Success; no Customer Success → Operations with the marked subject. |
| `ProbationEndRule` test | To = Operations; no Operations → candidate with empty `to`, delivered as `FAILED`. |
| `EmailMessageTest` | 50 recipients accepted, 51 rejected, to and cc counted together. |
| `*PropertiesTest` | Recipient properties gone; thresholds unchanged. |

The integration tests insert users in `app_user` instead of setting `NOTICE_*_TO`. The E2E of SCRUM-270
(`e2e/`) must create the Customer Success and Operations users with the addresses it reads from Mailpit.

## Changes outside the repository

- **Railway (`backend`):** delete `NOTICE_SALES_TO`, `NOTICE_OPERATIONS_TO`, `NOTICE_CUSTOMER_SUCCESS_TO` if
  they were set. Make sure the Operations and Customer Success users exist and are ACTIVE.
- **Specs:** SCRUM-194 Q-2 and SCRUM-244 Q-1 answered, pointing to this spec; SCRUM-194 CA-06 and SCRUM-244
  CA-14 replaced by CA-05 here.
