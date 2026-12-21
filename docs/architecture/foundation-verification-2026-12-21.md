# Foundation verification — 21 December 2026

Latest decision: **pre-implementation foundation gate COMPLETE** after the final successful native Windows build and verification rerun. The owner explicitly authorized Phase 3 following completion and requested an [implementation plan only](phase-3-implementation-plan.md). No Phase 3 lifecycle, native-client, vault, notification, or dashboard features were implemented. Earlier attempts and limitations below are preserved as historical evidence.

## Final closure rerun and owner authorization

Verified on 21 December 2026, completed after owner-approved Windows UAC elevation. No source defect was found requiring a new code fix. Architecture, contracts, generated clients, and applied migrations were unchanged during this final verification/planning task.

| Rerun command/check | Actual final result |
| --- | --- |
| `$env:TURBO_FORCE='true'; pnpm build` in elevated local Windows PowerShell | **PASS, exit 0; 10/10 tasks, zero cached; 49.069 seconds.** Standalone output and all 15 pages generated. The preceding non-elevated rerun failed with symlink EPERM; this process still lacked symlink privilege despite the owner's separately passing build. The owner approved the UAC prompt, and the same build completed without changing Windows settings or disabling standalone output. |
| `pnpm exec turbo run lint typecheck --force` | PASS: 20 tasks, zero cached. |
| `pnpm contracts:validate` | PASS: 46 operations, 27 references, 17 states, 23 transitions. |
| `pnpm clients:check-drift` | PASS; unchanged hash `71cd08df4ffffa8a`. |
| `pnpm security:check` | PASS; safe defaults/fail-closed checks. |
| `pnpm db:validate` with the validation-only `DATABASE_URL` shown below | PASS. |
| `pnpm approve-builds` | PASS; no packages awaiting approval. |
| `pnpm test` | Exit 0, 11 cached tasks. Host baseline retains 13 passes/8 database skips, not counted as runtime proof. All skipped scenarios were rerun in the fresh, non-skipping foundation suite below. |
| Complete Node 22 Linux foundation command below, using a new `memento_foundation_gate_final` database instead of `memento_foundation_linux` | **PASS: 17 tests, zero failures, zero skips**, 10.583 seconds. Added read-only mount `-v C:\MEMENTO\services\scheduler\package.json:/app/services/scheduler/package.json:ro` so the compiled scheduler retains its package's module declaration. All other command arguments are unchanged. |
| `docker version`; `docker compose version`; `docker compose -f infra/docker/docker-compose.yml config --quiet` | PASS; same local Engine 29.10.2 / Compose v5.8.1. |
| `docker compose --progress plain -f infra/docker/docker-compose.yml build migrate api worker web` | PASS; all four images rebuilt. |
| `docker compose -f infra/docker/docker-compose.yml --profile setup run --rm migrate` | PASS; no pending migrations; runtime-role grants remain idempotent. |
| `docker compose -f infra/docker/docker-compose.yml up -d --no-build` | PASS, including deployment of freshly rebuilt images. |
| `node --test database/runtime-roles.test.mjs` against application database `memento` | PASS: 1 test, zero skips. |
| `pnpm --filter @memento/database exec prisma migrate diff --from-url $env:TEST_DATABASE_URL --to-schema-datamodel prisma/schema.prisma --exit-code` with application database URL | PASS; no difference. |
| API `/health`, API `/ready`, worker `/ready`, web `/` probes documented below | PASS; HTTP 200, database/auth/jobs ready, all optional flags false. A web probe immediately at container startup ended prematurely; the final strict-error HTTP rerun returned 200 for every endpoint. |

The elevated launcher used `Start-Process powershell.exe -Verb RunAs -WindowStyle Hidden` with a local ignored script that sets `C:\MEMENTO`, sets `TURBO_FORCE=true`, runs `pnpm build`, redirects its output, and records `$LASTEXITCODE`. The native build log and exit marker (`0`) are retained at `foundation.local-data/final-native-build.log` and `foundation.local-data/final-native-build.exit`; they are not repository artifacts. The launcher itself exiting successfully was not substituted for the build exit code.

Owner decision recorded: the successful gate closes Phases 1–2 foundation verification and authorizes Phase 3 lifecycle backend/domain work. The current instruction authorizes planning only in this turn; no implementation began. Codex owns the backend/domain work, and Antigravity's corresponding UI follows stable contracts. Missing product semantics in the plan remain prerequisites for their affected work. Native clients, vault, notifications, full dashboard, architecture changes, and later phases are not authorized by this gate record.

