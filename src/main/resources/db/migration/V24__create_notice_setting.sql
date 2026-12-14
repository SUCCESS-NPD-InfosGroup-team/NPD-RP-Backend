-- Send days of each e-mail notice, changed by the Operations administrator from the «Avisos» page
-- (SCRUM-59, docs/specs/SCRUM-59/design.md Decision 1). The rules read them on every run, so a change needs no
-- deployment. Seeded with the values the application settings had until now.

CREATE TABLE notice_setting (
    id        bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type      varchar(40) NOT NULL UNIQUE,
    send_days integer[]   NOT NULL
);

COMMENT ON TABLE notice_setting IS 'Settings of each e-mail notice (HE-04-HU-04), one row per notice type';
COMMENT ON COLUMN notice_setting.type IS 'Notice type, as notice.type';
COMMENT ON COLUMN notice_setting.send_days IS 'Days before the end date of each notice, from the first to the last';

INSERT INTO notice_setting (type, send_days) VALUES
    ('CLIENT_CONTRACT_END', '{30,15}'),
    ('PROBATION_END', '{15}'),
    ('ASSIGNMENT_END', '{30,15,7}');
