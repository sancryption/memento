# Phase 8 Android cleanup plan

**Status** · Fail-closed safety foundation implemented. Android trash and restore are unavailable. Rollout requires provider qualification and separate owner approval.

**Goal** · Define the conditions under which Android can offer explicitly confirmed, recoverable local trash and restore on supported media, with verifiable per-item outcomes.

**Architecture** · Android 13+ owns local execution and evidence. Room persists operation state and receipts. WorkManager may reconcile state and deliver metadata when available. The self-hosted backend orders account-scoped metadata and the web displays it.

The [phase tracker](implementation-phases.md), [Phase 7 plan](phase-7-implementation-plan.md), [service boundaries](services.md), and [approved zero-cost architecture](zero-cost-infrastructure.md) define the current baseline. The owner supplied the 60-page production architecture PDF dated 20 December 2026 separately. The following decisions apply its safety requirements to the Phase 7 implementation.

## Decisions and rationale

| Decision | Reason and consequences |
| --- | --- |
| Keep the existing zero-cost topology | Self-hosted authentication, PostgreSQL, Room and WorkManager replace the cloud deployment assumptions. No service receives media, locators or raw identity evidence. |
| Allow offline review and reconciliation only | PDF pp. 27-31 and 58-60 separate eligibility from approval and outcome. Under the approved offline rule, new trash and restore handoffs need a fresh online freeze followed by immediate local preflight. Offline receipts queue locally. A replay can recover metadata only. |
| Freeze one exact item at a time | The batch examples on pp. 30-31 and 35-38 cannot guard individual provider writes. Each immutable local review gets a unique ID binding scope, operation, time and evidence. Use it as the signed confirmation idempotency key. Return a server operation ID and a two-minute foreground deadline. Never infer authority from cached confirmation. Match the signed origin to the configured issuer origin, rejecting aliases including different emulator loopback addresses. |
| Reuse tenant records and account locking | Trash checks the open batch and observation revision, advances only that item to USER_CONFIRMED and recalculates open totals. Restore independently references a successful same-device trash operation and receipt, preserving TRASHED under an active operation lock. No command is created. Reuse the existing RLS and audit schema. |
| Close both gates | Self-advertised device capabilities cannot establish safety. An empty server qualification set prevents stranding unsupported items in a freeze. The local flag stays false. Even repeated exact reads cannot prove containment or prevent URI substitution during the prompt. No system intent is built. This supersedes the live demo on p. 58. Eventual qualification must bind build, provider and volume, never device ID alone. |
| Add the journal in v3 and nullable confirmation and provider observations in v4 | There are no Phase 7 journal rows to import. Auto-migration preserves the library. Maintain separate-file v1 quarantine and reject foreign owners on open or write. Unique active item and identity indexes prevent concurrent work. Roll back by disabling dispatch while preserving v4 and recovery. Never clear a journal on downgrade. |
| Keep receipt and delivery in the journal row | CONFIRMING reserves the reviewed identity before network I/O. PREPARED records an accepted freeze. HANDOFF means a write may have started. Expired prepared work becomes unavailable. Possible dispatch becomes UNCERTAIN and keeps the item and identity locked. Retain individual callback evidence including denial or cancellation. RECONCILED and the queued receipt commit together. Retries sign a fresh nonce with the same receipt ID. Acknowledgement changes delivery only. UNCERTAIN retains server exclusion. No success wire value exists without qualified evidence. |
| Require independent restore evidence | Matching names, timestamps, rows or callback status cannot establish safe restore. A fresh review needs a verified original trash receipt, live identity and a clear destination. Purged, ambiguous or inaccessible items stay unavailable. |

### Remaining qualification work

- All configurations remain unavailable. The existing review screen stays read-only. Antigravity owns eventual confirmation and per-item history presentation. No provider currently proves safe location, post-write identity or restore destination.
- The v4 journal reserves the review before the network request and reconciles lost responses without dispatch. Audited resolution for abandoned and uncertain locks remains open. A timeout alone cannot release them.
- Extend the isolated Android receipt and recovery verification to the physical device matrix. Cover interruption at every boundary, permission changes, replacement during approval and mixed outcomes. Add success evidence only after write-time identity is established. These are rollout blockers.

## Scope and authority

