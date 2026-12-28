BEGIN;

-- Additive least-privilege grants for Windows restore and separately authorized
-- permanent deletion. TrashItem already enforces account ownership via forced RLS
-- and the lifecycle_scope policy added in 202612220002_windows_cleanup_confirmation.
GRANT SELECT ("userId", "deviceId", "operationId", "restoreAvailable", "trashedAt")
  ON "TrashItem" TO memento_lifecycle;
GRANT UPDATE ("restoreAvailable")
  ON "TrashItem" TO memento_lifecycle;

COMMIT;
