# Phase 9 web product plan

Planning only. Implementation and publication require separate approval. Follow the [phase tracker](implementation-phases.md), [service boundaries](services.md), and [zero-cost architecture](zero-cost-infrastructure.md). Carry forward the [Phase 8 safety gates](phase-8-android-cleanup-plan.md).

## Scope

- Build the responsive metadata control plane around account authentication, the library and virtual timeline, device and sync status, read-only cleanup review, audit history, and account settings.
- Cover sign-in, verification, password reset, session expiry, sign-out, and relevant recent-auth flows using the existing server session boundary. Keep refresh tokens in Secure, HttpOnly, SameSite cookies.
- Show lifecycle and per-device availability separately. Label offline, stale, missing, pending, conflict, and permission-required states. Expiration creates review eligibility. Android trash and restore remain unavailable. A delivery acknowledgement never proves execution.
- Keep local media, thumbnails, and file operations on native devices. Display local-only items as metadata, with explicit device availability. Keep all four checkpoint feature flags false.

## Implementation sequence after approval

1. Audit the existing Next.js routes and canonical API contracts. Map each screen and state to generated TypeScript clients and record missing behavior in [unresolved questions](unresolved-questions.md) before implementation. Coordinate UI work with Antigravity and API, authentication, and tenant-isolation work with Codex.
2. Establish authenticated navigation and account flows. Use strict TypeScript, TanStack Query for server state, and React Hook Form with Zod for forms. Scope queries and mutations to the authenticated tenant, clear account-scoped caches on session changes, and enforce access on the API and through PostgreSQL RLS.
3. Build library, timeline, device status, read-only review, history, and settings views. Distinguish an empty result from unavailable data. Show last successful sync and use canonical expected versions and idempotency for supported mutations. A stale version requires renewed review. Report offline changes as queued only when a durable queue accepted them.
4. Verify mobile and desktop layouts, keyboard navigation, focus order, screen reader names and status announcements, contrast, zoom, and reduced-motion behavior.

## Verification and publication gates

- Run contract validation, generated-client drift, security defaults, lint, type checks, tests, and the production web build. Use disposable PostgreSQL and synthetic accounts to verify tenant denial, session expiry, revocation, and audit isolation.
- Exercise auth, navigation, read-only cleanup, and account journeys in Playwright at desktop and mobile widths. Cover loading, empty, error, offline, stale, and conflict states. Verify that the web cannot read local-only media or dispatch Android cleanup.
- Review privacy, secrets, API compatibility, and the publication diff. Record any unresolved acceptance criteria and obtain approval before rollout.
