> **Legacy scaffold note: AWS secret management below is not required. See docs/architecture/zero-cost-infrastructure.md for the proposed self-hosted security design.**

# Security Policy

## Reporting a Vulnerability

Please report suspected security vulnerabilities privately to the repository maintainers / project owner rather than opening a public issue. (Security contact address requires project-owner configuration prior to public release.)

Include:

- Affected component (`apps/web`, `apps/windows`, `apps/android`, `services/*`, `database/`, `infra/`).
- Steps to reproduce or minimal proof of concept.
- Potential impact on tenant isolation, device commands, local file safety, or encrypted vault media.

## Non-Negotiable Security Principles

1. **Expiration ≠ Deletion**: Expiration makes an item eligible for cleanup; it never deletes or trashes automatically.
2. **Explicit Confirmation**: Cleanup requires explicit, item-scoped, versioned confirmation.
3. **Backend Never Touches Local Files**: The backend synchronizes intent and metadata; only native clients revalidate and operate on local files.
4. **Fail Closed**: Unimplemented auth, authorization, and destructive-operation adapters must fail closed.
5. **No Secrets in Git**: Private Ed25519 keys stay in Windows Credential Manager or Android Keystore; backend secrets use AWS Secrets Manager / SSM Parameter Store.
6. **Safe Feature Flags**: Vault storage, remote cleanup commands, browser push, and experimental heuristics default to `false`.
7. **Privacy by Default**: Local-only media bytes and thumbnails are never uploaded by default; logs redact filenames, paths, tokens, and URIs.
