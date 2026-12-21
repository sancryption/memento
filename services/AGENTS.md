# AGENTS.md — `services/*`

- Stack: TypeScript (strict), Fastify, OpenAPI 3.1, Zod, Prisma, PostgreSQL 17, self-hosted Argon2id authentication, and PostgreSQL-backed durable jobs/scheduling. See `docs/architecture/zero-cost-infrastructure.md`.
- **No Redis** in the initial production architecture.
- **Preserve deployment boundaries**: do not invent extra microservices just because a logical module exists.
- The backend **never directly accesses or modifies local client files**.
- Authentication foundation passed the verification gate on 21 December 2026; see `docs/architecture/foundation-evidence.md`. Phase 3 lifecycle backend/domain work is owner-authorized, with the gate task limited to its implementation plan. Protected endpoints MUST **fail closed** when authentication or dependencies are unavailable; gate closure alone does not implement or enable product endpoints. Native, vault, notification and full-dashboard work remain outside this authorization.
- Never mark a local file as trashed merely because a remote command was delivered.
- Log redaction is mandatory: never log filenames, paths, URIs, tokens, or vault metadata.
- All mutating endpoints (except logout/refresh) require `Idempotency-Key`.
- Feature flags (`vault`, `remote_cleanup_commands`, `browser_push`, `experimental_heuristics`) MUST default to `false`.
