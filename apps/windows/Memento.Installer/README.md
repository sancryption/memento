# Memento.Installer (MSIX Packaging Boundary)

This directory holds the MSIX packaging manifest and configuration boundary for Memento Windows 11 builds (`WIN-001` / Phase 6 / Phase 12).

- Code signing certificates and store identities must be supplied externally via CI secrets; never commit `.pfx` or signing keys to Git.
- Packaging validation runs in `.github/workflows/windows.yml` when running on a Windows runner with the .NET 10 SDK and Windows App SDK / MSIX tooling.
