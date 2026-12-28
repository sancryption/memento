-- Existing forced RLS lifecycle_scope binds reads to the transaction's memento.user_id.
GRANT SELECT (id, "createdAt", action, outcome) ON "AuditEvent" TO memento_lifecycle;
