# SCRUM-59 — Plan

PRs in merge order, all into `develop` of their repository. Each one under 400 changed lines, with its own
tests. Backend PRs 1 to 4 are stacked: each one starts from the previous branch, so merge them in order.

| # | Repo · branch | Content | Est. lines | Depends on | Status |
|---|---------------|---------|-----------:|------------|--------|
| 0 | backend · `docs/SCRUM-59-notice-settings-spec` | `docs/specs/SCRUM-59/` (spec, design, plan). | 253 | — | In review: [#224](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/224) |
| 1a | backend · `feature/SCRUM-59-notice-settings-table` | `V24__create_notice_setting.sql` with the seed; `NoticeSetting` entity and repository; `NoticeSettingsService.sendDays`; tests. | 179 | 0 | In review: [#225](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/225) |
| 1b | backend · `feature/SCRUM-59-notice-send-days` | The three rules read the days from `NoticeSettingsService`; client contract and assignment end properties removed, probation keeps the interval and the form; tests. | 329 | 1a | In review: [#226](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/226) |
| 2 | backend · `feature/SCRUM-59-notice-exclusions` | `V25__create_notice_exclusion.sql`; `NoticeExclusion` entity and repository; `UserQueryService.activeUsersWithRole`; `NoticeRecipients.of(role, type)` without the excluded users; rules use it; tests. | ~250 | 1b | In review: [#227](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/227) |
| 3a | backend · `feature/SCRUM-59-notice-settings-read` | `NoticeKind`; `NoticeSettingsQueryService.detail` and its responses; tests. | 385 | 2 | In review: [#228](https://github.com/SUCCESS-NPD-InfosGroup-team/NPD-RP-Backend/pull/228) |
| 3b | backend · `feature/SCRUM-59-notice-settings-endpoints` | `NoticeSettingsQueryService.list`; `GET` list and detail (`NoticeSettingController`), security rule, OpenAPI; tests. | ~260 | 3a | In review |
| 3c | backend · `feature/SCRUM-59-notice-settings-save` | `PUT` with validation (`sendDays`, `excludedUserIds`) and audit, `lastChange` in the detail, messages; tests. | ~350 | 3b | Pending |
| 4 | backend · `feature/SCRUM-59-notice-preview` | `NoticeRule.preview` in the three rules; `GET …/preview`; tests. | ~300 | 3c | Pending |
| 5 | frontend · `feature/SCRUM-59-notice-settings-page` | API service and types; the page reads the three notices, recipients and exclusions; the mock (`AvisosContext`, `AvisoEditor`, vacation notice) removed; tests. | ~350 | 3c | Pending |
| 6 | frontend · `feature/SCRUM-59-notice-settings-edit` | Editing the days with validation, the exclusion search, «Descartar» and «Guardar cambios», «Último cambio»; tests. | ~350 | 5 | Pending |
| 7 | frontend · `feature/SCRUM-59-notice-preview` | Preview panel with the struck-through recipients and the e-mail in an `iframe`; tests. | ~200 | 4, 6 | Pending |
