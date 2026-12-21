# Phase 3 lifecycle implementation and UI handoff

Phase 3 uses the existing Fastify API, PostgreSQL database and Compose worker. See the [owner-approved decisions](unresolved-questions.md#phase-3--owner-approved-lifecycle-decisions) and the [phase order](implementation-phases.md). The backend produces review metadata and leaves local file operations to later, separately authorized phases.

**Phase 3 sign-off is closed.** The final warning-policy verification passed 30 tests with zero skips in Compose against PostgreSQL 17. The persisted lifecycle enum and migration history are unchanged for this sign-off.

## API and client contracts

The OpenAPI wire definitions use [lifecycle DTOs](../../packages/contracts/lifecycle-dtos.json) and the [canonical transition graph](../../packages/contracts/lifecycle.json). Generated TS, C#, and Kotlin contract hash is `9a4c48d411e02b27`.

| Route | Behavior |
| --- | --- |
| `GET /v1/media/{id}` | Read persisted item state and the derived `expirationStatus` at the server clock. |
| `PATCH /v1/media/{id}/expiration` | Assign a schedule, replace an active schedule before eligibility, or explicitly reverse Keep Forever. |
| `POST /v1/media/{id}/extend` | Assign a new future expiration to an item awaiting review and supersede old membership. |
| `POST /v1/media/{id}/keep-forever` | Clear the current schedule and protect the item. From `EXPIRED` the result is protected `ACTIVE`. |
| `GET /v1/cleanup-batches` | List nonempty, open device-scoped reviews, including overdue work. |
| `GET /v1/cleanup-batches/{id}` | Read versioned membership and byte totals. Both reads page in groups of up to 100 using the opaque `nextCursor`, with null marking the final page. |

All routes require bearer authentication. Mutations require an `Idempotency-Key` and the item's `expectedVersion`. Browser calls use the configured origin. Mutations return the committed item version, state, expiration in UTC plus its decision zone and resolved offset, and the Keep Forever indicator. Example schedule body

```json
{"expectedVersion":3,"preset":"CUSTOM","decisionTimezone":"America/New_York","localDateTime":"2027-11-07T01:30:00"}
```

Pass one of `durationMinutes`, `expiresAt` or `localDateTime` with `CUSTOM`. Overlaps use the earlier occurrence, so the example resolves to 05:30 UTC with offset `-04:00` when it is within the allowed future horizon. Gaps return `NONEXISTENT_LOCAL_TIME`. A stale version returns `STALE_VERSION`; refresh review details before asking the user to choose again. An active item that already reached eligibility returns `ALREADY_ELIGIBLE`. Use the original idempotency key for a retry after a lost response. The same key with changed input returns `IDEMPOTENCY_CONFLICT` during the 30-day receipt window.

The review date comes from the scheduled instant in its stored decision zone. Each batch belongs to a single device. A review item includes exact expiration, expected version, availability, and nullable byte size. Display `knownTotalBytes` as the sum of known sizes and show `unknownSizeCount` separately. `DEVICE_OFFLINE` and `WAITING_FOR_DEVICE` are pending. `MISSING`, `PERMISSION_REQUIRED`, `PROTECTED`, and `DEVICE_REVOKED` explain unavailable items. Show loading until a read resolves, empty for a successful list with no items, and a retryable failure or stale indication when a read fails. Review metadata confers no cleanup authority. Recoverability, platform approval and operation outcomes depend on later native integration.

`EXPIRING_SOON` applies to an unprotected, active item with more than zero and at most 24 elapsed UTC hours remaining. A due, unprotected item that has yet to be confirmed reports `ELIGIBLE_FOR_CLEANUP`. Treat both values as read-only metadata. The persisted state remains in `state`. Timezone-rule changes never rewrite a committed UTC instant. Warning delivery belongs to the notifications phase.

## PostgreSQL deployment and recovery

The migrations `202612210001_lifecycle_decisions` and `202612210002_lifecycle_role_guards` expand the schedule, review and event schema, add the tenant-scoped receipt ledger, and create restricted lifecycle and discovery roles. They retain legacy batches with no device as historical records. They normalize existing `KEPT_FOREVER` items by clearing stale expiration projections and superseding the schedules. Preflight duplicate current schedules and duplicate nonnull event sequences before an upgrade. Either duplicate makes the new uniqueness constraint fail atomically and requires a reviewed data repair. The migration preserves existing foreign keys and rejects cross-tenant review references.

Back up the database before rollout, run `docker compose -f infra/docker/docker-compose.yml --profile setup run --rm migrate`, and wait for success before deploying the new API and worker. Configure the local lifecycle role password consistently between the migrate and API services using `LIFECYCLE_DB_PASSWORD`. The worker reconciles due rows from the database, rechecks item version and schedule under transaction, and atomically records eligibility, review membership and the durable job outcome. A failed transaction rolls back its events and review changes. If rollout fails, stop the new services and use a forward repair or restore the verified pre-upgrade backup before running a deployment that requires the old schema.

Structured audit records omit locator and display-name data. Lifecycle events are retained with audit history. The worker purges expired decision receipts after the deduplication window. Confirmation freeze rules and account export/deletion integration are listed in [unresolved questions](unresolved-questions.md#phase-3--remaining-specification-gaps).

## Verification

| Check | Result |
| --- | --- |
| `pnpm contracts:validate`, `pnpm clients:generate`, `pnpm clients:check-drift`, `pnpm security:check` | Passed with 47 operation IDs, 26 lifecycle transitions and matching generated bindings. |
| `pnpm db:validate` and `prisma migrate diff --from-url "$DATABASE_URL" --to-schema-datamodel prisma/schema.prisma --exit-code` | Passed. No SQL/Prisma drift on the migrated database or its logical restore. |
| `pnpm --filter "./services/*" lint` and `pnpm --filter "./services/*" typecheck` | Passed for auth, API and scheduler under Linux Node 22. |
| `node --test --test-concurrency=1` on the database foundation, auth, scheduler and API integration suites in Compose | 29 passed with zero failures or skips, including 17 foundation tests and 12 Phase 3 tests. |
| Warning-policy sign-off with `node --test --test-concurrency=1` on the same suites under Node 22 and `TZ=Pacific/Honolulu` | 30 passed, zero failures or skips. API and scheduler build, lint, and typecheck passed in the same container. The API integration verified tenant isolation and zero cleanup or notification effects from reads. |
| Focused scheduler and API rerun with `TZ=Pacific/Honolulu` | 12 passed with zero failures or skips, including simulated delivery after a committed review. |
| Windows `pnpm test` | All 12 workspace tasks passed. Nine PostgreSQL-dependent scenarios skipped on the host and passed in the Linux database-backed tests. |
| One-shot Compose migration on an empty database and from the original foundation migration | Passed. A synthetic legacy Keep Forever record retained its version and protection with the obsolete expiration cleared. |
| `pg_dump -Fc`, `pg_restore --exit-on-error` | Passed with the synthetic upgraded database. |
| `docker compose -f infra/docker/docker-compose.yml config --quiet`, Compose builds for `migrate api worker`, and readiness on temporary Compose instances | Passed. API and worker readiness returned HTTP 200 on the disposable upgraded database. The unauthenticated review list returned HTTP 401. |

Verification used disposable databases on local PostgreSQL 17. The existing application database was outside the migration rehearsal.

The Windows host build could not resolve the API's scheduler workspace link. The Compose verification built both modules with the image's workspace dependencies.
