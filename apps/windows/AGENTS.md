# AGENTS.md — `apps/windows`

- Target framework: **.NET 10 LTS**, C#, WPF, CommunityToolkit.Mvvm, EF Core + SQLite, MSIX.
- `Memento.Core` MUST remain platform-independent (no WPF, EF Core, filesystem APIs, or Windows SDK references).
- Destructive operations (`ITrashAdapter`, `IRestoreAdapter`, permanent delete) MUST fail closed until fully implemented with identity, locator, version, permission, stability, and protection revalidation.
- Private Ed25519 device keys and refresh tokens belong ONLY in Windows Credential Manager.
- **Current status (25 December 2026):** Native Windows UI (`Memento.App`) is owner-approved and uses Memento's standalone Synth design system (`docs/design/DESIGN.md`, `Warm Paper` / `Quiet Obsidian` themes, bundled OFL-1.1 `DM Serif Display`, `Instrument Sans`, and `IBM Plex Mono`, replaceable `64×64` `BrandLogoMark`, editorial opening sequence, and animated collection index hover). Combined Windows Release suite passes **61/61**. **Native cleanup remains disabled and fail-closed**, `PhaseFourClient` advertises `["detection"]` only, and Phase 7 has not started.
