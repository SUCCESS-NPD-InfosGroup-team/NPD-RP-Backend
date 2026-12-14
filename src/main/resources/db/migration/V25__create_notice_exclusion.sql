-- People who must not receive a notice although they have its role (SCRUM-59, docs/specs/SCRUM-59/design.md
-- Decisions 1 and 3). It points to the user, so a new e-mail keeps the exclusion and a deleted user leaves it.

CREATE TABLE notice_exclusion (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    notice_setting_id bigint       NOT NULL REFERENCES notice_setting (id),
    app_user_id       bigint       NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    excluded_by       varchar(150) NOT NULL,
    excluded_at       timestamptz  NOT NULL,
    CONSTRAINT notice_exclusion_user_uk UNIQUE (notice_setting_id, app_user_id)
);

COMMENT ON TABLE notice_exclusion IS 'Users left out of one e-mail notice (HE-04-HU-04), whatever their role';
COMMENT ON COLUMN notice_exclusion.excluded_by IS 'preferred_username of who excluded the user, as audit_log.actor';
