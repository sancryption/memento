# Phase 7 Implementation Plan — Production Android Media Detection, Lifecycle Integration & Native UI

**Branch:** `feature/phase-7-android-detection` (created from verified Windows checkpoint `8fa84828e7053672b07eddd5eea889a1d3afc497`)
**Scope:** Native Android 13+ (API 33+) media observation, local persistence, device registration & sync integration, lifecycle/expiration UX, and owner-approved editorial Compose UI (**Balanced Synthesis / Synth**, Typography Option 4).
**Safety Boundary:** Read-only Cleanup Review only. No MediaStore trash/deletion requests, no `MANAGE_EXTERNAL_STORAGE`, no automatic cleanup, no personal media uploads. `FailClosedTrashAdapter` and all Phase 7 safety flags remain fail-closed.

## Environment & Clean-Checkout Verification (Completed)

- **Clean checkout (`git archive 8fa84828e7053672b07eddd5eea889a1d3afc497`):**
  - Local agent tools, private design assets, `.local-data/`, `secrets/`, and untracked `apps/web/next-env.d.ts` are **absent** from the public commit.
  - Zero external reference website names found under `docs/design/`.
  - `contracts:validate` passed (50 operations, 34 component refs, 17 lifecycle states, 28 transitions).
  - `clients:check-drift` passed (contract hash `b7af9677ccbfd136`).
  - `security:check` passed.
  - Standalone `DESIGN.md`, `design-tokens.json`, `motion-tokens.json`, 7 font `.ttf` files, 3 `OFL.txt` notices, and 22 Android scaffolding files are present in the clean commit.
- **Android tooling found on host:**
  - Temurin JDK `17.0.21.1` (`JAVA_HOME` configured) + Android Studio JBR `25.0.4.1`.
  - Android SDK at `%LOCALAPPDATA%\Android\Sdk` with `platforms/android-35`, `platforms/android-37.0`, `build-tools/35.0.0`, `build-tools/36.0.0`, `platform-tools` (`adb 1.0.41 / 37.0.3`), `emulator 37.3.10.0`, and `system-images/android-37.0/google_apis_playstore/x86_64`.
  - Existing AVD: `Medium_Phone_API_37.0`.
  - Local cached Gradle `8.11.1` under `%USERPROFILE%\.gradle\wrapper\dists\gradle-8.11.1-bin`.
  - Existing repository configuration: `minSdk = 33`, `compileSdk = 35`, `targetSdk = 35`, AGP `8.8.0`, Kotlin `2.1.0`, KSP `2.1.0-1.0.29`, Compose BOM `2025.01.00`, Room `2.6.1`, WorkManager `2.10.0`, Retrofit `2.11.0`, Coroutines `1.9.0`.
  - **Gap discovered:** `apps/android` contains `gradle/wrapper/gradle-wrapper.properties` but is missing `gradlew`, `gradlew.bat`, and `gradle-wrapper.jar` — must be generated from the cached Gradle 8.11.1 distribution.
  - **Backend compatibility gap discovered:** `services/sync/src/observations.ts` line 55 currently restricts `pushObservations` to `platform='WINDOWS'`. Android observation sync will document this exact blocker and propose/implement a minimal compatible update only after verifying no tests assert rejection of `ANDROID` observations.

## Milestones & Acceptance Gates

| Milestone | Scope | Verification Gate |
| --- | --- | --- |
| **A. Readiness** | Branch, clean-checkout check, environment & contract audit, skills review, plan | Completed |
| **B. Foundation** | Gradle wrapper, module deps, bundled OFL-1.1 fonts + licenses, Room schema v1, Compose theme (`Warm Paper` / `Quiet Obsidian`), motion tokens, navigation shell | `./gradlew :app:assembleDebug` + emulator launch |
| **C. Permissions & Detection** | API 33 vs 34+ permission state model, Photo Picker entry point, stable MediaStore identity, incremental discovery (`GENERATION_MODIFIED`/`DATE_MODIFIED`), multi-volume handling, `ContentObserver`, WorkManager reconciliation worker, thumbnail LRU cache | Unit tests + isolated emulator media discovery test |
| **D. Device, Auth & Lifecycle** | Pure Kotlin `ExpirationResolver` (UTC + IANA DST rules), `memento-device-signature-v1` signer, Android Keystore-wrapped credentials & Ed25519 key, Retrofit/OkHttp backend client, outbox/inbox `SyncCoordinator`, offline states, `capabilities: ["detection"]` | Shared vector test + lifecycle DST tests + offline/retry tests |
| **E. Approved Native UI** | 8-step `OpeningSequenceOverlay` + replaceable `BrandLogoMark`, Library (editorial serif hero, monumental collection index w/ touch-first inline thumb + hover support, inline hairline search, unboxed gallery, inverted `#000000` band), mutually-exclusive Preview sheet, Expiration sheet, Timeline & 7-col calendar, read-only Cleanup Review, Devices & Settings | Compose semantics & screenshot inspection |
| **F. Verification** | Unit tests, lint, Room schema/migration verification, Compose UI tests, emulator screenshot capture (Light, Dark, Opening, Library, Preview, Expiration, Timeline, Calendar, Cleanup Review, Devices, Settings, Permission states, Empty & Populated), contract & security checks | Fresh build/test outputs + real screenshots |
| **G. Owner Review** | Final Phase 7 report, limitations, launch instructions, Git status (no commit/push) | Owner visual & technical review |

## Mandatory Safety & Design Invariants

- `domain` has zero Android, Compose, Room, MediaStore, or WorkManager dependencies.
- `FailClosedTrashAdapter` remains active; no `MediaStore.createTrashRequest` or `createDeleteRequest` calls anywhere in Phase 7.
- `VAULT_ENABLED`, `REMOTE_CLEANUP_COMMANDS_ENABLED`, `EXPERIMENTAL_HEURISTICS_ENABLED`, and `ANDROID_CLEANUP_ENABLED` remain `false`.
- Release build forbids cleartext traffic; debug-only `network_security_config.xml` permits `10.0.2.2`, `127.0.0.1`, and `localhost` for local dev backend testing only.
- Fonts (`DM Serif Display`, `Instrument Sans`, `IBM Plex Mono`) bundled locally with `OFL.txt` notices; zero runtime CDN requests.
- `inkMuted` (`#7C7876` on `#F7F5F3`, ~4.02:1) is reserved strictly for decorative/placeholder/large elements; small essential metadata uses `inkSecondary` (`#5C5857`, ~6.46:1) in Light and `#B8B4B1` in Dark for WCAG 2.2 AA (`≥ 4.5:1`).
- Touch targets `≥ 48×48dp` throughout Android UI; TalkBack semantics and `ValueAnimator.areAnimatorsEnabled()` reduced motion honored.
- Private design references, mockups, local agent tools, credentials, and personal media stay local-only.
