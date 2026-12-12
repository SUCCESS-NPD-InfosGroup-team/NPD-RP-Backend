-- The incident type becomes a fixed list stored as a code, like the severity (SCRUM-251,
-- docs/specs/SCRUM-251/design.md Decision 2). Every incident now needs its title, type, severity and
-- description, as the form of HU-03 requires.

-- Only test data can have incidents (nothing wrote them before SCRUM-251); known labels keep their meaning
UPDATE history_entry
SET incident_type = CASE incident_type
        WHEN 'Asistencia'          THEN 'ATTENDANCE'
        WHEN 'Conducta'            THEN 'CONDUCT'
        WHEN 'Calidad del trabajo' THEN 'WORK_QUALITY'
        ELSE 'OTHER' END
WHERE type = 'INCIDENT';

ALTER TABLE history_entry
    ALTER COLUMN incident_type TYPE varchar(20),
    ADD CONSTRAINT history_entry_incident_type
        CHECK (incident_type IN ('ATTENDANCE', 'CONDUCT', 'WORK_QUALITY', 'OTHER')),
    DROP CONSTRAINT history_entry_incident,
    ADD CONSTRAINT history_entry_incident CHECK (type <> 'INCIDENT'
        OR (title IS NOT NULL AND description IS NOT NULL
            AND incident_type IS NOT NULL AND incident_severity IS NOT NULL));

COMMENT ON COLUMN history_entry.incident_type IS 'INCIDENT only: ATTENDANCE, CONDUCT, WORK_QUALITY or OTHER (explained in the description)';
