# Builds the arm64 speech libraries (libkasr.so, libmultimodal.so, libmultimodal_jni.so) on Windows with the NDK's
# own toolchain: the same recipe as the engine's tools/build_kitten_asr_sdk.sh + packaging/android/build_aar.sh, minus
# the Linux-only AAR packaging (patchelf, zip). The engine checkout is read-only here; every output goes to engine-build\.
#   pwsh scripts\engine\build-android.ps1 [-Step all|llama|kasr|core|jni|install]
param(
    [string]$EngineSrc = 'D:\dev\personal\desktop\talkto\engine\multimodal.cpp',
    [string]$Ndk = 'D:\dev\android-sdk\ndk\27.3.13750724',
    [string]$Work = (Join-Path $PSScriptRoot '..\..\engine-build'),
    [string]$Step = 'all',
    [int]$Jobs = 4
)
$ErrorActionPreference = 'Stop'
$Work = [IO.Path]::GetFullPath($Work)
$LlamaPin = '9048bad8d6e3a0f9f1726e238e451181c7e02613'
$EnginePin = '02580f2'
$env:ANDROID_NDK = $Ndk
$tc = Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin'
$toolchainFile = (Join-Path $Ndk 'build\cmake\android.toolchain.cmake') -replace '\\', '/'
$llama = Join-Path $Work 'llama.cpp'
$kasrBuild = Join-Path $Work 'kasr-build'
$kasrSdk = Join-Path $Work 'kasr-sdk'
$coreBuild = Join-Path $Work 'mm-build'
$out = Join-Path $Work 'out\arm64-v8a'

function Run($exe, [string[]]$a) { & $exe @a; if ($LASTEXITCODE -ne 0) { throw "$exe failed ($LASTEXITCODE): $($a -join ' ')" } }
function Want($s) { $Step -eq 'all' -or $Step -eq $s }

$head = (& git -C $EngineSrc rev-parse --short HEAD).Trim()
if ($head -ne $EnginePin) { Write-Warning "engine checkout is at $head, the desktop app is pinned to $EnginePin" }
New-Item -ItemType Directory -Force $Work, $out | Out-Null

if (Want 'llama') {
    if (-not (Test-Path (Join-Path $llama 'ggml\include\ggml.h'))) {
        Remove-Item $llama -Recurse -Force -ErrorAction SilentlyContinue
        Run git @('init', '-q', $llama)
        Run git @('-C', $llama, 'config', 'core.autocrlf', 'false')
        Run git @('-C', $llama, '-c', 'http.version=HTTP/1.1', 'fetch', '--quiet', '--depth=1', 'https://github.com/ggml-org/llama.cpp.git', $LlamaPin)
        if ((& git -C $llama rev-parse FETCH_HEAD).Trim() -ne $LlamaPin) { throw 'llama.cpp fetch returned a different revision' }
        Run git @('-C', $llama, 'checkout', '--quiet', '--detach', 'FETCH_HEAD')
        $patch = Join-Path $EngineSrc 'models\kitten_asr\kasr\llama.cpp.patch'
        Run git @('-C', $llama, 'apply', '--check', $patch)
        Run git @('-C', $llama, 'apply', $patch)
    }
    Write-Host "llama.cpp ready at $llama"
}

if (Want 'kasr') {
    Run cmake @('-S', (Join-Path $EngineSrc 'models\kitten_asr\kasr'), '-B', $kasrBuild, '-G', 'Ninja', '-DCMAKE_BUILD_TYPE=Release',
        "-DKASR_LLAMA_DIR=$llama", '-DGGML_METAL=OFF', '-DGGML_HIP=OFF', '-DGGML_CUDA=OFF',
        "-DCMAKE_TOOLCHAIN_FILE=$toolchainFile", '-DANDROID_ABI=arm64-v8a', '-DANDROID_PLATFORM=android-24',
        '-DANDROID_STL=c++_static', '-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON',
        '-DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16')
    Run cmake @('--build', $kasrBuild, '--target', 'kasr', '--parallel', $Jobs)
    Run cmake @('--install', $kasrBuild, '--component', 'sdk', '--prefix', $kasrSdk)
}

if (Want 'core') {
    # The preset's default MM_MODELS is stub;kokoro: override it, only the Kitten ASR runner is wanted.
    Run cmake @('-S', $EngineSrc, '--preset', 'android', '-B', $coreBuild, '-DMM_MODELS=stub;kitten_asr', "-DMM_KITTEN_ASR_ROOT=$kasrSdk",
        '-DMM_BUILD_CLI=OFF')
    Run cmake @('--build', $coreBuild, '--target', 'multimodal_core', '--parallel', $Jobs)
}

if (Want 'jni') {
    $coreLib = Get-ChildItem $coreBuild -Recurse -Filter 'libmultimodal.so' | Select-Object -First 1
    if (-not $coreLib) { throw 'libmultimodal.so not found after the core build' }
    Copy-Item $coreLib.FullName $out -Force
    Copy-Item (Join-Path $kasrSdk 'lib\libkasr.so') $out -Force
    $jni = Join-Path $out 'libmultimodal_jni.so'
    Run (Join-Path $tc 'aarch64-linux-android24-clang++.cmd') @('-std=c++17', '-O2', '-fPIC', '-shared', "-I$(Join-Path $EngineSrc 'core\include')",
        (Join-Path $EngineSrc 'packaging\android\jni\multimodal_jni.cc'), "-L$out", '-lmultimodal', '-static-libstdc++', '-llog',
        "-Wl,-rpath-link,$out", '-Wl,-z,max-page-size=16384', '-Wl,--no-undefined', '-o', $jni)
    Run (Join-Path $tc 'llvm-strip.exe') @('--strip-unneeded', $jni)
    # Evidence the Android loader needs: SONAME unversioned, NEEDED list, 16 KiB LOAD alignment.
    foreach ($so in Get-ChildItem $out -Filter '*.so') {
        Write-Host "== $($so.Name)  $([math]::Round($so.Length/1MB,2)) MB"
        & (Join-Path $tc 'llvm-readelf.exe') -dW $so.FullName | Select-String 'SONAME|NEEDED'
        (& (Join-Path $tc 'llvm-readelf.exe') -lW $so.FullName | Select-String 'LOAD') | ForEach-Object { ($_.Line -split '\s+')[-1] } | Sort-Object -Unique | ForEach-Object { "  LOAD align $_" }
    }
}

if (Want 'install') {
    $dest = Join-Path $PSScriptRoot '..\..\core\speech\src\main\jniLibs\arm64-v8a'
    New-Item -ItemType Directory -Force $dest | Out-Null
    Copy-Item (Join-Path $out '*.so') $dest -Force
    # libkasr/libmultimodal are built with symbols (73 MB); the APK only needs the dynamic symbols.
    Get-ChildItem $dest -Filter '*.so' | ForEach-Object { & (Join-Path $tc 'llvm-strip.exe') '--strip-unneeded' $_.FullName }
    Write-Host "installed into $dest"
}
