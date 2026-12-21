-- Initial local schema; never rewrite after deployment.
BEGIN;
CREATE TYPE "Platform" AS ENUM ('WINDOWS', 'ANDROID', 'WEB');
CREATE TYPE "DeviceStatus" AS ENUM ('PENDING', 'ACTIVE', 'REVOKED', 'LOST', 'DELETED');
CREATE TYPE "MediaType" AS ENUM ('IMAGE', 'VIDEO', 'DOCUMENT', 'OTHER');
CREATE TYPE "LifecycleState" AS ENUM ('DETECTED', 'STABILITY_CHECK', 'AWAITING_DECISION', 'ACTIVE', 'EXPIRED', 'AWAITING_USER_REVIEW', 'USER_CONFIRMED', 'AWAITING_PLATFORM_APPROVAL', 'TRASH_PENDING', 'TRASHED', 'RESTORED', 'MISSING', 'FAILED', 'KEPT_FOREVER', 'PERMANENTLY_DELETED', 'DEVICE_REVOKED');
CREATE TYPE "OperationType" AS ENUM ('TRASH', 'RESTORE', 'PERMANENT_DELETE', 'VAULT_UPLOAD', 'VAULT_DELETE');
CREATE TYPE "OperationStatus" AS ENUM ('CREATED', 'QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED', 'EXPIRED');
CREATE TYPE "CommandStatus" AS ENUM ('CREATED', 'DELIVERED', 'ACKNOWLEDGED', 'SUCCEEDED', 'FAILED', 'EXPIRED', 'CANCELLED');
CREATE TYPE "CleanupBatchStatus" AS ENUM ('OPEN', 'PARTIALLY_CONFIRMED', 'CONFIRMED', 'COMPLETED', 'DISMISSED');
CREATE TYPE "SyncDirection" AS ENUM ('PUSH', 'PULL');
CREATE TYPE "JobStatus" AS ENUM ('READY', 'LEASED', 'SUCCEEDED', 'RETRY_WAIT', 'DEAD', 'CANCELLED');
CREATE TYPE "NotificationChannel" AS ENUM ('IN_APP', 'WINDOWS_LOCAL', 'ANDROID_LOCAL', 'WEB_SSE', 'DEVELOPMENT');
CREATE TYPE "VaultStorageKind" AS ENUM ('LOCAL_MANAGED', 'USER_DIRECTORY');
CREATE TABLE "User" (
 "timezone" TEXT NOT NULL DEFAULT 'UTC',
 "locale" TEXT NOT NULL DEFAULT 'en-US',
 "deletedAt" TIMESTAMPTZ(6),
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "email" VARCHAR(320) NOT NULL UNIQUE,
 "emailVerifiedAt" TIMESTAMPTZ(6),
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "updatedAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now()
);
CREATE TABLE "AuthCredential" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL UNIQUE,
 "passwordHash" TEXT NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "updatedAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX "AuthCredential_userId_id_key" ON "AuthCredential" ("userId", "id");
