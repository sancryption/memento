# Memento — Shared Engineering Contract

These rules apply to Codex and Antigravity throughout this repository. Read applicable module `AGENTS.md` files before editing. Coordinate shared changes and preserve the other agent's work.

## Product and technical authority

Memento is a production cross-device temporary-media lifecycle manager for Windows 11, Android 13+, and a responsive web metadata control plane. Native clients observe permitted media, record lifetime decisions, present cleanup reviews, and execute authorized local operations. The backend synchronizes account-scoped metadata, intent, events, devices, commands, notifications, and audit records. Web never monitors a local filesystem or directly operates on local-only files.

**Memento Production Technical Architecture**, dated **20 December 2026** (the owner's 60-page `Memento production technical architecture.pdf`), remains the source for product behavior and safety. The owner has superseded its AWS deployment choices with the mandatory [zero-cost infrastructure architecture](docs/architecture/zero-cost-infrastructure.md). Read both before architecture-sensitive work; record unresolved conflicts instead of guessing.

Follow the [implementation phases](docs/architecture/implementation-phases.md) and [service boundaries](docs/architecture/services.md). Record gaps, including clipped PDF examples, in [unresolved questions](docs/architecture/unresolved-questions.md); obtain owner decisions before implementing affected behavior. Existing scaffolding does not resolve specification gaps. Architecture changes require explicit project-owner approval and a recorded decision.

Memento is a full production product built incrementally, not an MVP or demo. Preserve the specified stack and boundaries:

- `apps/web`: Next.js App Router, React, strict TypeScript, Tailwind, TanStack Query.
- `apps/windows`: C#, .NET 10 LTS, WPF, SQLite/EF Core. `Memento.Core` must not depend on WPF, EF Core, or Windows APIs.
- `apps/android`: Kotlin, API 33+, Compose, Room, MediaStore/SAF, WorkManager. `domain` must not depend on Compose, Room, MediaStore, or WorkManager.
- `services/*`: Fastify/TypeScript with existing API, auth, sync, devices, notifications, scheduler, media, and audit boundaries.
- `database/prisma`: PostgreSQL 17 and Prisma. Infrastructure: local/self-hosted Docker Compose, PostgreSQL-backed jobs and scheduling, local filesystem storage, and an optional encrypted local vault.

The complete product must build and run without a paid service or external cloud account. Do not make AWS, Cognito, SQS, FCM, SES, S3, paid monitoring, or Terraform a required path. Docker Compose and local services are the required development environment. No cloud account or paid service may be created without explicit owner approval. Existing AWS/Terraform material is archived legacy only; cloud adapters are optional future work requiring owner approval. No Redis, Kubernetes, Firebase as primary backend, Supabase, Electron, Flutter, or React Native.

## Responsibility split

| Area | Owner |
| --- | --- |
| Backend logic, database, API contracts, authentication, synchronization, security, infrastructure, testing, and difficult platform logic | Codex |
| Visual design, UI composition, responsive layouts, interaction design, user-facing copy, and frontend/native screen implementation | Antigravity |
| Integration testing, debugging, and verification across client/backend boundaries | Both |

Ownership does not remove either agent's duty to test its changes. Coordinate interface changes before dependent work. UI must use agreed contracts; keep domain and platform safety logic outside presentation code. Handoffs identify files, interface changes, verified behavior, and outstanding issues.

## Mandatory lifecycle and privacy rules

1. **Expiration only makes an item eligible for cleanup. It never directly deletes or trashes a file.** Eligibility creates review work, not file-operation authorization.
2. Cleanup requires explicit, item-scoped, versioned, auditable, recoverability-aware confirmation. Show selected items, exact scheduled time, device/location, count, size, recoverability, and required platform approval.
3. Immediately before cleanup, native clients revalidate locator, identity, expected version, permission, stability/readability, and protection. Enforce root containment and symlink/reparse-point safety. Never identify files by filename alone or operate on protected system roots or Memento's own files.
4. **The backend never directly accesses, trashes, restores, or deletes local files.** It delivers intent; native clients perform operations. Delivery or acknowledgement is not success. Success requires a platform receipt or verified local result reported by the client.
5. **Local-only media and thumbnails are never uploaded by default.** Sync metadata only, encrypt sensitive fields, and redact logs. Vault upload requires explicit opt-in and client-side encryption; the backend stores ciphertext. Local and vault deletion are separate scopes. “Delete everywhere” requires explicit two-step confirmation and asynchronous results.
6. **Permanent deletion is a separate explicit action requiring recent authentication.** Never substitute it for recoverable trash, failed trash, or expiration. Do not promise secure overwrite or guaranteed restore.
7. Calendar/date groups are virtual database/UI projections; never move files into date-named folders.
8. Android observation and background work are best effort and approximate. Represent delayed work, permission requirements, approval, denial, cancellation, offline, missing, and failure states accurately in APIs, copy, and tests. Never promise universal screenshot interception or exact-second execution.

## Identity, synchronization, and tenant isolation

- Self-host email/password authentication uses Argon2id, short-lived signed access tokens, rotating refresh tokens, verified email, and reset flows with local development delivery adapters. Validate token signature, issuer, audience, expiry, and token use. Enforce resource ownership and recent authentication for high-risk actions. Store web refresh tokens in secure HttpOnly cookies, never localStorage; use protected native credential storage.
- Each native device has an Ed25519 identity with its private key retained on-device in protected storage. Verify registration challenges, device-originated requests/events, and result acknowledgements. Bind request signatures to body hash, device/key identity, timestamp, and nonce; enforce replay protection and revocation. Server commands must be signed, device-scoped, expiring, and locally validated.
- Use contract-defined idempotency keys, stable event/command IDs, expected versions, deduplication, and persisted operation receipts. Reject stale versions for renewed review; never silently overwrite intent or retry destructive work against changed files.
- Persist local decisions and outbox events transactionally. Use durable inbox/outbox processing, append-only events, per-account server sequences, cursor pull, and explicit conflict handling. Recover after process death, reboot, timeout, duplicate delivery, and reconnect without repeating file operations. Reconciliation repairs missed observations; notifications and persistent sockets are not correctness dependencies.
- The backend orders metadata; clients are authoritative for local operation results. Preserve per-device availability and pending states. Reject revoked-device sync/commands. Offline queued work must never appear successful before execution. Store instants in UTC and preserve IANA decision timezones for calendar semantics.
- Every tenant-owned table requires `user_id` ownership and production PostgreSQL RLS, plus application authorization. Scope queries, relations, events, commands, jobs, and storage access to the authenticated tenant; never trust a caller-supplied user ID. Test cross-account denial.

## Shared contracts and migrations

- Change `packages/contracts/` first for APIs, enums, errors, lifecycle transitions, or sync events. Do not invent endpoints or duplicate canonical shapes elsewhere. Review compatibility across TypeScript, C#, and Kotlin consumers.
- Run `pnpm contracts:validate`, regenerate with `pnpm clients:generate`, then run `pnpm clients:check-drift`. Never hand-edit `packages/generated-clients/`. Update affected consumers and cross-platform fixtures together.
- Codex owns database changes. Use reviewed, versioned expand/contract migrations; never rewrite applied migrations. Include ownership/RLS, indexes, constraints, retention implications, and rollout/recovery plans. Test from an empty database and the previous supported version, including affected native migrations.
- Self-hosted migrations run through a documented one-shot Compose migration job before application rollout. Never run `terraform apply` or destructive production migrations without explicit authorization.

## Implementation integrity

- No fabricated product data, fake success states, simulated authentication, or hard-coded operational claims. Synthetic fixtures and explicit test doubles belong only in isolated tests or clearly labeled development environments.
- Unimplemented authentication, authorization, and destructive adapters fail closed. Surface unavailable dependencies and unsupported capabilities; never silently fall back to mocks, another provider, weaker security, or permanent deletion.
- Keep `vault`, `remote_cleanup_commands`, `browser_push`, and `experimental_heuristics` defaulting to `false` until separately approved.
- Never commit secrets, tokens, private keys, real user data, local databases, or personal media. Never claim deployment, SDK availability, device testing, or passing checks without evidence.

## Required task workflow

**inspect → plan → implement → test → review → report**

1. **Inspect:** Read architecture, active phase, module guides, existing code, contracts, and repository status. Identify dependencies, unresolved decisions, and concurrent edits.
2. **Plan:** State scope, acceptance criteria, affected boundaries, risks, verification, and handoffs. Resolve blocking architecture questions before dependent changes.
3. **Implement:** Make focused production changes within authorized scope. Update contracts before consumers and preserve unrelated work.
4. **Test:** Run applicable verification below and the architecture backlog's acceptance tests. Unit tests alone do not establish platform behavior.
5. **Review:** Inspect the final diff for safety, authorization, compatibility, privacy, recovery, architecture drift, and unintended files. Both agents participate when integration crosses their ownership boundary.
6. **Report:** Use the format below. Blocked or untested acceptance criteria remain incomplete; explain the blocker and next verification step.

## Verification before completion

For code changes, run `pnpm contracts:validate`, `pnpm clients:check-drift`, `pnpm security:check`, and applicable `pnpm lint`, `pnpm typecheck`, `pnpm test`, and `pnpm build` checks. Additionally:

- Contracts/database: `pnpm db:validate` when affected, migration rehearsal, compatibility and tenant-isolation tests.
- Windows: `pnpm windows:build`, `pnpm windows:test`, and relevant real platform/UI checks.
- Android: `pnpm android:build`, `pnpm android:test`, `pnpm android:lint`, and relevant instrumentation/device/OEM checks.
- Web: relevant Playwright journeys, responsive layouts, accessibility, and loading/empty/error/offline/stale states.
- Infrastructure: validate Docker Compose configuration, local/self-hosted startup, migration rehearsal, backup and restore, secret handling, and container security. Follow CI security, dependency, secret, container, and release gates. Terraform checks are not mandatory.

Lifecycle/security changes must cover applicable unsafe transitions, last-moment extension, stale versions, replay/duplicates, revocation, denial, replacement/missing/locked files, crash recovery, offline reconnect, platform cancellation, and partial results. Use the architecture's full testing strategy and release matrix for release claims.

Documentation-only work requires reference/content review and a clean diff check; product builds are unnecessary unless executable behavior changes. Record exact commands and outcomes. Missing tools, credentials, services, or devices are blocked checks, never passes. Do not weaken checks to obtain a green result.

## Required completion report

- **Outcome:** What changed and which acceptance criteria were satisfied.
- **Files:** Changed paths and purposes; identify contract, migration, or integration effects.
- **Verification:** Exact commands/manual checks with actual pass, fail, blocked, or not-run results and reasons.
- **Risks and gaps:** Limitations, unresolved decisions, and incomplete acceptance criteria; write “None” only when supported.
- **Handoff:** Next action and responsible agent, or “None.” State whether the task is complete or blocked.
