# Foundation gate evidence

Latest status, 21 December 2026: **pre-implementation foundation gate COMPLETE**. Final local-host verification passed: elevated native Windows `pnpm build` exited 0 (10 successful tasks, zero cached), all four Docker images rebuilt, the fresh Node 22/PostgreSQL foundation suite passed 17/17 with zero skips, uncached lint/typecheck passed 20 tasks, and contracts/client drift/security/Prisma/Compose/schema-drift/readiness checks passed. The owner explicitly authorized Phase 3 after this gate; the current task prepares its [backend/domain implementation plan](phase-3-implementation-plan.md) only. No Phase 3 implementation has started. See [exact commands, initial failures, and final successful results](foundation-verification-2026-12-21.md). Earlier evidence below is historical and is not the current tool inventory or gate decision.

Implemented: canonical authentication DTOs and typed TypeScript/C#/Kotlin bindings, API authentication routes, Argon2id service, Ed25519 access tokens, transactional refresh rotation/reuse revocation, reset/logout/recent-auth/session revocation, restricted local-secret mailbox and private terminal reader, encrypted durable authentication idempotency, structural Prisma models, initial SQL migration with tenant RLS/composite foreign keys/restrictive retention and authentication audit triggers, worker startup/shutdown/readiness, local Compose migration service/runtime roles and CI gates.

Exact final test command:

```powershell
node --test --test-concurrency=1 database/schema-static.test.mjs database/migration.test.mjs services/auth/tests/tokens.test.mjs services/auth/tests/concurrency.test.mjs services/auth/tests/flows.test.mjs services/auth/tests/idempotency.test.mjs services/scheduler/tests/concurrency.test.mjs services/scheduler/tests/retries.test.mjs services/scheduler/tests/recovery.test.mjs services/scheduler/tests/shutdown.test.mjs services/api/tests/integration/auth.test.mjs
```

Result: 6 passed, 0 failed, 9 skipped. All 9 skipped database/Argon2/worker/API integration tests are **BLOCKED — environment unavailable**; they are not passes.

Other checks executed:

- `node scripts/validate-contracts/validate.mjs`: passed structural contract checks (46 operations, 27 component references).
- `node scripts/generate-clients/generate.mjs`: regenerated all three languages.
- `node scripts/generate-clients/generate.mjs --check`: passed drift checks.
- `node scripts/security/check-defaults.mjs`: passed existing default checks.
- `node --check` on authentication service/delivery, API auth routes/runtime and worker entrypoint: syntax checks passed; this is not a TypeScript typecheck.
- Python PyYAML `safe_load` on OpenAPI, Compose and backend workflow: syntax parsed. Compose structure asserts required postgres/api/worker/web/migrate services and enabled worker.
- `git diff --check`: passed.

Environment-blocked: Docker/Compose execution, PostgreSQL migration rehearsal/RLS/concurrency/recovery, Argon2 native execution, Prisma schema and drift validation, TypeScript/C#/Kotlin compilation, pnpm dependency-based lint/build/test and complete CI execution. Docker/PostgreSQL/compiler dependencies are absent; package installation previously encountered registry DNS failure. Repeated unavailable infrastructure attempts were avoided.

Repository artifact still required: generate and review the pinned pnpm lockfile after dependency installation becomes available. CI retains frozen installs and must not be represented as green without that lockfile and actual execution. C#/Kotlin clients expose typed transport interfaces; real native transport implementations remain client integration work, not mocks.

Remaining validation risks: SQL/Prisma drift, native password-library/container compatibility, database transaction concurrency and API integration have not been verified by runtime execution. No claim of zero remaining defects is made. Product routes remain unavailable; Phase 3 is not authorized.

## Verification attempt — 20 December 2026

Gate remains BLOCKED; Phase 3 is not authorized. No product code, contracts, migrations or generated clients changed. No commits created or tools installed.

Tool inventory: `node --version` = v24.20.0; `pnpm --version` = 11.25.0 (both differ from required Node 22 / pnpm 10.12.1). `java -version` = Temurin 17.0.21.1. Get-Command found no docker, dotnet, kotlinc, gradle or adb; Docker Desktop, .NET and Android SDK were also absent at conventional install paths. No Gradle wrapper launcher was found. The architecture PDF was not found in repository file inventory; its product details were not revalidated.

Commands and outcomes:

- `npm view pnpm@10.12.1 version`: registry lookup attempted; no usable version result during inspection.
- With npm fetch retries disabled and timeout 15000: `npm install --prefix .local-data/toolchain --no-audit --no-fund pnpm@10.12.1 node@22` failed with ENOTFOUND registry.npmjs.org. No repeated network installation attempts.
- `pnpm --offline install --lockfile-only --ignore-scripts`: blocked by EPERM creating pnpm store project symlink. No valid pinned lockfile generated.
- The exact Node test command above was rerun: 6 passed, 0 failed, 9 skipped (blocked, not passes).
- `node scripts/validate-contracts/validate.mjs`: passed, 46 operations / 27 component references.
- `node scripts/generate-clients/generate.mjs --check`: passed.
- `node scripts/security/check-defaults.mjs`: passed.
- `pnpm contracts:validate`, `pnpm clients:check-drift`, `pnpm security:check`, `pnpm lint`, `pnpm typecheck`, `pnpm test`, `pnpm build`, `pnpm db:validate`: attempted through the installed fallback; dependency bootstrap is blocked by pnpm store EPERM. Direct Node validators above supply only their stated coverage.
- `docker version`, `dotnet --list-sdks`: command unavailable. Compose startup, migration, RLS runtime, Argon2 runtime, worker readiness/retry/recovery/concurrency, API auth flows and native builds remain blocked, not passes.

Remaining defects: none newly established by executed tests; runtime defects cannot be excluded. SQL/Prisma compatibility, native Argon2 packaging and transactional behavior remain unverified. Required pinned dependency install and lockfile review remain incomplete.

Handoff: owner restores registry DNS and installs local tools using the setup steps in docs/operations/local-development.md; Codex then completes runtime verification and any foundation fixes. This controlled task is blocked on that environment. No cloud resources or paid accounts were created.
