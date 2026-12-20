# AGENTS.md — AI Coding Agent Instructions for Memento

This file defines durable engineering rules for Codex, Antigravity, and any future AI coding agents working in this repository.

## 1. Authoritative Specification

- **Memento Production Technical Architecture** (20 December 2026) is the single source of truth.
- Memento is a **full production product** built incrementally — **not** an MVP, prototype, or demo.
- **Do not substitute** languages, frameworks, cloud providers, databases, or architectural patterns without explicit project-owner approval.
  - Forbidden substitutions: Redis (initial release), Kubernetes, Firebase as primary backend, Supabase, Electron, Flutter, React Native.

## 2. Final Engineering Rules (Mandatory)

1. Expiration makes an item **eligible for cleanup**; it never directly trashes or permanently deletes it.
2. Cleanup confirmation is **explicit, item-scoped, versioned, auditable, and recoverability-aware**.
3. Date groups are **virtual UI/database projections** — files are never moved into date-named folders.
4. The backend synchronizes intent and metadata; it **never directly performs a local file operation**.
5. Native clients must revalidate **locator, identity, version, permission, stability, and protection** immediately before cleanup.
6. A **delivered command is not a successful operation**.
7. Android background work is **approximate** and must be represented as such in states, copy, APIs, and tests.
8. Local-only media is **never uploaded by default**. Optional vault upload is explicit and client-side encrypted.
9. **Permanent deletion** is a distinct explicit action (with recent auth) and never an expiration side effect.
10. Every operation is **idempotent and recoverable** after process death, reboot, timeout, duplicate event, and reconnect.

## 3. Repository & Module Boundaries

- **Web (`apps/web`)**: Next.js App Router metadata control plane. Never pretends to monitor a local filesystem.
- **Windows (`apps/windows`)**: .NET 10 LTS + WPF. `Memento.Core` MUST NOT depend on WPF, EF Core, or Windows APIs.
- **Android (`apps/android`)**: Kotlin API 33+ + Jetpack Compose. `domain` MUST NOT depend on Compose, Room, MediaStore, or WorkManager.
- **Backend (`services/*`)**: Fastify API + modular services (`auth`, `sync`, `devices`, `notifications`, `scheduler`, `media`, `audit`). Preserve deployment boundaries; do not invent extra microservices.
- **Database (`database/prisma`)**: PostgreSQL 17 with Prisma. Expand/contract migrations only. Every tenant-owned table requires `user_id` and RLS in production.
- **Contracts (`packages/contracts`)**: Canonical OpenAPI 3.1 + JSON schemas + lifecycle/event definitions.
- **Generated clients (`packages/generated-clients`)**: Generated only via `pnpm clients:generate`. **Never hand-edit.**
- **Infrastructure (`infra/`)**: Local Docker Compose + Terraform modules/environments (`dev`, `staging`, `prod`). Never run `terraform apply` without explicit authorization.

## 4. Contract-First & Safety Workflow

Before modifying code:
1. Inspect existing code, `packages/contracts/`, and `docs/architecture/` first.
2. Check the active phase scope in `docs/architecture/implementation-phases.md`.
3. Do not duplicate domain enums or API shapes outside `packages/contracts/`.
4. Keep feature flags (`vault`, `remote_cleanup_commands`, `browser_push`, `experimental_heuristics`) defaulting to `false`.
5. Unimplemented auth, authorization, and destructive adapters MUST fail closed (never return fake success).
6. Do not commit secrets, real user data, local DB files, or personal media.
7. Never fabricate test results, SDK availability, or cloud deployment status. Report blocked checks explicitly.

## 5. Required Validation Commands

- `pnpm contracts:validate` — validate OpenAPI & contract schemas
- `pnpm clients:check-drift` — verify generated clients match canonical contracts
- `pnpm security:check` — verify safe default feature flags and hygiene
- `pnpm typecheck` / `pnpm test` — JS/TS workspace checks
- `pnpm windows:build` / `pnpm windows:test` — .NET 10 (when SDK is available)
- `pnpm android:build` / `pnpm android:test` / `pnpm android:lint` — Android Gradle (when SDK is available)
- `pnpm tf:fmt` / `pnpm tf:validate:dev` / `pnpm tf:validate:staging` — Terraform (when CLI is available)

## 6. Module-Specific Guides

- `apps/web/AGENTS.md`
- `apps/windows/AGENTS.md`
- `apps/android/AGENTS.md`
- `services/AGENTS.md`
- `database/AGENTS.md`
- `packages/contracts/AGENTS.md`
- `infra/AGENTS.md`
