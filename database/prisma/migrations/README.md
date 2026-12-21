# Local foundation migration

202612200001_local_foundation creates the current schema from an empty PostgreSQL 17 database. The previous scaffold had no applied migrations or tables. A nonempty independently deployed database requires explicit baselining and data review; do not force this migration over it.

Run with the database owner through the one-shot migration service. Runtime login roles must be NOSUPERUSER NOBYPASSRLS and members only of their assigned NOLOGIN group. Authentication has access only to account/credential/session/one-time-token tables. Worker access is limited to jobs. Tenant connections set memento.user_id transaction-locally after authentication, never from caller-supplied tenant identifiers. RLS does not replace application checks.

Audit and recovery relations use RESTRICT. Runtime roles cannot delete audit history; separate owner-reviewed retention work is required. Session consumed-token hashes must survive until the entire token family expires. Never delete rotation history early.

Rollback: stop API/worker, restore a verified pre-migration backup into a separate database, verify counts and ownership, and switch the local connection configuration. Do not ship a destructive down migration or rewrite this migration after application. Prefer additive forward repair. Empty-database application, repeated deployment, RLS denial, schema comparison, and a disposable logical restore were verified on 21 December 2026; see [foundation verification](../../../docs/architecture/foundation-verification-2026-12-21.md).

The schema includes structural lifecycle/location/rule/review/operation/trash/sync/command/watch-root/protection/settings models from PDF section 8.1, tenant UUID ownership, restrictive relations, and a canonical local vault link. Prisma validation, migration rehearsal and schema-drift comparison remain mandatory before rollout. No product behavior is enabled by these tables.
