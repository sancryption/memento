> **Legacy scaffold note: S3 and ECS references below are superseded by the proposed local/self-hosted architecture in docs/architecture/zero-cost-infrastructure.md.**

# Retention Policies

Per Section 8 of the **Memento Production Technical Architecture**:

- **Lifecycle events:** Retained for 24 months by default; exportable before account deletion.
- **Notification payloads:** Retained for 30 days.
- **Deleted metadata:** 30-day recovery grace period before purge.
- **Vault object deletion:** 30-day tombstone before S3 deletion unless legal/abuse requirements demand faster removal.
- **Audit records:** Separate retention from user content; minimal deletion audit tombstone retained after account deletion.
- **Tenant isolation:** Every tenant-owned table includes `user_id` and enforces PostgreSQL row-level security (RLS) in production. No foreign key crosses user ownership without an explicit `user_id` authorization check.
- **Time semantics:** UTC `timestamptz` for all instants; `decision_timezone` stores the IANA zone for calendar projections.
- **Migrations:** Expand/contract only, applied via a one-shot ECS migration task before application rollout.
