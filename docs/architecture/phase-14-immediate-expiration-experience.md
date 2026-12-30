# Phase 14 immediate expiration

This supersedes the timing and presentation descriptions in the [original
plan](phase-14-capture-time-expiration.md), [prompt fix](phase-14-capture-prompt-fix.md)
and [vivo investigation](phase-14-physical-device-fix.md). The last link contains
historical evidence only. The isolated physical run is recorded below.

## Where the time went

On the prior V2315 cold job, a synthetic publication completed by 16:28:51,
the worker began at 16:28:53, insertion was logged at 16:28:59 and submission
at 16:29:01. That leaves about eight seconds inside the previous worker path.
The logs do not isolate individual query costs or establish heads-up visibility.
Earlier, process callbacks had been deferred until resume even with full access,
importance 4 and an active standby bucket. No particular vivo setting was proven
responsible.

| Mechanism | Decision |
| --- | --- |
| Activity observer | Stops being useful when the activity stops. No second observer. |
| Application ContentObserver | Send the first signal immediately. Conflate callbacks during a scan into a follow-up. A frozen or dead process cannot rely on it. |
| WorkManager content URI trigger | Request 500 ms update and 1 s maximum batching. Android controls the actual delay. Process the delta inside the one-shot worker, then renew. A pre-upgrade watch retains its old timing until renewed. |
| Recovery | Retain the API 35 cold JOB hint, full resume inventory and periodic work for rearm gaps, missed changes, missing rows and grants. Reopen after force-stop. |
| Capture review | Reuse channel and ID 1401. Changed queues can alert again. Repeated identical scans do not revive dismissals. Both taps use the immutable activity intent. Android controls importance after creation, heads-up, sound and throttling. |

The live observer and job serialize generation reads. Use published MediaStore
metadata under full image and video access. No URI from a callback is trusted.
Version changes, rollback and new volumes can still require a full baseline.
Only a complete inventory can infer absence. A competing checkpoint commit
invalidates an older scan inside the Room transaction. Retry from fresh state.
The scoped pending query feeds both alerts and Compose without hydrating every
library row first. Order by date added, then provider ID for equal seconds,
then stable item ID. This is deterministic, with no claim of subsecond capture
order across volumes. Folder names are hints. Imports can qualify.

The sheet respects active selection, manual editing, preview and privacy.
Tonight, Tomorrow and 7 days save on tap. Custom previews the local time before
Save schedule. Keep forever clears intake. Decide later leaves the queue in
Library → Choose. Existing transactions update the lifecycle and metadata outbox.
Library and Timeline read the resulting schedule. Expiration only enables review.
No schema, server, upload or cleanup change. All four safety flags remain false.

## Foreground service evaluation

Continuous observation would keep a process active and can increase wakeups,
CPU time and battery cost. It cannot accelerate publication by the camera.
Neither power nor latency benefit has been measured. No monitoring service
ships. Full gallery permission controls automatic observation and the Android
Capture review channel controls alerts independently.

