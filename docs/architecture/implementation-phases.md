# Zero-Cost Implementation Phase Tracker

The 20 December 2026 production architecture defines product behavior. The owner's zero-cost decision supersedes its AWS delivery choices. See [zero-cost infrastructure](zero-cost-infrastructure.md). This is an architecture plan, not a claim that the scaffold already implements these phases. The owner approved this revision; staged migration is in progress.

| Phase | Required local/self-hosted scope | Status |
| --- | --- | --- |
| 1 | Repository foundation, Compose PostgreSQL/API/web/worker, local configuration, health and secret handling; retire ElasticMQ from the required path | Foundation gate verified, 21 December 2026 |
| 2 | Prisma schema, tenant RLS, migrations; self-hosted Argon2id auth, verified email and reset through local adapters, signed access tokens, rotating refresh tokens, recent auth | Foundation gate verified, 21 December 2026 |
| 3 | Lifecycle engine, database-backed due work and durable jobs, cleanup review generation; native scheduling remains independent | Signed off. The 30-test PostgreSQL regression suite passed with zero skips. |
| 4 | Ed25519 device registration, signed commands, replay protection, idempotency, cursor sync, offline inbox/outbox | Backend and protocol verified. Production command creation remains behind the approved confirmation gate. |
| 5 | Windows detection, stable identity, protected paths, local persistence and scheduler | Implementation verified. Release sign-off is open for the [Windows release matrix](phase-5-windows-release-readiness.md). |
| 6 | Windows calendar, explicit cleanup review, Recycle Bin trash and restore, receipts | Technical implementation complete with documented verification conditions (live cleanup remains disabled; UI, live activation, and OS-setting/environmental checks open) |
| 7 | Android MediaStore/SAF observation, Room and WorkManager, permission and delay states | Planned |
| 8 | Android review, system approval, recoverable trash and restore, receipts | [Fail-closed safety foundation implemented](phase-8-android-cleanup-plan.md). Platform trash and restore unavailable. Qualification and rollout approval remain open. |
| 9 | Web metadata dashboard, authentication, review, device and audit journeys | Planned |
| 10 | In-app, Windows and Android local notifications; durable delivery records, SSE while connected; command hardening | Planned |
| 11 | Optional client-encrypted local vault in an operator or user-provided directory; backup, recovery and deletion scopes | Planned |
| 12 | Security, privacy, backup/restore drills, offline and cross-device tests, self-hosted Compose release | Planned |

## Next implementation step

The Phase 4 backend and protocol are ready for the later platform integration phases. See the [Phase 4 handoff](phase-4-device-sync-handoff.md) for endpoints, synchronization behavior, command gating and verification.

See the [Phase 5 handoff](phase-5-windows-detection-handoff.md) for Windows setup, metadata rollout, the detection interfaces and the remaining release checks.

Antigravity can use the Phase 3 handoff when the applicable UI phase begins. See [foundation evidence](foundation-evidence.md) for the earlier foundation verification.
