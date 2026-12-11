-- Disposable CI database only. Never use this test password for deployment.
CREATE ROLE recruitflow_ci_runtime LOGIN NOSUPERUSER NOCREATEROLE NOCREATEDB NOBYPASSRLS
    PASSWORD 'ci-runtime-only-password';
