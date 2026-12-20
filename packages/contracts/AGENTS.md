# AGENTS.md — `packages/contracts`

- `packages/contracts/` is the **canonical source of truth** for cross-platform enums, lifecycle states, sync events, API endpoints, and error envelopes.
- Always update contracts here FIRST, then run:
  1. `pnpm contracts:validate`
  2. `pnpm clients:generate`
  3. `pnpm clients:check-drift`
- Never hand-edit files under `packages/generated-clients/`.
- Document any incomplete or conflicting specification details in `docs/architecture/unresolved-questions.md` rather than silently inventing replacements.
