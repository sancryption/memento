BEGIN;

ALTER TABLE "DeviceCommand" ADD COLUMN envelope jsonb;
ALTER TABLE "DeviceCommand" ADD COLUMN acknowledgement jsonb;
ALTER TABLE "DeviceCommand" ADD COLUMN "acknowledgementEventId" uuid;
CREATE UNIQUE INDEX "DeviceCommand_userId_acknowledgementEventId_key"
  ON "DeviceCommand" ("userId","acknowledgementEventId");
CREATE INDEX "DeviceCommand_userId_deviceId_status_expiresAt_idx"
  ON "DeviceCommand" ("userId","deviceId",status,"expiresAt");
GRANT SELECT (envelope,acknowledgement,"acknowledgementEventId","expiresAt",signature,"deliveredAt","acknowledgedAt")
  ON "DeviceCommand" TO memento_lifecycle;
GRANT UPDATE (acknowledgement,"acknowledgementEventId","deliveredAt","acknowledgedAt")
  ON "DeviceCommand" TO memento_lifecycle;

COMMIT;
