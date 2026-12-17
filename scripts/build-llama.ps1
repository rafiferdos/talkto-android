# Builds libllama_jni.so (llama.cpp at the pin in engine-build\llama.cpp, plus scripts\engine\llama-jni) with the Windows NDK only.
# ggml and llama are static and hidden; the nm check fails if any ggml_ or llama_ symbol is exported.
#   pwsh scripts\build-llama.ps1 [-Abi arm64-v8a|x86_64]
param(
    [ValidateSet('arm64-v8a', 'x86_64')][string]$Abi = 'arm64-v8a',
    [string]$Ndk = 'D:\dev\android-sdk\ndk\27.3.13750724',
    [int]$Jobs = 4
)
$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$llama = Join-Path $root 'engine-build\llama.cpp'
$jniSrc = Join-Path $root 'scripts\engine\llama-jni'
$build = Join-Path $root "engine-build\llama-jni-$Abi"
$out = Join-Path $root "app\src\main\jniLibs\$Abi"
if (-not (Test-Path (Join-Path $llama 'include\llama.h'))) { throw "llama.cpp checkout missing at $llama (run build-android.ps1 -Step llama first)" }

$tc = Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin'
$toolchainFile = (Join-Path $Ndk 'build\cmake\android.toolchain.cmake') -replace '\\', '/'
$arch = @{ 'arm64-v8a' = @('android-24', @('-DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16')); 'x86_64' = @('android-24', @('-DGGML_NATIVE=OFF', '-DGGML_AVX=OFF', '-DGGML_AVX2=OFF', '-DGGML_FMA=OFF', '-DGGML_F16C=OFF', '-DGGML_AVX512=OFF')) }[$Abi]
$hide = '-fvisibility=hidden -fvisibility-inlines-hidden'

$cmakeArgs = @('-S', $jniSrc, '-B', $build, '-G', 'Ninja', '-DCMAKE_BUILD_TYPE=Release',
    "-DLLAMA_DIR=$llama", "-DCMAKE_TOOLCHAIN_FILE=$toolchainFile", "-DANDROID_ABI=$Abi", "-DANDROID_PLATFORM=$($arch[0])",
    '-DANDROID_STL=c++_static', '-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON', "-DCMAKE_C_FLAGS=$hide", "-DCMAKE_CXX_FLAGS=$hide") + $arch[1]
& cmake @cmakeArgs
if ($LASTEXITCODE -ne 0) { throw "cmake configure failed ($Abi)" }
& cmake --build $build --target llama_jni --parallel $Jobs
if ($LASTEXITCODE -ne 0) { throw "build failed ($Abi)" }

$lib = Join-Path $build 'libllama_jni.so'
$nm = Join-Path $tc 'llvm-nm.exe'
$exported = @(& $nm -D --defined-only $lib)
$ggml = @($exported | Where-Object { $_ -match ' ggml_' }).Count
$llamaSyms = @($exported | Where-Object { $_ -match ' llama_' }).Count
Write-Host "exported ggml_ symbols: $ggml, llama_ symbols: $llamaSyms"
if ($ggml -ne 0 -or $llamaSyms -ne 0) { throw "libllama_jni.so exports llama or ggml symbols" }

New-Item -ItemType Directory -Force $out | Out-Null
Copy-Item $lib (Join-Path $out 'libllama_jni.so') -Force
Write-Host "installed $out\libllama_jni.so ($((Get-Item $lib).Length) bytes)"
