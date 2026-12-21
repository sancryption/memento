BEGIN;

ALTER TABLE "DevicePreviousKey" ADD COLUMN fingerprint varchar(64);
UPDATE "DevicePreviousKey" SET fingerprint=encode(sha256(decode(translate("publicKey", '-_', '+/') || '=', 'base64')), 'hex');
ALTER TABLE "DevicePreviousKey" ALTER COLUMN fingerprint SET NOT NULL;
ALTER TABLE "DevicePreviousKey" ALTER COLUMN "publicKey" DROP NOT NULL;
CREATE INDEX "DevicePreviousKey_userId_fingerprint_idx" ON "DevicePreviousKey" ("userId",fingerprint);
GRANT UPDATE ("publicKey") ON "DevicePreviousKey" TO memento_lifecycle;

-- Share the account-before-family lock order with refresh, reset, and logout.
CREATE FUNCTION memento_lock_device_account(account uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
  IF account IS DISTINCT FROM NULLIF(current_setting('memento.user_id',true),'')::uuid THEN
    RAISE EXCEPTION 'device account scope required' USING ERRCODE='42501';
  END IF;
  PERFORM 1 FROM public."User" WHERE id=account AND "deletedAt" IS NULL FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'device account unavailable' USING ERRCODE='42501'; END IF;
END $$;
REVOKE ALL ON FUNCTION memento_lock_device_account(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION memento_lock_device_account(uuid) TO memento_lifecycle;

CREATE INDEX "DevicePreviousKey_expiresAt_idx" ON "DevicePreviousKey" ("expiresAt") WHERE "publicKey" IS NOT NULL;
CREATE INDEX "DeviceCommand_expiresAt_idx" ON "DeviceCommand" ("expiresAt") WHERE status IN ('CREATED','DELIVERED');
CREATE INDEX "DeviceNonce_expiresAt_idx" ON "DeviceNonce" ("expiresAt");
CREATE INDEX "DeviceRegistrationChallenge_expiresAt_idx" ON "DeviceRegistrationChallenge" ("expiresAt");
CREATE INDEX "DeviceRequestReceipt_expiresAt_idx" ON "DeviceRequestReceipt" ("expiresAt");

-- Bounded, fixed maintenance statements. The worker receives no cross-account table access.
CREATE FUNCTION memento_maintain_devices() RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public AS $$
DECLARE cutoff timestamptz := clock_timestamp();
BEGIN
  DELETE FROM public."DeviceNonce" WHERE id IN
    (SELECT id FROM public."DeviceNonce" WHERE "expiresAt"<cutoff ORDER BY "expiresAt" LIMIT 500 FOR UPDATE SKIP LOCKED);
  DELETE FROM public."DeviceRegistrationChallenge" WHERE id IN
    (SELECT id FROM public."DeviceRegistrationChallenge" WHERE "expiresAt"<=cutoff ORDER BY "expiresAt" LIMIT 500 FOR UPDATE SKIP LOCKED);
  DELETE FROM public."DeviceRequestReceipt" WHERE ("userId",scope,"idempotencyKey") IN
    (SELECT "userId",scope,"idempotencyKey" FROM public."DeviceRequestReceipt"
     WHERE "expiresAt"<=cutoff ORDER BY "expiresAt" LIMIT 500 FOR UPDATE SKIP LOCKED);
  UPDATE public."DevicePreviousKey" SET "revokedAt"=COALESCE("revokedAt",cutoff),"publicKey"=NULL
    WHERE ("userId","deviceId","keyId") IN
    (SELECT "userId","deviceId","keyId" FROM public."DevicePreviousKey"
     WHERE "expiresAt"<=cutoff AND "publicKey" IS NOT NULL ORDER BY "expiresAt" LIMIT 500 FOR UPDATE SKIP LOCKED);
  WITH accounts AS MATERIALIZED (
    SELECT u.id FROM public."User" u WHERE EXISTS (
      SELECT FROM public."DeviceCommand" c WHERE c."userId"=u.id
        AND c.status IN ('CREATED','DELIVERED') AND c."expiresAt"<=cutoff)
    ORDER BY u.id LIMIT 500 FOR KEY SHARE OF u SKIP LOCKED
  ), expired AS (
    UPDATE public."DeviceCommand" SET status='EXPIRED' WHERE id IN
      (SELECT c.id FROM public."DeviceCommand" c JOIN accounts a ON a.id=c."userId"
       WHERE c.status IN ('CREATED','DELIVERED') AND c."expiresAt"<=cutoff
       ORDER BY c."expiresAt" LIMIT 500 FOR UPDATE OF c SKIP LOCKED)
    RETURNING id,"userId","deviceId"
  )
  INSERT INTO public."AuditEvent" ("userId","deviceId","actorType","resourceType","resourceId",action,outcome,"requestId")
    SELECT "userId","deviceId",'SYSTEM','DEVICE_COMMAND',id::text,'COMMAND_EXPIRED','COMMITTED',gen_random_uuid() FROM expired;
END $$;
REVOKE ALL ON FUNCTION memento_maintain_devices() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION memento_maintain_devices() TO memento_worker;

COMMIT;
