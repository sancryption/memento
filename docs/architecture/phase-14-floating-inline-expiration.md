# Phase 14 · Inline floating expiration

Owner-requested refinement of the approved floating card. Branch:
`feature/phase-14-floating-inline-expiration`, created from the current
`feature/phase-14-mobile-immediate-prompt` checkout, including its uncommitted
floating-prompt implementation. Existing branches and history are preserved.
No commit, push, or merge is part of this task.

## Behavior and boundaries

1 hour, 3 hours, Tonight, Tomorrow, 7 days, 30 days, Custom, and Keep forever
commit directly from the overlay.
The existing Room repository and expiration resolver write the versioned
metadata decision and durable outbox event transactionally. The card closes
immediately after one successful commit, regardless of queue size. Other captures
remain pending in Library and the existing review notification refreshes separately
when permitted. Preset actions do not launch MainActivity. The heading/question
retain their existing explicit full-review navigation.

Custom uses a second state inside the same overlay: native date/time spinners,
the decision timezone, Save, and Cancel. No secondary Activity or picker window
is used. The existing resolver rejects past dates, dates beyond its allowed
window, and nonexistent local times. Cancel restores the choices without saving.
Decide later dismisses the card without mutating or reordering the pending queue.

The existing colors, action layout, drag/dismiss behavior, accessibility timeout
(15 seconds by default), and absence of window animations remain. The custom
state scrolls within a height cap; it does not extend beyond the screen.

The observer creates a MediaStore identity token and a candidate item UUID.
Reconciliation retains the stored UUID for a known identity and publishes the
inserted UUID for each fresh capture. A new card binds to one unambiguous
fresh UUID. A batch without a unique trigger goes to review. Later arrivals
can update the count but cannot redirect a visible card. Only the review
list uses oldest-first ordering.

The decision coordinator reads the bound UUID directly and rechecks ownership,
pending eligibility, identity, expected lifecycle version, and device revocation inside the same Room
transaction as the repository mutation. Production authorization also rechecks
the active library, foreground state, media permission, opt-in, overlay access,
and screen availability. Duplicate taps are blocked while saving; stale or
replayed decisions cannot write another event. Offline decisions retain the
existing durable outbox behavior. Reconciliation rereads Room rather than
replaying its earlier queue snapshot; stale save completions cannot replace a
new head or reopen a dismissed window.

No contracts, schema, migration, cleanup adapters, or feature flags change.
`ANDROID_CLEANUP_ENABLED`, `REMOTE_CLEANUP_COMMANDS_ENABLED`, `VAULT_ENABLED`,
and `EXPERIMENTAL_HEURISTICS_ENABLED` remain false. No media operation is
invoked by choosing an expiration.

## Restricted publication verification, 30 December 2026

Use this procedure for publication. The earlier full-inventory procedures below
are historical and exceed the scope of this check. Do not run the normal app,
capture-review.ps1, or full discovery for this journey.

On the API 35 MementoPublication14 emulator, use a fresh secondary user with
no other media or accounts. The run below used emulator-5584, user 10. From
apps/android, build and install the gallery-free variant before the normal
build replaces the APKs in the same output directories.

