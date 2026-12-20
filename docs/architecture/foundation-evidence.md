# Foundation gate evidence

Status: implementation wired in source; pre-implementation gate remains BLOCKED pending execution of mandatory environment-dependent verification.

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
