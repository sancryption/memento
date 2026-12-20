# Local foundation setup

This project requires no cloud account, paid API or paid hosting. Use Node 22, pnpm 10.12.1 and Docker Engine with Compose. Docker Desktop is optional; an existing local Linux Docker Engine is sufficient. Initial dependency/image downloads require network access; running the installed local stack requires no external account.

1. Copy `.env.example` to `.env` and set local database role passwords. Keep `.env` and `secrets/` out of Git. Restrict both to the operator.
2. Run `node scripts/security/init-local-key.mjs`. This creates an Ed25519 signing key once and refuses to replace it. On Windows restrict the directory ACL to the operator. On Linux the container UID 1000 must have read access to the key and write access to the mailbox; do not make keys world-readable.
3. Start PostgreSQL: `docker compose -f infra/docker/docker-compose.yml up -d postgres`.
4. Apply the versioned setup: `docker compose -f infra/docker/docker-compose.yml --profile setup run --rm migrate`. Prisma migrate deploy records applied migrations and creates runtime roles idempotently. Back up before upgrades; never rewrite an applied SQL migration. Login passwords are initialized once and require explicit rotation to change.
5. Start the stack: `docker compose -f infra/docker/docker-compose.yml up --build -d`. API/web ports bind to 127.0.0.1. Check `/health` and `/ready` on port 3001; worker readiness is available inside Compose on port 3002. A missing signing key, table or runtime role is an error, never simulated success.
6. Inspect local messages as described in `local-authentication.md`. No external email is needed.

For host development, install dependencies with the pinned pnpm version, build services in dependency order, and supply `.env` variables to each process. Environment files are not implicitly loaded by the current Node entrypoints. Compose reads the root `.env` for interpolation. Tests requiring PostgreSQL use a disposable database via TEST_DATABASE_URL; do not use personal data.

The runtime remains under the pre-implementation gate. Product routes still return NOT_IMPLEMENTED. No native filesystem operation is executed by the backend. Optional remote access, public TLS, push and off-site backup are outside this local setup.
