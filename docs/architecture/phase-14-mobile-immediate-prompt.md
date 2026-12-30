# Phase 14 mobile immediate prompt

This emulator run extends the existing [immediate expiration work](phase-14-immediate-expiration-experience.md)
on merged base `899cc3d`. Earlier physical results belong to earlier builds.
No phone was used for this run.

## Delivery

- Application ContentObserver sends the leading change without a debounce.
  It can continue after an Activity stops. Android can freeze or kill its process.
- WorkManager watches external image and video descendants independently.
  It requests 500 ms update batching and a 1 s maximum batching interval.
  These requests cannot guarantee dispatch times. The one-shot job runs the
  incremental scan before rearming. API 35 job starts also signal a scan.
- The two paths serialize incremental scans. They use permitted, published,
  non-trashed MediaStore rows, never a callback URI as authority. Resume and
  hourly best-effort inventories cover rearm gaps and missing rows. Reopen after
  force-stop. Provider version changes or generation rollback require a silent
  baseline. Interrupted snapshots cannot advance their checkpoint. A first
  publication can cross a checkpoint while pending. Only the modified generation
  of a previously unseen identity can qualify it in that case.
- A continuous foreground service would keep the process active and cost battery.
  No measured service advantage or suitable ongoing user-started task justified
  adding one. No overlay, accessibility service, full-screen intent or unsolicited
  activity launch. The notification and action use the same immutable activity intent.
- Full image and video access enables prompts. Existing preview, selection and
  manual editing take priority. The foreground sheet uses the saved decision zone,
  local thumbnail privacy setting and oldest available pending row. Presets and
  Keep forever commit immediately. Custom previews before saving. Decide later
  retains the burst in Library. Manual refresh requests a real inventory.
- Background requests high importance on Capture review, updating ID 1401.
  Titles are “New capture - Set expiration” and “N new captures - Review”.
  Both use “Set expiration”. Duplicate scans suppress repeat submission.
  Android and the user control actual interruptions. Denial leaves Room intact.
  Expiration is review eligibility only. No schema or shared contract change.

## Emulator evidence

Fresh English AOSP API 35 x86_64, 1080 × 2340, 440 dpi, software graphics.
Synthetic PNG and blue MP4 from a separate UID without gallery access.
Debug elapsedRealtime milliseconds from publication update return. Detection
is the stable scan result, insertion is transaction return and alert submission
is notify return. These are single observations on a small library. Timings
precede the final permission-status copy correction.

| Case | Publish → detect | Detect → insert | Insert → submit | Total |
| --- | ---: | ---: | ---: | ---: |
| Foreground screenshot | 156 | 13 | — | 575 to sheet composition |
| Background camera | 669 | 8 | 102 | 779 |
| Recording updating alert | 890 | 42 | 196 | 1128 |
| Five screenshots, from last | 762 | 53 | 131 | 946 |
| Camera after process death | 1890 | 23 | 42 | 1955 |
| Recording with alerts denied | 549 | 9 | — | 581 to denial check |

Five publications spanned 441 ms. The single alert changed from one to two to
seven. System UI exposed the action. Device uptime before and after input tap
was 540.69–541.27 s. Sheet composition at 543.242 s gives about 1.97–2.55 s
from tap, including System UI dispatch. Intent handling to composition took
1077 ms. UI Automator confirmed the sheet and order. No measurement of first
paint, banner onset, sustained idle delivery or physical capture shortcuts.

The initial fixture produced one row and zero pending. Saved 7 days on the
foreground screenshot, Tomorrow on the camera image, Keep forever on the
recording and a custom schedule on a screenshot. Decide later and Choose
preserved the queue. After Home and `am kill com.memento.app`, the previous
PID disappeared and a camera fixture started a new process. Room confirmed
10 rows, five pending and three schedules. Revoking and restoring gallery
access hid and restored the queue. With POST_NOTIFICATIONS revoked, another
recording produced no system alert. Room confirmed 11 rows, six pending and
three schedules. Both restart checks found an empty cleanup journal.

