# Phase 19 product review

Base `316f531ef78550e2e49961e872334bf4fe6898d4` on `feature/phase-19-complete-product-experience`. The review covers the Android and Web changes on that base.

## Scope

- Android uses the fresh capture ID for the foreground prompt and single-item notification. Opening a batch leads to Review. Item choices still pass the selected record and lifecycle version to the repository. An existing pending queue alone cannot start the next sheet. The floating overlay and its inline choices remain in place.
- Review exposes pending captures separately from expired items. Decide later dismisses the choice without changing the item. Timeline uses decision dates and the displayed month. The local Library shows size and decision status. Settings uses one accessibility target per switch. Devices distinguishes registration, local-only operation and pending or failed sync.
- Web shows synced metadata, query freshness and availability. It disables Keep Forever and revocation while offline. Security shows an empty session list explicitly. The appearance controls and Timeline support keyboard navigation. The unused thumbnail toggle was removed because there are no local previews on Web.
- No Windows, backend, contract, migration, deployment or storage changes. No new cleanup capability. The static defaults in `.env.example` and `infra/docker/docker-compose.yml` keep vault, remote cleanup commands, browser push and experimental heuristics false. Android also keeps cleanup disabled in `MementoFeatureFlags.kt`.

## Reproduction

From the checkout root in PowerShell, using the local pnpm store and installed Edge:

```powershell
pnpm install --offline --frozen-lockfile
pnpm contracts:validate
pnpm clients:check-drift
pnpm security:check
pnpm format:check
pnpm exec prettier --check apps/web/app/security/page.tsx apps/web/components/metadata.tsx apps/web/components/opening-overlay.tsx apps/web/components/session.tsx apps/web/components/settings-view.tsx apps/web/components/ui-preferences.tsx apps/web/tests/e2e/smoke.spec.ts docs/architecture/phase-19-product-review.md
pnpm --filter @memento/web lint
pnpm --filter @memento/web typecheck
pnpm --filter @memento/web test
pnpm --filter @memento/web build
$env:PLAYWRIGHT_LOCAL_PORT='3199'
$env:PLAYWRIGHT_CHANNEL='msedge'
pnpm --filter @memento/web test:e2e smoke.spec.ts intro-theme.spec.ts --workers=1
pnpm --workspace-concurrency=1 --filter "./services/*" build
```

The PostgreSQL journey requires the [Phase 9 disposable database](phase-9-web-product-plan.md). Use only an empty loopback PostgreSQL 17 test database named `memento_web_test` for both `DATABASE_URL` and `TEST_WEB_DATABASE_URL`.

```powershell
pnpm --filter @memento/database exec prisma migrate deploy --schema prisma/schema.prisma
pnpm --filter @memento/web test:e2e --workers=1
git diff --check
```

Android commands from `apps/android` on the synthetic emulator. The verification build removes gallery permissions. Each Room stage is a separate instrumentation launch using the same random fixture identifier.

```powershell
$env:ANDROID_HOME="$env:LOCALAPPDATA/Android/Sdk"
.\gradlew.bat --offline --max-workers=2 assembleDebug testDebugUnitTest assembleRelease lintDebug --continue
.\gradlew.bat --offline --max-workers=1 -PisolatedVerification=true :app:assembleDebug :app:assembleDebugAndroidTest :data:assembleDebugAndroidTest
$adb="$env:ANDROID_HOME/platform-tools/adb.exe"
& $adb -s emulator-5584 install -r data/build/outputs/apk/androidTest/debug/data-debug-androidTest.apk
& $adb -s emulator-5584 install -r app/build/outputs/apk/debug/app-debug.apk
& $adb -s emulator-5584 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
$run=[guid]::NewGuid().ToString()
$runner='com.memento.data.test/androidx.test.runner.AndroidJUnitRunner'
& $adb -s emulator-5584 shell am instrument -w -e captureRun $run -e retainFixture true -e class 'com.memento.data.RoomPersistenceIntegrationTest#captureBaselineBurstAndOfflineDecisionSurviveReopen' $runner
& $adb -s emulator-5584 shell am instrument -w -e captureRun $run -e class 'com.memento.data.RoomPersistenceIntegrationTest#captureDecisionSurvivesProcessRestart' $runner
& $adb -s emulator-5584 shell am instrument -w -e class 'com.memento.app.IsolatedReviewTest,com.memento.app.MementoSmokeTest,com.memento.app.FloatingCaptureTest#requiresFreshHeadAndExplicitOptInWithoutFixtureMetadata' com.memento.app.verification.test/androidx.test.runner.AndroidJUnitRunner
```