CREATE TABLE "AuthSession" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "refreshTokenHash" VARCHAR(128) NOT NULL UNIQUE,
 "tokenFamilyId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "expiresAt" TIMESTAMPTZ(6) NOT NULL,
 "rotatedAt" TIMESTAMPTZ(6),
 "revokedAt" TIMESTAMPTZ(6),
 "recentAuthAt" TIMESTAMPTZ(6)
);
CREATE INDEX "AuthSession_userId_revokedAt_expiresAt_idx" ON "AuthSession" ("userId", "revokedAt", "expiresAt");
CREATE INDEX "AuthSession_userId_tokenFamilyId_idx" ON "AuthSession" ("userId", "tokenFamilyId");
CREATE UNIQUE INDEX "AuthSession_userId_id_key" ON "AuthSession" ("userId", "id");
CREATE TABLE "AuthOneTimeToken" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "purpose" VARCHAR(32) NOT NULL,
 "tokenHash" VARCHAR(128) NOT NULL UNIQUE,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "expiresAt" TIMESTAMPTZ(6) NOT NULL,
 "consumedAt" TIMESTAMPTZ(6)
);
CREATE INDEX "AuthOneTimeToken_userId_purpose_expiresAt_idx" ON "AuthOneTimeToken" ("userId", "purpose", "expiresAt");
CREATE UNIQUE INDEX "AuthOneTimeToken_userId_id_key" ON "AuthOneTimeToken" ("userId", "id");
CREATE TABLE "DurableJob" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "kind" VARCHAR(64) NOT NULL,
 "requestFingerprint" VARCHAR(64),
 "idempotencyKey" VARCHAR(255) NOT NULL,
 "status" "JobStatus" NOT NULL DEFAULT 'READY',
 "dueAt" TIMESTAMPTZ(6) NOT NULL,
 "leaseUntil" TIMESTAMPTZ(6),
 "attempts" INTEGER NOT NULL DEFAULT 0,
 "maxAttempts" INTEGER NOT NULL DEFAULT 10,
 "payload" JSONB NOT NULL,
 "lastErrorCode" VARCHAR(64),
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "updatedAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX "DurableJob_userId_kind_idempotencyKey_key" ON "DurableJob" ("userId", "kind", "idempotencyKey");
CREATE INDEX "DurableJob_status_dueAt_idx" ON "DurableJob" ("status", "dueAt");
CREATE INDEX "DurableJob_userId_status_dueAt_idx" ON "DurableJob" ("userId", "status", "dueAt");
CREATE UNIQUE INDEX "DurableJob_userId_id_key" ON "DurableJob" ("userId", "id");
CREATE TABLE "NotificationRecord" (
 "deviceId" UUID,
 "status" TEXT NOT NULL DEFAULT 'PENDING',
 "sentAt" TIMESTAMPTZ(6),
 "failedAt" TIMESTAMPTZ(6),
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "channel" "NotificationChannel" NOT NULL,
 "dedupeKey" VARCHAR(255) NOT NULL,
 "payload" JSONB NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "readAt" TIMESTAMPTZ(6)
);
CREATE UNIQUE INDEX "NotificationRecord_userId_channel_dedupeKey_key" ON "NotificationRecord" ("userId", "channel", "dedupeKey");
CREATE INDEX "NotificationRecord_userId_createdAt_idx" ON "NotificationRecord" ("userId", "createdAt");
CREATE UNIQUE INDEX "NotificationRecord_userId_id_key" ON "NotificationRecord" ("userId", "id");
CREATE TABLE "VaultObject" (
 "status" TEXT NOT NULL DEFAULT 'UPLOADING',
 "objectVersion" INTEGER NOT NULL DEFAULT 1,
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "mediaItemId" UUID,
 "storageKind" "VaultStorageKind" NOT NULL,
 "storageKey" VARCHAR(512) NOT NULL UNIQUE,
 "ciphertextBytes" BIGINT NOT NULL,
 "ciphertextSha256" VARCHAR(64) NOT NULL,
 "wrappedKeyCiphertext" TEXT NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "deletedAt" TIMESTAMPTZ(6)
);
CREATE INDEX "VaultObject_userId_mediaItemId_idx" ON "VaultObject" ("userId", "mediaItemId");
CREATE INDEX "VaultObject_userId_deletedAt_idx" ON "VaultObject" ("userId", "deletedAt");
CREATE UNIQUE INDEX "VaultObject_userId_id_key" ON "VaultObject" ("userId", "id");
CREATE TABLE "Device" (
 "name" TEXT NOT NULL,
 "platformVersion" TEXT NOT NULL,
 "appVersion" TEXT NOT NULL,
 "fingerprint" TEXT NOT NULL UNIQUE,
 "capabilities" JSONB NOT NULL,
 "lastSeenAt" TIMESTAMPTZ(6),
 "lastSyncCursor" BIGINT NOT NULL DEFAULT 0,
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "platform" "Platform" NOT NULL,
 "status" "DeviceStatus" NOT NULL DEFAULT 'PENDING',
 "publicKey" TEXT NOT NULL,
 "keyId" VARCHAR(128) NOT NULL,
 "revokedAt" TIMESTAMPTZ(6),
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX "Device_userId_id_key" ON "Device" ("userId", "id");
CREATE UNIQUE INDEX "Device_userId_keyId_key" ON "Device" ("userId", "keyId");
CREATE TABLE "MediaItem" (
 "displayNameCiphertext" TEXT NOT NULL,
 "mediaType" "MediaType" NOT NULL,
 "mimeType" TEXT,
 "byteSize" BIGINT,
 "contentIdentity" TEXT NOT NULL,
 "modifiedAt" TIMESTAMPTZ(6),
 "detectedAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "warningAt" TIMESTAMPTZ(6),
 "deletedAt" TIMESTAMPTZ(6),
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "state" "LifecycleState" NOT NULL DEFAULT 'DETECTED',
 "version" INTEGER NOT NULL DEFAULT 1,
 "localOnly" BOOLEAN NOT NULL DEFAULT true,
 "protected" BOOLEAN NOT NULL DEFAULT false,
 "expiresAt" TIMESTAMPTZ(6),
 "decisionTimezone" TEXT NOT NULL DEFAULT 'UTC',
 "createdAt" TIMESTAMPTZ(6)
);
CREATE UNIQUE INDEX "MediaItem_userId_contentIdentity_key" ON "MediaItem" ("userId", "contentIdentity");
CREATE UNIQUE INDEX "MediaItem_userId_id_key" ON "MediaItem" ("userId", "id");
CREATE INDEX "MediaItem_userId_state_expiresAt_idx" ON "MediaItem" ("userId", "state", "expiresAt");
CREATE TABLE "AuditEvent" (
 "actorType" TEXT NOT NULL,
 "actorId" TEXT,
 "resourceType" TEXT NOT NULL,
 "resourceId" TEXT,
 "redactedPayload" JSONB,
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "deviceId" UUID,
 "action" VARCHAR(64) NOT NULL,
 "outcome" VARCHAR(64) NOT NULL,
 "requestId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now()
);
CREATE INDEX "AuditEvent_userId_createdAt_idx" ON "AuditEvent" ("userId", "createdAt");
CREATE UNIQUE INDEX "AuditEvent_userId_id_key" ON "AuditEvent" ("userId", "id");
CREATE TABLE "MediaLocation" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "mediaItemId" UUID NOT NULL,
 "deviceId" UUID NOT NULL,
 "locatorCiphertext" TEXT NOT NULL,
 "locatorType" TEXT NOT NULL,
 "platformObjectId" TEXT,
 "identityToken" TEXT NOT NULL,
 "availability" TEXT NOT NULL DEFAULT 'UNKNOWN',
 "lastVerifiedAt" TIMESTAMPTZ(6),
 "version" INTEGER NOT NULL DEFAULT 1,
 "updatedAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX "MediaLocation_userId_deviceId_identityToken_key" ON "MediaLocation" ("userId", "deviceId", "identityToken");
CREATE UNIQUE INDEX "MediaLocation_userId_id_key" ON "MediaLocation" ("userId", "id");
CREATE TABLE "ExpirationSchedule" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "mediaItemId" UUID NOT NULL,
 "preset" TEXT,
 "expiresAt" TIMESTAMPTZ(6),
 "decisionTimezone" TEXT NOT NULL,
 "decisionSource" TEXT NOT NULL,
 "createdBy" TEXT NOT NULL,
 "supersededAt" TIMESTAMPTZ(6)
);
CREATE INDEX "ExpirationSchedule_userId_expiresAt_supersededAt_idx" ON "ExpirationSchedule" ("userId", "expiresAt", "supersededAt");
CREATE UNIQUE INDEX "ExpirationSchedule_userId_id_key" ON "ExpirationSchedule" ("userId", "id");
CREATE TABLE "ExpirationRule" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "name" TEXT NOT NULL,
 "scope" JSONB NOT NULL,
 "action" JSONB NOT NULL,
 "enabled" BOOLEAN NOT NULL DEFAULT true,
 "priority" INTEGER NOT NULL DEFAULT 100,
 "updatedAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "deletedAt" TIMESTAMPTZ(6)
);
CREATE UNIQUE INDEX "ExpirationRule_userId_id_key" ON "ExpirationRule" ("userId", "id");
CREATE TABLE "CleanupBatch" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "reviewDate" DATE NOT NULL,
 "status" "CleanupBatchStatus" NOT NULL DEFAULT 'OPEN',
 "totalCount" INTEGER NOT NULL DEFAULT 0,
 "totalBytes" BIGINT NOT NULL DEFAULT 0,
 "presentedAt" TIMESTAMPTZ(6),
 "confirmedAt" TIMESTAMPTZ(6),
 "completedAt" TIMESTAMPTZ(6)
);
CREATE UNIQUE INDEX "CleanupBatch_userId_reviewDate_status_key" ON "CleanupBatch" ("userId", "reviewDate", "status");
CREATE UNIQUE INDEX "CleanupBatch_userId_id_key" ON "CleanupBatch" ("userId", "id");
CREATE TABLE "CleanupItem" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "batchId" UUID NOT NULL,
 "mediaItemId" UUID NOT NULL,
 "selected" BOOLEAN NOT NULL DEFAULT true,
 "decision" TEXT,
 "expectedVersion" INTEGER NOT NULL,
 "decidedAt" TIMESTAMPTZ(6)
);
CREATE UNIQUE INDEX "CleanupItem_userId_batchId_mediaItemId_key" ON "CleanupItem" ("userId", "batchId", "mediaItemId");
CREATE UNIQUE INDEX "CleanupItem_userId_id_key" ON "CleanupItem" ("userId", "id");
CREATE TABLE "CleanupOperation" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "mediaItemId" UUID NOT NULL,
 "deviceId" UUID,
 "batchId" UUID,
 "type" "OperationType" NOT NULL,
 "status" "OperationStatus" NOT NULL DEFAULT 'CREATED',
 "idempotencyKey" TEXT NOT NULL,
 "expectedVersion" INTEGER NOT NULL,
 "platformReferenceCiphertext" TEXT,
 "failureCode" TEXT,
 "completedAt" TIMESTAMPTZ(6),
 "retryAt" TIMESTAMPTZ(6)
);
CREATE UNIQUE INDEX "CleanupOperation_userId_idempotencyKey_key" ON "CleanupOperation" ("userId", "idempotencyKey");
CREATE UNIQUE INDEX "CleanupOperation_userId_id_key" ON "CleanupOperation" ("userId", "id");
CREATE TABLE "TrashItem" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "operationId" UUID NOT NULL,
 "deviceId" UUID NOT NULL,
 "platformReferenceCiphertext" TEXT,
 "restoreAvailable" BOOLEAN NOT NULL DEFAULT true,
 "trashedAt" TIMESTAMPTZ(6) NOT NULL,
 "expiresAt" TIMESTAMPTZ(6)
);
CREATE UNIQUE INDEX "TrashItem_userId_operationId_key" ON "TrashItem" ("userId", "operationId");
CREATE UNIQUE INDEX "TrashItem_userId_id_key" ON "TrashItem" ("userId", "id");
CREATE TABLE "LifecycleEvent" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "mediaItemId" UUID NOT NULL,
 "deviceId" UUID,
 "sequence" BIGINT,
 "eventType" TEXT NOT NULL,
 "fromState" "LifecycleState",
 "toState" "LifecycleState",
 "payloadCiphertext" TEXT NOT NULL,
 "occurredAt" TIMESTAMPTZ(6) NOT NULL
);
CREATE INDEX "LifecycleEvent_userId_sequence_idx" ON "LifecycleEvent" ("userId", "sequence");
CREATE UNIQUE INDEX "LifecycleEvent_userId_id_key" ON "LifecycleEvent" ("userId", "id");
CREATE TABLE "SyncEvent" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "deviceId" UUID,
 "clientEventId" UUID NOT NULL,
 "direction" "SyncDirection" NOT NULL,
 "sequence" BIGINT,
 "eventType" TEXT NOT NULL,
 "payloadCiphertext" TEXT NOT NULL
);
CREATE UNIQUE INDEX "SyncEvent_userId_deviceId_clientEventId_direction_key" ON "SyncEvent" ("userId", "deviceId", "clientEventId", "direction");
CREATE INDEX "SyncEvent_userId_sequence_idx" ON "SyncEvent" ("userId", "sequence");
CREATE UNIQUE INDEX "SyncEvent_userId_id_key" ON "SyncEvent" ("userId", "id");
CREATE TABLE "DeviceCommand" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "deviceId" UUID NOT NULL,
 "type" TEXT NOT NULL,
 "payloadCiphertext" TEXT NOT NULL,
 "signature" TEXT NOT NULL,
 "status" "CommandStatus" NOT NULL DEFAULT 'CREATED',
 "idempotencyKey" TEXT NOT NULL,
 "expiresAt" TIMESTAMPTZ(6) NOT NULL,
 "deliveredAt" TIMESTAMPTZ(6),
 "acknowledgedAt" TIMESTAMPTZ(6),
 "resultEventId" UUID
);
CREATE UNIQUE INDEX "DeviceCommand_userId_idempotencyKey_key" ON "DeviceCommand" ("userId", "idempotencyKey");
CREATE UNIQUE INDEX "DeviceCommand_userId_id_key" ON "DeviceCommand" ("userId", "id");
CREATE TABLE "WatchRoot" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "deviceId" UUID NOT NULL,
 "labelCiphertext" TEXT NOT NULL,
 "locatorCiphertext" TEXT NOT NULL,
 "recursive" BOOLEAN NOT NULL DEFAULT true,
 "enabled" BOOLEAN NOT NULL DEFAULT true,
 "policyMode" TEXT NOT NULL DEFAULT 'REVIEW',
 "updatedAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX "WatchRoot_userId_id_key" ON "WatchRoot" ("userId", "id");