The first revocation run also showed a contradictory "Media index up to date"
banner. After correcting it and reinstalling, the banner and permission panel
both reported "Media access not granted". Regrant restored six pending,
Timeline showed three scheduled, and the final 11/6/3 restart check passed.
The emulator was then shut down with its synthetic fixtures retained.

## Verification commands

Passed contracts, drift, security, whitespace, debug and release builds,
R8, JVM (28 tests), Room (15), isolated Compose and notification (4),
all four process stages, selected grant transitions, publisher and burst
journeys. Debug lint reported 34 warnings and one hint. Release lint reported
19 warnings and one hint. Neither reported errors. The release APK is unsigned.
The notification test dispatched the pending intent twice. The real shade
tap was tested on a burst. TalkBack speech, OEM power management and API 33
and 34 device behavior still need separate acceptance.

From the repository root, then the Android directory. Copy the isolated APKs
before rebuilding because the normal variant uses the same output paths.

```powershell
pnpm contracts:validate
pnpm clients:check-drift
pnpm security:check
git diff --check
$env:GRADLE_OPTS='-Dorg.gradle.workers.max=2 "-Dorg.gradle.jvmargs=-Xmx1536m -XX:ActiveProcessorCount=3 -XX:+UseSerialGC -Dfile.encoding=UTF-8"'
pnpm android:build
pnpm android:test
pnpm android:lint
Set-Location apps/android
$flags = @('--offline','--max-workers=2','-Dorg.gradle.jvmargs=-Xmx1536m -XX:ActiveProcessorCount=3 -XX:+UseSerialGC -Dfile.encoding=UTF-8','-Pkotlin.compiler.execution.strategy=in-process','--console=plain')
./gradlew.bat @flags -PisolatedVerification=true :app:assembleDebug :app:assembleDebugAndroidTest :data:assembleDebugAndroidTest :media:assembleDebugAndroidTest
Copy-Item app/build/outputs/apk/debug/app-debug.apk build/prompt-iso.apk
Copy-Item app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk build/prompt-iso-test.apk
./gradlew.bat @flags :app:assembleDebug :app:assembleDebugAndroidTest :tests:test
./gradlew.bat @flags :app:assembleDebug :app:assembleDebugAndroidTest
./gradlew.bat @flags assembleDebug testDebugUnitTest :tests:test lintDebug --continue
./gradlew.bat @flags assembleRelease lintRelease --continue
```

Only use a fresh disposable emulator. Verify the AVD name, API and qemu property
before installing. The isolated variant has no gallery permissions. Grant it
POST_NOTIFICATIONS for the notification test. The normal app needs full photo,
video and notification permissions. Never grant gallery access to the publisher.

