BEGIN;

ALTER TABLE "MediaItem" ADD COLUMN "keepForever" boolean NOT NULL DEFAULT false;
-- The existing canonical state already represents this decision.
UPDATE "MediaItem" SET "keepForever" = true, "expiresAt" = NULL WHERE state = 'KEPT_FOREVER';
UPDATE "ExpirationSchedule" s SET "supersededAt" = statement_timestamp()
FROM "MediaItem" m
WHERE m."userId" = s."userId" AND m.id = s."mediaItemId" AND m."keepForever" AND s."supersededAt" IS NULL;
ALTER TABLE "MediaItem" ADD CONSTRAINT "MediaItem_keep_forever_unscheduled"
  CHECK (NOT "keepForever" OR "expiresAt" IS NULL);
CREATE INDEX "MediaItem_lifecycle_due_idx" ON "MediaItem" ("expiresAt", "userId", id)
  WHERE state IN ('ACTIVE', 'EXPIRED') AND NOT protected AND NOT "keepForever";

ALTER TABLE "ExpirationSchedule" ADD COLUMN "resolvedOffset" text;
CREATE UNIQUE INDEX "ExpirationSchedule_current_idx" ON "ExpirationSchedule" ("userId", "mediaItemId")
  WHERE "supersededAt" IS NULL;

ALTER TABLE "CleanupBatch" ADD COLUMN "deviceId" uuid;
ALTER TABLE "CleanupBatch" ADD COLUMN "unknownSizeCount" int NOT NULL DEFAULT 0;
ALTER TABLE "CleanupBatch" ADD CONSTRAINT "CleanupBatch_userId_deviceId_fkey"
  FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", id) ON DELETE RESTRICT ON UPDATE NO ACTION;
CREATE INDEX "CleanupBatch_userId_deviceId_reviewDate_idx" ON "CleanupBatch" ("userId", "deviceId", "reviewDate");
CREATE UNIQUE INDEX "CleanupBatch_open_device_idx" ON "CleanupBatch" ("userId", "deviceId", "reviewDate")
  WHERE status = 'OPEN' AND "deviceId" IS NOT NULL;
CREATE UNIQUE INDEX "CleanupBatch_legacy_date_idx" ON "CleanupBatch" ("userId", "reviewDate", status)
  WHERE "deviceId" IS NULL;
DROP INDEX "CleanupBatch_userId_reviewDate_status_key";
CREATE INDEX "CleanupItem_userId_mediaItemId_idx" ON "CleanupItem" ("userId", "mediaItemId");

ALTER TABLE "LifecycleEvent" ALTER COLUMN "payloadCiphertext" DROP NOT NULL;
ALTER TABLE "LifecycleEvent" ADD COLUMN "itemVersion" int;
ALTER TABLE "LifecycleEvent" ADD COLUMN "actorType" text;
ALTER TABLE "LifecycleEvent" ADD COLUMN "expirationScheduleId" uuid;
ALTER TABLE "LifecycleEvent" ADD CONSTRAINT "LifecycleEvent_userId_expirationScheduleId_fkey"
  FOREIGN KEY ("userId", "expirationScheduleId") REFERENCES "ExpirationSchedule" ("userId", id) ON DELETE RESTRICT ON UPDATE NO ACTION;
ALTER TABLE "LifecycleEvent" ADD CONSTRAINT "LifecycleEvent_phase3_metadata"
  CHECK ("payloadCiphertext" IS NOT NULL OR
    ("itemVersion" IS NOT NULL AND "itemVersion" > 0 AND sequence IS NOT NULL AND "actorType" IS NOT NULL
      AND "fromState" IS NOT NULL AND "toState" IS NOT NULL));
CREATE UNIQUE INDEX "LifecycleEvent_userId_sequence_key" ON "LifecycleEvent" ("userId", sequence);

