# Phase 14 physical capture investigation

## Reproduction on vivo V2315, API 35

The installed debug package was com.memento.app 0.7.0 (1). Its SHA-256
matched the host debug artifact before testing. User 0 had POST_NOTIFICATIONS,
READ_MEDIA_IMAGES, READ_MEDIA_VIDEO and selected-media grants. Capture review
had importance 4. The process was live, stopped=false, standby bucket 10,
RUN_ANY_IN_BACKGROUND default allow, absent from the device-idle allowlist.
No OEM exemption was assumed or requested. The Room checkpoint probe passed
before synthetic publication. Both image and video observers were registered.

With Home pressed at approximately 16:16:19 local device time, the separate
fixture APK published a synthetic screenshot-folder PNG by 16:16:35. No
one-time reconciliation or alert followed while backgrounded. Both the
external and external_primary callbacks arrived at 16:16:53.47 on returning
to the app. The foreground scan inserted the item and showed the sheet.
Adding more observer URIs did not solve the delay. The evidence identifies
deferred process callbacks, without isolating an OEM power setting.

The new WorkManager content constraint lets Android observe external image
and video changes independently of the app process. A short worker checks
both grants, enqueues reconciliation and renews the one-shot subscription.
It never uses a changed URI as identity or permission. Existing full scan,
Room checkpoint, decision, notification and Library rules still apply.
Delivery remains approximate. Reopen after force-stop. Periodic and resume
scans remain necessary for gaps between jobs or restricted background work.

On a cold JOB start following `am kill`, JobScheduler canceled the original
job during initialization. The vivo reported a current start record with
PID zero. On API 35+ the latest JOB reason now requests a full reconciliation
with KEEP. This can also run on an unrelated Memento job start. On earlier
versions or without start history the content job and normal recovery paths
remain in effect. The live observer and job can both request a scan. The
device showed redundant scans but only one pending entry per new identity.

## Physical results on 29 December 2026

* After confirming process death, the screenshot fixture completed by
  16:28:51. The new process logged cold start and worker start at 16:28:53,
  insertion at 16:28:59, pending Room queue, importance 4 and submission at
  16:29:01. Android listed notification 1401.
* The subsequent camera, recording and screenshot burst completed by
  16:29:16. The renewed content job ran at 16:29:17. One system notification
  showed 40 pending. Expanding it and tapping Review produced the intent at
  16:29:38 and the 40-item sheet at 16:29:41. Decide later followed by a
  foreground fixture reopened the sheet with 41 pending at 16:29:55.
* Before the cold-start refinement, revoking image and video access left
  selected access only. Regrant restored the 34-item queue. Denying POST
  produced alert.permission_denied and no notification. The next launch
  showed 35 pending. Decide later, Library and Choose reopened the sheet.
  All original grants and the final installed APK hash were verified.
* No reboot or hardware shortcut test. Test APKs and fixtures remain.
  During initial setup a shell fixture lookup failed and the script issued
  a collection-wide IS_PENDING=0 update and queried non-fixture image
  metadata. The affected row count is unknown. No deletion was requested.
  That script was abandoned. The instrumentation publisher below uses
  only its own rows.

The following repository checks passed on the host.

```powershell
pnpm contracts:validate
pnpm clients:check-drift
pnpm security:check
pnpm android:build
pnpm android:test
pnpm android:lint
git diff --check
```

Additional Gradle tasks passed from apps/android during development.

```powershell
$flags = @('--offline','--max-workers=2','-Dorg.gradle.jvmargs=-Xmx1536m -XX:ActiveProcessorCount=3 -XX:+UseSerialGC -Dfile.encoding=UTF-8','-Pkotlin.compiler.execution.strategy=in-process','--console=plain')
.\gradlew.bat @flags :app:assembleDebugAndroidTest :media:assembleDebugAndroidTest
.\gradlew.bat @flags :app:assembleDebug :app:assembleDebugAndroidTest :tests:test
```

## Safe repeat checks

Use the normal debug app and matching test APK, plus the media test APK
without any media read grants. Do not capture a screen containing private
content. The fixture test publishes only to the URI returned by its own
insert. The one-second blue MP4 is a generated 320 × 240 test pattern.
The checkpoint test restarts the app process, so run it before launching.

```powershell
adb -d shell am instrument -w -e checkBaseline true -e class com.memento.app.CaptureCheckpointTest#fullBaselineExists com.memento.app.test/androidx.test.runner.AndroidJUnitRunner
adb -d shell am start -W -n com.memento.app/.MainActivity
adb -d shell input keyevent HOME
adb -d shell am instrument -w -e disposableFixture true -e captureKind screenshot -e class com.memento.media.PublishedCaptureTest com.memento.media.test/androidx.test.runner.AndroidJUnitRunner
adb -d logcat -d -s MementoCapture
adb -d shell cmd notification list | Select-String 'com.memento.app\|1401'
```

Repeat after background idling, with captureKind camera and recording,
and after process death. Verify the system Review action, the sheet and
queue count. Test with notifications denied and inspect Library after
Decide later. Restore original grants. A submitted alert alone does not
establish visibility. A screenshot-folder fixture does not qualify the OEM
hardware screenshot shortcut.
