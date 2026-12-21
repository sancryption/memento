BEGIN;

ALTER TABLE "AuthSession" ADD COLUMN "deviceId" uuid;
ALTER TABLE "AuthSession" ADD CONSTRAINT "AuthSession_userId_deviceId_fkey"
  FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", id) ON DELETE RESTRICT ON UPDATE NO ACTION;
CREATE INDEX "AuthSession_userId_deviceId_idx" ON "AuthSession" ("userId", "deviceId");

ALTER TABLE "DeviceNonce" ADD COLUMN "keyId" varchar(128) NOT NULL DEFAULT '';
DROP INDEX "DeviceNonce_userId_deviceId_nonce_key";
CREATE UNIQUE INDEX "DeviceNonce_userId_deviceId_keyId_nonce_key" ON "DeviceNonce" ("userId", "deviceId", "keyId", nonce);
CREATE INDEX "DeviceNonce_userId_expiresAt_idx" ON "DeviceNonce" ("userId", "expiresAt");

CREATE TABLE "DeviceRegistrationChallenge" (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  "userId" uuid NOT NULL REFERENCES "User" (id) ON DELETE RESTRICT ON UPDATE NO ACTION,
  "deviceId" uuid NOT NULL,
  "tokenFamilyId" uuid NOT NULL,
  "keyId" varchar(128) NOT NULL,
  "publicKey" text NOT NULL,
  nonce text NOT NULL,
  "expiresAt" timestamptz NOT NULL,
  "consumedAt" timestamptz,
  UNIQUE ("userId", id)
);
CREATE INDEX "DeviceRegistrationChallenge_userId_expiresAt_idx" ON "DeviceRegistrationChallenge" ("userId", "expiresAt");

CREATE TABLE "DeviceRequestReceipt" (
  "userId" uuid NOT NULL REFERENCES "User" (id) ON DELETE RESTRICT ON UPDATE NO ACTION,
  scope text NOT NULL,
  "idempotencyKey" text NOT NULL,
  "requestHash" varchar(64) NOT NULL,
  result jsonb NOT NULL,
  "expiresAt" timestamptz NOT NULL,
  PRIMARY KEY ("userId", scope, "idempotencyKey")
);
CREATE INDEX "DeviceRequestReceipt_userId_expiresAt_idx" ON "DeviceRequestReceipt" ("userId", "expiresAt");

CREATE TABLE "DevicePreviousKey" (
  "userId" uuid NOT NULL,
  "deviceId" uuid NOT NULL,
  "keyId" varchar(128) NOT NULL,
  "publicKey" text NOT NULL,
  "expiresAt" timestamptz NOT NULL,
  "revokedAt" timestamptz,
  PRIMARY KEY ("userId", "deviceId", "keyId"),
  FOREIGN KEY ("userId", "deviceId") REFERENCES "Device" ("userId", id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

ALTER TABLE "DeviceRegistrationChallenge" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "DeviceRegistrationChallenge" FORCE ROW LEVEL SECURITY;
ALTER TABLE "DeviceRequestReceipt" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "DeviceRequestReceipt" FORCE ROW LEVEL SECURITY;
ALTER TABLE "DevicePreviousKey" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "DevicePreviousKey" FORCE ROW LEVEL SECURITY;

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['DeviceRegistrationChallenge','DeviceRequestReceipt','DevicePreviousKey'] LOOP
    EXECUTE format('CREATE POLICY device_scope ON %I TO memento_lifecycle USING ("userId"=NULLIF(current_setting(''memento.user_id'',true),'''')::uuid) WITH CHECK ("userId"=NULLIF(current_setting(''memento.user_id'',true),'''')::uuid)', t);
  END LOOP;
  FOREACH t IN ARRAY ARRAY['AuthSession','Device','DeviceNonce','DeviceCommand'] LOOP
    EXECUTE format('CREATE POLICY device_scope ON %I TO memento_lifecycle USING ("userId"=NULLIF(current_setting(''memento.user_id'',true),'''')::uuid) WITH CHECK ("userId"=NULLIF(current_setting(''memento.user_id'',true),'''')::uuid)', t);
  END LOOP;
END $$;

GRANT SELECT, INSERT, DELETE ON "DeviceRegistrationChallenge", "DeviceRequestReceipt" TO memento_lifecycle;
GRANT UPDATE ("consumedAt") ON "DeviceRegistrationChallenge" TO memento_lifecycle;
GRANT SELECT, INSERT ON "DevicePreviousKey" TO memento_lifecycle;
GRANT UPDATE ("revokedAt") ON "DevicePreviousKey" TO memento_lifecycle;
GRANT SELECT, INSERT ON "Device" TO memento_lifecycle;
GRANT UPDATE (name, status, "lastSeenAt", "lastSyncCursor", "revokedAt", "publicKey", "keyId", fingerprint) ON "Device" TO memento_lifecycle;
GRANT SELECT ("userId", "tokenFamilyId", "deviceId", "revokedAt", "rotatedAt", "expiresAt", id) ON "AuthSession" TO memento_lifecycle;
GRANT UPDATE ("deviceId", "revokedAt") ON "AuthSession" TO memento_lifecycle;
GRANT SELECT, INSERT, DELETE ON "DeviceNonce" TO memento_lifecycle;
GRANT SELECT (id, "userId", "deviceId", status) ON "DeviceCommand" TO memento_lifecycle;
GRANT UPDATE (status) ON "DeviceCommand" TO memento_lifecycle;

COMMIT;
