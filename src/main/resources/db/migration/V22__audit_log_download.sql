-- Downloads of the monthly report (SCRUM-105, CA-03): the audit log also records who downloaded a month, when
-- and in which format, as a DOWNLOAD of the monthly_report row with its period and format as new values.

ALTER TABLE audit_log DROP CONSTRAINT audit_log_action_check;
ALTER TABLE audit_log ADD CONSTRAINT audit_log_action_check
    CHECK (action IN ('CREATE', 'UPDATE', 'DELETE', 'DOWNLOAD'));
