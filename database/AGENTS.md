# AGENTS.md — `database/`

- Authoritative backend database: **PostgreSQL 17** via **Prisma**.
- Every tenant-owned table MUST carry `user_id` and be protected by application authorization plus PostgreSQL row-level security (RLS) in production.
- All timestamps are UTC (`timestamptz`); `decision_timezone` stores the IANA zone for calendar semantics.
- **Expand/contract migrations are mandatory** for zero-downtime production changes.
- Phase 2 schema, forced RLS, versioned migration, cross-tenant/service denial and SQL/Prisma drift passed the foundation gate on 21 December 2026; see `docs/architecture/foundation-evidence.md`. Phase 3 is owner-authorized, with its present task limited to planning. Future schema changes require reviewed additive migrations and fresh runtime checks; never rewrite the applied foundation migration or infer verification from scaffolding.
