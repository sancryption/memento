# AGENTS.md — `database/`

- Authoritative backend database: **PostgreSQL 17** via **Prisma**.
- Every tenant-owned table MUST carry `user_id` and be protected by application authorization plus PostgreSQL row-level security (RLS) in production.
- All timestamps are UTC (`timestamptz`); `decision_timezone` stores the IANA zone for calendar semantics.
- **Expand/contract migrations are mandatory** for zero-downtime production changes.
- Phase 1 intentionally holds only the validated base schema skeleton. The complete production schema, RLS policies, relationships, and initial migration belong to **Phase 2 (DB-001 / DB-004)**.
