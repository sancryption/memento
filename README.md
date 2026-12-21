> **Owner-approved architecture: the required target is zero-cost local/self-hosted Docker Compose. AWS and paid-service references below describe legacy scaffold, not requirements. See docs/architecture/zero-cost-infrastructure.md. The contract, schema and infrastructure migration is in progress; protected routes remain fail closed.**

# Memento

Cross-device temporary-media lifecycle management system for **Windows 11**, **Android 13+**, and a **responsive web metadata control plane**.

> **Status:** Phase 1 — Repository and Engineering Foundation.
> No production authentication, synchronization, media observation, trash/restore, permanent deletion, or encrypted vault flows are operational yet.

## Core Principles

1. **Expiration ≠ Deletion** — Expiration makes an item *eligible for cleanup*; it never deletes or trashes automatically.
2. **Explicit Confirmation** — Cleanup requires explicit, item-scoped, versioned confirmation (`MOVE_TO_RECOVERABLE_TRASH`).
3. **Local-First Media** — Media bytes and thumbnails stay on originating devices by default. The optional encrypted media vault is disabled by default.
4. **Virtual Calendar Groups** — Date groups are SQL/API projections, never physical folders.
5. **Web Is a Control Plane** — The web dashboard never claims to monitor a local filesystem.
6. **Fail Closed** — Unimplemented auth, authorization, and destructive adapters fail closed rather than returning fake success.

## Technology Stack

| Layer | Stack |
|---|---|
| Web | Next.js (App Router), React, TypeScript (strict), Tailwind CSS, TanStack Query, React Hook Form, Zod, Playwright |
| Windows | C#, .NET 10 LTS, WPF, CommunityToolkit.Mvvm, SQLite, EF Core, FileSystemWatcher + reconciliation, Windows App SDK notifications, Shell `IFileOperation`, Windows Credential Manager, Scheduled Task, MSIX |
| Android | Kotlin, API 33+, Jetpack Compose, Room, Coroutines, Retrofit, MediaStore, ContentObserver, SAF, WorkManager, Android Keystore |
| Backend | TypeScript (strict), Fastify, OpenAPI 3.1, Zod, Prisma, PostgreSQL 17, Amazon Cognito, SQS, EventBridge Scheduler |
| Cloud / IaC | AWS (ECS Fargate, ALB, RDS, S3, KMS, CloudFront, WAF, Secrets Manager, SSM, SES, FCM), Terraform, Docker, GitHub Actions (AWS OIDC) |
| Observability | OpenTelemetry, CloudWatch Logs/Metrics, X-Ray-compatible tracing, Sentry |
| Monorepo | pnpm workspaces, Turborepo, native .NET solution, native Gradle multi-module |

## Repository Structure

```text
memento/
├── apps/
│   ├── web/                # Next.js responsive metadata control plane
│   ├── windows/            # .NET 10 LTS WPF app, tray agent, core, data, platform, tests, MSIX
│   └── android/            # Kotlin API 33+ multi-module Gradle project
├── services/               # api, auth, sync, devices, notifications, scheduler, media, audit
├── packages/               # contracts, schemas, generated-clients, test-fixtures, design-tokens
├── database/               # prisma (PostgreSQL 17), seeds, retention
├── infra/                  # terraform (modules + dev/staging/prod), docker, runbooks
├── scripts/                # validate-contracts, generate-clients, security
├── docs/                   # architecture, threat-model, privacy, operations, product-copy
└── .github/workflows/      # contracts, web, backend, windows, android, terraform
```

## Common Commands

```bash
# Contracts & generated clients (works with Node.js >= 22, zero extra deps)
node scripts/validate-contracts/validate.mjs
node scripts/generate-clients/generate.mjs
node scripts/generate-clients/generate.mjs --check
node scripts/security/check-defaults.mjs

# Once pnpm is installed:
pnpm install
pnpm typecheck
pnpm build
pnpm test

# Local Docker stack (PostgreSQL 17 + ElasticMQ SQS emulator + Fastify API)
pnpm local:up
pnpm local:logs
pnpm local:down

# Safe local reset (requires explicit confirmation env var)
CONFIRM_LOCAL_RESET=YES_DELETE_LOCAL_DOCKER_DATA pnpm local:reset

# Native builds (require respective SDKs)
pnpm windows:build
pnpm windows:test
pnpm android:build
pnpm android:test
pnpm android:lint

# Terraform validation (require Terraform CLI; NEVER applies)
pnpm tf:fmt
pnpm tf:validate:dev
pnpm tf:validate:staging
```

## Documentation

- [Architecture Overview & Phase Tracker](docs/architecture/implementation-phases.md)
- [Unresolved Architecture Questions](docs/architecture/unresolved-questions.md)
- [Service & Module Boundaries](docs/architecture/services.md)
- [Threat Model](docs/threat-model/README.md)
- [Privacy Model](docs/privacy/README.md)
- [Local Development Runbook](docs/operations/local-development.md)
- [CI/CD & Deployments](docs/operations/ci-cd-and-deployments.md)
- [Product Copy & Terminology](docs/product-copy/terminology.md)
- [AI Coding Agent Instructions](AGENTS.md)

## Licensing

No software license or copyright owner has been selected yet. Licensing requires project-owner approval.
