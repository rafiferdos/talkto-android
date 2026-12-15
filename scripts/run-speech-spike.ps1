# Runs the real-engine instrumented test (core/speech EngineSpikeTest) on a connected ARM phone and pulls the results.
# Needs: a phone with USB debugging authorised, the Kitten pack in models-cache\, libraries from scripts\engine\build-android.ps1.
#   pwsh scripts\run-speech-spike.ps1 [-Serial 10AE9T35ZZ000FY] [-Model kitten-asr-small-enhanced] [-Pack KittenASR-Small-Enhanced-GGUF/int4] [-Clip tts-10s] [-Runs 3] [-Threads 0]
# Results land in docs\results\<tag>\ (m1-result.json = timing + memory + text, m1-raw.json = the engine's JSON).
param(
    [string]$Serial = '',
    [string]$Model = 'kitten-asr-small-enhanced',
    [string]$Pack = 'KittenASR-Small-Enhanced-GGUF/int4',
    [string]$Clip = 'tts-10s',
    [int]$Runs = 3,
    [int]$Threads = 0,
    [string]$Tag = ''
)
$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$pkg = 'app.talkto.core.speech.test'
$env:MSYS_NO_PATHCONV = '1'
if (-not $Tag) { $Tag = "spike-$($Model)-$Clip-$(Get-Date -Format yyyyMMdd-HHmm)" }

if (-not $Serial) {
    $devs = @(adb devices | Select-String '\tdevice$' | ForEach-Object { ($_.Line -split '\t')[0] } | Where-Object { $_ -notlike 'emulator-*' })
    if ($devs.Count -ne 1) { throw "expected exactly one physical device, found $($devs.Count): connect the phone and accept USB debugging (or pass -Serial)" }
    $Serial = $devs[0]
}
$adb = @('-s', $Serial)
Write-Host "device: $Serial  $(adb @adb shell getprop ro.product.model)  abi: $(adb @adb shell getprop ro.product.cpu.abi)"

Push-Location $root
try {
    & .\gradlew.bat :core:speech:assembleDebugAndroidTest --console=plain | Select-Object -Last 2
    adb @adb install -r -t core\speech\build\outputs\apk\androidTest\debug\speech-debug-androidTest.apk

    # Stage the pack: /data/local/tmp -> the test app's private storage (run-as); fall back to the app's external files dir.
    $local = Join-Path $root "models-cache\$($Pack -replace '/', '\')"
    $tmp = "/data/local/tmp/talkto-pack"
    adb @adb shell "rm -rf $tmp; mkdir -p $tmp"
    adb @adb push "$local\." "$tmp/"
    $dest = "files/models/$Pack"
    $parent = $dest.Substring(0, $dest.LastIndexOf('/'))
    adb @adb shell "run-as $pkg sh -c 'mkdir -p $parent && rm -rf $dest && cp -r $tmp $dest'"
    if ($LASTEXITCODE -ne 0) {
        Write-Warning 'run-as failed; pushing to the external files dir instead (slower first load)'
        $ext = "/sdcard/Android/data/$pkg/files/$Pack"
        adb @adb shell "mkdir -p $ext"
        adb @adb push "$local\." "$ext/"
    }
    adb @adb shell "rm -rf $tmp"

    $out = Join-Path $root "docs\results\$Tag"
    New-Item -ItemType Directory -Force $out | Out-Null
    $argv = @('-e', 'class', 'app.talkto.core.speech.EngineSpikeTest', '-e', 'model', $Model, '-e', 'pack', $Pack, '-e', 'clip', $Clip, '-e', 'runs', $Runs)
    if ($Threads -gt 0) { $argv += @('-e', 'threads', $Threads) }
    adb @adb logcat -c
    adb @adb shell am instrument -w @argv "$pkg/androidx.test.runner.AndroidJUnitRunner" | Tee-Object (Join-Path $out 'instrument.txt')
    adb @adb logcat -d -s M1Spike:I | Out-File (Join-Path $out 'logcat-M1Spike.txt') -Encoding utf8
    foreach ($f in 'm1-result.json', 'm1-raw.json') {
        adb @adb shell "run-as $pkg cat files/$f" | Out-File (Join-Path $out $f) -Encoding utf8
        if (-not (Select-String -Path (Join-Path $out $f) -Pattern '\S' -Quiet)) {
            adb @adb pull "/sdcard/Android/data/$pkg/files/$f" (Join-Path $out $f)
        }
    }
    Write-Host "results in $out"
} finally { Pop-Location }
