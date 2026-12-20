# Zero-Cost Implementation Phase Tracker

The 20 December 2026 production architecture defines product behavior. The owner's zero-cost decision supersedes its AWS delivery choices. See [zero-cost infrastructure](zero-cost-infrastructure.md). This is an architecture plan, not a claim that the scaffold already implements these phases. The owner approved this revision; staged migration is in progress.

| Phase | Required local/self-hosted scope | Status |
| --- | --- | --- |
| 1 | Repository foundation, Compose PostgreSQL/API/web/worker, local configuration, health and secret handling; retire ElasticMQ from the required path | Scaffold migration in progress |
| 2 | Prisma schema, tenant RLS, migrations; self-hosted Argon2id auth, verified email and reset through local adapters, signed access tokens, rotating refresh tokens, recent auth | Source integration in progress; verification blocked |
| 3 | Lifecycle engine, database-backed due work and durable jobs, cleanup review generation; native scheduling remains independent | Planned |
| 4 | Ed25519 device registration, signed commands, replay protection, idempotency, cursor sync, offline inbox/outbox | Planned |
| 5 | Windows detection, stable identity, protected paths, local persistence and scheduler | Planned |
| 6 | Windows calendar, explicit cleanup review, Recycle Bin trash and restore, receipts | Planned |
| 7 | Android MediaStore/SAF observation, Room and WorkManager, permission and delay states | Planned |
| 8 | Android review, system approval, recoverable trash and restore, receipts | Planned |
| 9 | Web metadata dashboard, authentication, review, device and audit journeys | Planned |
| 10 | In-app, Windows and Android local notifications; durable delivery records, SSE while connected; command hardening | Planned |
| 11 | Optional client-encrypted local vault in an operator or user-provided directory; backup, recovery and deletion scopes | Planned |
| 12 | Security, privacy, backup/restore drills, offline and cross-device tests, self-hosted Compose release | Planned |

## Next implementation step

After owner approval, update canonical contracts before consumers. Rework Phase 1 Compose and environment configuration, then Phase 2 schema/auth. Keep protected routes fail closed until real self-hosted authentication is implemented. Preserve existing Terraform files as archived optional material; remove them from mandatory build and CI gates only as part of the approved migration. No cloud account, paid service, or `terraform apply` is needed.

Phase 3 remains blocked until the pre-implementation readiness checklist is verified. See foundation-evidence.md for actual check outcomes.
