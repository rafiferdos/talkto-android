# Downloads the prebuilt sherpa-onnx Android libraries (arm64-v8a and x86_64) into core/speech/src/main/jniLibs.
# The Kotlin API files in core/speech/src/main/java/com/k2fsa/sherpa/onnx are committed (copied from the same tag); keep both on one version.
param([string]$Version = '2.0.4')
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$tmp = Join-Path ([IO.Path]::GetTempPath()) "sherpa-$Version"
New-Item -ItemType Directory -Force $tmp | Out-Null
$tar = Join-Path $tmp 'android.tar.bz2'
if (-not (Test-Path $tar)) { Invoke-WebRequest "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$Version/sherpa-onnx-v$Version-android.tar.bz2" -OutFile $tar }
tar -xjf $tar -C $tmp ./jniLibs/arm64-v8a ./jniLibs/x86_64
foreach ($abi in 'arm64-v8a', 'x86_64') {
    $dest = Join-Path $root "core/speech/src/main/jniLibs/$abi"
    New-Item -ItemType Directory -Force $dest | Out-Null
    foreach ($lib in 'libonnxruntime.so', 'libsherpa-onnx-jni.so') { Copy-Item (Join-Path $tmp "jniLibs/$abi/$lib") $dest -Force }
}
Write-Host "sherpa-onnx $Version libraries installed. Check: llvm-nm -D --defined-only <lib> | grep -c ' ggml_' must print 0."