CREATE TABLE "LifecycleDecisionReceipt" (
  "userId" uuid NOT NULL,
  "idempotencyKey" varchar(128) NOT NULL,
  "requestHash" varchar(64) NOT NULL,
  "result" jsonb NOT NULL,
  "expiresAt" timestamptz(6) NOT NULL,
  CONSTRAINT "LifecycleDecisionReceipt_pkey" PRIMARY KEY ("userId", "idempotencyKey")
);
ALTER TABLE "LifecycleDecisionReceipt" ADD CONSTRAINT "LifecycleDecisionReceipt_userId_fkey"
  FOREIGN KEY ("userId") REFERENCES "User" (id) ON DELETE RESTRICT ON UPDATE NO ACTION;
CREATE INDEX "LifecycleDecisionReceipt_expiresAt_idx" ON "LifecycleDecisionReceipt" ("expiresAt");
ALTER TABLE "LifecycleDecisionReceipt" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "LifecycleDecisionReceipt" FORCE ROW LEVEL SECURITY;

DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'memento_lifecycle') THEN
    CREATE ROLE memento_lifecycle NOLOGIN NOSUPERUSER NOBYPASSRLS NOCREATEROLE NOCREATEDB;
  END IF;
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'memento_due_discovery') THEN
    CREATE ROLE memento_due_discovery NOLOGIN NOSUPERUSER NOBYPASSRLS NOCREATEROLE NOCREATEDB;
  END IF;
END $$;

-- Worker and API authorization is additional to tenant RLS. The discovery
-- role is never granted to a login and exposes only the narrow function below.
DO $$
DECLARE
  table_name text;
BEGIN
  FOREACH table_name IN ARRAY ARRAY['MediaItem','MediaLocation','Device','ProtectedItem','ExpirationSchedule',
    'CleanupBatch','CleanupItem','CleanupOperation','LifecycleEvent','AuditEvent','LifecycleDecisionReceipt']
  LOOP
    EXECUTE format($policy$
      CREATE POLICY lifecycle_scope ON %I TO memento_lifecycle, memento_worker
      USING ("userId" = NULLIF(current_setting('memento.user_id', true), '')::uuid)
      WITH CHECK ("userId" = NULLIF(current_setting('memento.user_id', true), '')::uuid)
    $policy$, table_name);
  END LOOP;
END $$;

CREATE POLICY lifecycle_scope ON "DurableJob" TO memento_lifecycle
  USING ("userId" = NULLIF(current_setting('memento.user_id', true), '')::uuid AND kind = 'LIFECYCLE_DUE')
  WITH CHECK ("userId" = NULLIF(current_setting('memento.user_id', true), '')::uuid AND kind = 'LIFECYCLE_DUE');
GRANT SELECT, INSERT ON "DurableJob" TO memento_lifecycle;
GRANT SELECT (id, "userId", state, version, "expiresAt", "decisionTimezone", protected, "keepForever", "deletedAt", "byteSize")
  ON "MediaItem" TO memento_lifecycle, memento_worker;
GRANT UPDATE (state, version, "expiresAt", "decisionTimezone", "keepForever") ON "MediaItem" TO memento_lifecycle;
GRANT UPDATE (state, version) ON "MediaItem" TO memento_worker;
GRANT SELECT (id, "userId", "mediaItemId", "deviceId", availability) ON "MediaLocation" TO memento_lifecycle, memento_worker;
GRANT SELECT (id, "userId", status, "lastSeenAt") ON "Device" TO memento_lifecycle, memento_worker;
GRANT SELECT ("userId", "mediaItemId") ON "ProtectedItem" TO memento_lifecycle, memento_worker;
GRANT SELECT, INSERT ON "ExpirationSchedule" TO memento_lifecycle;
GRANT UPDATE ("supersededAt") ON "ExpirationSchedule" TO memento_lifecycle;
GRANT SELECT (id, "userId", "mediaItemId", "supersededAt", "expiresAt") ON "ExpirationSchedule" TO memento_worker;
GRANT SELECT, UPDATE ON "CleanupBatch", "CleanupItem" TO memento_lifecycle, memento_worker;
GRANT INSERT ON "CleanupBatch", "CleanupItem" TO memento_worker;
GRANT SELECT ("userId", "mediaItemId", status) ON "CleanupOperation" TO memento_lifecycle;
GRANT SELECT ("userId", sequence), INSERT ON "LifecycleEvent" TO memento_lifecycle, memento_worker;
GRANT INSERT ON "AuditEvent" TO memento_lifecycle, memento_worker;
GRANT SELECT, INSERT, UPDATE ON "LifecycleDecisionReceipt" TO memento_lifecycle;
CREATE POLICY lifecycle_expired_receipts ON "LifecycleDecisionReceipt" TO memento_worker
  USING ("expiresAt" <= statement_timestamp());
