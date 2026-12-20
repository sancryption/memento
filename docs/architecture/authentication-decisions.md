# Approved authentication decisions

Owner instruction: complete the pre-implementation gate. These decisions are approved; foundational source integration is implemented and runtime verification is pending.

- Access tokens: Ed25519-signed JWTs, five-minute lifetime, fixed algorithm allowlist, issuer/audience/expiry/token-use validation and signing key ID.
- Refresh tokens: 32 random bytes, opaque, SHA-256 hash stored in PostgreSQL. Rotate transactionally on every use; retain consumed hashes so reuse revokes the entire token family. Concurrent refreshes must not issue two successors.
- Passwords: Argon2id, configurable memory 65536 KiB, iterations 3, parallelism 1, random per-password salt. Persist encoded parameters and rehash after successful login when policy changes. Bound request size and concurrency to avoid resource exhaustion.
- Web cookies: HttpOnly, SameSite=Strict, Secure; narrowly scoped path. Document explicit loopback HTTP development policy before implementing transport. Validate request origin for cookie mutations.
- Verification/reset: actual one-time secrets through an explicitly enabled local development adapter and private console/UI output. Never put secrets in structured request logs. No external email transport required. Store token hashes, expire and consume transactionally. Reset revokes existing session families.
- Recent authentication: server-maintained timestamp bound to a session; password proof required before high-risk actions. Access-token refresh does not renew recent authentication.
- Signing keys: operator-owned private files outside Git with restrictive permissions; active signing key ID and bounded verification overlap during rotation. Never generate an ephemeral replacement silently on restart. Document backup and removal after all affected tokens expire.
- MFA is deferred until the core authentication flow is verified.

These remain implementation requirements; source integration does not establish runtime availability.
