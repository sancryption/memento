# Phase 3 lifecycle domain handoff

Phase 3 is in progress. The backend has a pure lifecycle evaluator and decision-timezone projection. The API and worker do not invoke the evaluator yet. The product's subsequent phases and UI work are still gated.

## Implementation sequence

1. Reconcile the production PDF's lifecycle and calendar sections with the canonical graph. Record missing decisions in [unresolved questions](unresolved-questions.md#phase-3--lifecycle-decisions-pending).
2. Tag the source-defined Phase 3 decisions in the [lifecycle contract](../../packages/contracts/lifecycle.json) and regenerate TS, C#, and Kotlin contract bindings. No HTTP shapes have been added.
3. Review the foundation's persistence and service roles before designing any additive migration. The current worker role can access durable jobs but lacks lifecycle-table authority. Existing schedule rows, batch uniqueness, event ciphertext, and nullable sequence do not establish a lifecycle transaction or receipt policy. The pure evaluator needs no database changes.
4. Implement and verify the independent transition, absolute-time, and timezone-projection rules. Finish transactional persistence, due discovery, review batches, and thin API/worker integration in Phase 3 order after the corresponding decisions are recorded. The [phase tracker](implementation-phases.md) defines dependencies on later phases.

## Verified domain behavior

- The evaluator accepts a normalized UTC instant with an IANA zone and an explicit clock. Its internal unit is microseconds so eligibility can compare against PostgreSQL timestamps at full precision. This is an in-process representation.
- An unprotected active item with a committed expiration is eligible when the clock reaches or passes its due instant. Protection, a missing schedule, an obsolete item version, or an incompatible state prevents that transition.
- The approved Keep Forever edges return a schedule-clear intent. An extension from an already due review returns a new schedule intent. An earlier due job must pass its original expected version when it is evaluated against the current item.
- Review transition evaluation requires a due and unprotected item in `EXPIRED` with no open review membership. The resulting state is `AWAITING_USER_REVIEW`. The caller still needs to create the membership atomically and apply the unresolved availability and grouping policies.
- The original decision zone controls virtual date projection. Projecting an already resolved instant across DST differs from interpreting ambiguous wall-clock input. Tests cover the two existing instants in an autumn overlap. They do not choose either occurrence for future user input.

## Integration requirements

Codex must derive the actor and tenant from authenticated context, or derive the worker tenant from its trusted stored job. Apply expected version, protection and review checks under transaction and use an immutable schedule generation to recognize obsolete work. Persist the item, schedule, applicable review membership changes, ordered event, audit entry, and idempotency receipt atomically. Test retries, rollback and cross-tenant denial as the actual restricted runtime roles before registering handlers or routes.

Antigravity can use the contract graph and decision-date fixtures for design review. Wait for the typed API handoff before building screens. A review will need exact scheduled time, device/location, count, known and unknown sizes, recoverability and platform approval. Delayed, offline, stale and unavailable data must remain distinguishable. A review item or selection has no authority to perform cleanup. Product DTOs, grouping rules, loading and error examples, and concurrency guarantees remain pending.

## Verification

- `pnpm contracts:validate`, `pnpm clients:generate`, `pnpm clients:check-drift`, and `pnpm security:check` passed. Contract hash `166cbc3ab99a7fc3` matches TS, C#, and Kotlin output. `pnpm db:validate` passed with a validation-only connection URL.
- `pnpm test` passed all 11 workspace tasks. Eight PostgreSQL-dependent tests skipped on the host. They passed in the foundation regression suite against a fresh PostgreSQL 17 database in local Compose. Running the 17 foundation tests plus `services/scheduler/tests/lifecycle.test.mjs` in Node 22 produced 23 passes, zero failures and zero skips. The database-backed tests exercise the existing foundation because the new evaluator has no persistence adapter.
- `node --test services/scheduler/tests/lifecycle.test.mjs` passed all six tests in Node 22 and in the Windows host process with `TZ=Pacific/Honolulu`. `pnpm --filter @memento/scheduler lint` and `pnpm --filter @memento/scheduler typecheck` passed in a clean Node 22 container using the workspace lockfile.
- `docker compose -f infra/docker/docker-compose.yml config --quiet` and `docker compose --progress plain -f infra/docker/docker-compose.yml build worker web` passed.
- The Windows `pnpm build` and latest workspace lint/typecheck reruns hit dependency resolution errors in Next.js and ESLint.
