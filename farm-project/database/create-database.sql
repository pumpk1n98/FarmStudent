-- Database provisioning only; Flyway creates the application schema on startup.
-- Run with psql connected to the PostgreSQL maintenance database as a superuser.
SELECT 'CREATE DATABASE farm OWNER farm_app'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'farm')
\gexec
