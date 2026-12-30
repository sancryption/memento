# Phase 14 Android capture-time expiration

## Scope and acceptance

After Android publishes a permitted image or video, use the existing local identity,
Room transaction, lifecycle resolver and metadata outbox. Verify a silent initial
inventory, stable duplicate suppression, recovery, accessible decisions and absence
of cleanup requests. No server, generated client, Windows or web changes.

## Prompt behavior

The foreground ContentObserver debounces changes for 1.2 seconds. Resume requests a
full reconciliation. Periodic WorkManager work is approximate. The Library shows
one sheet after successful full reconciliation with full image and video permission,
after the intro and outside preview or multiple selection. No background activity
launch, camera interception or external notification is involved.

The oldest available pending item comes first, with the count shown in the sheet.
This keeps a burst in one surface and gives each item its own versioned decision.
Back and Decide later pause automatic presentation for the saved UI session.
Library's Choose action reopens the queue. Dismissal creates no lifecycle event.
The existing preview remains separate. Folder labels are hints and imports may
also qualify. The sheet reads metadata only.

## Storage and rollout

Room 4 → 5 adds a nullable provider version to each existing scoped volume checkpoint.
Generation numbers alone cannot distinguish a rebuilt provider. Existing intake flags
marked every imported row, so migration resets those flags without removing items,
decisions, receipts or pending events. Previously undecided rows remain in Library.
Use a forward correction for migration failures. Do not open schema 5 with a schema
4 binary or destructively recreate a library.

Only a first insert with a generation added above the prior successful watermark
and within the current stable provider snapshot queues a prompt. Version changes,
generation rollback and first scans establish a baseline. Selected access and SAF
remain available for manual decisions. A capture first indexed under partial
access, or published after a scan has already passed its insertion generation,
can miss automatic presentation. A later scan cannot deduce camera origin reliably.

Scheduling or keeping clears intake and appends local metadata in one transaction.
Offline events remain pending until accepted. Expiration is eligibility only.
All cleanup, remote command, vault and experimental flags stay disabled.

## Verification procedure

Run from the repository root for shared checks and from `apps/android` for Gradle.
Use an isolated disposable API 35 emulator with no personal data. Install only the
verification variant and the three test APKs. The media test requires the explicit
disposable fixture argument and refuses gallery permissions.

```powershell
pnpm contracts:validate
pnpm clients:check-drift
pnpm security:check
git diff --check
Set-Location apps/android
.\gradlew.bat --offline --max-workers=2 -PisolatedVerification=true "-Pkotlin.incremental=false" testDebugUnitTest :tests:test :data:assembleDebugAndroidTest :app:assembleDebugAndroidTest :app:assembleDebug
.\gradlew.bat --max-workers=2 "-Pkotlin.incremental=false" :media:assembleDebugAndroidTest
.\gradlew.bat --offline --max-workers=2 "-Pkotlin.incremental=false" testDebugUnitTest :tests:test assembleDebug assembleRelease lintDebug lintRelease --continue
```

On the test emulator, use the following instrumentation sequence after installation.

```powershell
$adb = "$HOME/AppData/Local/Android/Sdk/platform-tools/adb.exe"
$data = "com.memento.data.test/androidx.test.runner.AndroidJUnitRunner"
$app = "com.memento.app.verification.test/androidx.test.runner.AndroidJUnitRunner"
& $adb -s emulator-5580 shell am instrument -w -e class com.memento.data.RoomPersistenceIntegrationTest $data
& $adb -s emulator-5580 shell am instrument -w -e class com.memento.app.IsolatedReviewTest $app
$run = [guid]::NewGuid().ToString()
foreach ($stage in 'stage','queue','ack','verify') {
    & $adb -s emulator-5580 shell am instrument -w -e class com.memento.data.ProcessRecoveryTest -e recoveryRun $run -e stage $stage $data
}
foreach ($stage in 'retain','restart','revoked','regrant') {
    if ($stage -eq 'revoked') {
        & $adb -s emulator-5580 shell am instrument -w -e class com.memento.data.SyntheticGrantControlTest -e fixtureAction revoke $data
    }
    & $adb -s emulator-5580 shell am instrument -w -e class com.memento.app.SelectedGrantRecoveryTest -e fixtureStage $stage $app
}
& $adb -s emulator-5580 shell am instrument -w -e disposableFixture true -e class com.memento.media.PublishedCaptureTest com.memento.media.test/androidx.test.runner.AndroidJUnitRunner
```
