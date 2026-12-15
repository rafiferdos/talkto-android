# Installs the debug app and screenshots the design gallery in each theme combination (emulator or phone).
#   pwsh scripts\shoot-gallery.ps1 [-Serial emulator-5554] [-Out docs\screenshots\m4]
# Nothing system-wide is changed: the theme comes from intent extras, not from `cmd uimode`.
param([string]$Serial = 'emulator-5554', [string]$Out = 'docs\screenshots\m4')
$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$out = Join-Path $root $Out
New-Item -ItemType Directory -Force $out | Out-Null
$adb = @('-s', $Serial)
adb @adb install -r (Join-Path $root 'app\build\outputs\apk\debug\app-debug.apk') | Out-Null

$shots = @(
    @{ name = 'controls-light-aurora';   args = @('--es', 'mode', 'light', '--es', 'accent', 'aurora', '--ez', 'dynamic', 'false', '--es', 'section', 'controls') },
    @{ name = 'notes-light';             args = @('--es', 'mode', 'light', '--ez', 'dynamic', 'false', '--es', 'section', 'notes') },
    @{ name = 'notes-dark';              args = @('--es', 'mode', 'dark', '--ez', 'dynamic', 'false', '--es', 'section', 'notes') },
    @{ name = 'notes-amoled';            args = @('--es', 'mode', 'dark', '--ez', 'dynamic', 'false', '--ez', 'amoled', 'true', '--es', 'section', 'notes') },
    @{ name = 'components-dark-violet';  args = @('--es', 'mode', 'dark', '--es', 'accent', 'violet', '--ez', 'dynamic', 'false', '--es', 'section', 'components') },
    @{ name = 'components-light-rose';   args = @('--es', 'mode', 'light', '--es', 'accent', 'rose', '--ez', 'dynamic', 'false', '--es', 'section', 'components') },
    @{ name = 'type-light-amber';        args = @('--es', 'mode', 'light', '--es', 'accent', 'amber', '--ez', 'dynamic', 'false', '--es', 'section', 'type') },
    @{ name = 'controls-dark-ocean';     args = @('--es', 'mode', 'dark', '--es', 'accent', 'ocean', '--ez', 'dynamic', 'false', '--es', 'section', 'controls') },
    @{ name = 'controls-light-forest';   args = @('--es', 'mode', 'light', '--es', 'accent', 'forest', '--ez', 'dynamic', 'false', '--es', 'section', 'controls') },
    @{ name = 'controls-dynamic-light';  args = @('--es', 'mode', 'light', '--ez', 'dynamic', 'true', '--es', 'section', 'controls') },
    @{ name = 'tone-light'; args = @('--es', 'mode', 'light', '--ez', 'dynamic', 'false', '--es', 'section', 'tone') },
    @{ name = 'tone-dark'; args = @('--es', 'mode', 'dark', '--ez', 'dynamic', 'false', '--es', 'section', 'tone') },
    @{ name = 'controls-dynamic-amoled'; args = @('--es', 'mode', 'dark', '--ez', 'dynamic', 'true', '--ez', 'amoled', 'true', '--es', 'section', 'controls') }
)
foreach ($s in $shots) {
    adb @adb shell am force-stop app.talkto.debug
    adb @adb shell am start -W -n app.talkto.debug/app.talkto.gallery.DesignGalleryActivity @($s.args) | Out-Null
    Start-Sleep -Milliseconds 1800
    $file = Join-Path $out ($s.name + '.png')
    cmd /c "adb -s $Serial exec-out screencap -p > `"$file`""
    "{0}  {1:N0} KB" -f $s.name, ((Get-Item $file).Length / 1KB)
}
