# Local-first schema migration plan (not applied)

The Prisma schema now declares foundational local account identity, credential/session/token, tenant job, notification and encrypted local vault metadata models. It does not claim the full Phase 2 lifecycle schema or RLS is complete. There is no `cognitoSub` column in the current repository schema, so no destructive removal or data backfill is needed in this scaffold. A deployed database with Cognito identities would require a separate owner-reviewed account mapping and reconciliation plan.

## Required reviewed migration sequence

1. Generate an initial versioned SQL migration from the validated Prisma schema after dependencies and PostgreSQL 17 are available. Do not use `db push` for a production rollout and do not rewrite an applied migration.
2. Add SQL constraints and indexes Prisma cannot express: email normalization uniqueness, token purpose restriction, positive job attempt limits, nonnegative ciphertext size, bounded job lease semantics, and storage key format. `storageKey` must be an opaque generated identifier, never a caller-supplied host path.
3. Enable and FORCE PostgreSQL RLS on every tenant-owned table: `AuthCredential`, `AuthSession`, `AuthOneTimeToken`, `DurableJob`, `NotificationRecord`, and `VaultObject`. Scope policies to a transaction-local authenticated user ID, with a distinct tightly scoped worker/migration role. Application queries must independently check ownership. The `User` table needs self-ownership policy and a deliberate registration/bootstrap role.
4. Add remaining lifecycle, device, sync, operation and audit models with `userId` and RLS before enabling protected product routes. Preserve audit/security records using restrictive deletes and explicit retention jobs. Add `TrashItem.userId` and canonical `VaultObject.mediaItemId` relation when `MediaItem` exists.
5. Rehearse clean install and upgrade from the previous supported version, including session revocation, tenant denial, rollback by forward repair, backup and restore. Only then run the one-shot Compose migration job before API/worker rollout.

## Compatibility

Contracts now use Memento-issued access tokens, rotating refresh cookies for web and local vault ciphertext transfer. Native refresh transport and key rotation remain security design decisions; implementation must not infer them from the database shape alone. Existing generated clients contain operation IDs and enums, not complete DTO bindings; typed client generation remains an integration gap.
