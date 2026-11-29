-- Creates the restricted login the RUNNING app should use (finding #9).
--
-- Why: the owner login ("prayas") owns every table, so anyone who obtains it can edit or
-- delete the audit trail. The app does not need that for everyday work. Use the owner only
-- for Flyway migrations; run the app as "prayas_app", which can read and ADD audit rows but
-- never change or remove them.
--
-- Run ONCE as the postgres superuser, connected to the prayas database. Pass the new
-- password on the command line so it is never stored in this file:
--   psql -h localhost -U postgres -d prayas -v app_pw="choose-a-strong-password" -f db/create-app-role.sql

CREATE ROLE prayas_app LOGIN PASSWORD :'app_pw';
GRANT CONNECT ON DATABASE prayas TO prayas_app;
GRANT USAGE ON SCHEMA public TO prayas_app;

-- Everyday rights on every existing table...
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO prayas_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO prayas_app;
-- ...except the audit trail, which is add-only.
REVOKE UPDATE, DELETE ON audit_log FROM prayas_app;

-- Tables that future migrations create (run by the owner "prayas") get the everyday rights
-- automatically. If a future table must also be add-only, REVOKE on it in that migration.
ALTER DEFAULT PRIVILEGES FOR ROLE prayas IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO prayas_app;
ALTER DEFAULT PRIVILEGES FOR ROLE prayas IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO prayas_app;
