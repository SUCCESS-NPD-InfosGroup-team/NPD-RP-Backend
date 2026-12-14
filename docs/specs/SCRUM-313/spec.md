# SCRUM-313 — E-mail notices go to the platform users with the matching role

Jira: [SCRUM-313](https://infosgroup-sucess.atlassian.net/browse/SCRUM-313) (Bug) · Epic: HE-04 Contract &
Probation Expirations Tracking · Fixes: SCRUM-194 (HU-01), SCRUM-243 (HU-02), SCRUM-244 (HU-03).

## Problem

The three HE-04 e-mail notices take their recipients from environment variables (`NOTICE_SALES_TO`,
`NOTICE_OPERATIONS_TO`, `NOTICE_CUSTOMER_SUCCESS_TO`), not from the users of the platform. That was an
assumption written in the open questions of the stories (SCRUM-194 Q-2, SCRUM-244 Q-1), and the developer
answered it the other way (2026-12-14): the notices go to the users who have the role in the platform.

With fixed addresses, a user who gets or loses a role does not start or stop receiving the notices, and
Railway needs addresses that nobody keeps in step with the user list.

## User story

As an **Operations administrator or Customer Success member** with an active account in the platform, I
want to **receive the e-mail notices of my role**, so that **who is notified follows the user list of the
platform, with no address to configure anywhere else**.

## Agreed details (2026-12-14)

- **Sales and Customer Success are the same role.** The platform has no Sales role: «Sales» in HU-01 means
  the `customer-success` users.
- **Only ACTIVE users.** A user in state `PENDING` (invited, never entered the platform) receives nothing.
- **At most 50 recipients per e-mail** (the limit of Resend). Above it the notice is not sent: it is marked
  failed with the reason and an error is written to the log. Choosing who exactly receives each notice (an
  exclusion list) is future work.

## Acceptance criteria

| ID | Criterion | What the backend guarantees |
|----|-----------|-----------------------------|
| CA-01 | Client contract end (HU-01) | The notice goes to every ACTIVE `customer-success` user, with every ACTIVE `operations-administrator` user in copy. |
| CA-02 | Probation end (HU-02) | The notice goes to every ACTIVE `operations-administrator` user, without copy. |
| CA-03 | Assignment end (HU-03) | The reminder goes to every ACTIVE `customer-success` user, without copy. |
| CA-04 | Only ACTIVE users | A `PENDING` user of the role receives nothing. |
| CA-05 | No Customer Success user | HU-01 and HU-03 go to Operations only, the subject marked «[Sin destinatario de Customer Success]», and a warning is written to the log (replaces SCRUM-194 CA-06 and SCRUM-244 CA-14). |
| CA-06 | No Operations user | A notice with no recipient at all is not sent: it is recorded, marked failed with the reason, and an error is written to the log. |
| CA-07 | More than 50 recipients | A notice whose recipients and copies add up to more than 50 is not sent: it is marked failed with the reason and an error is written to the log. |
| CA-08 | Role changes | A user who gets or loses the role, or becomes ACTIVE, is in or out of the next notices, without restarting the backend. |
| CA-09 | Recipients kept in the log | The addresses actually used are stored in the notifications log (`notice.recipients`, `notice.cc`) when the notice is recorded; a retry goes to those same addresses. |
| CA-10 | No recipient settings | The `NOTICE_SALES_TO`, `NOTICE_OPERATIONS_TO` and `NOTICE_CUSTOMER_SUCCESS_TO` settings no longer exist. |

## Scope

Included:

- Reading the recipients of the three notices from `app_user` by role and state.
- The 50-recipient limit and the failure when a notice has no recipient.
- Removing the recipient settings from the backend, the local stack and the deployment guide.
- Answering SCRUM-194 Q-2 and SCRUM-244 Q-1 in their specs.

Out of scope:

- Choosing who exactly receives each notice (exclusion list), and editing recipients from «Avisos»
  (HE-04-HU-04).
- A Sales role.
- Notices already recorded: they keep the addresses they were recorded with.

## Open questions

None.