## Review limits

The isolated APK cannot establish physical OEM capture delivery or overlay timing. Manual TalkBack traversal and real-device coverage remain open. Browser tests include keyboard, offline, stale session, desktop zoom, mobile widths, theme switching and reduced motion. The layout-shift measurement spans navigation and deliberate zoom changes and is not a production performance score.

## Changed files

- `apps/android/app/src/androidTest/kotlin/com/memento/app/IsolatedReviewTest.kt`
- `apps/android/app/src/androidTest/kotlin/com/memento/app/MementoSmokeTest.kt`
- `apps/android/app/src/main/kotlin/com/memento/app/CaptureNotifications.kt`
- `apps/android/app/src/main/kotlin/com/memento/app/MainActivity.kt`
- `apps/android/app/src/main/kotlin/com/memento/app/MementoApplication.kt`
- `apps/android/app/src/main/kotlin/com/memento/app/ui/brand/OpeningSequenceOverlay.kt`
- `apps/android/app/src/main/kotlin/com/memento/app/ui/components/ExpirationSheet.kt`
- `apps/android/app/src/main/kotlin/com/memento/app/ui/components/PresentationFormatters.kt`
- `apps/android/app/src/main/kotlin/com/memento/app/ui/screens/CleanupReviewScreen.kt`
- `apps/android/app/src/main/kotlin/com/memento/app/ui/screens/DevicesScreen.kt`
- `apps/android/app/src/main/kotlin/com/memento/app/ui/screens/LibraryScreen.kt`
- `apps/android/app/src/main/kotlin/com/memento/app/ui/screens/SettingsScreen.kt`
- `apps/android/app/src/main/kotlin/com/memento/app/ui/screens/TimelineScreen.kt`
- `apps/android/app/src/main/kotlin/com/memento/app/ui/state/MementoViewModel.kt`
- `apps/android/data/src/androidTest/kotlin/com/memento/data/RoomPersistenceIntegrationTest.kt`
- `apps/web/app/security/page.tsx`
- `apps/web/components/metadata.tsx`
- `apps/web/components/opening-overlay.tsx`
- `apps/web/components/session.tsx`
- `apps/web/components/settings-view.tsx`
- `apps/web/components/ui-preferences.tsx`
- `apps/web/tests/e2e/smoke.spec.ts`
- `docs/architecture/phase-19-product-review.md`

## Results and handoff

Publication verification reproduced the Android builds, 17 JVM tests, lint with zero errors and 22 warnings, both emulator Room stages, and seven emulator UI checks. The synthetic cleanup journal was empty across restart. No media cleanup, trash, restore, or deletion was invoked during verification.

- Android debug and unsigned release assembly, JVM tests (17 passed) and lint (0 errors, 22 warnings) passed. A misplaced preview callback failed the initial compile and was removed. Final instrumentation used the updated tests after the standard build.
- The first emulator attempt ended in an Android system crash. After recovery the restart fixture initially used a new Room owner and could not see the scoped queue. The corrected test uses the production database opener with a per-run test identity. Both Room stages passed. The original decision remained pending sync, the second capture stayed pending and the journal was empty before and after restart. Synthetic fixture data was retained in the emulator test package.
- Seven Android UI checks passed, including exact pending selection, custom scheduling, 48dp action checks, notification handling, denied discovery, both themes at double font scale, tab navigation, recreation, Back, replay and floating prompt admission. Replay initially failed when tapped at the scroll boundary. The passing test scrolls the following section into view first. Inspect edge-of-viewport reachability manually. The floating test respects the existing system overlay permission.
- Web lint, typecheck, five unit tests, production build and nine Playwright journeys passed. The first full Playwright run failed to load unbuilt service packages. After building the local packages and migrating a temporary loopback PostgreSQL 17 container, the full suite passed. The container was stopped. The publication rerun also passed all nine journeys after applying all 11 migrations to a fresh loopback PostgreSQL 17 database. Across the zoom journey, the targeted and full reruns measured 0 at 320 px, 0 to 0.044 at 375 px, and 0.093 to 1.495 at 1280 px. Review the desktop transition manually.
- Contracts, generated-client drift, security, changed Web file formatting and whitespace checks passed. Repository-wide formatting reported drift in 150 unchanged files. No broad reformat was performed.
- Codex and Antigravity still need to review physical capture delivery, TalkBack, manual screen and focus coverage and the desktop zoom transition.