```powershell
$flags = @('--offline','--max-workers=2','-Dorg.gradle.jvmargs=-Xmx1536m -XX:ActiveProcessorCount=3 -XX:+UseSerialGC -Dfile.encoding=UTF-8','-Pkotlin.incremental=false','-Pkotlin.compiler.execution.strategy=in-process','--console=plain')
.\gradlew.bat @flags -PisolatedVerification=true assembleDebugAndroidTest :app:assembleDebug
if ($LASTEXITCODE) { throw 'Assembly failed' }
$adb = "$HOME/AppData/Local/Android/Sdk/platform-tools/adb.exe"
function Invoke-RestrictedEmulator {
    if ((& $adb -s emulator-5584 emu avd name)[0].Trim() -ne 'MementoPublication14' -or
        (& $adb -s emulator-5584 shell am get-current-user).Trim() -ne '10') { throw 'Wrong target' }
    & $adb -s emulator-5584 @args
    if ($LASTEXITCODE) { throw 'ADB failed' }
}
$app = 'com.memento.app.verification'
$runner = "$app.test/androidx.test.runner.AndroidJUnitRunner"
Invoke-RestrictedEmulator install --user 10 -r app/build/outputs/apk/debug/app-debug.apk
Invoke-RestrictedEmulator install --user 10 -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
Invoke-RestrictedEmulator install --user 10 -r data/build/outputs/apk/androidTest/debug/data-debug-androidTest.apk
Invoke-RestrictedEmulator install --user 10 -r media/build/outputs/apk/androidTest/debug/media-debug-androidTest.apk
Invoke-RestrictedEmulator shell am instrument --user 10 -w -e retainFixture true -e class com.memento.data.RoomPersistenceIntegrationTest com.memento.data.test/androidx.test.runner.AndroidJUnitRunner
Invoke-RestrictedEmulator shell am instrument --user 10 -w -e disposableFixture true -e captureKind screenshot -e class com.memento.media.PublishedCaptureTest com.memento.media.test/androidx.test.runner.AndroidJUnitRunner
Invoke-RestrictedEmulator shell pm grant --user 10 $app android.permission.POST_NOTIFICATIONS
Invoke-RestrictedEmulator shell appops set --user 10 $app SYSTEM_ALERT_WINDOW deny
Invoke-RestrictedEmulator shell am instrument --user 10 -w -e unavailable true -e class 'com.memento.app.FloatingCaptureTest#unavailableWindowUsesNotificationFallback' $runner
Invoke-RestrictedEmulator shell am instrument --user 10 -w -e class com.memento.app.IsolatedReviewTest $runner
Invoke-RestrictedEmulator shell appops set --user 10 $app SYSTEM_ALERT_WINDOW allow
Invoke-RestrictedEmulator shell am instrument --user 10 -w -e class 'com.memento.app.FloatingCaptureTest#requiresFreshHeadAndExplicitOptInWithoutFixtureMetadata' $runner
Invoke-RestrictedEmulator shell am instrument --user 10 -w -e disposableFixture true -e class com.memento.app.FloatingInlineExpirationTest $runner
.\gradlew.bat @flags assembleRelease :app:minifyReleaseWithR8 testDebugUnitTest :tests:test assembleDebug assembleDebugAndroidTest lintDebug lintRelease --continue
```

Inspect each runner's JUnit summary. ADB exit status alone cannot establish a
pass. The publisher checks emulator, user, package, and absent gallery grants.
It verifies each insert URI against the collection, numeric ID and owner before
writing bytes. Only that URI is observed, updated and queried. The debug reader
uses the production metadata parser, with the exact row URI as query target.
The test supplies a checkpoint for its in-memory fixture set and passes the
repository's actual fresh IDs to the overlay. It defers a screenshot, then saves
one hour each for a camera image, recording, and another screenshot. Each save
must preserve the deferred item, increment the target version once, close the
window, and leave the journal empty. The denied-overlay notification check
uses separate synthetic metadata. These checks do not exercise full collection
discovery, WorkManager dispatch, or OEM background delivery. Leave fixtures intact.

Both restricted runs passed. The owner was `com.memento.app.verification` for
every row below. These IDs are evidence from user 10 only. Never reuse them as
inputs on another run.

| Run | Deferred screenshot | Scheduled camera | Scheduled recording | Scheduled screenshot |
| --- | --- | --- | --- | --- |
| Targeted | 1000000023 | 1000000025 | 1000000027 | 1000000028 |
| Full inline suite | 1000000029 | 1000000030 | 1000000031 | 1000000032 |

Room passed 15 tests, IsolatedReviewTest passed four, and the full inline suite
passed 14. The separate publisher, opt-in and denied-overlay fallback tests
passed. Custom also passed alone with `show_ime_with_hard_keyboard=0`.
The old test waited for IME insets that need never appear with a hardware
keyboard. An intermediate Espresso attempt timed out on dialog window focus.
The final test checks Compose focus, uses the attached native picker on the UI
thread and activates its confirmation button. The workers test APK excludes
only the Java 9 OSGi manifest duplicated by bcprov-jdk18on 1.79 and jspecify
1.0.0. No production packaging exclusions were added.

