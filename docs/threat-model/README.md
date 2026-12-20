> **Legacy scaffold note: Cognito and SSE-KMS references below describe the prior cloud architecture. See docs/architecture/zero-cost-infrastructure.md.**

# Threat Model (Phase 1 Foundation)

STRIDE review baseline (`ARCH-006`). To be expanded with verified controls and automated security tests in Phases 2, 4, 10, and 12.

## Protected Assets

- User account identity and Cognito sessions.
- Per-device Ed25519 private keys (Windows Credential Manager / Android Keystore).
- Synchronized metadata and encrypted local path/locator fields.
- Destructive-operation authorization (cleanup confirmation, permanent deletion, vault deletion).
- Optional encrypted media vault ciphertext (disabled by default).

## Principal Threats & Mandatory Controls

| Threat | Control |
|---|---|
| Unauthorized cross-account access | Per-request `user_id` authorization + PostgreSQL RLS (Phase 2). |
| Forged/replayed device commands | Ed25519 signature headers with body hash, timestamp, nonce, 24h expiry, idempotency key (Phase 4). |
| Accidental/automatic file deletion | Expiration creates eligibility only; explicit versioned confirmation (`MOVE_TO_RECOVERABLE_TRASH`); local revalidation immediately before trash. |
| File replacement at same path | Identity token mismatch blocks cleanup and emits `MISSING` / replacement event. |
| Backend compromise exposing vault media | Client-side envelope encryption; backend stores ciphertext only with SSE-KMS defense in depth. |
| Token theft in browser | `HttpOnly`, `Secure`, `SameSite` cookies; no refresh tokens in `localStorage`. |
