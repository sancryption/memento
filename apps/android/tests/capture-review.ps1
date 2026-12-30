# Run only on a disposable English API 35 emulator with the normal debug app,
# full media and notification permissions, and the media test APK installed.
# Leave synthetic rows and UI dumps on the disposable image.
param(
    [Parameter(Mandatory)][ValidatePattern('^emulator-\d+$')][string]$Serial,
    [Parameter(Mandatory)][switch]$DisposableSyntheticOnly,
    [switch]$Burst,
    [string]$Adb = "$HOME/AppData/Local/Android/Sdk/platform-tools/adb.exe"
)
$ErrorActionPreference = 'Stop'
function Invoke-FixtureShell {
    $result = & $Adb -s $Serial shell @args
    if ($LASTEXITCODE -ne 0) { throw "ADB shell failed" }
    $result
}
if (!$DisposableSyntheticOnly -or (Invoke-FixtureShell getprop ro.kernel.qemu) -ne '1' -or
    (Invoke-FixtureShell getprop ro.build.version.sdk) -ne '35') {
    throw 'Requires an isolated synthetic API 35 emulator'
}
function Wait-ForLabel([string]$Pattern) {
    $deadline = [DateTime]::UtcNow.AddSeconds(60)
    do {
        $path = "/data/local/tmp/review-$([guid]::NewGuid()).xml"
        Invoke-FixtureShell uiautomator dump $path | Out-Null
        [xml]$tree = (Invoke-FixtureShell cat $path) -join ''
        $node = $tree.SelectNodes('//node') | Where-Object { $_.text -match $Pattern } | Select-Object -First 1
        if ($node) { return $node }
        if ($Pattern -eq '^Choose$') {
            $rootBounds = $tree.SelectSingleNode('//node').bounds
            if ($rootBounds -match '\[(\d+),(\d+)\]$') {
                $x = [int]([int]$Matches[1] / 2)
                $height = [int]$Matches[2]
                Invoke-FixtureShell input swipe $x ([int]($height * 0.76)) $x ([int]($height * 0.47)) 350
            }
        }
        Start-Sleep -Milliseconds 500
    } while ([DateTime]::UtcNow -lt $deadline)
    throw "Missing UI label matching $Pattern"
}
function Press-Label([string]$Pattern) {
    $node = Wait-ForLabel $Pattern
    $expected = if ($Pattern -eq '^Set expiration$') { 'com.android.systemui' } else { 'com.memento.app' }
    if ($node.package -ne $expected) { throw 'Unexpected activity' }
    if ($node.bounds -notmatch '^\[(\d+),(\d+)\]\[(\d+),(\d+)\]$') { throw 'Missing target bounds' }
    $x = [int](([int]$Matches[1] + [int]$Matches[3]) / 2)
    $y = [int](([int]$Matches[2] + [int]$Matches[4]) / 2)
    if ($expected -eq 'com.android.systemui') {
        # Bracket the tap on the same elapsed clock as the debug capture trace.
        Invoke-FixtureShell "cat /proc/uptime; input tap $x $y; cat /proc/uptime"
    } else {
        Invoke-FixtureShell input tap $x $y
    }
}

function Publish-Captures([string]$Kind, [int]$Count) {
    $result = Invoke-FixtureShell am instrument -w -e disposableFixture true -e captureKind $Kind -e captureCount $Count -e class com.memento.media.PublishedCaptureTest com.memento.media.test/androidx.test.runner.AndroidJUnitRunner
    if (!(($result -join " ") -match 'OK \(1 test\)')) { throw "Publication failed for $Kind" }
}

# The caller has completed the silent baseline. Publish from a separate UID.
Invoke-FixtureShell input keyevent HOME
Start-Sleep -Seconds 2
Publish-Captures camera 1
$deadline = [DateTime]::UtcNow.AddSeconds(90)
do {
    Start-Sleep -Seconds 2
    $alert = Invoke-FixtureShell dumpsys notification | Select-String 'NotificationRecord.*pkg=com\.memento\.app .*id=1401 .*importance=4 '
} until ($alert -or [DateTime]::UtcNow -ge $deadline)
if (!$alert) { throw 'Missing high-importance capture notification' }
if ($Burst) {
    # Start this mode with an empty intake queue.
    Publish-Captures recording 1
    Publish-Captures screenshot 5
}
Invoke-FixtureShell cmd statusbar expand-notifications
if ($Burst) {
    Wait-ForLabel '^7 new captures - Review$' | Out-Null
    $keys = @(Invoke-FixtureShell cmd notification list | Select-String '\|com\.memento\.app\|1401\|')
    if ($keys.Count -ne 1) { throw 'Expected one updated capture notification' }
}
Press-Label '^Set expiration$'
Wait-ForLabel '^How long should you keep this\?$' | Out-Null
if ($Burst) {
    Wait-ForLabel 'Camera photo.*7 pending' | Out-Null
    Press-Label '^Tomorrow$'
    Wait-ForLabel 'Screen recording.*6 pending' | Out-Null
    Press-Label '^Keep forever$'
    Wait-ForLabel 'Screenshot.*5 pending' | Out-Null
} else {
    Wait-ForLabel '\d+ pending' | Out-Null
}
Press-Label '^Decide later$'
Wait-ForLabel '^Choose$' | Out-Null
Press-Label '^Choose$'
Wait-ForLabel '^How long should you keep this\?$' | Out-Null
Write-Output 'Review opened the pending sheet and Decide later preserved the queue.'
