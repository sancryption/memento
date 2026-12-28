BEGIN;

-- Observation records carry opaque application IDs and no filesystem locators.
-- Existing rows had NOT NULL columns, so the constraints already hold for legacy rows.
ALTER TABLE "MediaItem" ALTER COLUMN "displayNameCiphertext" DROP NOT NULL;
ALTER TABLE "MediaLocation" ALTER COLUMN "locatorCiphertext" DROP NOT NULL;
ALTER TABLE "MediaItem" ADD CONSTRAINT media_item_observation_privacy CHECK (
  ("contentIdentity" = 'observation:' || id::text AND "displayNameCiphertext" IS NULL AND "localOnly") OR
  ("contentIdentity" <> 'observation:' || id::text AND "displayNameCiphertext" IS NOT NULL)
) NOT VALID;
ALTER TABLE "MediaLocation" ADD CONSTRAINT media_location_observation_privacy CHECK (
  ("locatorType" = 'OBSERVATION_ID' AND "locatorCiphertext" IS NULL AND "platformObjectId" IS NULL
    AND "identityToken" = "mediaItemId"::text AND version > 0 AND
    availability IN ('AVAILABLE','MISSING','PERMISSION_REQUIRED','UNAVAILABLE','EXCLUDED','PENDING')) OR
  ("locatorType" <> 'OBSERVATION_ID' AND "locatorCiphertext" IS NOT NULL)
) NOT VALID;

-- Use the existing forced tenant RLS on these tables and preserve ciphertext read denial.
GRANT SELECT (platform) ON "Device" TO memento_lifecycle;
GRANT INSERT (id,"userId","mediaType","byteSize","contentIdentity","createdAt","modifiedAt",state)
  ON "MediaItem" TO memento_lifecycle;
GRANT UPDATE ("mediaType","byteSize","createdAt","modifiedAt") ON "MediaItem" TO memento_lifecycle;
GRANT SELECT ("locatorType",version) ON "MediaLocation" TO memento_lifecycle;
GRANT INSERT ("userId","mediaItemId","deviceId","locatorType","identityToken",availability,version,"lastVerifiedAt","updatedAt")
  ON "MediaLocation" TO memento_lifecycle;
GRANT UPDATE (availability,version,"lastVerifiedAt","updatedAt") ON "MediaLocation" TO memento_lifecycle;

COMMIT;