The aggregate debug, instrumentation, release, and lint build passed (607
tasks). Both lint variants had zero errors. The app reported 10 warnings and
one hint per variant. Gradle initially reused R8 output. This forced rerun
passed with 28 JVM tests, no failures or skips, and a fresh R8 execution.

```powershell
$flags[1] = '--max-workers=1'
.\gradlew.bat @flags testDebugUnitTest --rerun :tests:test --rerun :app:minifyReleaseWithR8 --rerun :app:assembleRelease
```

At the repository root, `pnpm contracts:validate`, `pnpm clients:check-drift`,
`pnpm security:check`, and `git diff --check` passed. The release APK is unsigned.

## Historical verification record before single-decision dismissal

Verification uses synthetic metadata and emulator fixtures only. The original
architecture PDF was not present in the checkout or attached files; this change
uses the existing approved resolver and repository behavior and introduces no
architecture decision. Applicable Android guidance, the phase handoff,
zero-cost architecture, service boundaries, and recorded lifecycle decisions
were inspected.

Initial checks:

- `pnpm contracts:validate`: passed (55 operations, 28 transitions).
- `pnpm clients:check-drift`: passed.
- `pnpm security:check`: passed.
- `RoomPersistenceIntegrationTest`: 15 tests passed, including capture burst,
  duplicate reconciliation, offline decision persistence/reopen, migrations,
  and ownership coverage.
- Initial debug/instrumentation assembly passed.
- The final debug/release/R8/JVM/lint pass completed successfully: 28 JVM
  tests, zero failures or skips; app lint reported zero errors, 10 warnings,
  and one hint. This pass includes the queue-generation guard and expanded tests.
- Real notification fallback passed with overlay access denied, with the
  emulator screen inactive, and with the screen awake but keyguard showing
  (`showing=true`, `mWakefulness=Awake`). The first denied-access attempt was interrupted
  by Android processing the AppOps change; it passed after the state settled.
- The first inline-window run passed seven of eight tests. Its accessibility
  test incorrectly sent the scroll action to the outer NumberPicker view.
  The corrected test uses its native
  [accessibility provider](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeProvider),
  and retains the state-change and target-size assertions.
- Initial release/R8 attempt failed because Windows held
  `minifyReleaseWithR8/classes.dex` open. This was an environment failure,
  not a passing release gate. The final retry passed with one Gradle worker;
  no shrinker or verification rule was disabled.

Build commands run from `apps/android` with the installed SDK and Gradle cache:

```powershell
.\gradlew.bat --offline --max-workers=1 '-Dorg.gradle.jvmargs=-Xmx1600m -XX:ActiveProcessorCount=3 -XX:+UseSerialGC -Dfile.encoding=UTF-8' '-Pkotlin.compiler.execution.strategy=in-process' :app:assembleDebug :app:assembleDebugAndroidTest assembleRelease testDebugUnitTest :tests:test lintDebug
```

The isolated window suite is `com.memento.app.FloatingInlineExpirationTest`.
`FloatingCaptureTest#unavailableWindowUsesNotificationFallback` requires the
explicit `unavailable=true` instrumentation argument and an actual unavailable
window state (denied overlay access or locked/inactive screen), with notification
permission granted. It checks the real notification manager.

Final build log: `.local-data/inline-final-build.log` (successful, 474 tasks).
The unsigned release APK is `apps/android/app/build/outputs/apk/release/app-release-unsigned.apk`.

The final `FloatingInlineExpirationTest` run passed all 10 tests (27.429 seconds),
including native accessibility scrolling, Custom future/past validation and
cancellation, all presets, Keep forever, Decide later, queue counts/order,
empty-queue dismissal, rapid arrivals, duplicate taps, stale versions, changed
identity, missing/protected captures, revoked devices, foreign-account rows,
timeout, and in-flight save/dismissal races. Every case asserts no Activity
navigation and an empty cleanup journal. The separate fresh-head/explicit-opt-in
admission test also passed.

