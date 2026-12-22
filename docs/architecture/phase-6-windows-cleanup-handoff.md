# Phase 6 Windows cleanup handoff

**Phase 6 remains incomplete.** The confirmation backend, Windows preflight, local operation journal and signed result retry are implemented. Native file execution and successful platform-receipt recovery remain blocked.

## Confirmed behavior

- The signed Windows request to `POST /v1/cleanup-batches/{id}/confirm` carries a stable `Idempotency-Key`, the exact `MOVE_TO_RECOVERABLE_TRASH` intent, and between one and 50 unique selections. Each selection carries the lifecycle version and the Windows observation revision. Obtain both revisions from the versioned review. An earlier extension, protection change or observation revision invalidates a stale selection. A stale member rejects the entire request.
- The transaction freezes the selected rows and leaves remaining members reviewable. It writes one operation and one signed command per selected item, with a 15-minute execution window. The confirmation returns `CREATED` operations. Delivery reports `DELIVERED`. Both mean pending execution.
- The command signature covers both revisions, the exact item and device, the confirmation ID, action, expiry and signing key ID. The Windows confirmation client uses the existing signed request transport and verifies each returned pending operation belongs to the requested item and device.
- The backend accepts a signed result retry for a previously delivered Windows command after its execution window if the reported native start was inside the window. Identical receipts replay the committed result, while a conflicting result is rejected. On a valid success report the backend commits the receipt, operation state and lifecycle and audit records together. A report of missing or changed identity creates a missing state. Other terminal failures create a failed state. The integration test uses synthetic device reports and verifies database effects.
- Windows preflight decrypts the persisted locator and Windows identity locally. It checks the observation revision, root selection and recursion, then opens the target through verified parent handles and checks access, sharing, identity and observed size and timestamps. A clean check means the target passed preflight at that instant. The check holds no execution authorization.
- The internal native command verifier checks the server signature against a supplied trusted Ed25519 key, device, action and both signed revisions. The SQLite journal stores one execution claim per sync scope and command ID. An interrupted claim without a result settles as `RESULT_UNCERTAIN` without replaying the file operation. Terminal result and encrypted evidence commit together. The existing sync loop resends the same acknowledgement and idempotency key with a new nonce, and marks it acknowledged only after a matching response. The command verifier and journal claim remain unwired to a live command intake while file execution is disabled.

## Rollout and UI integration

Migration `202612220002_windows_cleanup_confirmation` adds grants and the tenant-scoped TrashItem policy to existing forced-RLS tables. It introduces no table or column changes. Apply it through the one-shot Compose migration job before a future enabled deployment. Existing records keep their shapes. Back up before upgrade. Preserve operation and audit records if a forward repair is required.

The remote-command flag defaults to false. Confirmation also requires a signed request from the Windows device that owns the review and advertises `WINDOWS_CLEANUP_V1`. Current Windows enrollment does not advertise that capability.

Antigravity can use `CleanupSelectionDto`, `ConfirmCleanupRequest`, `CleanupConfirmationDto` and `PhaseFourClient.ConfirmCleanupAsync` as the pending-confirmation interface. The existing review endpoints use account sessions. Native review retrieval and operation/history queries still require integration. Keep execution controls unavailable until the native executor, receipt reconciliation, restore and permanent deletion pass acceptance. The restore and permanent-delete request DTOs describe separate actions. Those routes remain unavailable.

## Remaining acceptance

- Codex must verify a Shell mechanism that operates on the revalidated file even if the path is replaced at the execution boundary, and refuses an operation when recoverable execution is unavailable. See [Windows Shell operation flags](https://learn.microsoft.com/en-us/windows/win32/api/shobjidl_core/nf-shobjidl_core-ifileoperation-setoperationflags) and [per-item receipt semantics](https://learn.microsoft.com/en-us/windows/win32/api/shobjidl_core/nf-shobjidl_core-ifileoperationprogresssink-postdeleteitem).
- The owner directed that the Shell use the original path. A live Windows test found that Shell recycling fails while the source handle denies delete sharing. A separate Windows test found that allowing delete sharing permits the original path to resolve to a different file while the inspected handle remains live. Native execution stays disabled.
- Successful platform-receipt recovery needs durable evidence of what Windows actually did. The journal can preserve a verified result and settle an interrupted claim as uncertain. A delivered command without a native report remains unresolved.
- Restore must use the validated native receipt and refuse unsafe or conflicting destinations. Permanent deletion requires its own recent-authenticated intent and native validation. A successful preflight or synthetic API receipt does not establish these behaviors.

## Verification

| Check | Outcome |
| --- | --- |
| `pnpm contracts:validate`, `pnpm clients:generate`, `pnpm clients:check-drift`, `pnpm security:check` | Passed. Contract hash `3ee9b7aea7de1222`. |
| `pnpm lint`, `pnpm typecheck`, `pnpm build --filter '!@memento/web'`, `pnpm test` | Passed. The host workspace run skips database-dependent cases without database URLs. The web build was excluded to preserve the pre-existing untracked `apps/web/next-env.d.ts`. |
| `pnpm windows:build`, `pnpm windows:test` | Passed on Windows using .NET SDK 10.0.405. The build reported eight analyzer warnings in existing code. All 18 tests passed, including signed confirmation response validation and real-file preflight for stale revision, locked, denied, protected, unstable, missing and replaced targets. |
| `node --test --test-concurrency=1 database/migration.test.mjs database/runtime-roles.test.mjs database/schema-static.test.mjs services/api/tests/integration/device-sync.test.mjs services/api/tests/integration/lifecycle.test.mjs services/scheduler/tests/lifecycle-postgres.test.mjs` | 17 passed and zero skipped against standalone PostgreSQL 17.12. The cleanup case verified selected-only freeze, stale-version rejection, atomic selection, idempotency, result replay after API restart, failed-result recording and batch completion. |
| `pnpm db:validate`, `pnpm --filter @memento/database exec prisma migrate diff --from-url $env:DATABASE_URL --to-schema-datamodel ./prisma/schema.prisma --exit-code` | Passed. Prisma reported no drift after migrations. |
| `psql -X -q -v ON_ERROR_STOP=1 -d <disposable-database> -f <migration.sql>` | Passed for each migration on an empty database and for the new migration on a separate seeded Phase 5 database. |
| `docker compose -f infra/docker/docker-compose.yml config --quiet` | Passed. The Compose migration run was blocked by the unavailable Docker Linux engine. |
| `git diff --check` | Passed. |

### Native continuation

- `pnpm windows:build` and `pnpm windows:test` passed. The suite now has 21 passing tests and zero skips. New coverage exercises a live Shell recycle call against a pinned synthetic file, NTFS path replacement when delete sharing is allowed, and a real SQLite upgrade from the Phase 5 migration. The journal test also verifies signed command tamper rejection, encrypted local evidence, interrupted-claim recovery and an immutable signed retry after a controlled network failure.
- The same PostgreSQL command above passed all 17 tests with zero skips against a fresh standalone PostgreSQL 17.12 instance. `pnpm contracts:validate`, `pnpm clients:check-drift`, `pnpm security:check` and `git diff --check` passed. Compose configuration validation passed. The Docker Linux engine was unavailable for Compose runtime tests.
- Successful native trash, unavailable-bin behavior, a real crash after successful Shell execution, native restore and recent-authenticated permanent deletion remain open acceptance criteria.
