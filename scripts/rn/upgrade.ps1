# Old app, its data, new app over it, compare. Never uninstalls. Emulator by default; on a phone only remember and compare, never seed.
# pwsh scripts\rn\upgrade.ps1 [-Serial emulator-5554] [-Only seed|remember|install|compare]
param([string]$Serial = 'emulator-5554', [ValidateSet('', 'seed', 'remember', 'install', 'compare')][string]$Only = '')
$ErrorActionPreference = 'Stop'
$root = Join-Path $PSScriptRoot '..\..'; $old = Join-Path $root 'rn-baseline'; $new = Join-Path $root 'app\build\outputs\apk'
$adb = 'D:\dev\android-sdk\platform-tools\adb.exe'; $phone = $Serial -notmatch '^emulator'
if ($phone -and $Only -in '', 'seed') { throw 'A phone holds real test data: run -Only remember, -Only install and -Only compare there.' }
function Adb { & $adb -s $Serial @args; if ($LASTEXITCODE) { throw "adb $args" } }
function Test-One([string]$name) {
    $r = (Adb shell am instrument -w -e class "app.talkto.upgrade.UpgradeTest#$name" app.talkto.debug.test/androidx.test.runner.AndroidJUnitRunner) -join "`n"
    if ($r -notmatch 'OK \(1 test\)') { Write-Host $r; throw "$name failed" }
    Write-Host "$name ok"
}
$steps = if ($Only) { @($Only) } else { 'seed', 'remember', 'install', 'compare' }
foreach ($s in $steps) {
    if ($s -eq 'seed') { Adb install -r "$old\talkto-1.1.4-debug.apk"; Adb install -r "$old\talkto-1.1.4-debug-test.apk"; Test-One seed }
    if ($s -eq 'remember') { if ($phone) { Adb install -r "$old\talkto-1.1.4-debug-test.apk" }; Test-One remember }
    if ($s -eq 'install') { Adb install -r "$new\debug\app-debug.apk"; Adb install -r "$new\androidTest\debug\app-debug-androidTest.apk" }
    if ($s -eq 'compare') { Test-One compare }
}
