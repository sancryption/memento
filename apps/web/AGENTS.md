# AGENTS.md — `apps/web`

- `apps/web` is a **metadata control plane**, never a local filesystem client.
- Never show local-only files as previewable while a device is offline; use explicit labels (`On device`, `Device offline`, `Missing on device`, `Local operation pending`).
- Never store refresh tokens in `localStorage`; authentication must use `HttpOnly`, `Secure`, `SameSite` cookies via server-side session boundary (Phase 2).
- Use TanStack Query for server state, React Hook Form + Zod for forms, and strict TypeScript.
- Do not hand-edit generated API clients; consume from `packages/generated-clients/typescript`.
- Every destructive action confirmation must show item count, total size, and recoverability status.
- Offline mutations must display `QUEUED_OFFLINE`, never fake `SUCCEEDED`.
