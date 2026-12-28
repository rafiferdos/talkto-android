# Measures start, memory and scrolling of an installed talkto build, the same way for the old and the new app.
# pwsh scripts\rn\measure.ps1 -Serial <id> -Pkg app.talkto.debug -Label 1.1.4 [-Starts 10] [-Swipes 6]
# Appends one JSON line to docs\rn\measurements.jsonl. The build must not be debuggable, or the numbers mean nothing: 1.1.4 with -Pperf -PminifyDebug, the new app from build.ps1 -Perf.
param([string]$Serial = '', [string]$Pkg = 'app.talkto.debug', [Parameter(Mandatory)][string]$Label, [int]$Starts = 10, [int]$Swipes = 6)
$ErrorActionPreference = 'Stop'
$adb = @('D:\dev\android-sdk\platform-tools\adb.exe', 'adb') | Where-Object { Get-Command $_ -ErrorAction SilentlyContinue } | Select-Object -First 1
$to = if ($Serial) { @('-s', $Serial) } else { @() }
function Sh([string]$c) { & $adb @to shell $c }
function Mid($a) { $s = @($a | Sort-Object); $s[[int][math]::Floor(($s.Count - 1) / 2)] }

$flags = (Sh "dumpsys package $Pkg | grep pkgFlags") -join ' '
if ($flags -match 'DEBUGGABLE') { Write-Warning 'This build is debuggable: do not compare its numbers with anything.' }
Sh 'input keyevent KEYCODE_WAKEUP' | Out-Null

# 1. cold start: Android's first frame, and the moment the app says its list is on screen (reportFullyDrawn)
$first = @(); $full = @()
for ($i = 0; $i -lt $Starts; $i++) {
    Sh "am force-stop $Pkg" | Out-Null; & $adb @to logcat -c; Start-Sleep -Milliseconds 700
    $r = (Sh "am start -W -n $Pkg/app.talkto.MainActivity") -join "`n"
    if ($r -match 'TotalTime: (\d+)') { $first += [int]$Matches[1] }
    for ($t = 0; $t -lt 25; $t++) {
        $l = (& $adb @to logcat -d -s ActivityTaskManager:I) -join "`n"
        if ($l -match "Fully drawn $([regex]::Escape($Pkg))/\S+ \+(?:(\d+)s)?(\d+)ms") { $full += [int]("0" + $Matches[1]) * 1000 + [int]$Matches[2]; break }
        Start-Sleep -Milliseconds 200
    }
}
function Assert-Alive { if (-not (Sh "pidof $Pkg")) { throw "$Pkg is not running any more. Read: adb logcat -d -s AndroidRuntime:E" } }
if ($full.Count -lt $Starts) { Write-Warning "only $($full.Count) of $Starts starts reported a list on screen" }
# 2. memory after ten quiet seconds on Home
Start-Sleep 10; Assert-Alive
$mem = (Sh "dumpsys meminfo $Pkg") -join "`n"
$pss = if ($mem -match 'TOTAL PSS:\s+(\d+)') { [int]($Matches[1] / 1024) } else { 0 }
# 3. scrolling Home, up and down
$size = (Sh 'wm size') -join ' '; $null = $size -match '(\d+)x(\d+)\s*$'; $x = [int]($Matches[1] / 2); $h = [int]$Matches[2]
Sh "dumpsys gfxinfo $Pkg reset" | Out-Null
for ($i = 0; $i -lt $Swipes; $i++) { Sh "input swipe $x $([int]($h*.7)) $x $([int]($h*.25)) 180" | Out-Null; Start-Sleep -Milliseconds 350 }
for ($i = 0; $i -lt $Swipes; $i++) { Sh "input swipe $x $([int]($h*.3)) $x $([int]($h*.75)) 180" | Out-Null; Start-Sleep -Milliseconds 350 }
Assert-Alive
$g = (Sh "dumpsys gfxinfo $Pkg") -join "`n"
$frames = if ($g -match 'Total frames rendered: (\d+)') { [int]$Matches[1] } else { 0 }
$late = if ($g -match 'Janky frames: \d+ \(([\d.]+)%\)') { [double]$Matches[1] } else { -1 }
$in8 = 0; $all = 0; if ($g -match '(?m)^HISTOGRAM: (.+)$') { foreach ($p in $Matches[1].Trim() -split '\s+') { $ms, $n = $p -split 'ms='; $all += [int]$n; if ([int]$ms -le 8) { $in8 += [int]$n } } }
$p = @{}; foreach ($q in 50, 90, 95, 99) { if ($g -match "$($q)th percentile: (\d+)ms") { $p["p$q"] = [int]$Matches[1] } }

$out = [ordered]@{ label = $Label; at = (Get-Date -Format s); device = ((Sh 'getprop ro.product.model') -join '').Trim(); android = ((Sh 'getprop ro.build.version.release') -join '').Trim(); pkg = $Pkg
    first_frame_ms = (Mid $first); full_ms = $(if ($full) { Mid $full } else { $null }); starts = $first; fulls = $full; pss_mb = $pss; frames = $frames; late_pct = $late; within_8ms_pct = $(if ($all) { [math]::Round(100 * $in8 / $all, 1) } else { $null }); ms = $p }
$json = $out | ConvertTo-Json -Compress; $json
$dir = Join-Path $PSScriptRoot '..\..\docs\rn'; New-Item -ItemType Directory -Force $dir | Out-Null; Add-Content (Join-Path $dir 'measurements.jsonl') $json -Encoding utf8
