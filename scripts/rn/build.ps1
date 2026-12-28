# Builds talkto. The JavaScript is bundled alone first: beside the Kotlin compiler the bundler runs out of memory on this PC and dies with 0xC0000005.
# pwsh scripts\rn\build.ps1 [-Release] [-Perf] [-Emulator] [-Metro]
#   (none)     the test app app.talkto.debug
#   -Perf      the release build as app.talkto.debug, signed with the debug key: the only build whose speed and memory may be measured
#   -Release   the real app
#   -Emulator  with -Perf or -Release: for the x86_64 emulator instead of a phone
#   -Metro     a test app that takes its pages from "pnpm --dir rn start" (fast refresh)
param([switch]$Release, [switch]$Perf, [switch]$Emulator, [switch]$Metro)
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..\..')
node rn/scripts/strings.mjs; if ($LASTEXITCODE) { exit 1 }
$kind = if ($Release -or $Perf) { 'Release' } else { 'Debug' }
$more = @(); if ($Emulator) { $more += '-PemulatorAbis' } elseif ($kind -eq 'Release') { $more += '-PreactNativeArchitectures=arm64-v8a' }; if ($Perf) { $more += '-Pperf' }; if ($Metro) { $more += '-Pmetro' }
# Hilt's last step always starts fresh: after a change between a normal and a -Perf build it fails on its own leftovers ("Attempt to recreate a file").
foreach ($task in @(":app:createBundle${kind}JsAndAssets"), @(":app:hiltJavaCompile$kind", '--rerun', ":app:assemble$kind")) {
    & .\gradlew.bat @task @more --console=plain
    if ($LASTEXITCODE) { Write-Host "$task failed"; exit 1 }
}
if ($kind -eq 'Release' -and -not $Emulator) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::OpenRead((Resolve-Path app\build\outputs\apk\release\app-release.apk))
    $other = @($zip.Entries | Where-Object { $_.FullName -like 'lib/*' -and $_.FullName -notlike 'lib/arm64-v8a/*' }); $zip.Dispose()
    if ($other) { Write-Host "the release APK carries libraries that are not arm64: $($other[0].FullName)"; exit 1 }
}
Get-ChildItem "app\build\outputs\apk\$($kind.ToLower())\*.apk" | ForEach-Object { '{0}  {1:n1} MB' -f $_.FullName, ($_.Length / 1MB) }
