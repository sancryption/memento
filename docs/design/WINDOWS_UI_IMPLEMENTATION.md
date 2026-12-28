# Memento — Native Windows UI Implementation Guide (Phase 6)

**Status:** **Owner approved** (visual design, opening animation, typography, themes, and collection index hover interaction)  
**Design Specification:** [DESIGN.md](./DESIGN.md) (**Balanced Synthesis (`Synth`)**, Typography Option 4)  
**Machine-Readable Tokens:** [design-tokens.json](./design-tokens.json) · [motion-tokens.json](./motion-tokens.json)  
**Safety Status:** **Windows native cleanup execution remains strictly disabled / fail-closed** (`FEATURE_REMOTE_CLEANUP_COMMANDS_ENABLED=false`, `PhaseFourClient` advertises `["detection"]` only, no `WINDOWS_CLEANUP_V1`).
**Latest Verification (25 December 2026):** Windows Release build **0 errors** (43 warnings); combined Windows regression suite **61 passed, 0 failed, 0 skipped** (including 5/5 isolated reruns of `PreviewLightboxStartsCollapsedAndClosesOnButtonAndEscape` after isolating test `MainWindow` initialization from the host SQLite store). **Phase 7 has not started.**

## Architecture Overview

`apps/windows/Memento.App` is a native **.NET 10 LTS WPF** application using `CommunityToolkit.Mvvm` 8.4.0 with strict separation of concerns:

| Layer | Directory | Responsibility |
| --- | --- | --- |
| Design Tokens & Themes | `Resources/` | `Tokens.xaml`, `ThemeLight.xaml` (**Warm Paper**), `ThemeDark.xaml` (**Quiet Obsidian**), `Typography.xaml`, `Icons.xaml`, `Styles.xaml` |
| Bundled OFL-1.1 Fonts | `Assets/Fonts/` | Local `.ttf` files + `OFL.txt` for `DM Serif Display`, `Instrument Sans`, and `IBM Plex Mono` (zero runtime CDN requests) |
| Brand & Opening Sequence | `Controls/Brand/` | Isolated `BrandLogoMark` (`64×64` replaceable temporary artwork) and `OpeningSequenceOverlay` (exact 8-step choreography) |
| Reusable Controls | `Controls/` | `MediaPreviewLightbox`, `AccountDrawer` |
| Presentation Models | `Models/` | `AppDestination`, `LibraryCollectionFilter`, `LibrarySortMode`, `ReviewSubTab`, `SettingsSubTab`, `LifecyclePresentationHelper` |
| Services | `Services/` | `MotionTokens` (CSS-exact `CubicBezierEase`), `ThemeService` (runtime Light/Dark/System + reduced motion + high contrast), `ThumbnailCacheService` (bounded LRU async decode), `LocalApiService`, `Converters` |
| ViewModels | `ViewModels/` | `MainViewModel`, `LibraryViewModel`, `TimelineViewModel`, `CleanupReviewViewModel`, `DevicesViewModel`, `SettingsViewModel`, `MediaItemViewModel` |
| Screens | `Views/` | `LibraryView`, `TimelineView`, `CleanupReviewView`, `DevicesView`, `SettingsView` |

## Local Font Licensing

All three approved font families are bundled locally as WPF embedded resources with their `OFL.txt` notices copied to output:

- **DM Serif Display** (`400` Regular & Italic) — SIL Open Font License 1.1
- **Instrument Sans** (`400`, `500`, `600`) — SIL Open Font License 1.1
- **IBM Plex Mono** (`400`, `500`, tabular numerals via `Typography.NumeralAlignment="Tabular"`) — SIL Open Font License 1.1

## Contrast & Accessibility Notes

- Light-theme `InkMutedBrush` (`#7C7876` on `#F7F5F3`, ~4.02:1) is reserved strictly for decorative/placeholder/large elements.
- Small essential metadata uses `InkMetadataBrush`, mapped to approved `inkSecondary` (`#5C5857`, ~6.46:1) in Light mode and `#B8B4B1` in Dark mode to satisfy WCAG 2.2 AA (`≥ 4.5:1`).
- Password inputs allow paste (`PasswordBox`) per WCAG 3.3.8.
- Destructive/permanent-delete confirmation defaults keyboard focus to **Cancel** (`IsDefault="True"` and `IsCancel="True"`).
- Reduced motion honors both Windows `SystemParameters.ClientAreaAnimation` and the in-app override in Settings → Accessibility.

## Replacing the Temporary Logo Later

The current monochrome aperture/frame mark in `apps/windows/Memento.App/Controls/Brand/BrandLogoMark.xaml` is a **temporary placeholder**. To replace it without modifying the opening choreography, layout, or application shell:

1. Open `apps/windows/Memento.App/Controls/Brand/BrandLogoMark.xaml`.
2. Replace the shapes inside `<Canvas x:Name="ArtworkCanvas" Width="64" Height="64">` using the `64×64` coordinate space.
3. Use `{DynamicResource InkBrush}` for `Stroke` or `Fill` so both **Warm Paper** and **Quiet Obsidian** adapt automatically.
4. Tag shapes to control animation discovery:
   - `Tag="primary"` — animated in step 1 (`0ms`, `1100ms`, `editorial`).
   - `Tag="secondary"` — animated in step 2 (`380ms`, `900ms`, `editorial`).
   - `Tag="fill"` — faded in cleanly at `820ms` (`500ms`, `editorial`).
5. Rebuild with `dotnet build apps/windows/Memento.sln -c Release`.

## Owner Launch Instructions

### Prerequisites
- Windows 11 (x64)
- .NET 10 SDK (or the repository-local SDK at `.local-data\toolchain\dotnet\dotnet.exe`)
- Docker is **not** required to inspect the native Windows UI, local media observation, opening animation, theme switching, and read-only safety gates. (Docker/PostgreSQL + Fastify API are only required when testing live backend sign-in, sync, and remote review batch retrieval.)

### Launch from PowerShell (from `C:\MEMENTO`)

```powershell
# Run the built native Windows application directly
Start-Process "C:\MEMENTO\apps\windows\Memento.App\bin\Release\net10.0-windows\Memento.App.exe"
```

Optional flag to bypass the opening animation during automated runs:

```powershell
Start-Process "C:\MEMENTO\apps\windows\Memento.App\bin\Release\net10.0-windows\Memento.App.exe" -ArgumentList "--skip-intro"
```

### Everyday Inspection Tips
- **Skip / Replay Opening:** Press `Skip` or `Esc` during the opening sequence. Replay anytime from **Settings → General → Replay opening sequence now**.
- **Switch Themes:** Click `Dark` / `Light` in the top-right header, or visit **Settings → Appearance**.
- **Observe Local Folders:** Open **Devices → Add folder** and pick a disposable test folder (never use personal directories for destructive testing).
- **Close:** Close the main window. If the background detection agent was started, click **Stop agent** in **Devices** or use the tray icon → **Exit detection**.
