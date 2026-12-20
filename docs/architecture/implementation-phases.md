# Implementation Phase Tracker

Authoritative source: **Memento Production Technical Architecture** (20 December 2026), Section 21.

| Phase | Scope | Status |
|---|---|---|
| **Phase 1** | Repository and infrastructure foundation | **In progress / foundation complete** |
| Phase 2 | Database schema (Prisma + RLS) and Cognito authentication | Planned |
| Phase 3 | Core lifecycle engine, schedules, cleanup review generation | Planned |
| Phase 4 | Backend device registration, Ed25519 keys, sync push/pull, commands | Planned |
| Phase 5 | Windows client foundation and detection (watcher, stability, identity) | Planned |
| Phase 6 | Windows calendar, review, Recycle Bin trash/restore | Planned |
| Phase 7 | Android foundation and MediaStore/SAF observation | Planned |
| Phase 8 | Android calendar, platform approval, MediaStore trash/restore | Planned |
| Phase 9 | Web dashboard metadata control plane | Planned |
| Phase 10 | Notifications (FCM/SES/SSE) and command hardening | Planned |
| Phase 11 | Optional client-side encrypted media vault | Planned |
| Phase 12 | Security hardening, DR drills, and production deployment | Planned |

## Recommended Handoff Point for Phase 2

Begin Phase 2 with:
1. Resolving the minor PDF truncation items in `docs/architecture/unresolved-questions.md`.
2. Completing `database/prisma/schema.prisma` with all models, explicit relations, composite tenant indexes, and RLS migration scripts (`DB-001`, `DB-004`).
3. Implementing Cognito JWT verification, user bootstrap, recent-auth enforcement, and `/v1/auth/*` + `/v1/settings` + audit append in `services/auth`, `services/audit`, and `services/api` (`BE-002`, `BE-004`, `BE-012`).
