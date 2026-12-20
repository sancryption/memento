> **Legacy scaffold note: Cognito/FCM sandboxes, ElasticMQ and Terraform below are not required. See docs/architecture/zero-cost-infrastructure.md for the proposed local/self-hosted path.**

# Local Development Runbook

## Prerequisites

- **Node.js** `>= 22.0.0` (see `.nvmrc`) and **pnpm** `10.12.1` (`corepack enable`).
- **Docker Desktop** (for local PostgreSQL 17, ElasticMQ SQS emulator, and containerized API).
- **.NET 10 SDK** (for `apps/windows`).
- **JDK 17** and **Android SDK API 35** (for `apps/android`).
- **Terraform >= 1.9** (for `infra/terraform` formatting/validation only).

No paid AWS account is required to run the local API, database, and queue stack.

## Start Local Stack

```bash
cp .env.example .env
pnpm local:up
pnpm local:logs
```

- Fastify API health: `http://localhost:3001/health`
- Fastify API readiness: `http://localhost:3001/ready`
- PostgreSQL 17: `localhost:5432`
- ElasticMQ SQS emulator: `http://localhost:9324` (UI: `http://localhost:9325`)

## Stop or Reset

```bash
pnpm local:down

# Destructive local volume reset (protected by explicit confirmation env var):
CONFIRM_LOCAL_RESET=YES_DELETE_LOCAL_DOCKER_DATA pnpm local:reset
```

## Cognito & FCM Sandboxes

External Cognito User Pool and Firebase Cloud Messaging sandboxes are **not** started by Docker Compose. Configure sandbox credentials outside Git in `.env` when working on Phases 2 and 10.
