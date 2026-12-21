# AGENTS.md — `apps/windows`

- Target framework: **.NET 10 LTS**, C#, WPF, CommunityToolkit.Mvvm, EF Core + SQLite, MSIX.
- `Memento.Core` MUST remain platform-independent (no WPF, EF Core, filesystem APIs, or Windows SDK references).
- Destructive operations (`ITrashAdapter`, `IRestoreAdapter`, permanent delete) MUST fail closed until fully implemented with identity, locator, version, permission, stability, and protection revalidation.
- Private Ed25519 device keys and refresh tokens belong ONLY in Windows Credential Manager.
- Do not implement real filesystem watching, trash, restore, permanent delete, or startup registration before the foundation gate and applicable product phase are authorized.
