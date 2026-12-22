# Builds libtalkto_diarize.so (who speaks when) with the Windows NDK, against the libonnxruntime.so that scripts\fetch-sherpa.ps1 installed.
#   pwsh scripts\build-diarize.ps1 [-Abi arm64-v8a,x86_64]
param([string[]]$Abi = @('arm64-v8a', 'x86_64'), [string]$Ndk = 'D:\dev\android-sdk\ndk\27.3.13750724', [string]$Ort = '1.28.2')
$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$inc = Join-Path $root "engine-build\ort-$Ort"
New-Item -ItemType Directory -Force $inc | Out-Null
foreach ($h in 'onnxruntime_c_api.h', 'onnxruntime_cxx_api.h', 'onnxruntime_cxx_inline.h', 'onnxruntime_float16.h', 'onnxruntime_ep_c_api.h', 'onnxruntime_error_code.h') {
    $to = Join-Path $inc $h
    if (-not (Test-Path $to)) { Invoke-WebRequest "https://raw.githubusercontent.com/microsoft/onnxruntime/v$Ort/include/onnxruntime/core/session/$h" -OutFile $to }
}
$bin = Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin'
$src = Join-Path $root 'scripts\engine\diarize-jni'
foreach ($a in $Abi) {
    $target = @{ 'arm64-v8a' = 'aarch64-linux-android29'; 'x86_64' = 'x86_64-linux-android29' }[$a]
    $libs = Join-Path $root "core\speech\src\main\jniLibs\$a"
    $out = "$libs\libtalkto_diarize.so"
    & "$bin\clang++.exe" "--target=$target" -shared -fPIC -O2 -std=c++17 -fvisibility=hidden -static-libstdc++ -s "-I$src" "-I$inc" "$src\diarize_jni.cpp" "$src\sherpa-onnx\csrc\nemotron-diarization.cc" "$libs\libonnxruntime.so" '-Wl,--exclude-libs,ALL' '-Wl,-z,max-page-size=16384' -o $out
    if ($LASTEXITCODE -ne 0) { throw "build failed ($a)" }
    Write-Host "installed $out ($((Get-Item $out).Length) bytes)"
}