GRANT SELECT ("expiresAt"), DELETE ON "LifecycleDecisionReceipt" TO memento_worker;

CREATE POLICY lifecycle_due_discovery ON "MediaItem" FOR SELECT TO memento_due_discovery
  USING (state IN ('ACTIVE','EXPIRED') AND NOT protected AND NOT "keepForever" AND "deletedAt" IS NULL);
CREATE POLICY lifecycle_due_discovery ON "DurableJob" FOR SELECT TO memento_due_discovery
  USING (kind = 'LIFECYCLE_DUE');
CREATE POLICY lifecycle_due_discovery ON "MediaLocation" FOR SELECT TO memento_due_discovery USING (true);
CREATE POLICY lifecycle_due_discovery ON "Device" FOR SELECT TO memento_due_discovery USING (status = 'ACTIVE');
CREATE POLICY lifecycle_due_discovery ON "ProtectedItem" FOR SELECT TO memento_due_discovery USING (true);
GRANT SELECT (id, "userId", state, "expiresAt", version) ON "MediaItem" TO memento_due_discovery;
GRANT SELECT ("userId", kind, "idempotencyKey") ON "DurableJob" TO memento_due_discovery;
GRANT SELECT ("userId", "mediaItemId", "deviceId") ON "MediaLocation" TO memento_due_discovery;
GRANT SELECT ("userId", id) ON "Device" TO memento_due_discovery;
GRANT SELECT ("userId", "mediaItemId") ON "ProtectedItem" TO memento_due_discovery;

CREATE FUNCTION public.lifecycle_due_candidates()
RETURNS TABLE ("userId" uuid, "itemId" uuid, version int, "expiresAt" timestamptz)
LANGUAGE sql SECURITY DEFINER STABLE SET search_path = pg_catalog, public AS $$
  SELECT due."userId", due.id, due.version, due."expiresAt"
  FROM (
    SELECT m."userId", m.id, m.version, m."expiresAt",
           row_number() OVER (PARTITION BY m."userId" ORDER BY m."expiresAt", m.id) AS tenant_rank
    FROM public."MediaItem" m
    WHERE m."expiresAt" <= statement_timestamp()
      AND NOT EXISTS (
        SELECT FROM public."ProtectedItem" p WHERE p."userId" = m."userId" AND p."mediaItemId" = m.id
      )
      AND (m.state = 'ACTIVE' OR EXISTS (
        SELECT FROM public."MediaLocation" l JOIN public."Device" d
          ON d."userId" = l."userId" AND d.id = l."deviceId"
        WHERE l."userId" = m."userId" AND l."mediaItemId" = m.id
      ))
      AND NOT EXISTS (
        SELECT FROM public."DurableJob" j WHERE j."userId" = m."userId" AND j.kind = 'LIFECYCLE_DUE'
          AND j."idempotencyKey" = m.id::text || ':' || m.version::text
      )
  ) due
  ORDER BY due.tenant_rank, due."expiresAt", due.id
  LIMIT 64
$$;
ALTER FUNCTION public.lifecycle_due_candidates() OWNER TO memento_due_discovery;
REVOKE ALL ON FUNCTION public.lifecycle_due_candidates() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.lifecycle_due_candidates() TO memento_worker;

COMMIT;
