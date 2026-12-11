-- Executed only by the dedicated database bootstrap administrator.
-- Passwords are loaded from the ephemeral psql process environment.
\getenv migration_password DB_MIGRATION_PASSWORD
\getenv runtime_password DB_RUNTIME_PASSWORD
SELECT format('CREATE ROLE recruitflow_migration LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS PASSWORD %L', :'migration_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='recruitflow_migration') \gexec
SELECT format('CREATE ROLE recruitflow_runtime LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS PASSWORD %L', :'runtime_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='recruitflow_runtime') \gexec
ALTER DATABASE recruitflow OWNER TO recruitflow_migration;
ALTER SCHEMA public OWNER TO recruitflow_migration;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
