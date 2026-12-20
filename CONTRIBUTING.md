# Contributing to Memento

Thank you for contributing to Memento. This repository implements the production **Memento Production Technical Architecture** incrementally.

## Branching & Commits

- `main` is protected and must remain releaseable.
- Use short-lived feature branches named `<type>/<short-description>` (e.g., `feat/phase-2-prisma-schema`, `fix/sync-cursor-validation`).
- Follow **Conventional Commits**:
  - `feat:` new production capability
  - `fix:` bug fix
  - `docs:` documentation only
  - `chore:` tooling, dependencies, repository maintenance
  - `refactor:` behavior-preserving code change
  - `test:` test additions or fixes
  - `ci:` CI/CD workflow changes
  - `infra:` Terraform/Docker changes
- Release versioning follows **Semantic Versioning (SemVer)**.

## Pull Request Expectations

1. Keep changes scoped to the active implementation phase and module boundaries.
2. Update `packages/contracts/` first for any API, event, or enum change — never hand-edit `packages/generated-clients/`.
3. Run all relevant checks locally before requesting review:
   - `pnpm contracts:validate`
   - `pnpm clients:check-drift`
   - `pnpm security:check`
   - `pnpm typecheck`
   - `pnpm test`
   - Native checks (`dotnet build` / `dotnet test`, `./gradlew testDebugUnitTest` / `lintDebug`) when modifying Windows or Android.
4. Never commit secrets, keys, local databases, personal media, or real user data.
5. Do not claim unimplemented features are operational or mark blocked checks as passed.

## Licensing

Software license and copyright ownership require project-owner approval and have not yet been selected. See `docs/architecture/unresolved-questions.md`.
