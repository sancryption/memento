BEGIN;

-- These tables already enforce account ownership through forced RLS.
GRANT INSERT (id, "userId", "deviceId", type, "payloadCiphertext", signature, "idempotencyKey", "expiresAt", envelope)
  ON "DeviceCommand" TO memento_lifecycle;
GRANT INSERT (id, "userId", "mediaItemId", "deviceId", "batchId", type, "idempotencyKey", "expectedVersion")
  ON "CleanupOperation" TO memento_lifecycle;
GRANT SELECT (id, "deviceId", "batchId", type, "expectedVersion"),
  UPDATE (status, "failureCode", "completedAt") ON "CleanupOperation" TO memento_lifecycle;
CREATE POLICY lifecycle_scope ON "TrashItem" TO memento_lifecycle
  USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid)
  WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT INSERT ("userId", "deviceId", "operationId", "trashedAt", "restoreAvailable") ON "TrashItem" TO memento_lifecycle;

COMMIT;
