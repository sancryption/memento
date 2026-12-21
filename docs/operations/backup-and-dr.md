> **Legacy scaffold note: AWS backup targets below are not current guarantees. See docs/architecture/zero-cost-infrastructure.md for local PostgreSQL and vault-ciphertext backup requirements.**

# Backup and Disaster Recovery Runbook

Target objectives per Section 20 of the architecture:
- **Metadata RPO:** 5 minutes (RDS PostgreSQL 17 automated backups + point-in-time recovery + cross-region encrypted snapshots).
- **Metadata RTO:** 1 hour.
- **Vault objects:** S3 versioning, SSE-KMS, lifecycle rules, and 30-day deletion tombstones.
- **Terraform state:** Versioned S3 bucket with DynamoDB state locking.
- **Drills:** Quarterly restore drill with documented evidence (Phase 12 / `DEVOPS-005`).
