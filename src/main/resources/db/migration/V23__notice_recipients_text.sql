-- The notices go to every ACTIVE user of a role (SCRUM-313, docs/specs/SCRUM-313/design.md Decision 5): up
-- to 50 addresses of up to 254 characters do not fit in varchar(2000), and a failed insert would be taken
-- as a notice already recorded. From varchar to text PostgreSQL does not rewrite the table.
ALTER TABLE notice ALTER COLUMN recipients TYPE text;
ALTER TABLE notice ALTER COLUMN cc TYPE text;
