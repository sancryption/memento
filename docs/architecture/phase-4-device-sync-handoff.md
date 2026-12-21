# Phase 4 device identity and synchronization

Phase 4 uses the existing Fastify API, PostgreSQL and durable worker. The owner approved the v1 device-signature wire protocol, typed lifecycle metadata and the command transport gate. [Protocol](../../packages/contracts/events/device-signature-v1.json) · [OpenAPI](../../packages/contracts/openapi.yaml) · [DTOs](../../packages/contracts/sync-dtos.json)

## Device and sync integration

| Route | Integration behavior |
| --- | --- |
| `POST /v1/devices` | Start with `step: "challenge"`, a client key ID and the unpadded base64url Ed25519 public key. Complete with `step: "complete"`, the challenge and device IDs, proof, name, platform, versions and capabilities. Both calls require user authentication and independent idempotency keys. |
| `GET /v1/devices`, `PATCH /v1/devices/{id}` | Read account device summaries and rename active devices. Device-bound sessions use the signed transport. |
| `POST /v1/devices/{id}/keys/rotate` | Sign the challenge and completion requests with the current key. Sign the challenge bytes with the replacement key. The immediately previous key can verify requests during the five-minute overlap. A further rotation or revocation closes the overlap immediately. |
| `POST /v1/devices/{id}/revoke` | With recent authentication, send `reason: "LOST"` or `"REMOVED"`. This revokes bound session families and device-key use. A caught-up lost device can still have cached data. |
| `POST /v1/sync/push` | Send up to 10 immutable client events for existing device-scoped media. Absolute instants preserve the decision made offline. A stale item version requires a fresh decision after pull. A successful response has one accepted or rejected result per event. |
| `GET /v1/sync/pull` | Start without a cursor, then submit the last committed checkpoint. An opaque checkpoint identifies the account, device, sequence, contract version and expiry. Pull returns at most 100 events. Repeat a pull after interruption and deduplicate by event ID. |

Sign the exact transmitted UTF-8 body and percent-encoded path. Include the sorted encoded query in the signing input. For GET, use the hash of zero bytes. Preserve client event IDs and idempotency keys on retry, and use a fresh timestamp, nonce and request signature. Sign both registration and rotation challenges over their fields in the contract order. [Shared protocol vector](../../packages/test-fixtures/device-sync/device-signature-v1.json)

The account stream includes typed lifecycle transitions from the API, worker and device decisions. A client commits the next cursor and its inbox updates in one local transaction. For `SYNC_CURSOR_INVALID`, explicitly restart without a cursor and deduplicate events already applied. The server retains Phase 4 typed events until a later retention and snapshot policy is approved. Legacy opaque ciphertext stays outside this stream. The last accepted server sequence orders commits. The item version check governs whether an offline decision can commit.

A device summary has persisted identity status, last seen time, last confirmed sequence and an availability projection. An active device seen within five minutes reports `ONLINE`, within 24 hours reports `OFFLINE`, and otherwise reports `STALE`. Lost, revoked and deleted devices report `REVOKED`. These values describe recent signed contact. Use the last seen time and last confirmed sequence for UI status, and surface outbox entries as pending until the device has a committed result. New registration after revocation requires a new key and user authentication, and has no effect on cached files.

## Command transport

The API keeps production command creation fail-closed until the cleanup confirmation workflow can authorize an exact item/version. The default feature flag also leaves command transport off. The integration suite injects a signed test fixture and exercises delivery, cancellation before delivery, expiry, expected versions, and acknowledgement. A delivered command is pending. A signed terminal report carries a stable result event ID, command/device IDs, version, client time and a receipt ID or enumerated failure reason. A duplicate identical acknowledgement replays its committed result. The backend records the report and audit event without altering native files or inferring cleanup success from delivery. Native execution and durable receipt handling belong to subsequent platform phases.

## Database rollout and recovery

Apply migrations `202612210003_device_identity`, `202612210004_sync_sequence`, `202612210005_device_command_transport` and `202612210006_device_maintenance` using the existing one-shot Compose migration job before replacing the API or worker. The sequence migration briefly locks lifecycle and sync writes while backfilling typed Phase 3 events. Preflight duplicate nonnull `SyncEvent` sequences per account. If present, stop and repair through a reviewed migration before retrying. Legacy untyped rows retain their original data. API role access remains account-scoped. The worker receives narrowly scoped expiry maintenance through a restricted function. Expired nonces, challenge records and mutation receipts are pruned by the worker. Superseded verification keys lose their public key bytes at revocation and keep the fingerprint and key metadata for history.

Keep a verified pre-upgrade backup. If rollout fails, stop the new containers and apply a reviewed forward repair or restore the backup into a separate database before directing traffic to it. Any restore can roll back device revocations and results. Reconcile them before reconnecting native devices. Cursor authentication is derived from the deployment signing key. Replacing that key invalidates old cursors, and clients follow the explicit recovery path.

## Verification

| Check | Result |
| --- | --- |
| `pnpm install --frozen-lockfile`, using the existing pnpm store | Passed. The existing ESLint dependency graph reported peer warnings. |
| `pnpm contracts:validate`, `pnpm clients:generate`, `pnpm clients:check-drift`, `pnpm security:check` | Passed. The generated client contract hash is `9d7505e5b6487cd1`. |
| `pnpm db:validate` and `pnpm --filter @memento/database exec prisma migrate diff --from-url $env:DATABASE_URL --to-schema-datamodel ./prisma/schema.prisma --exit-code` | Passed against disposable PostgreSQL 17. Prisma reported no difference. |
| `pnpm lint`, `pnpm typecheck`, `pnpm build --filter '!@memento/web'` | Passed. The web build was excluded to avoid regenerating the owner's working copy of `next-env.d.ts`. |
| `pnpm test` | 14 tasks succeeded. Nine database-dependent host cases skipped and were covered by the separate Compose suite. |
| Linux test runner in the Compose API image, with `TZ=Pacific/Honolulu` | 41 passed, zero failed or skipped. It covered RLS defenses, Phase 3 lifecycle regressions, rollback and worker retries, concurrent decisions and acknowledgements, replay, and graceful worker shutdown. |
| `node --test services/api/tests/integration/device-sync.test.mjs` against the isolated Compose PostgreSQL database | Final focused run passed eight tests with zero skips, including the device availability projection and refresh racing lost-device revocation. |
| Shared request vector through the Node server, JVM Kotlin runner and .NET 10 C# runner | The canonical bytes, SHA-256 digest and Ed25519 verification matched. Native application behavior is deferred to the platform phases. |
| `docker compose ... config --quiet`, `build migrate api worker`, `--profile setup run --rm migrate` and `up -d --wait api worker` | Passed in the isolated `memento-phase4` Compose project. Both readiness endpoints returned HTTP 200. |
| Upgrade from the three Phase 3 migrations | Passed. A synthetic legacy ciphertext event retained its sequence and content. The typed lifecycle event followed it and the committed item version and protection survived. |

The full Linux test command inside the API container used separate disposable databases for `TEST_DATABASE_URL` and `TEST_LIFECYCLE_DATABASE_URL`.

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