## Environment and scope

Repository: `C:\MEMENTO`. Docker Desktop is installed per-user at `C:\Users\phosp\AppData\Local\Programs\DockerDesktop`; it was hidden from the initial restricted shell. Host access outside that sandbox confirmed Docker Engine 29.10.2, Compose v5.8.1, PostgreSQL 17.12, pnpm 10.12.1, and host Node v24.20.0. Container builds/tests use Node 22. No cloud account or paid infrastructure was used.

Host Docker commands used this session-local PATH adjustment:

```powershell
$env:PATH = "$env:LOCALAPPDATA\Programs\DockerDesktop\resources\bin;$env:PATH"
```

Existing uncommitted handoff changes were preserved. The architecture PDF was not found in the repository; no architecture or product-policy change was made.

## Defects corrected

- `database/prisma/schema.prisma`: explicitly declare `onUpdate: NoAction` on 44 relations to match the existing SQL migration. Initial comparison found implicit Prisma `CASCADE` versus SQL `NO ACTION`. Applied SQL was preserved; final comparison found no difference.
- `services/scheduler/tests/shutdown.test.mjs`: resolve the worker entrypoint relative to the test file, rather than the caller's working directory; retain stderr for failed startup assertions. Real SIGTERM behavior was verified in Linux, not inferred from Windows process termination.
- `apps/web/app/calendar/page.tsx`: convert a single Windows-1252 dash byte to UTF-8; preserve the displayed wording.
- `eslint.config.mjs`: exclude nested workspace `node_modules`, `dist`, and `.next` directories. A post-build lint run exposed generated bundles being linted; source rules were preserved.
- `infra/docker/docker-compose.yml`: use `127.0.0.1` in the API health probe. Alpine `wget localhost` selected IPv6 and failed against the IPv4 listener, preventing web startup even while host API probes passed. The corrected probe made the API healthy and released web startup.
- `pnpm-workspace.yaml`: explicitly approve `@prisma/client`, `@prisma/engines`, `argon2`, `esbuild`, `prisma`, and `sharp` builds. Initial interactive approval hit a terminal `setRawMode EPERM`; the allowlist and explicit rebuild completed the required approval work. Final `pnpm approve-builds` reported no packages awaiting approval.
- Added database runtime-role/RLS coverage and a worker retry test that verifies rollback of failed effects, deferred retry, successful commit, and no repeated successful handling. CI now runs runtime-role and SQL/Prisma drift checks after migration.

No API contract or generated-client shape changed. No migration was added or rewritten. No platform file operation was enabled.

## Commands and observed results

