# M1: engine spike

Status on 2026-12-15: **build half done and measured; the transcription half (exit test) is pending the Vivo X200**, which `adb devices` does not list.

## What was built, on Windows, with the NDK's own toolchain (no WSL, no AAR)
`pwsh scripts\engine\build-android.ps1` (steps `llama`, `kasr`, `core`, `jni`, `install`), engine commit `02580f2`, NDK r27d (27.3.13750724), arm64-v8a, android-24, `c++_static`, ggml compiled for `armv8.2-a+dotprod+fp16`.

| Library | Size unstripped | Size stripped | SONAME | LOAD alignment |
|---|---|---|---|---|
| libkasr.so | 72.97 MB | 6.24 MB | libkasr.so | 0x4000 (16 KiB) |
| libmultimodal.so | 6.97 MB | 0.85 MB | libmultimodal.so (unversioned, as predicted) | 0x4000 |
| libmultimodal_jni.so | 0.43 MB | 0.45 MB | none (not needed) | 0x4000 |

Total native payload about 7.5 MB. `libmultimodal.so` needs only `libkasr.so` plus libc/libm/libdl; no `libc++_shared`, no OpenMP.
Build quirks: llama.cpp fetched at pin `9048bad8` with `core.autocrlf=false`, the engine patch applied cleanly; the android preset's default `MM_MODELS=stub;kokoro` is overridden with `stub;kitten_asr`. Nothing in the desktop engine checkout was modified (all output in git-ignored `engine-build\`).

## Model pack
Kitten Small int4 downloaded from `KittenML/multimodal.cpp-ggufs` at revision `9025ae15…` into git-ignored `models-cache\`; all three SHA-256 values equal `tools/gguf-release.json` (encoder 214,392,384 B, decoder 396,700,544 B, manifest 583 B). Pack path is `KittenASR-Small-Enhanced-GGUF/int4` (not `KittenASR-Small-GGUF`).

## Emulator pre-check (functional only, not a result)
The x86_64 emulator runs the arm64 libraries through `libndk_translation`. It proved: the libraries load, JNI binds, `Engine.buildInfo()` returns `{"version":"0.1.0","git_sha":"02580f246b22","abi":1,"isa":"NEON","models":["stub-tts","stub-asr","kitten-asr-tiny","kitten-asr-small-enhanced","kitten-asr-medium-enhanced"]}`. The test then died with **SIGILL inside libkasr.so** about 9 s after the model started loading: the translation layer reports CPU features `fp, asimd, aes, pmull, crc32, atomics` and has no `asimddp`/`asimdhp`, which ggml's dot-product and FP16 kernels need. Consequences: transcription cannot be tested on the emulator (as planned, the emulator uses `FakeSpeechEngine`), and a phone without those two features must be refused before loading (`getauxval(AT_HWCAP)` guard, plan section 7).

## Exit test still to run (on the X200)
`pwsh scripts\run-speech-spike.ps1` builds the test APK, stages the pack, runs `EngineSpikeTest` and pulls `m1-result.json` + `m1-raw.json` into `docs\results\`. Pass = non-empty text, `fields[0].enrich_text` with a tone tag or accent, cold and warm timings, `VmHWM` recorded.
