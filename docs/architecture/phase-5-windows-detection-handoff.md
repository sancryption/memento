# Phase 5 Windows detection handoff

## Local operation

Build with `pnpm windows:build` and open `Memento.App.exe` from the Windows Release output. Add a folder and select whether to include subfolders. Start detection from the shell. The agent continues in the Windows notification area when the shell closes. Start at sign-in is opt-in and uses a least-privilege scheduled task for the current interactive Windows user.

Images use `.jpg`, `.jpeg`, `.png`, `.gif`, `.webp`, `.bmp`, `.tif`, `.tiff` and `.heic`. Video uses `.mp4`, `.mov`, `.mkv`, `.webm`, `.avi` and `.m4v`. Classification uses the selected extension. Read eligibility requires two matching handle-based size and write-time observations at least two monotonic seconds apart. A sharing violation keeps the candidate pending. Agent startup restarts the stability window for pending candidates.

Detection uses a local drive path and a directory identity captured at selection. It excludes drive roots, system directories, application paths, reparse points, hard-linked files and drives without supported stable file IDs. Reassigning a drive letter to a different volume or replacing the selected directory requires selecting the intended folder again. A move between supported roots can preserve the item ID when the Windows identity remains the same. Cross-volume moves can appear as a missing item and a new item.

Watcher signals coalesce by root. The scanner runs at startup, after watcher events or errors, and every 15 minutes when idle. It stores its directory frontier and samples in SQLite. Disk enumeration and file probes use checked Windows handles with cancellation and a five-second I/O cancellation request. Driver completion can take longer. The `Memento-Windows-Detection` EventSource records structured failure codes. SQLite stores reconciliation progress, outbox attempts and sanitized errors.

## Synchronization and rollout

Deploy migration `202612220001_windows_observations` through the one-shot Compose migration job before using the new API with Windows. This expands existing RLS-protected tables to allow observation-backed items and locations without ciphertext. Before Windows observation writes begin, the previous API can run with the expanded schema. After the first observation commit, roll back only to an API build that handles observation rows in both feed modes, or apply a forward repair. Retain account-scoped observation history under the existing typed sync retention policy. The first Windows SQLite migration is `20261222040922_WindowsDetection`.

The Windows shell connects an existing verified account to the configured self-hosted API. It stores its Ed25519 private key and refresh token in Windows Credential Manager. Registration and synchronization use the Phase 4 proof and signature format. Development HTTP is loopback only. For another host use HTTPS and the origin configured on that installation.

Windows uses `observations` on signed push requests and `includeObservations=true` on pulls. Phase 4 clients can keep using the lifecycle-only feed. Each opaque item ID and immutable client event ID originates locally. A ready observation and its outbox entry commit together. The server records the device-scoped observation version independently of the item's lifecycle version. A stale version blocks later observations for that item pending review. A replay of the original event returns the committed sequence. The inbox and checkpoint commit in one transaction. Resetting an invalid checkpoint preserves the inbox deduplication records.

Existing local observations queue during network loss. A remote rejection leaves the local record and its reason available. Same-device reauthentication preserves the binding. Cross-account or replacement-device reuse of that binding is blocked pending an owner-approved transfer policy.

## Verification

Track current release status, the forced restart finding, and the owner or hardware acceptance blockers in [Phase 5 Windows release readiness](phase-5-windows-release-readiness.md). The verification below records the initial implementation run.

```powershell
pnpm install --frozen-lockfile
pnpm contracts:validate
pnpm clients:generate
pnpm clients:check-drift
pnpm security:check
pnpm lint
pnpm typecheck
pnpm test
pnpm build --filter '!@memento/web'
pnpm db:validate
pnpm windows:build
pnpm windows:test
dotnet list apps/windows/Memento.sln package --vulnerable --include-transitive
git diff --check
```

The Windows suite passed 15 tests on NTFS. It exercised actual watcher burst and overflow, handle identity, junction containment, write sharing, ACL denial and recovery, SQLite checkpoint and outbox recovery, DPAPI and Credential Manager. The transient HTTP failure and the native client's server response handling were also tested with a controlled HTTP handler.

A separate native loopback check scanned a synthetic image on Windows and committed its outbox entry to SQLite. The outbox survived a refused connection. Signed push and replay returned the same sequence from the real Fastify API and PostgreSQL, pull advanced the saved checkpoint, and the next signed request was denied after device revocation. NuGet reported no known vulnerabilities from its configured source for the six Windows projects.

The PostgreSQL 17 migration passed through the Compose one-shot job on an empty database and a seeded Phase 4 database. The existing item and version survived the upgrade. `pnpm --filter @memento/database exec prisma migrate diff --from-url $env:DATABASE_URL --to-schema-datamodel ./prisma/schema.prisma --exit-code` reported no difference.

The Linux API container passed 42 tests with zero skips against disposable PostgreSQL 17 databases. Use an empty database for `TEST_DATABASE_URL` and a migrated database for `TEST_LIFECYCLE_DATABASE_URL`. Mount the database tests, contracts and shared fixtures in the container.

```sh
node --test --test-concurrency=1 database/*.test.mjs \
  services/auth/tests/tokens.test.mjs services/auth/tests/concurrency.test.mjs \
  services/auth/tests/flows.test.mjs services/auth/tests/idempotency.test.mjs \
  services/scheduler/tests/concurrency.test.mjs services/scheduler/tests/retries.test.mjs \
  services/scheduler/tests/recovery.test.mjs services/scheduler/tests/shutdown.test.mjs \
  services/scheduler/tests/lifecycle.test.mjs services/scheduler/tests/lifecycle-postgres.test.mjs \
  services/api/tests/integration/*.test.mjs services/devices/tests/protocol.test.mjs \
  services/sync/tests/cursor.test.mjs
```

## Phase 6 integration

Use the local item ID, protected locator and Windows identity from the detection database. Treat `LocalMedia.Version` as the local observation revision and the API's lifecycle version as the server decision revision. Both can change independently. The scanner status and sync receipt provide observation evidence only. Phase 6 must enforce its own item-scoped authorization, revalidation, explicit confirmation and platform operation receipt.

Use the [release readiness matrix](phase-5-windows-release-readiness.md#release-matrix) to close the remaining Windows checks before signing off Phase 5.
