# Unresolved Architecture Questions & Owner Approvals

The owner's zero-cost/local-first constraint supersedes AWS as a required architecture. See [the proposed replacement](zero-cost-infrastructure.md). The existing Phase 2 approvals below are preserved. The owner approved the revised architecture; implementation is proceeding in contract/schema/infrastructure order.

The following items were identified while translating the **Memento Production Technical Architecture** PDF (20 December 2026) into the Phase 1 repository foundation. None of these were silently invented; they require confirmation prior to Phase 2+ implementation.

## 1. Specification PDF Clipping / Truncation

- **Prisma enums (page 18):**
  - `OperationStatus` clipped at `EXPIRE...` → scaffolded as `EXPIRED`.
  - `CommandStatus` clipped at `CA...` → scaffolded as `CANCELLED`.
  - `CleanupBatchStatus` clipped at `DISMISSE...` → scaffolded as `DISMISSED`.
- **Prisma `onDelete` actions (pages 19–22):** `MediaLocation`, `ExpirationSchedule`, `CleanupItem`, `CleanupOperation`, and `LifecycleEvent` `onDelete` clauses were clipped at the right margin. Confirm `Restrict` vs `Cascade` for each relation in Phase 2 (`DB-001`).
- **OpenAPI skeleton (page 37):** `BatchId` (`format: uuid`) and `IdempotencyKey` (`schema: { type: string }`) were clipped; scaffolded cleanly in `packages/contracts/openapi.yaml`.

## 2. Prisma Schema Modeling Decisions for Phase 2

- **`User` back-relations:** Add explicit `User` relations for `CleanupBatch`, `CleanupOperation`, `LifecycleEvent`, `SyncEvent`, `DeviceCommand`, `Notification`, `WatchRoot`, `ProtectedItem`, `AppSetting`, and `MediaObject`.
- **UUID typing consistency:** `AuditEvent.userId`, `CleanupOperation.deviceId`, `CleanupOperation.batchId`, `LifecycleEvent.deviceId`, `SyncEvent.deviceId`, `Notification.deviceId`, and `DeviceCommand.resultEventId` are `String?` without `@db.Uuid` in the snippet. Confirm whether to annotate with `@db.Uuid`.
- **`TrashItem` tenant isolation:** `TrashItem` has no direct `userId` column in the snippet; confirm adding `userId` for uniform PostgreSQL RLS policies.
- **`EXPIRING_SOON`:** Section 10 states `EXPIRING_SOON` is a derived state, yet Section 8.1 includes it inside `enum LifecycleState`. Confirm whether to keep it in the DB enum or restrict it to API/UI DTOs.
- **`MediaItem.vaultObjectId` vs `MediaObject.mediaItemId`:** Normalize ownership direction so there is one canonical link.

## 3. Decisions Requiring Project-Owner Approval

- **Software license & copyright owner:** No license file has been added.
- **Self-hosted endpoint and TLS topology:** Choose supported loopback/LAN and optional remote-access patterns, origin/cookie policy, and operator guidance. AWS account IDs and regions are no longer required; existing example values are legacy scaffold only.
- **GitHub teams for `.github/CODEOWNERS`:** Placeholder team handles (`@memento-team-*`) must be replaced before enforcing branch protection.
- **External email and push delivery:** Optional future adapters only. Define local verification/reset message access and explicit limitations for isolated installations. Cognito, FCM and SES accounts are not required.
- **Security vulnerability contact email** in `SECURITY.md`.
- **Final branding & design tokens** in `packages/design-tokens/tokens.json`.
- **MSIX Publisher Identity** in `apps/windows/Memento.Installer/Package.appxmanifest`.

## Owner approvals — Phase 2

Approved decisions:

- OperationStatus clipped value: `EXPIRED`.
- CommandStatus clipped value: `CANCELLED`.
- CleanupBatchStatus clipped value: `DISMISSED`.
- UUID-valued Prisma fields must consistently use `@db.Uuid`.
- `TrashItem` must include a direct `userId` column for tenant isolation and PostgreSQL RLS.
- `EXPIRING_SOON` is derived and must not be persisted as a canonical lifecycle state.
- Vault ownership uses `MediaObject.mediaItemId` as the single canonical relationship.
- Audit events, lifecycle events, cleanup operations, and security history must not be cascade-deleted.
- Cascade deletion may be used only for disposable dependent records where it cannot remove required audit or recovery history.
- All remaining infrastructure, branding, licensing, contact, and publisher values remain blocked until supplied by the project owner.

Status: Approved for Phase 2 schema planning, subject to the remaining owner-specific values being represented as explicit configuration placeholders. The owner subsequently approved the zero-cost architecture and explicitly authorized foundational authentication, schema, worker and infrastructure implementation.

## Approved architecture and remaining implementation work

- Approved: the [zero-cost infrastructure architecture](zero-cost-infrastructure.md) and phase plan. Contract/schema/infrastructure migration is authorized.
- Approved: local development adapter and private console/UI output deliver verification and reset secrets; external email is optional.
- Specify supported remote-access/TLS guidance, if remote sync beyond a user-controlled LAN is an acceptance requirement. The local product works without WAN connectivity.
- Authentication decisions are approved in authentication-decisions.md; source integration is implemented and runtime security verification remains pending.
- Define local vault directory ownership, quota, backup/recovery and safe ciphertext deletion semantics. Preserve client-side encryption and separate local/vault scopes.
- Confirm whether historical Terraform and AWS files should remain archived indefinitely. This proposal does not delete them.

## Phase 3 — owner-approved lifecycle decisions

The owner approved these rules after reviewing the initial domain handoff.