| Exact command/check | Observed result |
| --- | --- |
| `docker version` | PASS; client/server Engine 29.10.2, local desktop-linux context. |
| `docker compose version` | PASS; v5.8.1. |
| `docker compose -f infra/docker/docker-compose.yml config --quiet` | PASS, including after the probe correction. |
| `pnpm approve-builds` | Initial interactive terminal error; final invocation PASS: no packages awaiting approval. |
| `pnpm rebuild @prisma/client @prisma/engines argon2 esbuild prisma sharp` | Exit 0; esbuild store-upload warning recorded. Actual Argon2 execution, Prisma generation, and Linux native install/build also passed. |
| `pnpm ignored-builds` | PASS: none. |
| `pnpm install --lockfile-only --frozen-lockfile --offline --ignore-scripts` | PASS; verifies lockfile consistency without reinstalling verified dependencies. A preceding plain frozen/offline install presented a reinstall prompt and performed no reinstall. |
| `pnpm db:generate` | PASS before and after the Prisma correction, client 6.6.0. |
| `pnpm db:validate` | Initially failed because `DATABASE_URL` was absent; PASS after setting `DATABASE_URL=postgresql://validation:validation@127.0.0.1:5432/memento_validation` for schema validation only. No connection is claimed from that validation URL. |
| `docker compose -f infra/docker/docker-compose.yml up -d postgres` | PASS; local PostgreSQL volume created, PostgreSQL 17.12 healthy. |
| `docker compose --progress plain -f infra/docker/docker-compose.yml build migrate api worker web` | PASS; all four images built. Network timeouts retried during initial package downloads. |
| `node scripts/security/init-local-key.mjs` | PASS; generated a local ignored signing key without printing its contents. |
| `icacls secrets /inheritance:r /grant:r "${env:USERNAME}:(OI)(CI)F"` | PASS; secrets directory ACL restricted to the operator. |
| `docker compose -f infra/docker/docker-compose.yml --profile setup run --rm migrate` | PASS; applied `202612200001_local_foundation`, recorded it in `_prisma_migrations`, created/granted runtime login roles. Repeated invocation PASS: no pending migrations; grants idempotent. |
| `docker compose -f infra/docker/docker-compose.yml up -d --no-build` | Initially blocked by the bad API health probe; PASS after correction. Initial API/worker start before login-role initialization failed closed; restarted successfully after migration. |
| `pnpm typecheck` | PASS. |
| `pnpm lint` | Initial pass before build artifacts; post-build failure on generated `.next` output; PASS after ignore correction. |
| `pnpm exec turbo run lint typecheck --force` | PASS: 20 tasks, zero cached. |
| `pnpm exec eslint database/runtime-roles.test.mjs` | PASS. |
| `pnpm test` | Exit 0, 11 workspace tasks; database-free host run contains 13 passes and 8 database skips after the added retry test. Skips are **not** accepted as verification; all affected tests passed separately with PostgreSQL, including the complete Linux run below. |
| `pnpm exec turbo run test --force` | Earlier uncached baseline exit 0 with database skips; not counted as database verification. |
| `pnpm --filter @memento/auth test` with `TEST_DATABASE_URL` | PASS: 7 tests, zero failures/skips. |
| `pnpm --filter @memento/api test:integration` with `TEST_DATABASE_URL` | PASS: 1 test, zero failures/skips. |
| `pnpm contracts:validate` | PASS: 46 operations, 27 component references, 17 lifecycle states, 23 transitions. |
| `pnpm clients:check-drift` | PASS: contract hash `71cd08df4ffffa8a`. |
| `pnpm security:check` | PASS: safe defaults/fail-closed checks. Not a vulnerability audit or release certification. |
| `pnpm build` | Historical attempts: invalid UTF-8 corrected; non-elevated Windows standalone packaging then hit symlink EPERM. **Resolved by the final elevated local build above: exit 0, 10 tasks, zero cached.** Linux Docker API/worker/web builds also passed. |
| `git diff --check` | PASS, including final documentation edits. |

Argon2 runtime probe (PASS, actual hash/verify):

```powershell
pnpm --filter @memento/auth exec node --input-type=module -e 'import argon2 from "argon2"; const hash = await argon2.hash("foundation-runtime-probe", {type:argon2.argon2id}); if (!(await argon2.verify(hash,"foundation-runtime-probe"))) throw new Error("verification failed"); console.log("Argon2id runtime hash/verify passed");'
```

SQL/Prisma comparison (PASS: no difference), also run against `memento_foundation_test`:

```powershell
$env:TEST_DATABASE_URL='postgresql://memento:memento_local_dev_only@127.0.0.1:5432/memento'
node --test database/runtime-roles.test.mjs
pnpm --filter @memento/database exec prisma migrate diff --from-url $env:TEST_DATABASE_URL --to-schema-datamodel prisma/schema.prisma --exit-code
```

Role inspection used `psql` through `docker compose ... exec -T postgres`: `memento_auth_login` is a member only of `memento_auth`; `memento_worker_login` only of `memento_worker`. All five Memento group/login roles have `rolsuper`, `rolbypassrls`, `rolcreaterole`, and `rolcreatedb` false. Group roles are NOLOGIN. Forced RLS/service isolation tests passed on test, restored, and application databases. Missing tenant context, foreign-tenant reads/updates/inserts, credential access, and the pre-authentication ledger are covered by the database tests.

## Complete foundation suite

Initial Windows execution against a fresh disposable database: 14 passed, 1 failed, zero skipped. The failure exposed the shutdown entrypoint path bug. After correction, Linux worker tests passed 5/5, including graceful SIGTERM. The complete final Node 22 Linux execution below passed **17/17, zero failed, zero skipped**.

The container is local Docker Desktop, with only test files/compiled scheduler JavaScript mounted read-only. Its own Linux dependencies are used; host native binaries are not reused. Temporary dependency links exist only in the removed test container.

