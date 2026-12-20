# Unresolved Architecture Questions & Owner Approvals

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
- **AWS Account IDs, primary region, DR region, and root domain:** Placeholders (`memento.example.com`, `us-east-1`, `us-west-2`) are used only in `*.example` files and OpenAPI metadata.
- **GitHub teams for `.github/CODEOWNERS`:** Placeholder team handles (`@memento-team-*`) must be replaced before enforcing branch protection.
- **Cognito / FCM / SES sandbox accounts:** Documented separately from local Docker Compose.
- **Security vulnerability contact email** in `SECURITY.md`.
- **Final branding & design tokens** in `packages/design-tokens/tokens.json`.
- **MSIX Publisher Identity** in `apps/windows/Memento.Installer/Package.appxmanifest`.
