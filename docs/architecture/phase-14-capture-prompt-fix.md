# Android capture prompt acceptance

This updates the Phase 14 prompt behavior. Android limits [background activity
starts](https://developer.android.com/guide/components/activities/background-starts).
A camera or another app taking a screenshot does not authorize Memento to take
over the screen.

* With Memento open, a successful full reconciliation presents the oldest
  available pending item and count, including outside Library. An active preview,
  selection or manual decision takes precedence. Decide later leaves the burst
  in Room. Library → Choose or a new capture can bring it back.
* With Memento behind another app, the process observer requests one-time
  WorkManager reconciliation after 1.2 seconds of quiet. On a successful scan
  Memento immediately requests a high-importance local notification.
  **Tap Review** to open Library and the expiration sheet. Android controls
  notification visibility, sound, heads-up display and timing.
* A dead process has no live observer. Periodic work (hourly request, battery
  permitting) or reopening the app can recover published items. After force-stop,
  reopen Memento. A denied notification permission or blocked Capture review
  channel leaves the queue in Library. Check Android app notification settings.
* Full image and video access and a successful baseline are required. Selected
  media and SAF remain manual. No storage or notification grant is bypassed.
  A folder label is a hint. Imports and previously invisible items modified
  since the last checkpoint can qualify. Existing identities, including items
  missed before the fix, are never automatically requeued. Use their manual
  expiration action.
* A known zero-byte publication stays out of the prompt count until its size
  changes. The queue uses provider metadata and does not verify playback.

## Reproduction and regression

Use a fresh, disposable API 35 AOSP emulator with synthetic media only. Include
a second virtual volume. Use the normal debug APK for MediaStore access. The
isolated verification APK removes gallery permissions by design.

For an automated check of steps 1 and 3, start the normal debug app, complete
the baseline, and install the media test APK without granting it gallery access.
Run the following from `apps/android` with the disposable emulator serial.
The script publishes a synthetic image, taps the system notification action,
checks the sheet, defers the decision and reopens it from Library.

```powershell
.\tests\capture-review.ps1 -Serial emulator-5580 -DisposableSyntheticOnly
```

1. Grant images, videos and notifications. Complete one full inventory and
   verify no prompt. Use the media test APK's PublishedCaptureTest with
   disposableFixture=true to produce a synthetic PNG.
2. Insert a synthetic DCIM/Camera PNG with IS_PENDING=1. Resume Memento and
   wait for its volume checkpoint to reach the insertion generation. Press Home,
   finish writing the PNG and publish with IS_PENDING=0. On 899cc3d a row
   inserted at generation 17 and published at 21 entered Room with its intake
   flag off. Verify one pending row on the fixed build. Repeat scans must
   preserve its identity and count.
3. Expand the notification shade. Verify one Capture review notification,
   importance 4, and tap the actual Review action. Verify the expiration
   question, oldest item and count even with the opening sequence incomplete.
   Save Tomorrow, check Timeline and keep the next item forever.
4. With Timeline open, take a system screenshot of the synthetic screen.
   Check the sheet without resuming the activity. During a generation change,
   two delayed retries are allowed. Continued instability must report incomplete
   coverage. Choose Decide later and verify the item remains pending.
5. Publish a synthetic Movies/ScreenRecordings MP4 and rapid images in the
   background. Verify one updated count. Restart the process, revoke and
   regrant access, then check the queue and saved decisions. Test a custom
   future date with reduced motion. Inspect accessibility labels and targets.
   Confirm the cleanup journal is empty throughout. Leave fixtures intact.

No schema change. Room 4 → 5 still clears legacy intake flags. Only a first
insert under the same provider version can use a generation newer than the
last successful full-access checkpoint. A known row's edits never qualify.
Publication can advance GENERATION_MODIFIED while GENERATION_ADDED remains
behind that checkpoint. Never combine results across interrupted snapshots.

## Verification record

Base `899cc3df0c207a7d86ec8fd897f50555b3194bcb`, Windows host, disposable
API 35 AOSP x86_64 emulator, 420 dpi, synthetic data. No physical phone.
From the repository root the following checks passed.

```powershell
pnpm contracts:validate
pnpm clients:check-drift
pnpm security:check
git diff --check
```

The following Gradle invocations passed. Save the verification APK separately
before the normal build because they share the same output path.

```powershell
Set-Location apps/android
$flags = @('--offline','--max-workers=1','-Dorg.gradle.jvmargs=-Xmx1230m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Dfile.encoding=UTF-8','-Pkotlin.incremental=false','-Pkotlin.compiler.execution.strategy=in-process')
.\gradlew.bat @flags -PisolatedVerification=true :app:assembleDebug :app:assembleDebugAndroidTest :data:assembleDebugAndroidTest :media:assembleDebugAndroidTest
.\gradlew.bat @flags testDebugUnitTest :tests:test assembleDebug assembleRelease lintDebug lintRelease --continue
```

28 JVM tests passed. R8 ran. Debug lint reported 34 warnings and one hint.
Release lint reported 19 warnings and one hint. The new deferred count has a
Compose autoboxing warning. The first combined build was canceled under memory
pressure. The empty-recording test failed against the prior compiled domain
and passed after rebuilding it.

With the five APKs installed, these checks passed. The verification notification
permission was granted for the four-test run, then revoked for the single test.
The normal app retained its separate permissions.

```powershell
$adb = "$HOME/AppData/Local/Android/Sdk/platform-tools/adb.exe"
$data = "com.memento.data.test/androidx.test.runner.AndroidJUnitRunner"
$app = "com.memento.app.verification.test/androidx.test.runner.AndroidJUnitRunner"
& $adb -s emulator-5580 shell am instrument -w -e retainFixture true -e class 'com.memento.data.RoomPersistenceIntegrationTest#captureBaselineBurstAndOfflineDecisionSurviveReopen,com.memento.data.RoomPersistenceIntegrationTest#expirationAssignmentKeepForeverAndDueRefreshPersistTransactionally,com.memento.data.RoomPersistenceIntegrationTest#unavailableGrantRetainsMappingAndDecisionUntilRegrant' $data
& $adb -s emulator-5580 shell pm grant com.memento.app.verification android.permission.POST_NOTIFICATIONS
& $adb -s emulator-5580 shell am instrument -w -e class com.memento.app.IsolatedReviewTest $app
& $adb -s emulator-5580 shell pm revoke com.memento.app.verification android.permission.POST_NOTIFICATIONS
& $adb -s emulator-5580 shell am instrument -w -e class 'com.memento.app.IsolatedReviewTest#offlineCaptureNotification' $app
.\tests\capture-review.ps1 -Serial emulator-5580 -DisposableSyntheticOnly
```

Three Room tests passed, including 4 → 5 and reopen. The four UI tests passed
after an initial input timeout under concurrent build load. They exercise custom
date/time with reduced motion, denial, notification intents and read-only review.
The denied notification rerun passed. The host script ran PublishedCaptureTest
and verified the real Review tap, pending question, deferral and manual reopen.

Manual observations on the emulator

* A pending camera-folder PNG crossed checkpoint 101, published at 105 and
  queued once. No alert was visible at nine seconds. The subsequent worker
  success produced notification 1401 at importance 4.
* Two system screenshots two seconds apart took the open sheet count from
  three to five after deferral. A generated one-second MP4 appeared as Screen
  recording. The emulator recorder crashed, so its own zero-byte output served
  only to verify exclusion from the sheet.
* Emulator restart preserved pending and decided rows. Revoking video access
  hid the sheet and regrant restored the same four pending entries. Tomorrow
  appeared in Timeline and Keep forever removed the item from intake.
  The cleanup journal stayed empty.
* After `adb -s emulator-5580 shell am kill com.memento.app`, pidof returned
  no process. Tapping Review on the five-item notification started a new
  process and opened the sheet for the oldest recording with five pending.
* Accessibility hierarchy inspection found the question, pending count, presets
  and action labels. Visible action targets were at least 126 pixels high
  (48 dp). TalkBack speech, OEM camera/recorder behavior, prolonged idle
  delivery and exact physical-device failure attribution remain unverified.
