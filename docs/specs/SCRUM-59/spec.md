# SCRUM-59 — Configure the e-mail notices

Jira: [SCRUM-59](https://infosgroup-sucess.atlassian.net/browse/SCRUM-59) (Story, HE-04-HU-04) · Epic: HE-04
Contract & Probation Expirations Tracking · Builds on SCRUM-27 (notice job), SCRUM-194 (HU-01), SCRUM-243
(HU-02), SCRUM-244 (HU-03) and SCRUM-313 (recipients by role).

Mockups: Figma «09 · Avisos y correos» — contract end with one person excluded (node 1166-10), adding to the
exclusion list (1167-10), probation end with an invalid value (1168-10), assignment end (1169-10).

## User story

As an **Operations administrator**, I want to **configure when each notice is sent and who should not receive
it**, so that **I can adjust the notices without depending on a developer**.

## Scope change (Dec-2026, from the story)

Only two things can be changed per notice: **the send dates** (days before the end date) and **an exclusion
list** of people who must not receive it. Recipients (by role), sender, subject and body are fixed and shown
read only, with a preview of the e-mail. Templates, placeholders and the send time are not editable. There are
3 notices: client contract end, probation end and assignment end (no vacation summary).

## Acceptance criteria

| ID | Criterion | What the system guarantees |
|----|-----------|----------------------------|
| CA-01 | Configurable send dates | Changing how many days before the end date a notice is sent is used by the next daily run, without a deployment. |
| CA-02 | Both client contract notices | The first and the second notice of the client contract end (30 and 15 by default) can be changed. |
| CA-03 | Exclude a person | A person searched among the notice's recipients and added to its exclusion list gets no further e-mail of that notice, and still gets the other notices. |
| CA-04 | Remove an exclusion | A person removed from the list receives the notice again from the next send. |
| CA-05 | Recipients and content fixed | The page shows the sender, the recipients by role and the content read only; there is no way to edit the subject, the body or the recipients. |
| CA-06 | Preview | The page shows a read-only preview built with real data, listing the recipients with the excluded people struck through. |
| CA-07 | Invalid values | A number of days that is not a whole number greater than 0 is highlighted with what is wrong, and nothing is saved. |
| CA-08 | Only Operations | Guests and Customer Success (Sales) users do not see the menu entry, and the API answers 403. |
| CA-09 | Audited | Saving a change to the send dates or to an exclusion list records who, when, the previous and the new value in the audit log. |
| CA-10 | Three notices | (1) client contract end, 30 and 15 days before, to Customer Success with Operations in copy; (2) probation end, 15 days before day 90, to Operations; (3) assignment end, to Customer Success. |
| CA-11 | Sender and fallback | Already delivered by SCRUM-28 and SCRUM-313: shared sender, and Operations «[Sin destinatario de Customer Success]» when no Customer Success user is left. Excluded people count as not being recipients. |
| CA-12 | Shared layout | Already delivered by SCRUM-27: every notice uses the shared layout; the preview shows that same e-mail. |

## Agreed details

- **Sales and Customer Success are the same role** (SCRUM-313): the page says «Customer Success».
- **The assignment end keeps its three reminders** (30, 15 and 7 days, SCRUM-244). The story and the mockup
  show a single «30 días» value; the page shows the three, so no reminder of HU-03 is lost. See Q-1.
- **The probation reminders keep their interval**: after the first notice it is sent again every 7 days while
  no evaluation is logged (SCRUM-243). Only the first notice is configurable; the interval is shown as text.
- **Who can be excluded**: the ACTIVE users with a role the notice goes to (SCRUM-313). PENDING users get no
  notice, so they are not offered.
- **Exclusions apply before the fallback**: if every Customer Success user is excluded, HU-01 and HU-03 go to
  Operations marked «[Sin destinatario de Customer Success]», as if there were none (CA-11).
- **A change never sends a step again**: a notice already sent for an end date is not sent again because its
  days changed (SCRUM-27 rule contract, SCRUM-244 CA-15).

## Out of scope

- The «Historial de envíos» button of the mockup (the notice log screen) and the «Próximo envío de avisos» of
  the status bar: not in the acceptance criteria.
- Turning a notice off (the «Activo» badge is shown, always on).
- Editing recipients, sender, subject, body, templates or send time (removed by the scope change).
- The vacation summary notice (T-21).

## Open questions

- **Q-1**: should the assignment end have only one reminder, as the mockup shows? Until answered, the three
  reminders of SCRUM-244 stay, each configurable.
