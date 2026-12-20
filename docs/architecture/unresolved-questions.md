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

Status: Approved for Phase 2 schema planning, subject to the remaining owner-specific values being represented as explicit configuration placeholders. This approval predates the zero-cost revision and does not approve application code changes for it.

## Zero-cost architecture decisions awaiting owner approval

- Approved: the [zero-cost infrastructure architecture](zero-cost-infrastructure.md) and phase plan. Contract/schema/infrastructure migration is authorized.
- Choose how self-hosted verification and reset links are delivered in real use without a required external mail account. The local development adapter is not a claim of Internet email delivery.
- Specify supported remote-access/TLS guidance, if remote sync beyond a user-controlled LAN is an acceptance requirement. The local product works without WAN connectivity.
- Resolve token format/signing key rotation, Argon2id parameters, refresh-token reuse handling, password recovery policy and optional MFA scope during the security design phase before implementation.
- Define local vault directory ownership, quota, backup/recovery and safe ciphertext deletion semantics. Preserve client-side encryption and separate local/vault scopes.
- Confirm whether historical Terraform and AWS files should remain archived indefinitely. This proposal does not delete them.