| Source | Planned handling |
| --- | --- |
| MediaStore | Treat system-mediated trash and untrash as candidates on supported devices. Require an authorized item URI for the exact MediaStore row and current provider and volume context. Validate the platform’s ability to bind execution to the confirmed identity before offering it. Android exposes the system request through `MediaStore.createTrashRequest`. [Android MediaStore API](https://developer.android.com/reference/android/provider/MediaStore#createTrashRequest(android.content.ContentResolver,%20java.util.Collection%3Candroid.net.Uri%3E,%20boolean)) |
| Storage Access Framework | Treat authority, document ID, live grants, provider capabilities, and, for tree grants, containment in the granted tree as separate checks. Keep SAF cleanup unavailable in the initial scope. A future provider-specific capability requires separately approved evidence of identity-safe, recoverable trash and restore across its supported configurations. Delete, remove, move, and rename capabilities grant different operations. [Android document capabilities](https://developer.android.com/reference/android/provider/DocumentsContract.Document#COLUMN_FLAGS) |
| Picker selections and partial library access | Treat observation grants as permission to read the selected content within the grant’s scope. Require independent proof of an authorized, identity-matched operation before offering cleanup. Keep ambiguous associations and unsupported authorities unavailable. [Android Photo Picker](https://developer.android.com/training/data-storage/shared/photo-picker) |

Expiration only creates review eligibility. A worker, notification, sync event, or remote command cannot authorize or dispatch local file operations. Phase 8 excludes permanent deletion, copy-and-delete, app-managed relocation, elevated storage access, direct filesystem fallback, Vault transfer, and remote execution.

## Review, permission, and revalidation

### Initial capability decision

| Configuration | Handoff status | Evidence needed |
| --- | --- | --- |
| API 33+ MediaStore images and videos, including selected-media access on API 34+ | Unavailable on every OEM and volume pending qualification | Exact identity binding until the provider writes, live item permission, evidence of a recoverable trash transition and conflict-safe restore |
| Removable volume | Unavailable | All MediaStore gates plus volume removal, remount and provider reset during approval |
| SAF, picker-only, other collections or providers | Unsupported | Outside the initial implementation scope |

The public trash request accepts item URIs and the desired trash flag. The AOSP approval activity constructs an update for each URI after approval. The API exposes no expected-generation argument. A server freeze protects lifecycle intent but cannot freeze a provider row. Checking generation again after callback can establish uncertainty, but cannot prevent an incorrect write. Qualifying a configuration therefore requires evidence that its provider preserves identity throughout approval. No configuration currently has that evidence. [Android MediaStore API](https://developer.android.com/reference/android/provider/MediaStore#createTrashRequest(android.content.ContentResolver,%20java.util.Collection%3Candroid.net.Uri%3E,%20boolean)) · [AOSP approval implementation](https://android.googlesource.com/platform/packages/providers/MediaProvider/+/09879990b56eb21e94012e1294ac685ef0a09e02/src/com/android/providers/media/PermissionActivity.java)

- [ ] **Establish the review contract.** Show the exact selected items, device and location, item count, total size or explicit unknown sizes, recoverability, requested date and time with timezone, and the required Android approval. Explain that scheduled time is approximate and execution waits for an active user to review and approve. Bind confirmation to the account, device, item, operation, expected lifecycle version, and verified identity. Record confirmation and its scope before requesting Android approval.
- [ ] **Implement read-only preflight.** At review and again immediately before requesting the system operation, resolve the exact item and validate the locator, authority, provider generation or version where applicable, volume, identity, expected lifecycle version, live permission, readability, stability, and protection. Enforce provider scope and root containment. Reject protected roots, app-owned internal files, ambiguous links, and any path-based fallback. Reused row IDs, matching names, and matching timestamps alone cannot establish identity. Account or device changes, provider reset, revoked or narrowed grants, unmounted storage, and last-moment extensions or protection changes invalidate stale authorization.
- [ ] **Validate the approval window.** Android may execute within its system approval flow. Prove that replacement, version change, or grant loss between preflight, the system prompt, and execution cannot redirect the operation or act on stale intent. Keep the affected path disabled if the platform/provider cannot establish that guarantee. A recent preflight or post-operation query alone is insufficient.

## Journal, receipts, and recovery

- [ ] **Persist intent before platform handoff.** Use stable operation and item IDs and an account/device-scoped Room journal. Store the expected item version, operation, authorization scope, and minimum evidence for recovery. Prevent concurrent in-flight operations on the same identity. Keep operation state and receipt/outbox writes transactional. The platform call and Room cannot share a transaction, so persist the handoff boundary explicitly.
- [ ] **Reconcile each result.** Record cancellation, denial, unavailable authority, missing or changed identity, and unverified outcomes separately. Treat an activity callback as evidence to reconcile against each item’s identity and observed trash state. Report success only with a verified per-item result or sufficient platform receipt. Record mixed batch outcomes individually. A synced acknowledgement is delivery state.
- [ ] **Recover without repeating file operations.** On recreation, process death, reboot, or timeout, load the durable operation record and reconcile available platform evidence. Never launch another operation solely because a callback or sync acknowledgement was lost. If evidence is missing or conflicting, preserve uncertainty and require renewed review where appropriate. Duplicate callbacks and reconnects reuse stable IDs and receipts. A changed expected version returns to review.
- [ ] **Handle offline and concurrent intent.** Allow offline review, reconciliation after handoff, and receipt queuing. Before every new trash or restore handoff, require current server acceptance and a freeze of the selected item at the expected lifecycle version. An unreachable server or stale version leaves the item pending or requiring review. Repeat local preflight immediately before handoff. Keep local outcomes separate from sync delivery, send redacted receipts through the durable outbox when connectivity returns, and use the canonical conflict rules for stale versions and device revocation. Never convert queued work into successful execution.

## Restore

- [ ] **Require a separate confirmation.** Resolve the same identity through a verified trash receipt and current platform evidence. Revalidate authority, protection, expected version, and current availability before presenting the Android restore approval. Reconcile the result per item using the same journal guarantees.
- [ ] **Represent unavailable restore accurately.** An expired or purged item, unavailable volume, revoked grant, replacement, or unresolved destination conflict must surface as unavailable or requiring review. Never overwrite existing content, substitute another item, imply guaranteed recovery, or fall back to permanent deletion.

## Module boundaries and privacy

Keep lifecycle decisions in `apps/android/domain`, platform authority in `apps/android/media`, Room journal and outbox in `apps/android/data`, confirmation and system approval in `apps/android/app`, and reconciliation and receipt delivery in `apps/android/workers`. Preserve Android-free domain dependencies. Review canonical lifecycle states, operation receipts, and compatibility in [contracts](../../packages/contracts/) before changing consumers. Contract changes require regenerated clients and shared fixture updates. Review Room migrations against the shipped schema and test interruption and restart.

Keep local locators, media bytes, thumbnails, and unredacted platform evidence on-device. Minimize stored evidence and exclude filenames, paths, URIs, and credentials from logs, telemetry, and synced receipts. Enforce tenant and device scoping on receipt acceptance. The backend and web have metadata access only. Coordinate UI through the agreed contract with Antigravity. Codex owns platform safety, persistence, and contract work, and both owners verify integration.

## Verification and rollout gates

| Gate | Required evidence before enabling |
| --- | --- |
| Review and lifecycle | Expiration alone causes no action. Confirm the exact item set and version. Cover last-moment extension, stale versions, protected items, unreadable or unstable media, permission narrowing or revocation, denial, cancellation, and offline metadata conflicts. |
| Platform identity and recovery | Exercise API 33, API 34+ selected-media permissions, supported current Android versions, and representative physical devices and OEMs. Cover multiple and removable volumes, picker/SAF-only grants, provider reset, URI or row reuse, replacement during the system prompt, mixed results, unavailable or purged trash, and restore conflicts. Gate each capability on evidence from that configuration. |
| Persistence and sync | Rehearse Room migration from the supported schema. Interrupt at journal creation, platform handoff, callback, receipt commit, and sync delivery. Cover restart, duplicate callbacks and events, concurrent operations, offline reconnect, revoked devices, and cross-account denial. Prove there is no duplicate platform dispatch. |
| Release controls | Run contract validation, generated-client drift, security checks, Android build, unit tests and lint, plus instrumentation and physical-device tests with isolated synthetic data. Record commands, device configurations, and any capability kept unavailable. |

Keep `ANDROID_CLEANUP_ENABLED`, `REMOTE_CLEANUP_COMMANDS_ENABLED`, `VAULT_ENABLED`, and `EXPERIMENTAL_HEURISTICS_ENABLED` false. Preserve the fail-closed adapter until the owner approves rollout for configurations with passing evidence. Rollback must block new dispatch while preserving journal and receipt reconciliation for operations already handed to Android.

Before rollout, record evidence and owner decisions on the supported MediaStore and OEM matrix, identity binding through the system prompt, and receipt and restore evidence. Keep any affected path unavailable until the decision and verification are recorded.

## Verification record, 28 December 2026

All Android fixtures were isolated. No Android trash, restore or delete request was issued. The verification app manifest removes gallery permissions. No personal gallery or personal media was accessed.

| Check | Result |
| --- | --- |
| `pnpm contracts:validate`, `pnpm clients:generate`, `pnpm clients:check-drift`, `pnpm security:check` | Passed. A temporary source export with working changes also passed the validation, drift and security scripts. This covers the scripts, not a full fresh-install release rehearsal. |
| `pnpm lint`, `pnpm typecheck`, `pnpm test`, `pnpm build` | Passed with Turbo cache hits. Database-dependent skips were rerun separately. Final scoped checks included `pnpm --filter @memento/api lint`, `pnpm --filter @memento/devices build` and `pnpm --filter @memento/devices lint`. |
| `pnpm db:validate`, `pnpm --filter @memento/database exec prisma migrate deploy --schema prisma/schema.prisma` | Validation required a local DATABASE_URL. Passed with that setting. All ten existing migrations applied on fresh disposable PostgreSQL 17. No server schema change. |
| `pnpm --filter @memento/api exec node --test --test-concurrency=1 tests/integration/*.test.mjs`, `pnpm --filter @memento/auth test` | Passed with the isolated test database. All 14 API tests passed. Freeze transactions were exercised directly under the lifecycle role. The signed route rejected unqualified devices. Signed negative and uncertain receipt handling ran through the API. |
| `pnpm --filter @memento/scheduler exec node --test --test-concurrency=1 tests/*.test.mjs` | Windows passed 17 of 18. The SIGTERM test received a null exit code. The unchanged `node --test tests/shutdown.test.mjs` passed in Linux node:22-alpine with a new disposable database. |
| `pnpm windows:build`, `pnpm windows:test` | Sandbox build failed. Host build passed. An initial UI hover failure cleared on full rerun, 61 passed, zero skipped. |
| `pnpm --filter @memento/web test`, `pnpm exec playwright test --config phase8-smoke.config.ts` in apps/web | Unit and existing smoke test passed. Temporary config selected installed Chrome and local Next production build on loopback. |
| `pnpm android:build`, then in apps/android `.\gradlew.bat --max-workers=2 --continue :data:assembleDebugAndroidTest testDebugUnitTest assembleDebug assembleRelease lintDebug --console=plain` and `.\gradlew.bat --max-workers=1 :domain:test :tests:test --console=plain` | Passed with local Gradle cache access after fixing test database closure and regenerating DAO code. Release R8 ran. Debug and standalone JVM reports total 28 passing tests. Domain has no standalone test sources. |
| `.\gradlew.bat --max-workers=2 :data:connectedDebugAndroidTest --console=plain` | Read-only API 35 AOSP emulator. XML reported 14 tests, two argument-dependent skips. Passed v2 migration, interrupted handoff, duplicate callbacks, independent outcomes, v1 quarantine and library isolation. |
| `.\gradlew.bat --max-workers=2 -PisolatedVerification=true :data:assembleDebugAndroidTest :app:assembleDebug :app:assembleDebugAndroidTest :data:lintDebug --console=plain` | Passed. Explicit separate instrumentation processes covered the two conditional tests below and isolated UI. |

For the conditional rounds, install only the verification app and the two test APKs on the disposable emulator. Invoke `adb shell am instrument -w -e class CLASS OPTIONS PACKAGE/androidx.test.runner.AndroidJUnitRunner` with the following substitutions. Each listed round passed.

- `com.memento.data.test` runs `com.memento.data.ProcessRecoveryTest` using one new UUID for `-e recoveryRun UUID` and consecutive `-e stage` values stage, queue, ack, verify. The queued uncertain receipt retained its ID across processes and refused repeat handoff.
- `com.memento.app.verification.test` runs `com.memento.app.SelectedGrantRecoveryTest` using `-e fixtureStage retain`. Run `com.memento.data.SyntheticGrantControlTest` in the data test package with `-e fixtureAction revoke`, then repeat the app grant test with revoked and regrant. Only synthetic picker and tree grants were used.
- `com.memento.app.verification.test` runs `com.memento.app.IsolatedReviewTest` with no extra arguments. All three read-only, permission and expiration tests passed.

These checks do not establish provider write identity. No physical OEM, removable-volume approval, real platform callback, production rollout, or signed Android-to-server cleanup round trip was qualified.

## Recovery and qualification update, 28 December 2026

The earlier verification table describes the foundation. The recovery revision uses Room v4.
Upgrade v2 through v3, then add nullable confirmation and local observation fields. Existing
v3 callbacks, active locks, receipts and delivery attempts stay in place. Do not downgrade
the database or restore an earlier database over outstanding operations.

### Recovery protocol

1. Reserve the item and identity under the review UUID before sending confirmation. A process
   exit before sending is indistinguishable locally from a lost reply. Only the foreground
   coordinator can initiate confirmation. No network request holds a Room transaction open.
2. Sign a status lookup with the same immutable review body, review key and a new nonce.
   The server checks session, active device, tenant, origin and the original request hash.
   A duplicate confirmation returns the stored decision without extending the deadline.
   Explicit refusals persist before returning an error. A mismatched key cannot replace them.
3. An accepted or expired freeze recovered before handoff becomes an unavailable receipt in
   the same Room transaction that binds the server ID. No worker can use it for approval.
   Rejected reviews release the local reservation. Unknown status, incompatible evidence or
   missing request history keeps the lock. Device request receipts have a 30-day lifetime.
   Beyond retention a lookup can be unknown. Never infer rejection from absence.
4. For possible handoff, preserve callback evidence and the identity lock. Compare the scoped
   local lifecycle and observation versions, current identity and provider evidence. Unreadable
   or changed provider data cannot attest to the operation. A trash bit, an approval callback
   and a delivery acknowledgement cannot independently prove who changed a row. Recheck on
   later sync. A server conflict cannot overwrite an uncertain result or enable a retry.
5. Send one redacted receipt per operation. A failed row cannot roll back an acknowledged
   sibling. A permanent rejection remains blocked. Retry transport failures with the same
   body and receipt ID and a new signature. Rollback keeps status and receipt routes available
   with both dispatch gates closed. Retain journals, never clear uncertain rows.

### Prompt identity matrix

The rows apply to **each** of API 33, 34, 35, 36, 37 and later unqualified levels, on AOSP
and every OEM build. The emulator exercises recovery only. No physical build is qualified.

| Collection and volume | Permission and provider | Replacement, reuse or reset during approval | Trash | Restore |
| --- | --- | --- | --- | --- |
| Images and video, primary | Full, stable epoch and generations | No conditional generation guard on the system request | Unavailable | Unavailable |
| Images and video, removable | Full, stable epoch and generations | Same gap plus volume removal and remount | Unavailable | Unavailable |
| Images and video, either volume | Missing generation, new epoch, row reuse, unreadable or pending | Failed identity or preflight | Unavailable | Unavailable |
| Images and video, either volume | Selected, partial, revoked, denied or regranted | No continuing proof across grant changes | Unavailable | Unavailable |
| Audio, downloads, files, picker and SAF, all volumes | Any grant or provider | No qualified identity or recoverability contract | Unavailable | Unavailable |

[Android MediaStore](https://developer.android.com/reference/android/provider/MediaStore#createTrashRequest(android.content.ContentResolver,%20java.util.Collection%3Candroid.net.Uri%3E,%20boolean))
takes URIs and the desired trash flag. The [generation columns](https://developer.android.com/reference/android/provider/MediaStore.MediaColumns#GENERATION_MODIFIED)
are read-only metadata. No public argument binds the approved write to a reviewed generation.
Reconciliation can detect some changes only after the fact. Keep review and Keep forever
available where appropriate. Do not expose a successful trash, partial success or available
restore without qualified evidence. Restore additionally requires its own confirmation,
a verified trash result and proof of a clear destination. No overwrite or fallback exists.

### Recovery revision verification

The API 35 AOSP emulator ran read-only with the verification application. Its packaged
manifest had no gallery permissions. Only the isolated UI, synthetic grant and data tests
ran. Do not use an unrestricted application instrumentation run to reproduce this check.

| Check | Result on 28 December |
| --- | --- |
| `pnpm contracts:validate`, `pnpm clients:generate`, `pnpm clients:check-drift`, `pnpm security:check` | Passed, 53 operations. Validation, drift, defaults and `git diff --check` also passed in a clean local clone of the feature branch with working changes overlaid. No fresh dependency installation in that clone. |
| `pnpm lint`, `pnpm typecheck`, `pnpm test`, `pnpm build` | Exited successfully with cache reuse. Nine database skips covered separately below. Final `pnpm --filter @memento/api lint` and `pnpm --filter @memento/devices lint` passed. |
| `pnpm db:validate`, `pnpm --filter @memento/database exec prisma migrate deploy --schema prisma/schema.prisma` | Passed on disposable PostgreSQL 17, ten migrations. No PostgreSQL schema or grant changes. |
| `pnpm --filter @memento/api exec node --test --test-concurrency=1 tests/integration/*.test.mjs` | 15 passed, zero skipped with interop enabled. Confirmed stored receipt, operation FAILED/UNAVAILABLE and zero device commands. Signed status and receipt checks included replay, incorrect signatures, foreign accounts, conflicts and revocation. |
| `pnpm --filter @memento/auth test`, `pnpm --filter @memento/scheduler exec node --test --test-concurrency=1 tests/*.test.mjs` | Auth 7/7. Windows scheduler 17/18. SIGTERM returned a null exit code. Unchanged `node --test tests/shutdown.test.mjs` passed on Linux node:22-alpine against the isolated database. |
| `pnpm windows:build`, `pnpm windows:test`, `pnpm --filter @memento/web test` | Passed, Windows 61/61, web 1/1. In apps/web, `pnpm exec playwright test -c node_modules/p8.config.mjs` passed 1/1 using a temporary installed-Chrome config and the loopback production build. |
| In apps/android, `./gradlew.bat --offline --max-workers=1 --console=plain -Pkotlin.compiler.execution.strategy=in-process "-Dorg.gradle.jvmargs=-Xmx1536m -XX:ActiveProcessorCount=3 -Dfile.encoding=UTF-8" --continue assembleDebug testDebugUnitTest :domain:test :tests:test assembleRelease lintDebug` | Passed, including R8. JVM XML totals 28 passed, no skips. Debug lint reported 32 warnings. |
| With the same Gradle options, `-PisolatedVerification=true :data:assembleDebugAndroidTest :app:assembleDebug :app:assembleDebugAndroidTest` and `-PisolatedVerification=true :data:assembleDebugAndroidTest :data:lintDebug` | Passed. The second build incorporated corrected test fixtures. The production credential checks and journal preconditions remained intact. |
| Explicit instrumentation using the class and argument rounds above, plus `com.memento.data.RoomPersistenceIntegrationTest` | Room 14/14 including migrations, mixed delivery and lock preservation. Four process stages, four synthetic grant rounds and three UI tests passed. Run each instrumentation process sequentially. Concurrent runs against the same package interrupted one another and were repeated. |
| `gitleaks git --redact --log-opts="--all" .` and `gitleaks dir /src --redact` on changed files | No leaks across 58 commits or working changes. Scanning a whole source export separately flagged the existing token validation prose in authentication-decisions.md line 5, already documented in .gitleaksignore. No exceptions added. |

For interop, install the data test APK on a disposable emulator on port 5580 with adb on PATH.
Set `MEMENTO_INTEROP_EMULATOR=emulator-5580` and point both test database variables at the
disposable migrated server. The API suite opens a loopback fixture on port 19583, creates
a disposable session and uses adb reverse for the instrumented client. Android registers
its key. The fixture seeds a freeze through the real transaction, bypassing only the
unqualified route in the isolated test. The client starts from a pending review, checks
status and sends a signed unavailable receipt. The bridge drops the first acknowledged
response. The second request must use the same body with a new nonce. The test checks
Room acknowledgement and server persistence. The test covers recovery from a seeded
freeze, not a live approved write. No successful platform outcome is qualified.

Physical OEM, removable volume prompt behavior, TalkBack, real platform callbacks and
WorkManager scheduling across device reboot remain unverified. Keep rollout closed.

### Windows-specific scheduler limitation

The checkpoint run of `pnpm test` on Windows failed one scheduler assertion. The worker
became ready, but the process exit code after `SIGTERM` was `null` instead of `0`.
The other 17 scheduler tests passed on Windows. The unchanged
`node --test tests/shutdown.test.mjs` passed on Linux with the current worker build and a
fresh PostgreSQL 17 fixture. The Windows run therefore does not verify graceful
shutdown on that host. The separate Windows client regression suite passed all 61 tests.
