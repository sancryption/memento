# Phase 10 final release hardening

The owner’s final-release request supersedes the phase numbering in implementation-phases.md for this branch. Qualify the Phase 9 metadata product. Notifications, SSE, command expansion and vault work remain deferred.

1. Require disposable PostgreSQL 17 authentication evidence, including replay, revocation and tenant denial. Verify fresh and upgrade migrations, drift and Linux worker shutdown.
2. Correct Secure cookie guidance and explain absent sync metadata. Test production browser journeys, account isolation, keyboard, zoom, motion and responsive layouts.
3. Run workspace, native, Compose readiness, privacy and publication gates. Keep all restricted operations disabled. Use only synthetic fixtures and isolated volumes.

Release requires reviewed evidence and explicit owner approval. Record failed or unavailable checks separately. No contract or migration change is planned.

## Reproducing the authentication gate

Create an empty PostgreSQL 17 database named `memento_auth_test` on an isolated loopback instance. Set DATABASE_URL and TEST_DATABASE_URL to its connection URL without query parameters. Never use a live account database.

```sh
pnpm --filter @memento/database exec prisma migrate deploy --schema prisma/schema.prisma
pnpm --filter @memento/auth build
pnpm --filter @memento/auth test:release
```

The gate requires the registration/reset, refresh reuse and idempotency tests to run without skips. For browser tests follow the [Phase 9 fixture instructions](phase-9-web-product-plan.md#local-browser-verification). If port 3000 is occupied, set PLAYWRIGHT_LOCAL_PORT to an unused port such as 43110 and leave PLAYWRIGHT_BASE_URL unset. Chromium maps localhost:3000 to the isolated production server while preserving the approved origin. Discard the isolated instance after verification.

## Verification record

- Passed `pnpm contracts:validate`, `pnpm clients:generate`, `pnpm clients:check-drift`, `node --test scripts/generate-clients/generate.test.mjs`, `pnpm security:check` and `pnpm db:validate`. Only the C# spelling of the existing event field changed.
- Passed `pnpm build --force --concurrency=2`, `pnpm lint --force --concurrency=2`, `pnpm typecheck --force --concurrency=2` and `pnpm test:integration --force --concurrency=2` (14 API tests). The authentication gate passed 3/3. Missing configuration failed closed.
- `pnpm test --force --concurrency=2` failed on Windows at the scheduler SIGTERM exit assertion (17 passed, one failed). `pnpm test --filter='!@memento/scheduler' --concurrency=1 --continue` passed 13 tasks including 10 cached. Linux worker image `node --test services/scheduler/tests/shutdown.test.mjs` passed.
- On separate PostgreSQL 17 fixtures, `node --test database/schema-static.test.mjs database/migration.test.mjs` passed 4/4 and `node --test database/runtime-roles.test.mjs` passed before and after a pg_dump/pg_restore drill. `pnpm --filter @memento/database exec prisma migrate diff --from-url $env:TEST_DATABASE_URL --to-schema-datamodel prisma/schema.prisma --exit-code` found no drift.
- Chrome with PLAYWRIGHT_LOCAL_PORT=43111 and `pnpm --filter @memento/web test:e2e --workers=1 --timeout=120000` passed 6/6 after the shorter run timed out during page setup. Widths 1280, 375 and 320, keyboard, reduced motion, CSS zoom 2 and account switching covered. The desktop observer accumulated 0.728 across the journey including zoom changes. Measure ordinary page loads separately before drawing performance conclusions.
- `pnpm windows:build` and `pnpm windows:test` passed 61/61 after regeneration. From apps/android, `.\gradlew.bat --offline --max-workers=1 --console=plain "-Pkotlin.compiler.execution.strategy=in-process" "-Dorg.gradle.jvmargs=-Xmx1536m -XX:ActiveProcessorCount=3 -Dfile.encoding=UTF-8" --continue assembleDebug testDebugUnitTest :domain:test :tests:test assembleRelease lintDebug lintRelease` passed. R8 was up to date. JVM reports showed 28 passes. Each lint variant reported 32 warnings and zero errors. AAPT2 required forced daemon shutdown.
- Gitleaks 8.24.3 scanned all 61 commits with the existing two prose exclusions. No new findings in history, diff or added files. The tracked filename check found no local credentials, databases or mobile build outputs.

Outstanding gates include the Windows scheduler result, physical-device and native UI qualification, manual assistive technology and browser zoom checks, signed distribution and owner review. The source architecture PDF was unavailable in this checkout.
