# Phase 14 · Floating capture prompt

This owner-requested experiment supersedes notification-first delivery for eligible synthetic captures. No server, contract, database schema, scheduling or cleanup changes.

## Scope and consent

Android 13 (API 33) is the minimum. The app compiles and targets API 35. Android added [special overlay access and canDrawOverlays](https://developer.android.com/reference/android/provider/Settings#canDrawOverlays(android.content.Context)) in API 23 and [TYPE_APPLICATION_OVERLAY](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_APPLICATION_OVERLAY) in API 26. Both are available throughout the supported SDK range subject to device policy and implementation. No legacy window type is used.

Display over other apps can obscure another app and can surprise people or expose capture activity to bystanders. The local switch defaults off even when Android has granted access. Settings explains the purpose before offering a separate button. [Android 11 and later](https://developer.android.com/about/versions/11/privacy/permissions) can show the system list. Select Memento there. Returning checks access again. Switching off stops future prompts. Revoke the OS permission separately in Android settings.

The existing full-access MediaStore baseline, publication checks, Room identity, pending state and oldest-first ordering still apply. A fresh insertion must reach the pending queue. The fixture convention is a fixture-UUID PNG (8 × 8) in Pictures/Screenshots or DCIM/Camera, or a fixture-UUID MP4 in Movies/ScreenRecordings. This metadata convention is a test filter, not proof of origin. Use only isolated synthetic libraries. Never skip an older ordinary item to show a newer fixture. Ordinary captures retain their existing behavior. No universal interception, real-media rollout or automatic cleanup is authorized.

## Delivery and costs

* Foreground review stays in the app. In the background one non-focusable, vertically draggable card shows Memento, the media category and count. No thumbnail, name, path or account is drawn. FLAG_SECURE requests capture protection. The overlay receives touches inside its bounds only. Screen readers may announce the visible text. No accessibility service, full-screen intent or extra storage access is involved.
* Tap the heading or question to review the oldest item. A duration suggests a choice in the full sheet. Confirm there. Close, Decide later and timeout leave Room unchanged. The default 15 seconds extends according to Android accessibility settings. Only a new eligible arrival refreshes the timer. No app transition animation runs in the card.
* Successful overlay delivery suppresses the capture notification. Missing access, locked or inactive display, or window attachment failure use the existing notification path subject to channel and notification settings. Library remains available. Android can kill a process on revocation. A killed window disappears and no stale queue is replayed as a floating prompt. Force-stop requires manual reopening.
* No new polling, persistent service, wake lock or alarm. Costs include brief drawing, main-thread work and a permission listener during display. Existing observation and scheduled reconciliation still consume power. No measured battery estimate. Doze, OEM process controls, delayed publication and device policies can delay or prevent display. Sensitive apps may [hide overlays](https://developer.android.com/reference/android/Manifest.permission#HIDE_OVERLAY_WINDOWS) even after a successful add. Android provides no guarantee that a submitted window was seen.
* Android reserves [SYSTEM_ALERT_WINDOW](https://developer.android.com/reference/android/Manifest.permission#SYSTEM_ALERT_WINDOW) for narrow uses. Before Play distribution review the declared need, store description, disclosure, consent and fallback against [Google Play permissions policy](https://support.google.com/googleplay/android-developer/answer/9888170) and the separate photo/video access requirements. A synthetic test alone cannot justify shipping this permission. Hold store release pending review. Direct installation still requires special access and may face additional OEM restrictions.

## Verification and reproduction

API 35 AOSP x86_64, 440 dpi, emulator-5580, disposable secondary user 10. Use a newly created synthetic-only user with no personal accounts, grant image, video and notification access, complete the initial scan and enable Reduce motion. Use the normal debug APK and its app and media instrumentation APKs. Never run these commands against a personal profile.

```powershell
pnpm contracts:validate
pnpm clients:check-drift
pnpm security:check
pnpm android:build
pnpm android:test
pnpm android:lint
git diff --check
Set-Location apps/android
.\gradlew.bat --offline --max-workers=2 '-Dorg.gradle.jvmargs=-Xmx1600m -XX:ActiveProcessorCount=3 -XX:+UseSerialGC -Dfile.encoding=UTF-8' '-Pkotlin.compiler.execution.strategy=in-process' :app:assembleDebug :app:assembleDebugAndroidTest :media:assembleDebugAndroidTest
```

The repository checks above passed. App lint reported 22 warnings and one hint, including a SharedPreferences KTX suggestion in Settings. The first instrumentation compile before implementation failed on the missing FloatingCapturePrompt as expected.

Run the following in the emulator shell. AppOps is solely for controlling the test permission state. In the app turn on Floating capture prompt after the permission tests, then leave Memento using the explicit launcher intent.

```sh
for mode in deny allow; do
  appops set --user 10 com.memento.app SYSTEM_ALERT_WINDOW "$mode"
  am instrument --user 10 -w -e class com.memento.app.FloatingCaptureTest com.memento.app.test/androidx.test.runner.AndroidJUnitRunner
done
am start --user 10 -n com.memento.app/.MainActivity
# Enable the switch in Settings before continuing.
am start --user 10 -a android.intent.action.MAIN -c android.intent.category.HOME; sleep 3; dumpsys window | grep mCurrentFocus
am instrument --user 10 -w -e disposableFixture true -e captureKind screenshot -e captureCount 1 -e class com.memento.media.PublishedCaptureTest com.memento.media.test/androidx.test.runner.AndroidJUnitRunner
am instrument --user 10 -w -e isolatedProfile true -e pending 1 -e class com.memento.media.FloatingWindowTest com.memento.media.test/androidx.test.runner.AndroidJUnitRunner
```

Repeat publication with captureKind camera, then recording with captureCount 3. Use the actual pending count for FloatingWindowTest and add `-e tap Tomorrow` or `-e tap "Dismiss capture prompt"` before the class argument. Inspect `dumpsys window` and `dumpsys notification`. Android can show its own overlay disclosure. The app's capture review notification has ID 1401.

On the first run two fixtures arrived in the foreground because the simulated Home key left Memento focused. The explicit launcher intent fixed the setup. The initial title-based probe missed a visible window. The final probe uses the app package and dismiss control. Both permission cases passed. One card retained the same window ID through a camera photo and three recordings. All nine controls exposed labels, click actions and bounds of at least 48 dp. Tomorrow opened the full sheet for the oldest screenshot with eight pending and a schedule preview. Dismiss removed the card. Revocation removed a live card and posted notification 1401. A further denied capture updated that notification. Regrant and a new capture replaced it with a card which timed out. Instrumentation restarted the process and verified 12 unique ordered pending items, no saved schedule and an empty cleanup journal.

```sh
am instrument --user 10 -w -e disposableFixture true -e rows 12 -e pending 12 -e scheduled 0 -e class "com.memento.app.CaptureCheckpointTest#syntheticQueueSurvivesRestart" com.memento.app.test/androidx.test.runner.AndroidJUnitRunner
```

TalkBack speech and focus traversal require a device with TalkBack installed. The AOSP image did not include it. No vivo device appeared in ADB. For separate vivo qualification use an isolated synthetic user, check special access through system settings and repeat with stock battery controls, screen lock and process death. Record Funtouch OS version, foreground app, delivery delays and notification fallback. Never grant the test reader access to a personal gallery.

The latest debug APK also passed the one-screenshot probe from an empty baseline in a fresh secondary profile. After force-stop a second synthetic screenshot left the package stopped. Manual launch triggered intake and the foreground sheet. The restart assertion passed for two pending rows and an empty cleanup journal.

```sh
am force-stop --user 10 com.memento.app
am instrument --user 10 -w -e disposableFixture true -e captureKind screenshot -e captureCount 1 -e class com.memento.media.PublishedCaptureTest com.memento.media.test/androidx.test.runner.AndroidJUnitRunner
sleep 4
dumpsys package com.memento.app | grep "User 10:"
am start --user 10 -n com.memento.app/.MainActivity
sleep 9
logcat -d -s MementoCapture:I | tail -10
am instrument --user 10 -w -e disposableFixture true -e rows 2 -e pending 2 -e scheduled 0 -e class "com.memento.app.CaptureCheckpointTest#syntheticQueueSurvivesRestart" com.memento.app.test/androidx.test.runner.AndroidJUnitRunner
```
