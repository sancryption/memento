# Pre-implementation readiness

Status: BLOCKED pending runtime verification and the remaining code gaps below. Phase 3 must not begin.

Implemented in source: authentication DTO generation; authentication service/routes; local one-time-secret mailbox and private terminal reader; structural Prisma models; initial SQL migration with forced RLS and tenant-preserving foreign keys; PostgreSQL worker entrypoint, readiness and transactional job execution; Compose setup and limited runtime roles; database-backed security/concurrency tests and CI wiring.

Verified locally: token/security primitive tests; Node syntax checks; existing contract/default validators; generated-client drift. Database-dependent tests are skipped when TEST_DATABASE_URL is absent and must be reported as BLOCKED, never passed.

Mandatory code/verification gaps:

- Dependency installation, TypeScript/Prisma validation and runtime execution remain unverified.
- Prisma migrate deploy is wired for versioned upgrades; migration/runtime execution remains unverified.
- Durable encrypted authentication idempotency, typed session list/revoke bindings and multi-key verification overlap are implemented; their runtime/compiled verification remains pending.
- Integration tests include API-level assertions, RLS denial, token-family concurrency and job recovery/shutdown; they need actual PostgreSQL execution and broader runtime-role denial coverage.
- Worker shutdown/recovery tests exist but have not executed against PostgreSQL.
- CI frozen installs require a generated reviewed pnpm lockfile; none exists in this checkout.

No product phase is authorized until the mandatory gate is completed and verified.
