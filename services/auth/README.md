# @memento/auth

The foundational authentication implementation lives in `service.ts`, with Argon2id password hashing, Ed25519 access tokens, rotating refresh families, local verification/reset delivery, recent-auth checks and an encrypted idempotency ledger. The API imports this service through package exports. `index.ts` retains the old explicitly unavailable interface for compatibility; it is not a fallback identity provider.

Runtime PostgreSQL access uses only the authentication role, with no superuser or RLS bypass. Local setup and private mailbox instructions are in `docs/operations/local-authentication.md`. Runtime verification remains required before claiming availability.
