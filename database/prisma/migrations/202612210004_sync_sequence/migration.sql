BEGIN;

-- Keep existing ciphertext rows outside the typed Phase 4 stream.
LOCK TABLE "LifecycleEvent", "SyncEvent" IN SHARE ROW EXCLUSIVE MODE;
ALTER TABLE "SyncEvent" ADD COLUMN metadata jsonb;
ALTER TABLE "SyncEvent" ADD COLUMN "requestHash" varchar(64);
CREATE UNIQUE INDEX "SyncEvent_userId_sequence_key" ON "SyncEvent" ("userId", sequence);
ALTER TABLE "SyncEvent" ADD CONSTRAINT sync_typed_sequence CHECK
  (metadata IS NULL OR (sequence > 0 AND "payloadCiphertext"=''));
REVOKE UPDATE, DELETE ON "SyncEvent" FROM memento_tenant;
CREATE POLICY phase4_event_scope ON "SyncEvent" TO memento_lifecycle,memento_worker
  USING ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid)
  WITH CHECK ("userId"=NULLIF(current_setting('memento.user_id',true),'')::uuid);
GRANT SELECT, INSERT ON "SyncEvent" TO memento_lifecycle;
GRANT SELECT ("userId",sequence), INSERT ON "SyncEvent" TO memento_worker;

INSERT INTO "SyncEvent" ("userId","deviceId","clientEventId",direction,sequence,"eventType","payloadCiphertext",metadata)
SELECT e."userId",e."deviceId",e.id,'PULL',
  COALESCE((SELECT max(s.sequence) FROM "SyncEvent" s WHERE s."userId"=e."userId"),0) +
    row_number() OVER (PARTITION BY e."userId" ORDER BY e.sequence NULLS LAST,e."createdAt",e.id),
  'LIFECYCLE_TRANSITION','',
  jsonb_build_object('itemId',e."mediaItemId",'version',e."itemVersion",'decision',e."eventType",
    'fromState',e."fromState",'state',e."toState",'occurredAt',e."occurredAt",
    'expiresAt',CASE WHEN e."toState" IN ('ACTIVE','EXPIRED','AWAITING_USER_REVIEW') THEN s."expiresAt" END,
    'decisionTimezone',s."decisionTimezone")
FROM "LifecycleEvent" e
LEFT JOIN "ExpirationSchedule" s ON s."userId"=e."userId" AND s.id=e."expirationScheduleId"
WHERE e."itemVersion" IS NOT NULL AND e."toState" IS NOT NULL;

CREATE FUNCTION memento_append_lifecycle_sync() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
DECLARE
  origin uuid := NULLIF(current_setting('memento.sync_device_id',true),'')::uuid;
  event_id uuid := NULLIF(current_setting('memento.sync_event_id',true),'')::uuid;
  fingerprint text := NULLIF(current_setting('memento.sync_request_hash',true),'');
BEGIN
  IF NEW."itemVersion" IS NULL OR NEW."toState" IS NULL THEN RETURN NEW; END IF;
  PERFORM pg_advisory_xact_lock(hashtextextended('lifecycle:' || NEW."userId"::text,0));
  INSERT INTO public."SyncEvent" ("userId","deviceId","clientEventId",direction,sequence,"eventType","payloadCiphertext",metadata,"requestHash")
  SELECT NEW."userId",COALESCE(origin,NEW."deviceId"),COALESCE(event_id,NEW.id),
    CASE WHEN origin IS NULL THEN 'PULL'::public."SyncDirection" ELSE 'PUSH'::public."SyncDirection" END,
    (SELECT COALESCE(max(s.sequence),0)+1 FROM public."SyncEvent" s WHERE s."userId"=NEW."userId"),
    'LIFECYCLE_TRANSITION','',jsonb_build_object('itemId',NEW."mediaItemId",'version',NEW."itemVersion",
      'decision',NEW."eventType",'fromState',NEW."fromState",'state',NEW."toState",'occurredAt',NEW."occurredAt",
      'expiresAt',m."expiresAt",'decisionTimezone',m."decisionTimezone",
      'clientOccurredAt',NULLIF(current_setting('memento.sync_client_occurred_at',true),''),
      'clientTimezone',NULLIF(current_setting('memento.sync_client_timezone',true),'')),fingerprint
  FROM public."MediaItem" m WHERE m."userId"=NEW."userId" AND m.id=NEW."mediaItemId";
  RETURN NEW;
END $$;
CREATE TRIGGER lifecycle_sync_append AFTER INSERT ON "LifecycleEvent"
  FOR EACH ROW EXECUTE FUNCTION memento_append_lifecycle_sync();

COMMIT;
