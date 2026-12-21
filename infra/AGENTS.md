# AGENTS.md — `infra/`

- Required deployment: local/self-hosted Docker Compose. AWS/Terraform files are inactive historical scaffold, not an implementation requirement.
- **Never run `terraform apply`** or provision AWS resources without explicit project-owner authorization.
- **Never hardcode** AWS account IDs, regions, domains, credentials, or production secrets.
- Local/self-hosted deployment uses Docker Compose with PostgreSQL 17 and a PostgreSQL-backed durable worker. ElasticMQ is archived legacy material and is not part of the required environment.
- **No Redis** in the initial production architecture.
