# Privacy Model

- **Local-only by default:** Media bytes and local thumbnails never leave the originating device unless the user explicitly enables the optional encrypted vault.
- **Encrypted metadata:** Sensitive fields such as full paths and filenames are application-encrypted with per-account keys where practical.
- **Privacy-safe notifications:** Generic counts by default; no sensitive filenames or paths.
- **Log redaction:** Logs redact authorization headers, device signatures, filenames, paths, URIs, tokens, and vault metadata.
- **Account export & deletion:** Export produces an archive of metadata/events/rules/devices/vault manifest (no local-only file bytes). Account deletion revokes sessions/devices, schedules metadata purge after a 30-day grace period, schedules vault ciphertext deletion, and informs the user that local files remain on devices until separately removed.
