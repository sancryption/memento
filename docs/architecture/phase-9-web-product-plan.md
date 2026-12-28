# Phase 9 web product plan

Implementation authorized on the Phase 9 feature branch. Publication remains subject to separate owner approval. Follow the [phase tracker](implementation-phases.md), [service boundaries](services.md), and [zero-cost architecture](zero-cost-infrastructure.md). Carry forward the [Phase 8 safety gates](phase-8-android-cleanup-plan.md).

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

## Implementation notes

Web session cookies always use Secure, including when local HTTP issuer validation is enabled. The previous shared switch allowed local transport configuration to strip the cookie protection. Use HTTPS for hosts where browsers reject Secure cookies on loopback. Rotate through the generated auth client, serialize browser cookie changes with Web Locks where available, and discard account data on session changes.

GET /media and GET /history use the existing lifecycle account authorization and repeatable-read RLS transaction with UUID cursors. The calendar reads scheduled items by inclusive UTC date range. History projects allowlisted sync and audit classifications. This avoids sharing native signing credentials or exposing sync payloads in the browser. The owner approved read access to audit ID, timestamp, action and outcome only. Deploy the additive grant via the one-shot migration job before the API. Existing forced RLS and the tenant/time index apply. No rows or retention policies change. For rollback, revert the API first and revoke SELECT (id, "createdAt", action, outcome) on "AuditEvent" from memento_lifecycle in a forward migration.

## Local browser verification

Build the services with `pnpm --filter "./services/*" build` and the production site with `pnpm --filter @memento/web build`. Reserve localhost port 3000 or set `PLAYWRIGHT_BASE_URL=http://localhost:3000` for the running Compose site. The PostgreSQL test redirects its browser requests to a real API on an ephemeral loopback port so it can coexist with Compose on 3001. Use a dedicated disposable PostgreSQL 17 database named `memento_web_test` on 127.0.0.1. Supply its connection string through DATABASE_URL for `pnpm --filter @memento/database exec prisma migrate deploy --schema prisma/schema.prisma` and TEST_WEB_DATABASE_URL for the tests.

Run `pnpm --filter @memento/web test:e2e --workers=1` with Playwright Chromium or set PLAYWRIGHT_CHANNEL to chrome for installed Chrome. The PostgreSQL journey runs the real API with an in-memory test delivery adapter. The other journeys intercept synthetic responses in Playwright. The test suite needs a disposable database and must never target personal data. Traces stay off because the authentication journey handles credentials. Discard the test database after verification.
