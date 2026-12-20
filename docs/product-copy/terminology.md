# Product Copy & Required Terminology

Use exact, truthful terminology across web, Windows, and Android:

- **Expiration intent** — User's chosen lifetime; does **not** delete automatically.
- **Eligible for cleanup** / **Ready for review** — Item whose `expires_at` has passed and awaits user review.
- **Waiting for platform approval** — Android 13+ state while waiting for system MediaStore trash confirmation.
- **On device** / **Device offline** / **Missing on device** / **Local operation pending** — Truthful web control-plane status labels for local-only media.
- **Move to recoverable trash** — Primary cleanup confirmation action (`MOVE_TO_RECOVERABLE_TRASH`). Must display item count, total size, and recoverability note.
- **Permanent deletion** — Separate explicit destructive action requiring recent authentication; never an expiration side effect.
- **Background work is approximate** — Android copy must never promise exact-second cleanup or instant popups after every screenshot.