CREATE TABLE "ProtectedItem" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "mediaItemId" UUID NOT NULL,
 "reason" TEXT NOT NULL
);
CREATE UNIQUE INDEX "ProtectedItem_userId_mediaItemId_key" ON "ProtectedItem" ("userId", "mediaItemId");
CREATE UNIQUE INDEX "ProtectedItem_userId_id_key" ON "ProtectedItem" ("userId", "id");
CREATE TABLE "AppSetting" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "key" TEXT NOT NULL,
 "valueCiphertext" TEXT NOT NULL,
 "updatedAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX "AppSetting_userId_key_key" ON "AppSetting" ("userId", "key");
CREATE UNIQUE INDEX "AppSetting_userId_id_key" ON "AppSetting" ("userId", "id");
CREATE TABLE "DeviceNonce" (
 "id" UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
 "userId" UUID NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "deviceId" UUID NOT NULL,
 "nonce" TEXT NOT NULL,
 "expiresAt" TIMESTAMPTZ(6) NOT NULL
);
CREATE UNIQUE INDEX "DeviceNonce_userId_deviceId_nonce_key" ON "DeviceNonce" ("userId", "deviceId", "nonce");
CREATE UNIQUE INDEX "DeviceNonce_userId_id_key" ON "DeviceNonce" ("userId", "id");
ALTER TABLE "AuthCredential" ADD CONSTRAINT "AuthCredential_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "AuthSession" ADD CONSTRAINT "AuthSession_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "AuthOneTimeToken" ADD CONSTRAINT "AuthOneTimeToken_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "DurableJob" ADD CONSTRAINT "DurableJob_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "NotificationRecord" ADD CONSTRAINT "NotificationRecord_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "NotificationRecord" ADD CONSTRAINT "NotificationRecord_userId_deviceId_fkey" FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "VaultObject" ADD CONSTRAINT "VaultObject_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "VaultObject" ADD CONSTRAINT "VaultObject_userId_mediaItemId_fkey" FOREIGN KEY ("userId", "mediaItemId") REFERENCES "MediaItem" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "Device" ADD CONSTRAINT "Device_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "MediaItem" ADD CONSTRAINT "MediaItem_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "AuditEvent" ADD CONSTRAINT "AuditEvent_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "AuditEvent" ADD CONSTRAINT "AuditEvent_userId_deviceId_fkey" FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "MediaLocation" ADD CONSTRAINT "MediaLocation_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "MediaLocation" ADD CONSTRAINT "MediaLocation_userId_mediaItemId_fkey" FOREIGN KEY ("userId", "mediaItemId") REFERENCES "MediaItem" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "MediaLocation" ADD CONSTRAINT "MediaLocation_userId_deviceId_fkey" FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "ExpirationSchedule" ADD CONSTRAINT "ExpirationSchedule_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "ExpirationSchedule" ADD CONSTRAINT "ExpirationSchedule_userId_mediaItemId_fkey" FOREIGN KEY ("userId", "mediaItemId") REFERENCES "MediaItem" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "ExpirationRule" ADD CONSTRAINT "ExpirationRule_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "CleanupBatch" ADD CONSTRAINT "CleanupBatch_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "CleanupItem" ADD CONSTRAINT "CleanupItem_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "CleanupItem" ADD CONSTRAINT "CleanupItem_userId_mediaItemId_fkey" FOREIGN KEY ("userId", "mediaItemId") REFERENCES "MediaItem" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "CleanupItem" ADD CONSTRAINT "CleanupItem_userId_batchId_fkey" FOREIGN KEY ("userId", "batchId") REFERENCES "CleanupBatch" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "CleanupOperation" ADD CONSTRAINT "CleanupOperation_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "CleanupOperation" ADD CONSTRAINT "CleanupOperation_userId_mediaItemId_fkey" FOREIGN KEY ("userId", "mediaItemId") REFERENCES "MediaItem" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "CleanupOperation" ADD CONSTRAINT "CleanupOperation_userId_deviceId_fkey" FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "CleanupOperation" ADD CONSTRAINT "CleanupOperation_userId_batchId_fkey" FOREIGN KEY ("userId", "batchId") REFERENCES "CleanupBatch" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "TrashItem" ADD CONSTRAINT "TrashItem_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "TrashItem" ADD CONSTRAINT "TrashItem_userId_deviceId_fkey" FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "TrashItem" ADD CONSTRAINT "TrashItem_userId_operationId_fkey" FOREIGN KEY ("userId", "operationId") REFERENCES "CleanupOperation" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "LifecycleEvent" ADD CONSTRAINT "LifecycleEvent_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "LifecycleEvent" ADD CONSTRAINT "LifecycleEvent_userId_mediaItemId_fkey" FOREIGN KEY ("userId", "mediaItemId") REFERENCES "MediaItem" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "LifecycleEvent" ADD CONSTRAINT "LifecycleEvent_userId_deviceId_fkey" FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "SyncEvent" ADD CONSTRAINT "SyncEvent_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "SyncEvent" ADD CONSTRAINT "SyncEvent_userId_deviceId_fkey" FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "DeviceCommand" ADD CONSTRAINT "DeviceCommand_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "DeviceCommand" ADD CONSTRAINT "DeviceCommand_userId_deviceId_fkey" FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "DeviceCommand" ADD CONSTRAINT "DeviceCommand_userId_resultEventId_fkey" FOREIGN KEY ("userId", "resultEventId") REFERENCES "LifecycleEvent" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "WatchRoot" ADD CONSTRAINT "WatchRoot_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "WatchRoot" ADD CONSTRAINT "WatchRoot_userId_deviceId_fkey" FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "ProtectedItem" ADD CONSTRAINT "ProtectedItem_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "ProtectedItem" ADD CONSTRAINT "ProtectedItem_userId_mediaItemId_fkey" FOREIGN KEY ("userId", "mediaItemId") REFERENCES "MediaItem" ("userId", "id") ON DELETE RESTRICT;
ALTER TABLE "AppSetting" ADD CONSTRAINT "AppSetting_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "DeviceNonce" ADD CONSTRAINT "DeviceNonce_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User" ("id") ON DELETE RESTRICT;
ALTER TABLE "DeviceNonce" ADD CONSTRAINT "DeviceNonce_userId_deviceId_fkey" FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", "id") ON DELETE RESTRICT;
DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='memento_tenant') THEN CREATE ROLE memento_tenant NOLOGIN NOSUPERUSER NOBYPASSRLS; END IF; END $$;
ALTER ROLE memento_tenant NOLOGIN NOSUPERUSER NOBYPASSRLS;
DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='memento_auth') THEN CREATE ROLE memento_auth NOLOGIN NOSUPERUSER NOBYPASSRLS; END IF; END $$;
ALTER ROLE memento_auth NOLOGIN NOSUPERUSER NOBYPASSRLS;
DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='memento_worker') THEN CREATE ROLE memento_worker NOLOGIN NOSUPERUSER NOBYPASSRLS; END IF; END $$;
ALTER ROLE memento_worker NOLOGIN NOSUPERUSER NOBYPASSRLS;
ALTER TABLE "User" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "User" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "User" TO memento_tenant USING ("id"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("id"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "User" TO memento_tenant;
CREATE POLICY auth_scope ON "User" TO memento_auth USING (true) WITH CHECK (true);
GRANT SELECT, INSERT, UPDATE ON "User" TO memento_auth;
ALTER TABLE "AuthCredential" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "AuthCredential" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "AuthCredential" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
-- Credential/session access is reserved to the authentication role.
CREATE POLICY auth_scope ON "AuthCredential" TO memento_auth USING (true) WITH CHECK (true);
GRANT SELECT, INSERT, UPDATE ON "AuthCredential" TO memento_auth;
ALTER TABLE "AuthSession" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "AuthSession" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "AuthSession" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
-- Credential/session access is reserved to the authentication role.
CREATE POLICY auth_scope ON "AuthSession" TO memento_auth USING (true) WITH CHECK (true);
GRANT SELECT, INSERT, UPDATE ON "AuthSession" TO memento_auth;
ALTER TABLE "AuthOneTimeToken" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "AuthOneTimeToken" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "AuthOneTimeToken" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
-- Credential/session access is reserved to the authentication role.
CREATE POLICY auth_scope ON "AuthOneTimeToken" TO memento_auth USING (true) WITH CHECK (true);
GRANT SELECT, INSERT, UPDATE ON "AuthOneTimeToken" TO memento_auth;
ALTER TABLE "DurableJob" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "DurableJob" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "DurableJob" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "DurableJob" TO memento_tenant;
CREATE POLICY worker_scope ON "DurableJob" TO memento_worker USING (true) WITH CHECK (true);
GRANT SELECT, INSERT, UPDATE ON "DurableJob" TO memento_worker;
ALTER TABLE "NotificationRecord" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "NotificationRecord" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "NotificationRecord" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "NotificationRecord" TO memento_tenant;
ALTER TABLE "VaultObject" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "VaultObject" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "VaultObject" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "VaultObject" TO memento_tenant;
ALTER TABLE "Device" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "Device" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "Device" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "Device" TO memento_tenant;
ALTER TABLE "MediaItem" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "MediaItem" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "MediaItem" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "MediaItem" TO memento_tenant;
ALTER TABLE "AuditEvent" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "AuditEvent" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "AuditEvent" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "AuditEvent" TO memento_tenant;
ALTER TABLE "MediaLocation" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "MediaLocation" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "MediaLocation" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "MediaLocation" TO memento_tenant;
ALTER TABLE "ExpirationSchedule" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "ExpirationSchedule" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "ExpirationSchedule" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "ExpirationSchedule" TO memento_tenant;
ALTER TABLE "ExpirationRule" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "ExpirationRule" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "ExpirationRule" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "ExpirationRule" TO memento_tenant;
ALTER TABLE "CleanupBatch" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "CleanupBatch" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "CleanupBatch" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "CleanupBatch" TO memento_tenant;
ALTER TABLE "CleanupItem" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "CleanupItem" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "CleanupItem" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "CleanupItem" TO memento_tenant;
ALTER TABLE "CleanupOperation" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "CleanupOperation" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "CleanupOperation" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "CleanupOperation" TO memento_tenant;
ALTER TABLE "TrashItem" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "TrashItem" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "TrashItem" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "TrashItem" TO memento_tenant;
ALTER TABLE "LifecycleEvent" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "LifecycleEvent" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "LifecycleEvent" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "LifecycleEvent" TO memento_tenant;
ALTER TABLE "SyncEvent" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "SyncEvent" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "SyncEvent" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "SyncEvent" TO memento_tenant;
ALTER TABLE "DeviceCommand" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "DeviceCommand" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "DeviceCommand" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "DeviceCommand" TO memento_tenant;
ALTER TABLE "WatchRoot" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "WatchRoot" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "WatchRoot" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "WatchRoot" TO memento_tenant;
ALTER TABLE "ProtectedItem" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "ProtectedItem" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "ProtectedItem" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "ProtectedItem" TO memento_tenant;
ALTER TABLE "AppSetting" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "AppSetting" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "AppSetting" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "AppSetting" TO memento_tenant;
ALTER TABLE "DeviceNonce" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "DeviceNonce" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_scope ON "DeviceNonce" TO memento_tenant USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid) WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT, UPDATE ON "DeviceNonce" TO memento_tenant;
REVOKE UPDATE ON "AuditEvent", "LifecycleEvent" FROM memento_tenant;
ALTER TABLE "User" ADD CONSTRAINT email_normalized CHECK (email=lower(btrim(email)));
ALTER TABLE "DurableJob" ADD CONSTRAINT attempts_valid CHECK (attempts>=0 AND "maxAttempts" BETWEEN 1 AND 100);
ALTER TABLE "VaultObject" ADD CONSTRAINT size_valid CHECK ("ciphertextBytes">=0);
ALTER TABLE "AuthOneTimeToken" ADD CONSTRAINT purpose_valid CHECK (purpose IN ('VERIFY_EMAIL','PASSWORD_RESET'));
ALTER TABLE "MediaItem" ADD CONSTRAINT "MediaItem_version_positive" CHECK (version > 0);
ALTER TABLE "MediaLocation" ADD CONSTRAINT "MediaLocation_version_positive" CHECK (version > 0);
ALTER TABLE "CleanupItem" ADD CONSTRAINT "CleanupItem_expected_positive" CHECK ("expectedVersion" > 0);
ALTER TABLE "CleanupOperation" ADD CONSTRAINT "CleanupOperation_expected_positive" CHECK ("expectedVersion" > 0);
ALTER TABLE "CleanupBatch" ADD CONSTRAINT batch_totals_valid CHECK ("totalCount">=0 AND "totalBytes">=0);
ALTER TABLE "VaultObject" ADD CONSTRAINT vault_storage_key_valid CHECK ("storageKey" ~ '^[a-zA-Z0-9_-]{1,512}$');
ALTER TABLE "AuthSession" ADD CONSTRAINT session_expiry_valid CHECK ("expiresAt">"createdAt");
CREATE TABLE "AuthRequest" (
 id UUID PRIMARY KEY,
 "requestHash" VARCHAR(64) NOT NULL,
 "responseCiphertext" TEXT NOT NULL,
 "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT now(),
 "expiresAt" TIMESTAMPTZ(6) NOT NULL
);
CREATE INDEX "AuthRequest_expiresAt_idx" ON "AuthRequest" ("expiresAt");
ALTER TABLE "AuthRequest" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "AuthRequest" FORCE ROW LEVEL SECURITY;
CREATE POLICY auth_scope ON "AuthRequest" TO memento_auth USING (true) WITH CHECK (true);
GRANT SELECT, INSERT ON "AuthRequest" TO memento_auth;
CREATE FUNCTION memento_auth_audit() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, public AS $$
BEGIN
 INSERT INTO public."AuditEvent" (id,"userId","actorType",action,"resourceType","resourceId","requestId",outcome)
 VALUES (gen_random_uuid(), NEW."userId", 'AUTH_SERVICE', TG_TABLE_NAME || '_' || TG_OP, TG_TABLE_NAME, NEW.id::text, gen_random_uuid(), 'RECORDED');
 RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION memento_auth_audit() FROM PUBLIC;
CREATE TRIGGER credential_audit AFTER INSERT OR UPDATE ON "AuthCredential" FOR EACH ROW EXECUTE FUNCTION memento_auth_audit();
CREATE TRIGGER session_audit AFTER INSERT OR UPDATE ON "AuthSession" FOR EACH ROW EXECUTE FUNCTION memento_auth_audit();
COMMIT;