```powershell
docker compose -f infra/docker/docker-compose.yml exec -T postgres createdb -U memento memento_foundation_linux
docker compose -f infra/docker/docker-compose.yml run --rm --no-deps --user root --entrypoint sh `
  -e TEST_DATABASE_URL=postgresql://memento:memento_local_dev_only@postgres:5432/memento_foundation_linux `
  -v C:\MEMENTO\database\schema-static.test.mjs:/app/database/schema-static.test.mjs:ro `
  -v C:\MEMENTO\database\migration.test.mjs:/app/database/migration.test.mjs:ro `
  -v C:\MEMENTO\database\runtime-roles.test.mjs:/app/database/runtime-roles.test.mjs:ro `
  -v C:\MEMENTO\database\prisma:/app/database/prisma:ro `
  -v C:\MEMENTO\services\scheduler\tests:/app/services/scheduler/tests:ro `
  -v C:\MEMENTO\services\scheduler\dist:/app/services/scheduler/dist:ro `
  api -c 'ln -s /app/services/api/node_modules /app/database/node_modules && ln -s /app/services/api/node_modules /app/services/scheduler/node_modules && node --test --test-concurrency=1 database/schema-static.test.mjs database/migration.test.mjs database/runtime-roles.test.mjs services/auth/tests/tokens.test.mjs services/auth/tests/concurrency.test.mjs services/auth/tests/flows.test.mjs services/auth/tests/idempotency.test.mjs services/scheduler/tests/concurrency.test.mjs services/scheduler/tests/retries.test.mjs services/scheduler/tests/recovery.test.mjs services/scheduler/tests/shutdown.test.mjs services/api/tests/integration/auth.test.mjs'
```

`createdb` above is intentionally not repeatable over the existing test database: use another empty disposable database for a fresh rehearsal. The initial scaffold has no previous applied version; repeat `migrate deploy` verifies current-version idempotency. No independently deployed nonempty database upgrade is claimed.

## Backup/restore rehearsal

PASS, synthetic test data only:

```powershell
docker compose -f infra/docker/docker-compose.yml exec -T postgres sh -c 'pg_dump -U memento -d memento_foundation_test -Fc > /tmp/memento-foundation.dump && createdb -U memento memento_foundation_restore && pg_restore -U memento -d memento_foundation_restore --exit-on-error /tmp/memento-foundation.dump'
$env:TEST_DATABASE_URL='postgresql://memento:memento_local_dev_only@127.0.0.1:5432/memento_foundation_restore'
node --test database/runtime-roles.test.mjs
```

Restore completed and role/RLS tests passed. Restored `User` count was 8 synthetic accounts. An inspection attempted while restore was still running found no `User` table; final inspection after completion returned the count. This is a local logical restore rehearsal, not an off-machine backup, encrypted-backup, retention, or disaster-recovery claim.

## Final running stack

- `Invoke-WebRequest http://127.0.0.1:3001/health`: HTTP 200; all four optional feature flags false.
- `Invoke-WebRequest http://127.0.0.1:3001/ready`: HTTP 200; database configured, authentication ready, jobs ready.
- `docker compose -f infra/docker/docker-compose.yml exec -T worker node -e 'fetch("http://127.0.0.1:3002/ready").then(async r=>{console.log(r.status,await r.text());process.exit(r.ok?0:1)})'`: HTTP 200, `{"ready":true}`.
- `Invoke-WebRequest http://127.0.0.1:3000/`: HTTP 200.
- `docker compose -f infra/docker/docker-compose.yml ps`: PostgreSQL, API, worker healthy; web running (no web healthcheck is configured).

Stack is left running on loopback ports 3000, 3001, and 5432; worker 3002 is internal only. The original three disposable databases, the fresh final-rerun database, and container-local dump remain for review. Secrets and `foundation.local-data/` verification logs are ignored and must not be committed.

## Remaining limitations and handoff

The final native build passed with owner-approved elevation. Non-elevated processes on this host may still lack symlink permission; no system setting was changed and no build check was weakened. The foundation gate is complete and Phase 3 is owner-authorized. This task stops at its implementation plan; Codex's next work is the plan's specification/contract preparation, not UI or native platform implementation.

Host Node is 24, while the specified Node 22 path was verified in containers. Native Windows/.NET, Android/device/OEM, full browser journeys, vulnerability/container scans, external delivery, production TLS, and release acceptance were outside this foundation-runtime task and are not claimed. Existing Dockerfiles still resolve dependencies with `--no-frozen-lockfile`; the host lockfile consistency check passed, but reproducible locked container installation remains a documented hardening gap. Peer warnings during container dependency installation were not treated as passes of a dependency audit.