Full background journey on API 35, `MementoPrompt35`, emulator-5580, fresh user
10 (`InlineSynthetic`): enable the existing floating prompt and Reduce motion
settings, grant photo/video/notification access, finish the empty baseline, and
leave the app for the launcher. Publish one synthetic 8 × 8 PNG with the existing
media fixture test. `FloatingWindowTest` found the real card and tapped Tonight.
The focused window remained the launcher; MainActivity did not open. A separate
app instrumentation run restarted the process and verified one indexed row,
one schedule, zero pending captures, and an empty cleanup journal.

```powershell
# Prefix each command with the installed adb path and -s emulator-5580.
adb shell am instrument --user 10 -w -e class com.memento.app.FloatingInlineExpirationTest com.memento.app.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument --user 10 -w -e class 'com.memento.app.FloatingCaptureTest#requiresFreshHeadAndExplicitOptInWithoutFixtureMetadata' com.memento.app.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument --user 10 -w -e unavailable true -e class 'com.memento.app.FloatingCaptureTest#unavailableWindowUsesNotificationFallback' com.memento.app.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument --user 10 -w -e class com.memento.data.RoomPersistenceIntegrationTest com.memento.data.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument --user 10 -w -e disposableFixture true -e captureKind screenshot -e captureCount 1 -e class com.memento.media.PublishedCaptureTest com.memento.media.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument --user 10 -w -e isolatedProfile true -e pending 1 -e tap Tonight -e class com.memento.media.FloatingWindowTest com.memento.media.test/androidx.test.runner.AndroidJUnitRunner
adb shell dumpsys window
adb shell am instrument --user 10 -w -e disposableFixture true -e rows 1 -e pending 0 -e scheduled 1 -e class 'com.memento.app.CaptureCheckpointTest#syntheticQueueSurvivesRestart' com.memento.app.test/androidx.test.runner.AndroidJUnitRunner
```

Contracts validation, client drift, security defaults, and `git diff --check`
passed again after implementation. Final integration review found no remaining
blocker. Implementation and emulator verification are complete. No trash,
restore, or delete operation ran; no production media or account was used.
TalkBack speech/traversal, Android 13 device behavior, and OEM-specific overlay,
background, and lock behavior require separate device retesting before rollout.
The release APK was built/minified, not installed on a physical device or
published. Handoff: owner/Antigravity can retest the unchanged card and new Custom
state on an isolated physical-device profile. No commit, push, or merge was made.

## Files in this refinement

| Path | Purpose |
| --- | --- |
| `apps/android/app/src/main/kotlin/com/memento/app/FloatingCapturePrompt.kt` | Inline actions, Custom state, save-in-progress guard, single-decision dismissal, stale-completion guard. |
| `apps/android/app/src/main/kotlin/com/memento/app/FloatingCaptureDecisions.kt` | Atomic scoped pending/version/identity/revocation checks and existing repository calls. |
| `apps/android/app/src/main/kotlin/com/memento/app/MementoApplication.kt` | Production authorization, durable sync scheduling, authoritative queue refresh, library and generation guards. |
| `apps/android/app/src/main/res/layout/floating_custom_expiration.xml` | Native inline date and time spinners. |
| `apps/android/app/src/main/res/values/floating_picker.xml` | Native light/dark picker themes matching the existing palette. |
| `apps/android/app/src/androidTest/kotlin/com/memento/app/FloatingInlineExpirationTest.kt` | Synthetic Room plus actual overlay integration tests. |
| `apps/android/app/src/androidTest/kotlin/com/memento/app/FloatingCaptureTest.kt` | Real unavailable-window notification fallback assertion. |
| `docs/architecture/phase-14-floating-inline-expiration.md` | Scope, behavior, verification, limitations, and handoff. |

Other pre-existing uncommitted files were retained. No shared contracts or
database migrations changed. A separate read-only integration review checked
the save path and subsequent race fixes; it found no remaining blocker.
