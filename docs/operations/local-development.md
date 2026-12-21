# Local foundation setup

This project requires no cloud account, paid API or paid hosting. Use Node 22, pnpm 10.12.1 and Docker Engine with Compose. Docker Desktop is optional; an existing local Linux Docker Engine is sufficient. Initial dependency/image downloads require network access; running the installed local stack requires no external account.

1. Copy `.env.example` to `.env` and set local database role passwords. Keep `.env` and `secrets/` out of Git. Restrict both to the operator.
2. Run `node scripts/security/init-local-key.mjs`. This creates an Ed25519 signing key once and refuses to replace it. On Windows restrict the directory ACL to the operator. On Linux the container UID 1000 must have read access to the key and write access to the mailbox; do not make keys world-readable.
3. Start PostgreSQL: `docker compose -f infra/docker/docker-compose.yml up -d postgres`.
4. Apply the versioned setup: `docker compose -f infra/docker/docker-compose.yml --profile setup run --rm migrate`. Prisma migrate deploy records applied migrations and creates runtime roles idempotently. Back up before upgrades; never rewrite an applied SQL migration. Login passwords are initialized once and require explicit rotation to change.
5. Start the stack: `docker compose -f infra/docker/docker-compose.yml up --build -d`. API/web ports bind to 127.0.0.1. Check `/health` and `/ready` on port 3001; worker readiness is available inside Compose on port 3002. A missing signing key, table or runtime role is an error, never simulated success.
6. Inspect local messages as described in `local-authentication.md`. No external email is needed.

For host development, install dependencies with the pinned pnpm version, build services in dependency order, and supply `.env` variables to each process. Environment files are not implicitly loaded by the current Node entrypoints. Compose reads the root `.env` for interpolation. Tests requiring PostgreSQL use a disposable database via TEST_DATABASE_URL; do not use personal data.

The foundation gate is complete following the final verification recorded below. Phase 3 is owner-authorized; this gate task prepares its plan only and leaves product routes unavailable until their implementation is verified. No native filesystem operation is executed by the backend. Optional remote access, public TLS, push and off-site backup are outside this local setup.

## Verified host setup — 21 December 2026

The owner's local Docker stack has passed migrations, forced RLS/service-role denial, the complete 17-test foundation suite with zero skips, backup/restore, container builds, and API/worker/web readiness. Final elevated native Windows `pnpm build` also exited 0 with 10 successful uncached tasks. The foundation gate is complete and Phase 3 is owner-authorized; see [exact verification results](../architecture/foundation-verification-2026-12-21.md) and the [implementation plan](../architecture/phase-3-implementation-plan.md). No Phase 3 implementation was started by this verification task.

Docker Desktop on this host is installed at `%LOCALAPPDATA%\Programs\DockerDesktop`. If an older terminal cannot resolve `docker`, use `$env:PATH = "$env:LOCALAPPDATA\Programs\DockerDesktop\resources\bin;$env:PATH"` for that PowerShell session. A restricted execution sandbox may also hide the installed host tools; use the authorized local host environment. Native Windows Next.js standalone packaging needs symlink permission; the final successful run used owner-approved elevated PowerShell. The local Linux Docker builds also passed.

## Historical environment recovery — 20 December 2026

The 20 December verification attempt could not resolve registry.npmjs.org and found no Docker, .NET SDK or Android SDK. See [foundation evidence](../architecture/foundation-evidence.md) for executed checks; the gate remains blocked.

1. Restore host DNS/network access to registry.npmjs.org and package/image distribution hosts. Open a fresh terminal after installing Node.js 22; verify `node --version` reports 22.x. Run `npm install --global pnpm@10.12.1`, then verify `pnpm --version` is exactly 10.12.1.
2. Install Docker Desktop using its Windows installer (administrator/GUI action and possibly WSL2 enablement/reboot), or configure an existing local Docker Engine with Compose. Start the engine and verify `docker version` and `docker compose version`. No account or cloud deployment is required.
3. Run `pnpm install --lockfile-only`, review pnpm-lock.yaml, then `pnpm install --frozen-lockfile`. Permit required native Argon2/Prisma build steps only after reviewing dependency build policy. Run `pnpm db:generate` and `pnpm db:validate`. If native compilation is required, install the matching C++ build tools and Python; do not replace Argon2 with a weaker fallback.
4. Install .NET 10 SDK with Windows desktop targeting support. Install Android Studio with the SDK versions specified by apps/android/gradle/libs.versions.toml and configure SDK location. The checkout has wrapper properties for Gradle 8.11.1 but no launcher; restore an official reviewed wrapper or install that Gradle version before invoking Android checks. Java 17 is already available; Kotlin compiler is normally provided by the Gradle plugin.
5. Follow the PostgreSQL, migration and stack startup sequence above. Use a disposable test database for TEST_DATABASE_URL, then rerun the foundation test command in foundation-evidence.md and all required repository checks. Confirm API and worker readiness and runtime-role tenant denial before requesting a gate decision.

These steps are pending operator actions, not completed installation or verification claims.