An optional future session would require an explicit start while visible,
an ongoing notification, Stop in that notification and in Settings, and
no silent restart. It would require FOREGROUND_SERVICE plus an applicable
type and permission. Passive observation is neither camera use nor a media
transfer. Android's [specialUse requirements](https://developer.android.com/develop/background-work/services/fgs/service-types)
include FOREGROUND_SERVICE_SPECIAL_USE and a manifest justification.
[Play review](https://support.google.com/googleplay/android-developer/answer/13392821?hl=en)
is conditional. Approval cannot be assumed. A service notification is required
even when [notification permission](https://developer.android.com/develop/ui/compose/notifications/notification-permission)
is denied. This would not solve denied review alerts. Respect
[channel choices](https://developer.android.com/develop/ui/views/notifications/channels).
Reconsider only after measuring residual OS delivery delay, then compare
matched opt-in sessions against this build on the same phone before rollout.

## Physical verification record

### Physical results on 29 December 2026

The requested synthetic matrix passed on vivo V2315, Android 15, local
MementoTest user 11, after a harness correction. The previous profile was
no longer present. The active serial, model, user ID and name were checked
before each operation. No testing ran on the owner profile. Test packages,
synthetic media and decisions remain in user 11. No reboot, screenshots,
file operations beyond fixture creation, or cleanup requests. Android cleanup,
remote cleanup commands, vault and experimental heuristics remained false.

[Device event log with exact UTC, epoch and elapsed timestamps](phase-14-vivo-user11-timings.csv)

Durations below use device epoch milliseconds after the publisher's update
returned. The publishing and published events bracket each update. Detection
is the stable scan result, insertion is the transaction return, and submission
is the return from notify. These are individual measurements. The accessibility
checks confirm visibility by the stated upper bounds, including host polling,
guard checks and shade expansion. First painted frame and heads-up onset
were not measured.

| Fixture and case | Published UTC | Detected ms | Inserted ms | Submitted or composed ms | Observed by ms |
| --- | --- | ---: | ---: | --- | ---: |
| 88 screenshot, foreground | 12:51:34.481 | 638 | 667 | Sheet 969 | Probe timed out |
| 90 camera PNG, background | 12:54:04.298 | 1111 | 1137 | Alert 1236 | 6424 |
| 92 MP4, existing alert | 12:54:29.189 | 1184 | 1216 | Update 1320 | 5466 |
| 93–97 rapid PNGs, from last | 12:56:23.510 | 1520 | 1562 | Alert 1647 | 6686 |
| 98 PNG, process dead | 12:57:32.187 | 2358 | 2396 | Update 2508 | 10404 |
| 99 camera PNG, alerts denied | 12:58:49.122 | 2352 | 2393 | Permission denied 2490 | No alert |
| 100 screenshot, foreground | 12:59:43.904 | 1234 | 1249 | Sheet 1382 | 3434 |

- One high-importance Capture review alert changed from Set expiration to
  2 new captures — Review. The expanded Review button was tapped between
  12:55:39.523 and 12:55:39.594 UTC. Intent handling at 12:55:39.936,
  sheet composition at 12:55:40.669 (1075–1146 ms from tap), controls
  confirmed by 12:55:43.753. The single-item action was not separately tapped.
- Tomorrow persisted for 88 at version 2 with expiry 2026-12-30T18:29:59Z.
  Custom saved its displayed default for 90 at 2026-12-31T12:30:00Z.
  Keep forever saved on 92 with null expiry. Both reached version 2 and the
  older camera item came first. No custom picker editing or Timeline visual
  assertion in this run. The decisions survived subsequent restarts.
- Five publications spanned 461 ms. One notification, ID 1401, showed five.
  After Home and am kill targeting only the test app, PID 32131 disappeared.
  Publishing 98 started PID 6273 without a manual launch. The same notification
  key showed six. Force-stop and battery-mode comparisons were not run.
- Revoking both media grants hid the sheet and exposed Media access not
  granted. Six pending survived. Restoring both brought the sheet back with
  no duplicate insert. Revoking only POST_NOTIFICATIONS yielded zero alerts
  and seven pending. Decide later exposed Library's 7 pending captures.
  Choose reopened the sheet. All three grants were restored, with no separate
  selected-media grant. The final foreground fixture reopened the deferred
  queue without resume. The final snapshot had 12 rows and eight pending.

### Failures and measurement limits

The first fixture, 87 at 12:46:00.701 UTC, was present in the signed
registry but the original cross-package owner predicate returned zero rows.
Android [limits owner-field visibility](https://developer.android.com/reference/android/provider/MediaStore.MediaColumns#OWNER_PACKAGE_NAME).
The device-specific cause remains unproven. The revised signed publisher
verifies each exact registered URI, ID and owner itself. The app checks the
registered ID and generation. Fixture 87 was already behind the checkpoint
and became a silent baseline row. It is excluded from successful latency samples.

The embedded accessibility wait timed out for 87 and 88. For 88 the app trace
showed composition, and a separate accessibility check found the controls
after resume. Subsequent checks matched specific labels in memory with
UI Automator from the host, without saving screen content. The final
foreground run confirmed visibility without resuming. Logcat returned no
usable timing events, so the debug packages wrote private synthetic traces.
Registry verification, logging overhead and the small test library limit
comparisons with an unrestricted build. This run does not establish hardware
shortcut detection, OEM camera/recorder behavior or sustained idle performance.

### Isolation and build

Only the staged build under `apps/android/build/vivo-exact-11` is intended for
this physical run. Never use the general reproduction instructions in the
earlier documents on the owner's phone. The staging script requires a fresh
output directory and embeds a new registry namespace in the publisher and
reader. It changes neither production source nor the owner's installed app.
Build both APKs together. The publisher has no gallery read grants.

```powershell
python apps/android/tests/stage-capture-probe.py
Set-Location apps/android/build/vivo-exact-11
.\gradlew.bat --offline --max-workers=1 '-Dorg.gradle.jvmargs=-Xmx1330m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Dfile.encoding=UTF-8' '-Pkotlin.compiler.execution.strategy=in-process' :app:assembleDebug :media:assembleDebugAndroidTest --console=plain
```

The publisher com.memento.media.phase14fixture records the exact URI returned
by each of its inserts before writing the synthetic bytes. Only that URI can
be published. The test reader com.memento.app.captureprobe checks the registry
provider package and signing identity. The provider checks its caller. Both
sides require user 11. The publisher verifies each returned ID and its
owner package before supplying the URI and creation generation. The test
reader queries only these exact IDs per volume and type, verifies the
generation and skips empty sets. The publisher has no gallery read grant.

The final debug APK SHA-256 hashes were
`EABD6EA2C2E5E95EA8FCCD3F3F21149920EC03C5DAAC66A834CD6E2CC03686CC`
for Memento Test and
`9630697F0366B1FF2D1C08F3498AC9326D94A2364092A86E3BC1A516126A4B07`
for the fixture publisher. Both passed apksigner verification with the same signer.

Before each phone operation report the user and scope, confirm the authorized
serial and V2315 model, then verify active user 11 maps to MementoTest.
Stop on mismatch. Install only the two staged packages for that user. Grant
only the reader READ_MEDIA_IMAGES, READ_MEDIA_VIDEO and POST_NOTIFICATIONS.
For each publication use the publisher's AndroidJUnitRunner in user 11 with
class com.memento.media.PublishedCaptureTest, disposableFixture=true,
captureKind=screenshot, camera or recording and captureCount=1 or 5.
Omit expectedPending to avoid the unreliable embedded wait. Check System UI
and app labels separately. Read only the two user-scoped files/phase14.log
traces via run-as. Do not use an existing registry for a new run.

## Host verification

The following commands passed on Windows. The Android pnpm commands used
`GRADLE_OPTS=-Dorg.gradle.workers.max=2`. The first sandboxed Gradle attempt
could not open its cache lock. The first compilation then exposed a duplicate
DAO declaration, removed before the successful reruns.

```powershell
pnpm contracts:validate
pnpm clients:check-drift
pnpm security:check
pnpm android:build
pnpm android:test
pnpm android:lint
git diff --check
ruff check apps/android/tests/stage-capture-probe.py
Set-Location apps/android
.\gradlew.bat --offline --max-workers=2 :app:assembleDebugAndroidTest :data:assembleDebugAndroidTest :media:assembleDebugAndroidTest :tests:test --console=plain
```

The prior production checks above predate the isolated run. The six JVM suites reported 28 tests with zero failures or errors. Debug
lint reported 34 warnings, one hint and zero errors across modules. The production instrumentation APKs were compiled only. The staged publisher ran on the vivo. No release or deployment claim.