- `1_HOUR`, `3_HOURS`, `7_DAYS`, and `30_DAYS` are elapsed durations from the decision instant. `TONIGHT` and `TOMORROW` use 23:59:59 in the selected IANA timezone on the current or following local date. `CUSTOM` accepts an elapsed duration from one minute through 365 days, or a future resolved instant at most 365 elapsed days ahead. Reject nonexistent local time. For an overlap resolve to the earlier instant and return its offset. Persist the UTC instant and the chosen zone.
- Active rescheduling before eligibility supersedes the old schedule, increments the item version, and appends an event. Confirmed executable work cannot be rescheduled. Keep Forever clears the schedule and protects the item. From `EXPIRED` it returns the item to protected `ACTIVE`. An explicit new future schedule reverses the Keep Forever decision without reviving the old schedule. Independent protections continue to apply.
- Group reviews by account, device, and expiration date in the decision timezone. Cross-device summaries cannot authorize a combined operation. Retain delayed or offline device items as pending and require a verified device result for completion.
- Lifecycle events are immutable and retained with account/item audit history. Include them in account export and remove or anonymize them only under the approved account deletion policy. Keep mutation request fingerprints and results for 30 days. Identical requests replay the original result during the window. Reject the same key with a different request fingerprint. Retain destructive-operation receipts with audit history.
- `EXPIRING_SOON` is a derived API/UI warning for an unprotected, active item whose expiration is more than zero and at most 24 elapsed UTC hours away. At `expiresAt <= now`, unconfirmed, unprotected items are eligible for cleanup. Reading the projection creates no review, operation, command, or notification. Committed UTC instants remain fixed across timezone-rule updates. Later notification work may consume this projection.

## Phase 3 — remaining specification gaps

The 60-page production PDF was recovered outside the checkout. Sections 10–12 (pages 27–35) authorize accepting a future absolute expiration, persisting its IANA decision timezone and UTC instant (also sections 8 and 13), and evaluating an unprotected active item at `expiresAt <= now`. Review creation requires a unique open membership and remains separate from confirmation. The overdue query and visibility of delayed devices are acceptance requirements in EXP-004 and EXP-011 (page 50). Those requirements do not specify the policies below. See the [Phase 3 domain handoff](phase-3-domain-handoff.md).

| Decision needed | Work that depends on it |
| --- | --- |
| Define account deletion/export orchestration and any future client-ciphertext event format. | Account deletion/export and future encrypted payloads. |

## Phase 4 owner decisions

The owner approved `memento-device-signature-v1` and typed, nonsensitive lifecycle metadata without a client-ciphertext event format. Production executable command creation remains gated on a confirmed, versioned cleanup flow. See the [Phase 4 handoff](phase-4-device-sync-handoff.md) for protocol, offline behavior and rollout.

## Phase 5 Windows observation decisions

- Approved on 22 December 2026. Extend the existing signed device sync endpoints with typed media observations. Local item IDs are opaque random identifiers. Upload media category, byte count, timestamps and availability. Names, locators, operating-system file IDs, thumbnails, bytes and ciphertext stay off the wire.
- Approved on 22 December 2026. Use a focused Windows image and video extension allowlist. The list and local assumptions are recorded in the [Phase 5 handoff](phase-5-windows-detection-handoff.md).
- Decide how an owner can explicitly associate unsent observations with a replacement device after revocation. Reauthentication for the same active device preserves its outbox. Revoked-device observations remain local pending that decision.

## Phase 6 Windows cleanup decisions

- The owner approved freezing only selected items at confirmation commit. Unselected items remain reviewable. Confirmation and extension compete at the expected lifecycle version.
- The owner requires use of the original Shell path and directed that native execution stay disabled while the Shell operation cannot be bound to the validated file identity.

| Open item | Implementation impact |
| --- | --- |
| Verify an identity-safe Shell operation on the supported Windows filesystem when the source changes during the Shell call or recoverable trash is unavailable. | The Windows adapter must remain fail-closed until it can establish recoverable execution against the validated file. The confirmation API and preflight do not establish those guarantees. |

## Phase 7 Android identity recovery decisions

- The owner confirmed that unscoped Room v1 records without verifiable ownership remain quarantined. A fresh scan may run under current authorization in the current scoped library. Do not infer ownership from the active session, device singleton or preferences.
- After a MediaStore provider reset, retain the prior decision separately. Matching filenames, row IDs or timestamps alone do not authorize linking. Require review before any uncertain association. A new identity starts awaiting a decision and cannot inherit cleanup eligibility.

## Phase 8 owner decision — offline review and online handoff

The production architecture allows an offline device to execute a safe local operation using its local state and report the result on reconnect (pages 4, 12 and 26). It also orders confirmation and extension at the expected item version (page 39). The Android plan requires stale intent to be rejected even during system approval. If a second client has already committed an extension at version V while Android is disconnected, Android can still see V and a locally eligible item. A local freshness timeout cannot distinguish that case from one with no extension. Receipt reconciliation after trash cannot protect the extended item.

Owner approved: offline review, reconciliation of operations already handed to Android, and receipt queuing may proceed. Every new trash or restore request requires current server acceptance at the expected lifecycle version and a freeze on the selected item before handoff. An unreachable server or stale version leaves the item pending or needing review. Cached acceptance and eligibility cannot authorize dispatch. Immediately before platform handoff, Android must revalidate local identity, permission, protection, lifecycle and provider context. System approval and verified per-item evidence are still required. This decision does not enable any configuration.

## Phase 9 web projections

GET /media and GET /history need paginated account reads. The initial history source is SyncEvent. Owner approved tenant-scoped AuditEvent reads restricted to ID, time, action and outcome. Device lastSeenAt and lastSyncSequence do not establish the last successful sync time. Settings has no defined persistence payload. Use browser display preferences and label unknown times explicitly. Calendar and review are virtual projections, with open review membership determined by cleanup batches.
