\set ON_ERROR_STOP on
\getenv auth_password AUTH_DB_PASSWORD
\getenv worker_password WORKER_DB_PASSWORD
\getenv lifecycle_password LIFECYCLE_DB_PASSWORD
SELECT format('CREATE ROLE memento_auth_login LOGIN NOSUPERUSER NOBYPASSRLS PASSWORD %L', :'auth_password') WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='memento_auth_login') \gexec
GRANT memento_auth TO memento_auth_login;
SELECT format('CREATE ROLE memento_worker_login LOGIN NOSUPERUSER NOBYPASSRLS PASSWORD %L', :'worker_password') WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='memento_worker_login') \gexec
GRANT memento_worker TO memento_worker_login;
SELECT format('CREATE ROLE memento_lifecycle_login LOGIN NOSUPERUSER NOBYPASSRLS PASSWORD %L', :'lifecycle_password') WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='memento_lifecycle_login') \gexec
GRANT memento_lifecycle TO memento_lifecycle_login;
