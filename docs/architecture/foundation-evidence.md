# Foundation implementation evidence

This change adds executable Ed25519 JWT, opaque-token hashing, cookie and recent-auth primitives; a parameterized Argon2id adapter; PostgreSQL refresh rotation with family serialization and committed reuse revocation; and a transactional database-only durable-job execution primitive.

These modules are not wired into API routes or the worker entrypoint. No authentication availability or queue readiness is claimed. The worker must remain disabled until startup, roles/RLS, handler registration, shutdown and integration tests exist. Password hashing requires the pinned argon2 package, which has not been installed or executed here.

Verified commands:

- node --test services/auth/tests/tokens.test.mjs: 3 passed.
- node --check services/auth/src/refresh.ts: passed syntax check only.
- node --check services/auth/src/passwords.ts: passed syntax check only.
- node --check services/scheduler/src/jobs.ts: passed syntax check only.
- node scripts/validate-contracts/validate.mjs: passed existing structural validator.
- node scripts/generate-clients/generate.mjs --check: passed existing enum/operation generator; typed DTO clients remain incomplete.
- node scripts/security/check-defaults.mjs: passed existing default checks.
- git diff --check: passed.

BLOCKED — environment unavailable: PostgreSQL/RLS/refresh-concurrency/job-recovery integration tests, Compose startup, container builds, Argon2id runtime, TypeScript typecheck and dependency-based builds. Docker/PostgreSQL/compiler dependencies are unavailable in this environment.

Remaining code gaps: registration/login/reset/verification/logout/revocation API wiring, local secret adapter, complete schema and SQL/RLS migration, canonical typed DTO clients, worker process startup/shutdown, actual readiness checks and complete CI runtime gates. Gate remains incomplete. Phase 3 must not begin.
