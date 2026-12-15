# talkto for Android: report

Phone version of the Windows talkto: voice-first Keep-style notes with local speech-to-text and tone sensing. Built 2026-12-15; version 0.3.0 (live voice page) added 2026-12-16. Numbers below were measured; anything not measured is under "Not tested".

## What was built
| Area | State |
|---|---|
| Notes home | masonry grid / list, pinned and others, search, Lists/Images/Voice/Colour chips, drawer with labels, Archive, Trash (7-day purge, "Empty trash"), multi-select (pin, colour, archive, trash, restore, delete forever, select all, copy, duplicate), 6-second undo, empty states |
| Editor | text and checklist notes (ticked items move to Completed), 12 colours, labels, pictures (Photo Picker), pin, archive, trash, autosave (600 ms), text<->list conversion |
| Voice | record button, microphone foreground service (wake lock, Stop notification), pipeline (ignores < 300 ms, reports silence, word list, history row, audio, note with tone), playable audio, "How it sounded" view (tinted words, emphasis, pauses, sounds, tone chips, accent) |
| Models | in-app download of Kitten Tiny / Small / Medium: resumable, SHA-256 verified, free-space check, https only; select, remove |
| Speech engine | KittenML multimodal.cpp built for arm64 with the NDK on Windows, called over JNI; CPU guard (needs dot-product + FP16), performance-core thread count, lazy load, unload after 5 idle minutes and on memory trim. A demo engine is used on non-arm64 (emulator) |
| Voice keyboard | input method with mic key, switch-keyboard, backspace, enter; off in password fields |
| Live voice page (0.3) | recording opens a full-screen page: Gradient Waves behind, your words in very big type as you speak (sentence by sentence, the open sentence pale and italic), each word coloured by the tone Kitten heard (red anger, yellow laughing, orange excitement, blue sad, ...), pause / done / discard / copy / text size, haptic tick per sentence |
| Floating bubble (0.3) | Strands orb over other apps (draggable, parks on an edge, drop on the cross to hide, tap to dictate, long-press opens talkto); still picture when idle |
| More (0.3) | tone filter chip and a mood strip on voice-note cards, "add by voice" to continue a note, launcher shortcut, 2x1 home-screen widget |
| Other entry points | Quick Settings tile (opens the app, which starts recording), share target (text and images) |
| History / Word list | dictation history with search, copy, save as note, delete; find-and-replace word list |
| Settings | theme (system/light/dark), dynamic colour, AMOLED, 6 accents, speech language, keep-alive guide for OriginOS, privacy note |
| Data | Room 3 on the desktop's table layout (+ uid, sort_order, rev), relative file paths, `talkto-export-v1.json` (docs/interchange.md) |

## Measured
| Check | Result |
|---|---|
| `:core:model` JVM tests | 137 pass, 0 fail (segmenter, live transcript, mood, tone colours, bubble maths added in 0.3) |
| `:core:designsystem` JVM tests | 10 pass (every accent readable >= 4.5:1 on 10 role pairs in light, dark, AMOLED; note colours >= 4.5:1) |
| `:core:data` instrumented (API 36 emulator) | 37 pass |
| `:app` instrumented tests (emulator) | 56 pass: notes, search/filters, tone filter, multi-select, undo, labels, editor, voice pipeline, live pipeline (sentences, pause, discard, fallback, append), live page, word list |
| Downloader tests (local server) | 5 pass: full download, resume after a dropped connection, bad checksum removed, https-only, remove |
| Release APK (R8, arm64 only) | 12.2 MB, signed with a local key. Debug APK 85.7 MB |
| Native libraries | libkasr 6.24 MB, libmultimodal 0.85 MB, libmultimodal_jni 0.45 MB (stripped), SONAME unversioned, 16 KiB aligned |
| Cold start | 2.15 s on the x86_64 emulator running the arm64 release build through translation (not a phone figure) |

## Not tested (needs the Vivo X200, or was not built)
- **Live transcription on the real engine** (0.3): the live page was run end to end on the emulator with a pretend voice and the scripted demo engine (screenshots in `docs/screenshots/v0.3/`). Not measured: how long a partial look at an open sentence takes with Small or Medium, whether it slows the final transcripts, CPU and battery during a long recording, and the real emotion colours from a human voice. Run `pwsh scripts\run-speech-spike.ps1`, then speak for a minute.
- The floating bubble on OriginOS (overlay permission screens, background-start rules) and on Android 13+ phones other than the emulator; the Android 10 to 12 fallbacks (plain glow and layered waves) were written but not rendered on a device.
- The home-screen widget was registered but not placed on a launcher; the shortcut was only checked in `dumpsys shortcut`.
- **Real transcription on a phone**: time for a 1-minute clip with Small and Medium, peak RAM, accuracy against a reference. The engine loads on the emulator but crashes at the first dot-product/FP16 instruction (the emulator's CPU translation lacks them), so only a real phone can run it. `pwsh scripts\run-speech-spike.ps1` runs the check and writes numbers to `docs/results/`.
- Voice keyboard typing into Chrome, WhatsApp and Messages; the keyboard renders and its keys are wired, but dictation through it was not exercised.
- 10-minute screen-off recording with the real microphone; OriginOS behaviour.
- Macrobenchmark (cold start, scroll jank on 500 notes), TalkBack, font scale 1.3, landscape/tablet.
- Quick Settings tile click (needs a live shade); the share target was tested through adb.
- Parakeet, Qwen3 ASR and Whisper Turbo are listed as "not available in this version yet": each must first transcribe on the phone.

## Not built
Drag-to-reorder (the data layer supports `sort_order`), camera capture, Markdown export to a chosen folder, optional AI cleanup, the AGSL glass orb (the Strands orb is used instead), card-to-editor shared-element transition and predictive-back polish, Baseline Profile, WorkManager trash worker (the trash is purged whenever the home opens).

## Known issues and decisions
See `docs/deviations.md`. Notable: the first ten milestones' reviews fixed hangs on hostile WAV chunk sizes, an endless export loop, unsafe import paths and invalid YAML tags. Impeccable reports a newer version (v4.13.16) than installed (4.8.2); it was not updated.

## Commands
```powershell
# one-time: SDK, NDK, emulator image into D:\dev\android-sdk
pwsh scripts\setup-android-sdk.ps1 -Packages 'platform-tools,emulator,platforms/android-37.2,build-tools/36.0.0,ndk/27.3.13750724,system-images/android-36/google_apis_playstore/x86_64'
# native speech libraries (arm64) from the desktop engine checkout, then into core/speech/jniLibs
pwsh scripts\engine\build-android.ps1 -Step all ; pwsh scripts\engine\build-android.ps1 -Step install
# build, test
.\gradlew.bat :app:assembleDebug :core:model:test :core:designsystem:testDebugUnitTest
.\gradlew.bat :core:data:connectedDebugAndroidTest :app:connectedDebugAndroidTest   # emulator running
# release (needs keystore.properties, see app/build.gradle.kts)
.\gradlew.bat :app:assembleRelease
# install and run
adb install -r app\build\outputs\apk\release\app-release.apk
adb shell am start -n app.talkto/.MainActivity
# speech check on a phone, design screenshots
pwsh scripts\run-speech-spike.ps1
pwsh scripts\shoot-gallery.ps1
```
Screenshots: `docs/screenshots/`.
