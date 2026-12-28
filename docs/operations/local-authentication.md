# Local authentication

Start the [local stack](local-development.md) before opening [Sign in](http://localhost:3000/auth).
Check [API readiness](http://localhost:3001/ready) if session checking fails. Running Next.js
alone does not start authentication. Use `localhost` consistently. The browser treats
`127.0.0.1` as a different origin and Compose only allows `http://localhost:3000`.

For Compose, run these commands from the repository root in a private PowerShell terminal
after registering or requesting a reset. The reader displays all local messages. Use
the matching purpose and keep the terminal output private.

```powershell
$env:AUTH_LOCAL_MAILBOX_DIR = (Resolve-Path .\secrets\mailbox).Path
node scripts/security/read-local-mailbox.mjs
```

The API wires registration, login, refresh, logout, verification, reset request/completion, session listing/revocation and recent authentication under `/v1/auth`. Mutation requests must carry the configured Origin (default `http://localhost:3000`). Access tokens are five-minute Ed25519 JWTs. Refresh credentials use HttpOnly SameSite=Strict cookies; Secure is always set. Allowing a loopback HTTP issuer does not change the cookie. Use HTTPS if the browser rejects Secure cookies on localhost. Signing keys persist across restarts.

Verification and reset create one-time random secrets in `secrets/mailbox/*.json`, with private file permissions. These files are a local development mailbox. View them in a private interactive terminal with `AUTH_LOCAL_MAILBOX_DIR` set and `node scripts/security/read-local-mailbox.mjs`. The reader refuses redirected output. In Compose, the configured host mailbox is `secrets/mailbox`. Restrict its Windows ACL or Linux directory mode. Do not paste codes into issue reports, screenshots, structured logs or CI. Expired message files can be removed by the operator; expiration/consumption is enforced by PostgreSQL. No external email transport is used.

POST register with email/password, read the VERIFY_EMAIL secret privately, then POST verify-email with token. Login returns an access token and refresh cookie. POST refresh rotates the opaque credential. Reusing an old credential revokes the full family, including its latest successor. Password reset consumes PASSWORD_RESET and newPassword, updates Argon2id credentials and revokes all sessions. Explicit password proof updates server-side recent-auth state; refresh never extends it. Session revocation requires recent authentication.

Private keys are loaded from AUTH_SIGNING_KEY_FILE with AUTH_KEY_ID. For rotation, configure AUTH_PREVIOUS_PUBLIC_KEYS_FILE as a private JSON map from retired key IDs to public PEM strings, deploy the new private key and key ID, and retain previous verification keys for at least the five-minute token lifetime plus rollout overlap. Never place private keys in that JSON. MFA is deferred.

The Web verification and password reset forms accept the token from the local mailbox.
Network-delivery email and notification transports remain optional.

All authentication mutations except refresh/logout require a UUID Idempotency-Key. Reuse the same key only when retrying exactly the same request; different content returns a conflict. The pre-authentication ledger is system-owned, has no tenant payload, and is inaccessible to tenant roles. Responses are encrypted with AES-GCM and request fingerprints use HMAC with a key derived through HKDF from the local signing key. Retain expired ledger entries until an explicit reviewed cleanup policy exists; expired keys are rejected rather than reexecuted. Drain outstanding request retries before rotating the signing key, because cached responses use that key's derivation.

Argon2id parameters are configurable through AUTH_ARGON_MEMORY_KIB, AUTH_ARGON_ITERATIONS and AUTH_ARGON_PARALLELISM. Defaults are 65536 KiB, 3 iterations and 1 lane. The implementation bounds accepted parameters and caps simultaneous password operations. Structured request logging is disabled for the API; request-body secrets and cookies are additionally redacted.
