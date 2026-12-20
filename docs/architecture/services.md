# Service & Module Boundaries

| Module | Path | Responsibility | Deployment Boundary |
|---|---|---|---|
| Web | `apps/web` | Responsive metadata control plane | ECS Fargate + CloudFront |
| Windows App | `apps/windows/Memento.App` | WPF desktop UI & view models | MSIX |
| Windows Agent | `apps/windows/Memento.Agent` | Tray/background watcher, scheduler, commands | MSIX / Scheduled Task |
| Windows Core | `apps/windows/Memento.Core` | Platform-independent lifecycle & interfaces | Library |
| Windows Data | `apps/windows/Memento.Data` | EF Core + SQLite local persistence | Library |
| Windows Platform | `apps/windows/Memento.Platform.Windows` | Shell, identity, credentials, startup | Library |
| Android App | `apps/android/app` | Compose UI & navigation | Google Play AAB |
| Android Domain | `apps/android/domain` | Platform-independent lifecycle & contracts | Pure Kotlin JVM library |
| Android Data | `apps/android/data` | Room DB, repositories, outbox/inbox | Android library |
| Android Media | `apps/android/media` | MediaStore, ContentObserver, SAF, trash | Android library |
| Android Workers | `apps/android/workers` | WorkManager approximate background jobs | Android library |
| API | `services/api` | Fastify REST API, OpenAPI, middleware | ECS Fargate |
| Auth | `services/auth` | Cognito JWT verification, user bootstrap | API module |
| Sync | `services/sync` | Event log append, cursor pull, reducers | ECS worker / API |
| Devices | `services/devices` | Device keys, signatures, command lifecycle | API / worker |
| Notifications | `services/notifications` | FCM, SES, Windows requests, SSE | SQS worker |
| Scheduler | `services/scheduler` | EventBridge/SQS eligibility & reviews | SQS worker |
| Media (Vault) | `services/media` | Opt-in encrypted vault (disabled by default) | API / worker |
| Audit | `services/audit` | Append-only redacted audit & retention | API / worker |
| Database | `database/` | Prisma schema, PostgreSQL 17 migrations, retention | One-shot ECS migration task |
| Contracts | `packages/contracts` | Canonical OpenAPI 3.1, enums, lifecycle, events | Build-time canonical source |
| Generated Clients | `packages/generated-clients` | TS, Kotlin, C# generated from contracts | Never hand-edited |