```powershell
$adb = "$HOME/AppData/Local/Android/Sdk/platform-tools/adb.exe"
function Invoke-PromptAdb { & $adb -s emulator-5586 @args }
if ((Invoke-PromptAdb emu avd name | Select-Object -First 1).Trim() -ne 'MementoPrompt35' -or
    (Invoke-PromptAdb shell getprop ro.kernel.qemu) -ne '1' -or
    (Invoke-PromptAdb shell getprop ro.build.version.sdk) -ne '35') { throw 'Wrong emulator' }
Invoke-PromptAdb shell settings put secure show_ime_with_hard_keyboard 1
if ((Invoke-PromptAdb emu avd name | Select-Object -First 1).Trim() -ne 'MementoPrompt35' -or (Invoke-PromptAdb shell getprop ro.kernel.qemu) -ne '1') { throw 'Wrong emulator' }; $dataRunner='com.memento.data.test/androidx.test.runner.AndroidJUnitRunner'; $appRunner='com.memento.app.verification.test/androidx.test.runner.AndroidJUnitRunner'
foreach ($apk in 'build/prompt-iso.apk','build/prompt-iso-test.apk','data/build/outputs/apk/androidTest/debug/data-debug-androidTest.apk','media/build/outputs/apk/androidTest/debug/media-debug-androidTest.apk') { Invoke-PromptAdb install -r $apk; if ($LASTEXITCODE) {throw $apk} }
Invoke-PromptAdb shell pm grant com.memento.app.verification android.permission.POST_NOTIFICATIONS
Invoke-PromptAdb shell am instrument -w -e class com.memento.app.IsolatedReviewTest $appRunner
Invoke-PromptAdb shell am instrument -w -e retainFixture true -e class com.memento.data.RoomPersistenceIntegrationTest $dataRunner
foreach ($stage in 'retain','restart','revoked','regrant') {
 if ($stage -eq 'revoked') { Invoke-PromptAdb shell am instrument -w -e class com.memento.data.SyntheticGrantControlTest -e fixtureAction revoke $dataRunner }
 Invoke-PromptAdb shell am instrument -w -e class com.memento.app.SelectedGrantRecoveryTest -e fixtureStage $stage $appRunner
}
$run=[guid]::NewGuid().ToString()
foreach ($stage in 'stage','queue','ack','verify') { Invoke-PromptAdb shell am instrument -w -e class com.memento.data.ProcessRecoveryTest -e recoveryRun $run -e stage $stage $dataRunner }
function Publish-Prompt([string]$kind) { Invoke-PromptAdb shell am instrument -w -e disposableFixture true -e captureKind $kind -e class com.memento.media.PublishedCaptureTest com.memento.media.test/androidx.test.runner.AndroidJUnitRunner }
function Start-Prompt { Invoke-PromptAdb shell am start -W -n com.memento.app/.MainActivity }
function Test-PromptRows($rows,$pending,$scheduled) { Invoke-PromptAdb shell am instrument -w -e class com.memento.app.CaptureCheckpointTest#syntheticQueueSurvivesRestart -e disposableFixture true -e rows $rows -e pending $pending -e scheduled $scheduled com.memento.app.test/androidx.test.runner.AndroidJUnitRunner }

# Install the normal app and matching tests. Publish the old image before first launch.
foreach ($apk in 'app/build/outputs/apk/debug/app-debug.apk','app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk') { Invoke-PromptAdb install -r $apk; if ($LASTEXITCODE) {throw $apk} }
Publish-Prompt image
foreach ($p in 'READ_MEDIA_IMAGES','READ_MEDIA_VIDEO','POST_NOTIFICATIONS') { Invoke-PromptAdb shell pm grant com.memento.app android.permission.$p }
Start-Prompt
Start-Sleep 10
Invoke-PromptAdb shell am instrument -w -e checkBaseline true -e class com.memento.app.CaptureCheckpointTest#fullBaselineExists com.memento.app.test/androidx.test.runner.AndroidJUnitRunner
Test-PromptRows 1 0 0
Start-Prompt
Start-Sleep 5
Publish-Prompt screenshot
# After tapping 7 days
./tests/capture-review.ps1 -Serial emulator-5586 -DisposableSyntheticOnly -Burst
# After Custom and Save schedule, press Home and wait for background state
Invoke-PromptAdb shell am kill com.memento.app
# Check that pidof returns no process before continuing
Invoke-PromptAdb shell pidof com.memento.app
Publish-Prompt camera
Start-Sleep 12
Invoke-PromptAdb shell cmd notification list
Test-PromptRows 10 5 3
# After revoking media and notification permissions, launch and check the access state.
# Restore both media permissions, resume, verify five pending, then press Home.
Publish-Prompt recording
Start-Sleep 6
Invoke-PromptAdb shell cmd notification list
Test-PromptRows 11 6 3
Invoke-PromptAdb logcat -d -s MementoCapture MementoFixture
```
