# Runs every automatable phone check from docs/when-x200-is-available.md once the Vivo X200 is on USB.
# usage: pwsh scripts\x200-checks.ps1 [-Runs 3] [-SkipBuild]
# Only touches app.talkto.debug. Writes docs\results\x200-bench.md. Never presses Send, never clears other packages.
param([int]$Runs = 3, [switch]$SkipBuild)
$ErrorActionPreference = 'Continue'
$adb = if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe' } else { 'D:\dev\android-sdk\platform-tools\adb.exe' }
if (-not (Test-Path $adb)) { $adb = 'D:\dev\android-sdk\platform-tools\adb.exe' }
$pkg = 'app.talkto.debug'; $act = "$pkg/app.talkto.gallery.EngineBenchActivity"
$root = Split-Path $PSScriptRoot -Parent

# 1. Find the phone: a real arm64 device, not the emulator.
$dev = (& $adb devices | Select-String "`tdevice$" | ForEach-Object { ($_ -split "`t")[0] } | Where-Object { $_ -notmatch '^emulator' } | Select-Object -First 1)
if (-not $dev) { Write-Host 'No phone found. Plug in the X200, unlock it, enable USB debugging, accept the RSA prompt, then run again.'; exit 2 }
$a = @('-s', $dev)
$abi = (& $adb @a shell getprop ro.product.cpu.abi).Trim(); $model = (& $adb @a shell getprop ro.product.model).Trim()
Write-Host "Phone: $model ($dev, $abi)"
if ($abi -ne 'arm64-v8a') { Write-Host 'Not an arm64 phone; the real engine numbers would not mean anything. Stopping.'; exit 3 }

# 2. Build and install the debug app.
Push-Location $root
if (-not $SkipBuild) { & .\gradlew.bat :app:assembleDebug; if ($LASTEXITCODE -ne 0) { Pop-Location; exit 4 } }
& $adb @a install -r app\build\outputs\apk\debug\app-debug.apk
Pop-Location

# 3. Bench each model in the app's own engine (OriginOS freezes background test processes, so it runs in a visible activity).
$out = Join-Path $root 'docs\results\x200-bench.md'
$lines = @("# X200 bench ($model, $(Get-Date -Format 'yyyy-MM-dd HH:mm'))", '', 'Measured by scripts/x200-checks.ps1 through EngineBenchActivity: cold = first run including model load, warm = later runs. Text is what the engine returned; compare it with the fixture by ear.', '', '| Model | Clip | Lang | Cold ms | Warm ms | Peak MB | Text |', '|---|---|---|---:|---|---:|---|')
$jobs = @(
    @('kitten-asr-small-enhanced', 'tts-10s', 'en'), @('kitten-asr-tiny', 'tts-10s', 'en'),
    @('indic-bn', 'bn-a', 'bn'), @('indic-bn', 'bn-b', 'bn'), @('fastconformer-bn', 'bn-a', 'bn'), @('fastconformer-bn', 'bn-b', 'bn'),
    @('bangla-vosk', 'bn-a', 'bn'), @('omnilingual-300m', 'bn-a', 'bn'), @('omnilingual-1b', 'bn-a', 'bn'), @('dolphin-small', 'bn-a', 'bn'),
    @('parakeet-v3', 'tts-10s', 'en')
)
foreach ($j in $jobs) {
    $m, $clip, $lang = $j
    & $adb @a shell am force-stop $pkg | Out-Null; & $adb @a logcat -c
    & $adb @a shell am start -n $act -e model $m -e clip $clip -e lang $lang --ei runs $Runs | Out-Null
    $log = ''; $t0 = Get-Date
    while (((Get-Date) - $t0).TotalMinutes -lt 12) {   # a first run downloads the model
        Start-Sleep 5; $log = (& $adb @a logcat -d -s Bench) -join "`n"
        if ($log -match 'DONE|FAILED') { break }
    }
    $res = ($log -split "`n" | Where-Object { $_ -match 'RESULT \{' } | Select-Object -Last 1)
    if ($res) {
        $json = ($res -replace '^.*RESULT ', '') | ConvertFrom-Json
        $lines += "| $m | $clip | $lang | $($json.cold_ms) | $($json.warm_ms) | $([int]($json.hwm_kb / 1024)) | $($json.text) |"
    } else {
        $why = ($log -split "`n" | Where-Object { $_ -match 'FAILED' } | Select-Object -Last 1)
        $lines += "| $m | $clip | $lang | FAILED | - | - | $why |"
    }
    Write-Host $lines[-1]
}
$lines | Set-Content $out -Encoding utf8
Write-Host "Wrote $out"
Write-Host 'Still by hand (see docs/when-x200-is-available.md): the cleanup model with the speech model in one process, the overlay, Live type in a messenger, reminders under Doze, real voices.'
