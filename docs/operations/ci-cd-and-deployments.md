> **Legacy scaffold note: AWS OIDC and Terraform below are not mandatory deployment gates. The required path is local/self-hosted Docker Compose; see docs/architecture/zero-cost-infrastructure.md.**

# CI/CD and Deployment Runbook

## GitHub Actions Workflows

| Workflow | Trigger Paths | Checks |
|---|---|---|
| `contracts.yml` | `packages/contracts/**`, `packages/schemas/**`, `packages/generated-clients/**`, `scripts/**` | Contract validation, client drift check, safe-defaults security check, gitleaks |
| `web.yml` | `apps/web/**` | Install, typecheck, unit tests, production build, dependency audit |
| `backend.yml` | `services/**`, `database/**`, `infra/docker/**` | Prisma validate, TS typecheck/build/unit tests, API Docker image build |
| `windows.yml` | `apps/windows/**` | .NET 10 restore, Release build, xUnit tests |
| `android.yml` | `apps/android/**` | JDK 17 + Android SDK, domain/contract tests, lintDebug, assembleDebug |
| `terraform.yml` | `infra/terraform/**` | `terraform fmt -check`, `init -backend=false`, `validate` across dev/staging/prod |

## Branch Protection & Approvals (To Be Configured on GitHub)

Branch protection is **not** automatically enabled by files in Git. Configure on GitHub:
- Require PR reviews with CODEOWNERS approval.
- Require all relevant CI status checks to pass before merging to `main`.
- Disallow force pushes and branch deletion on `main`.
- Gate `staging` and `prod` Terraform applies behind protected GitHub Environments with AWS OIDC (no long-lived AWS keys).
