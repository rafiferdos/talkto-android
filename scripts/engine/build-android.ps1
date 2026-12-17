# Builds the arm64 speech libraries (libkasr.so, libmultimodal.so, libmultimodal_jni.so) on Windows with the NDK's
# own toolchain: the same recipe as the engine's tools/build_kitten_asr_sdk.sh + packaging/android/build_aar.sh, minus
# the Linux-only AAR packaging (patchelf, zip). The engine checkout is read-only here; every output goes to engine-build\.
#   pwsh scripts\engine\build-android.ps1 [-Step all|llama|kasr|core|jni|vulkan|install]
# -Step vulkan (after the others) builds libkasr_vk.so: the same libkasr with ggml's Vulkan backend. It keeps the SONAME libkasr.so, so an app that loads it
# first gives it to libmultimodal. It needs the MSVC build tools (the shader generator runs on this PC) and two Khronos header repos it fetches at pinned commits.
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

function Pinned($url, $dir, $commit) {
    if (-not (Test-Path (Join-Path $dir '.git'))) { Run git @('init', '-q', $dir); Run git @('-C', $dir, 'config', 'core.autocrlf', 'false') }
    if ("$(& git -C $dir rev-parse HEAD 2>$null)".Trim() -ne $commit) {
        Run git @('-C', $dir, 'fetch', '--quiet', '--depth=1', $url, $commit)
        Run git @('-C', $dir, 'checkout', '--quiet', '--detach', $commit)
    }
}

if ($Step -eq 'vulkan') {
    $vk = Join-Path $Work 'vk'
    Pinned 'https://github.com/KhronosGroup/Vulkan-Headers.git' (Join-Path $vk 'Vulkan-Headers') '29f979ee5aa58b7b005f805ea8df7a855c39ff37'
    Pinned 'https://github.com/KhronosGroup/SPIRV-Headers.git' (Join-Path $vk 'SPIRV-Headers') '2a9b6f951c7d6b04b6c21fe1bf3f475b68b84801'
    # the shader generator is a PC program built during the cross build: give cmake the MSVC environment
    $vcvars = Get-ChildItem "${env:ProgramFiles(x86)}\Microsoft Visual Studio\2022\*\VC\Auxiliary\Build\vcvars64.bat", "$env:ProgramFiles\Microsoft Visual Studio\2022\*\VC\Auxiliary\Build\vcvars64.bat" -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $vcvars) { throw 'MSVC build tools (vcvars64.bat) not found' }
    foreach ($line in (cmd /c "`"$($vcvars.FullName)`" >nul && set")) { if ($line -match '^([^=]+)=(.*)$') { Set-Item "env:$($Matches[1])" $Matches[2] } }
    $spirv = Join-Path $vk 'spirv-install'
    Run cmake @('-S', (Join-Path $vk 'SPIRV-Headers'), '-B', (Join-Path $vk 'spirv-build'), '-G', 'Ninja', "-DCMAKE_INSTALL_PREFIX=$spirv")
    Run cmake @('--install', (Join-Path $vk 'spirv-build'))
    $sysroot = Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\sysroot'
    $vkBuild = Join-Path $Work 'kasr-vk-build'
    $vkSdk = Join-Path $Work 'kasr-vk-sdk'
    Run cmake @('-S', (Join-Path $EngineSrc 'models\kitten_asr\kasr'), '-B', $vkBuild, '-G', 'Ninja', '-DCMAKE_BUILD_TYPE=Release',
        "-DKASR_LLAMA_DIR=$llama", '-DGGML_METAL=OFF', '-DGGML_HIP=OFF', '-DGGML_CUDA=OFF', '-DGGML_VULKAN=ON',
        "-DVulkan_INCLUDE_DIR=$((Join-Path $vk 'Vulkan-Headers\include') -replace '\\','/')",
        "-DVulkan_LIBRARY=$((Join-Path $sysroot 'usr\lib\aarch64-linux-android\29\libvulkan.so') -replace '\\','/')",
        "-DVulkan_GLSLC_EXECUTABLE=$((Join-Path $Ndk 'shader-tools\windows-x86_64\glslc.exe') -replace '\\','/')",
        "-DSPIRV-Headers_DIR=$((Join-Path $spirv 'share\cmake\SPIRV-Headers') -replace '\\','/')",
        "-DCMAKE_FIND_ROOT_PATH_MODE_PACKAGE=BOTH",
        "-DCMAKE_TOOLCHAIN_FILE=$toolchainFile", '-DANDROID_ABI=arm64-v8a', '-DANDROID_PLATFORM=android-29',
        '-DANDROID_STL=c++_static', '-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON', '-DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16')
    Run cmake @('--build', $vkBuild, '--target', 'kasr', '--parallel', $Jobs)
    Run cmake @('--install', $vkBuild, '--component', 'sdk', '--prefix', $vkSdk)
    $vkLib = Join-Path $out 'libkasr_vk.so'
    Copy-Item (Join-Path $vkSdk 'lib\libkasr.so') $vkLib -Force
    Run (Join-Path $tc 'llvm-strip.exe') @('--strip-unneeded', $vkLib)
    & (Join-Path $tc 'llvm-readelf.exe') -dW $vkLib | Select-String 'SONAME|NEEDED'
    $leaked = @(& (Join-Path $tc 'llvm-nm.exe') -D --defined-only $vkLib | Select-String ' ggml_').Count
    Write-Host "exported ggml_ symbols: $leaked"
    if ($leaked -ne 0) { throw 'libkasr_vk.so exports ggml symbols' }
    Copy-Item $vkLib (Join-Path $PSScriptRoot '..\..\core\speech\src\main\jniLibs\arm64-v8a\libkasr_vk.so') -Force
}

if (Want 'jni') {
    $coreLib = Get-ChildItem $coreBuild -Recurse -Filter 'libmultimodal.so' | Select-Object -First 1
    if (-not $coreLib) { throw 'libmultimodal.so not found after the core build' }
    Copy-Item $coreLib.FullName $out -Force
    Copy-Item (Join-Path $kasrSdk 'lib\libkasr.so') $out -Force
    $jni = Join-Path $out 'libmultimodal_jni.so'
    $src = Join-Path $Work 'jni-src\packaging\android\jni'
    New-Item -ItemType Directory -Force $src | Out-Null
    Copy-Item (Join-Path $EngineSrc 'packaging\android\jni\multimodal_jni.cc') $src -Force
    $patched = Join-Path $src 'multimodal_jni.cc'
    # its own repo, so git apply does not resolve the paths against the app repo around it (and skip the patch silently)
    $jniSrc = Join-Path $Work 'jni-src'
    if (-not (Test-Path (Join-Path $jniSrc '.git'))) { Run git @('init', '-q', $jniSrc) }
    Run git @('-C', $jniSrc, 'apply', (Join-Path $PSScriptRoot 'patches\jni-vulkan.patch'))
    if (-not (Select-String -Path $patched -Pattern 'MM_DEVICE_VULKAN' -Quiet)) { throw 'the JNI Vulkan patch did not apply' }
    Run (Join-Path $tc 'aarch64-linux-android24-clang++.cmd') @('-std=c++17', '-O2', '-fPIC', '-shared', "-I$(Join-Path $EngineSrc 'core\include')",
        $patched, "-L$out", '-lmultimodal', '-static-libstdc++', '-llog',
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
