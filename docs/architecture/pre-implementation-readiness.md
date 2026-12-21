# Pre-implementation readiness

Status, 21 December 2026: **pre-implementation foundation gate COMPLETE**. Final verification passed on the owner's Windows host and local Docker Desktop engine. The owner explicitly authorized Phase 3 after successful verification. This task is limited to preparing the [Phase 3 backend/domain implementation plan](phase-3-implementation-plan.md); implementation has not started. See [exact final verification evidence](foundation-verification-2026-12-21.md).

Completed: Docker/Compose validation; native build allowlist and Argon2 runtime; Prisma generation/validation; empty-database and repeated migration deployment; restricted login roles, forced RLS and cross-tenant/service denial; SQL/Prisma drift; local logical backup/restore; complete Node 22 foundation suite (17 passed, zero skipped); uncached lint/typecheck; contracts/client drift/security-default checks; all four container builds; API health/readiness, worker readiness and web HTTP 200. Existing uncommitted handoff work was preserved.

The final elevated native Windows `pnpm build` exited 0: 10 successful tasks, zero cached. The initial non-elevated rerun still received symlink EPERM; after the owner approved Windows UAC, the same unchanged build passed in elevated local PowerShell. No Windows setting, architecture, contract, or applied migration was changed. Fresh foundation tests again passed 17/17 with zero skips; uncached lint/typecheck passed all 20 tasks; all four Docker images rebuilt; migration redeployment found no pending migrations; deployed SQL/Prisma drift was empty; API health/readiness, worker readiness, and web returned HTTP 200.

Phase 3 authority is limited to lifecycle backend/domain work owned by Codex. Its plan covers transitions, expiration/timezone/DST semantics, eligibility, Keep Forever, review generation, idempotency, events, and tests. Product decisions missing from the source specification remain prerequisites for their affected implementation tasks; authorization does not resolve those semantics implicitly. Antigravity's corresponding UI work follows stable contracts. Windows, Android, vault, notifications, and full dashboard work remain excluded. Gate completion is not production-release, device, browser-journey, dependency-audit, or security-certification approval.

The following content records the earlier source-only gate and environment attempts; its missing-Docker/dependency claims have been superseded by the current report.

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

Latest environment attempt: see [foundation evidence](foundation-evidence.md), 20 December 2026. Registry DNS and pnpm store permissions blocked tool/dependency installation; Docker and native SDKs remain unavailable. Six dependency-free tests passed and nine runtime tests were skipped. No gate status change.
