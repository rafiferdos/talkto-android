# Installs the Android SDK pieces talkto needs into D:\dev\android-sdk (outside the repo).
# Idempotent: re-running skips what is installed. Usage: pwsh scripts\setup-android-sdk.ps1 [-ListOnly]
param(
    [string]$Sdk = 'D:\dev\android-sdk',
    [string]$CmdlineToolsZip = 'commandlinetools-win-17093898_latest.zip',
    [string]$Packages = '',   # comma-separated, e.g. 'platform-tools,emulator' (pwsh -File cannot pass arrays)
    [switch]$ListOnly
)
$ErrorActionPreference = 'Stop'
$sdkmanager = Join-Path $Sdk 'cmdline-tools\latest\bin\sdkmanager.bat'

if (-not (Test-Path $sdkmanager)) {
    New-Item -ItemType Directory -Force $Sdk | Out-Null
    $zip = Join-Path $env:TEMP $CmdlineToolsZip
    if (-not (Test-Path $zip)) { Invoke-WebRequest "https://dl.google.com/android/repository/$CmdlineToolsZip" -OutFile $zip }
    $tmp = Join-Path $Sdk '_cmdline-tmp'
    Remove-Item $tmp -Recurse -Force -ErrorAction SilentlyContinue
    Expand-Archive $zip $tmp
    New-Item -ItemType Directory -Force (Join-Path $Sdk 'cmdline-tools') | Out-Null
    Move-Item (Join-Path $tmp 'cmdline-tools') (Join-Path $Sdk 'cmdline-tools\latest')
    Remove-Item $tmp -Recurse -Force
}

$env:ANDROID_HOME = $Sdk
$env:ANDROID_SDK_ROOT = $Sdk
if ($ListOnly) { & $sdkmanager --sdk_root=$Sdk --list; exit 0 }

# 'y' answers every licence prompt; the licences are Google's standard SDK terms.
(1..30 | ForEach-Object { 'y' }) | & $sdkmanager --sdk_root=$Sdk --licenses | Out-Null
$list = @($Packages -split ',' | ForEach-Object { $_.Trim(" '`"") } | Where-Object { $_ })
if ($list.Count -gt 0) { & $sdkmanager --sdk_root=$Sdk @list }
& $sdkmanager --sdk_root=$Sdk --list_installed
