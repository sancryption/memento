# AGENTS.md — `infra/`

- Cloud provider: **AWS** (one primary region + documented DR region).
- **Never run `terraform apply`** or provision AWS resources without explicit project-owner authorization.
- **Never hardcode** AWS account IDs, regions, domains, credentials, or production secrets.
- Terraform state uses **versioned S3 + DynamoDB locking** (per Section 20).
- Local development uses Docker Compose with **PostgreSQL 17** and **ElasticMQ (SQS-compatible)** — no paid AWS account required to start locally.
- **No Redis** in the initial production architecture.
