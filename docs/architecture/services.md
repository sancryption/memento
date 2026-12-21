# Service and Module Boundaries

The deployment boundary is one local/self-hosted Docker Compose stack for API, web, PostgreSQL 17, and durable worker, plus native clients. Logical service modules may share a process; do not create a hosted service requirement. See [zero-cost infrastructure](zero-cost-infrastructure.md).

| Module | Path | Responsibility | Required runtime |
| --- | --- | --- | --- |
| Web | `apps/web` | Responsive metadata control plane | Local/self-hosted Next.js container |
| Windows App/Agent | `apps/windows` | WPF UI, observation, local scheduler and authorized operations | Windows 11 app and background agent |
| Windows Core/Data/Platform | `apps/windows/Memento.Core`, `Memento.Data`, `Memento.Platform.Windows` | Platform-neutral lifecycle, SQLite, protected platform adapters | Native libraries |
| Android App/Domain/Data/Media/Workers | `apps/android` | Compose UI, lifecycle, Room, MediaStore/SAF, WorkManager | Android 13+ app |
| API | `services/api` | Fastify REST, OpenAPI and middleware | Compose API |
| Auth | `services/auth` | Self-hosted credentials, sessions, verification, reset and recent auth | API module; local development message adapter |
| Sync | `services/sync` | Append-only events, cursor pull and conflict handling | API/worker module |
| Devices | `services/devices` | Ed25519 identities, signatures, commands and revocation | API/worker module |
| Notifications | `services/notifications` | In-app records, local native requests, connected web SSE, optional development adapter | API/worker module |
| Scheduler | `services/scheduler` | PostgreSQL due-work polling, durable jobs, retries and review generation | Compose worker |
| Media (Vault) | `services/media` | Disabled-by-default client-encrypted vault ciphertext and manifest | API/worker with explicitly configured local directory |
| Audit | `services/audit` | Append-only redacted audit and retention | API/worker module |
| Database | `database/` | Prisma, PostgreSQL 17, RLS, retention and versioned migrations | Compose PostgreSQL and one-shot migration job |
| Contracts/Generated Clients | `packages/contracts`, `packages/generated-clients` | Canonical cross-platform API and generated clients | Build time |

The backend may operate only on opted-in vault ciphertext in its configured storage root. It never accesses or operates on native local-only media. A web session cannot grant filesystem access to a device. Delivery and acknowledgement do not constitute successful cleanup; native platform receipts do.
