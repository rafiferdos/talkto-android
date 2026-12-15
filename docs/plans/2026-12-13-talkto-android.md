# talkto for Android: plan

## 0. Context

talkto is a Windows 11 voice-first note taker (Keep-style notes + fully local speech-to-text that also senses tone). This project is its phone version: same product, same data model (so a sync can be added later), native Android UI. Everything stays on the phone, models are downloaded in-app, nothing is bundled, no account, no cloud.

- Project folder (confirmed with you): `D:\dev\personal\android\talkto` (empty today). Desktop reference: `D:\dev\personal\desktop\talkto`.
- What I read: desktop `CLAUDE.md`, `REPORT.md`, `DESIGN.md`, `PRODUCT.md`, the V1 plan, all of `Talkto.Core`, the orb shader, `ToneRender`, `Motion`, the 144 unit-test names, the engine recipes (`runners.json`, `CMakePresets.json`, `build_kitten_asr_sdk.sh`, `build_aar.sh`, JNI + Java sources, `download.cc`, `plugin.cc`, `native_result.cc`, `tools/multimodal/android.cc`, `catalog.cc`). Two read-only sub-agents catalogued the desktop UI behaviour (strings, undo rules, editor rules, motion tokens, desktop bugs) and the engine's Android build details; their findings are folded into sections 3b and 7.
- Method: this plan, then M0 to M15 in section 9, each with an exit test I run and report with real numbers.

### What I found on this PC (read-only checks, 2026-12-13)
| Item | State |
|---|---|
| Android SDK / NDK / emulator / Gradle | **none installed** (no ANDROID_HOME, no `Sdk` folder). I install them (cmdline-tools, platform 36, build-tools 36, NDK r28+, CMake, emulator, x86_64 Google Play image) with `sdkmanager` into `D:\dev\android-sdk` (outside the repo, 98 GB free on D:) |
| JDK | Temurin 17.0.21 (AGP 9.x needs 17) |
| Present | adb 37.0.4 + scrcpy (WinGet), CMake 4.4.4, Ninja, Git 2.56, Python 3.12, Node, `gh`, VS Build Tools 2022 (not needed for Android) |
| Git Bash | has sed/awk/grep/tar/sha256sum/curl; **no** zip/unzip/patchelf/make. I use PowerShell, Python `zipfile`, Windows `tar.exe` and linker flags instead |
| RAM / disk | 15.1 GB RAM (Gradle + emulator must be budgeted), C: 103 GB, D: 98 GB, E: 29 GB free, long paths on |
| Emulator acceleration | CPU virtualisation on, a hypervisor is active, so WHPX (verified with `emulator -accel-check` at M0) |
| Phone | on 2026-12-13 the X200 showed as **`unauthorized`**; on 2026-12-15 `adb devices` lists **nothing**. Plug it in, enable USB debugging and accept "Allow USB debugging" (tick "Always allow"). M0 continues on the emulator until then |
| Skills here | all present (re-checked 2026-12-15): impeccable, **tastemaker**, **emil** (`emil-design-eng`, `animate`, `gestures`, `choreograph`, `mobile-native`, `animation-performance`), frontend-design, superpowers (brainstorming, writing-plans, executing-plans, TDD, systematic-debugging, verification), **feature-dev**, code-review, **pr-review-toolkit**, **commit-commands**, simplify, claude-md-management, episodic-memory, serena, rea, Context7 (reconnected). If one drops out mid-run I say so and continue with plain equivalents |

### Versions resolved from the Maven repos and Gradle today (not from memory)
AGP **9.5.3** (stable; 9.6 is alpha), Gradle **9.9.4**, Kotlin **2.5.0**, KSP **2.3.15**, Compose BOM **2026.12.00**, Material3 **1.5.0** stable (1.6 is alpha; Expressive APIs still need `@ExperimentalMaterial3ExpressiveApi`), Navigation Compose **2.10.2**, Hilt **2.61** + hilt-navigation-compose 1.4.0, **Room 3** (`androidx.room3`) **3.0.3** stable (Room 2.8.5 is the fallback), DataStore 1.3.0, Media3 **1.11.1** (1.12 is rc), Coil **3.7.0**, WorkManager 2.12.0, Glance appwidget **1.2.0**, Macrobenchmark 1.5.0, `sh.calvin.reorderable` **3.1.0** (drag reorder in staggered grids), coroutines 1.11.0, serialization 1.13.0, MockK 1.14.13, Turbine 1.2.1. Exact pins are re-resolved at M0 into `gradle/libs.versions.toml`.

## 1. Decisions (mine, with reasons)

| Decision | Choice | Why |
|---|---|---|
| applicationId | `app.talkto` (debug: `app.talkto.debug`) | neutral, no personal data in the APK; debug and release install side by side so tests never touch real notes |
| SDK levels | minSdk **29**, target/compile **36** (37 if the SDK manager lists a stable one) | the engine itself builds for `android-24`, but ggml is compiled for ARMv8.2 dotprod+fp16, which in practice means Android 10-era phones and newer; 29 also gives scoped storage and Photo Picker backport without legacy paths. A CPU without `asimddp`/`asimdhp` (checked via `getauxval(AT_HWCAP)`) gets "speech not supported on this phone" instead of a SIGILL. AGSL orb needs 33 with a fallback below |
| ABI | `arm64-v8a` only | the engine is arm64-only; keeps the APK small |
| Modules | `:app`, `:core:model` (pure Kotlin/JVM), `:core:data`, `:core:speech`, `:core:designsystem`, `:benchmark` | few on purpose (16 GB RAM, one Gradle daemon); `:core:model` is a straight port of `Talkto.Core`, so its tests run in seconds on the JVM |
| Navigation | Navigation Compose 2.10 inside `SharedTransitionLayout` | you fixed it; supports predictive back with shared elements |
| Database | Room 3 + bundled SQLite driver | same SQLite dialect as the desktop; repositories testable on the JVM (Robolectric) |
| Emulator | x86_64 Google Play image, `FakeSpeechEngine`; **all speech numbers come from the X200** | the engine is arm64-only and an arm64 image on this x86 PC is software-emulated and far too slow. A stated limit, not hidden |
| Test microphone | debug-only `FileAudioSource` (plays a WAV in real time), like the desktop's `TALKTO_TEST_AUDIO` | reproducible recording/IME tests; the real mic is still used for the screen-off test |
| Audio storage | 16 kHz mono PCM16 WAV (desktop-compatible), AAC later only if storage hurts | 1.9 MB per minute; the engine needs this format anyway |
| Backups / network | `allowBackup=false`, no analytics; internet only for model downloads (https enforced) and the optional AI-cleanup URL (http allowed only if you type an http address, with a warning) | "everything stays on the phone" |
| Secrets | AI API key encrypted with an Android Keystore AES-GCM key | desktop used DPAPI; same intent |

## 2. Architecture

```
:app                      Activities, Compose screens, ViewModels, Hilt wiring, services
  ui/home  ui/editor  ui/voice  ui/history  ui/wordlist  ui/models  ui/settings  ui/onboarding  nav/
  service/RecordingService (FGS microphone)   ime/TalktoImeService   tile/VoiceTileService
  widget/VoiceWidget (Glance)   share/ShareReceiverActivity   work/TrashPurgeWorker
:core:designsystem        theme (dynamic/presets/AMOLED), type, shapes, motion tokens, note colours,
                          Orb (AGSL + fallback), ToneText, undo snackbar, haptics helper
:core:data                Room schema + DAOs + repositories, FileStore (images/audio), DataStore settings,
                          ModelDownloader/ModelStore, SAF Markdown export, AiCleanupClient (OkHttp)
:core:speech              com.kittenml.multimodal.{Engine,Model,...} (the engine's 4 Java files, JNI names are fixed),
                          SpeechEngine interface, NativeSpeechEngine, FakeSpeechEngine, AudioSource (mic/file),
                          WavWriter, Recorder, DictationPipeline, SpeechEngineHolder
:core:model               pure Kotlin port of Talkto.Core: Note, NoteColors(+contrast), WordList, AnnotatedTranscript,
                          TranscriptionParser (two JSON shapes), ModelCatalog, OrbDynamics/OrbTone, Waveform,
                          NoteMarkdown/MarkdownExporter, InsertPreview, Wer, TrashPolicy
:benchmark                Macrobenchmark + Baseline Profile generator
```
- **MVVM, unidirectional**: a `ViewModel` per screen exposes one `StateFlow<UiState>` and takes `UiEvent`s; one-shot effects (snackbar, navigate, haptic) via a `Channel`; repositories return `Flow` from Room, writes are `suspend`.
- **One engine owner**: `SpeechEngineHolder` keeps the loaded model on a dedicated single thread, lazy-loads, **loads when the mic opens** (as the desktop warms the model while you speak), unloads after 5 idle minutes and on `onTrimMemory`, never holds two models.
- **One recorder**: `Recorder` (AudioRecord, 16 kHz mono PCM16, `VOICE_RECOGNITION`, 30 Hz level callback) used by `RecordingService` (voice notes, tile, widget, editor mic) and in-process by the IME.
- **Single process** (IME + service + UI share the engine). Engine calls cannot be cancelled (the JNI call blocks until the engine reports done), so callers carry a request token and discard late results.
- **R8**: full mode, keep rules only for `com.kittenml.multimodal.**` (JNI) plus Hilt/Room generated code; no reflection-heavy libraries.

**Dictation pipeline** (parity with desktop `DictationController`): `AudioSource -> Recorder (levels -> orb) -> stop -> too short (<300 ms) / silence check ("didn't hear anything") -> SpeechEngine.transcribe (PCM16 converted to float, language en|auto, control {"max_chunk_sec":30} over 55 s) -> TranscriptionParser -> WordList.apply -> optional AI cleanup (original kept on any failure) -> save DictationRecord + audio -> deliver: VoiceNote | EditorAppend | ImeCommit`. Rule from desktop review kept: once the engine returned text it is saved even if a later step fails. Recording stops at 10 minutes.

## 3. Data model (compatible with the desktop for a future sync)

Same table and column names as desktop schema 2 (`notes`, `note_items`, `labels`, `note_labels`, `note_images`, `dictations`, `words`) and the same value rules: ISO-8601 UTC string timestamps, colours stored by name (`Default, Red, Orange, Yellow, Green, Teal, Blue, DarkBlue, Purple, Pink, Brown, Gray`), `kind` = `text|list`, `tone`, `enrich_text`, `source_dictation_id`, `audio_path`, tags as a JSON string array, labels unique `NOCASE`, trash = `trashed_utc` (purged after 7 days; checked on start and by a daily WorkManager job).
Android-only additions (nullable/defaulted so the desktop can ignore them): `notes.uid` (UUID, the stable cross-device key a sync needs because integer ids differ per device), `notes.sort_order` (drag reorder inside pinned/unpinned groups; default 0 keeps the desktop order "pinned, then last edited"), `notes.rev`. File paths are stored **relative** (`images/…`, `audio/notes/…`). `docs/interchange.md` defines `talkto-export-v1.json` (notes + items + labels + images + words + dictations); a round-trip test pins it so a future sync needs no schema change.
Room: schema export on (`room3 { schemaDirectory }`), migration tests, `ON DELETE CASCADE`, search = LIKE over title/body/items/labels with the same wildcard escaping as `NoteStore.Query`.

## 3b. Behaviour carried over from the desktop (port spec)

Copied as-is so both apps behave the same; the full string table goes into `docs/port-spec.md` at M2 and becomes `strings.xml`.
- **Store rules**: Pin clears archived; Archive clears pinned; Trash clears both; Restore bumps `updated_utc`. Order `pinned DESC, sort_order, updated_utc DESC, id DESC`; Trash by `trashed_utc DESC`. Search: every term must match title, body, an item or a label (escaped `LIKE`).
- **Undo**: snackbar 6 s, a new message replaces the pending undo. Undoable: archive/unarchive, trash (restore re-pins or re-archives), batch archive, batch trash. Not undoable: pin, colour, copy, restore, delete forever.
- **Editor**: autosave debounced 600 ms; an empty new note is discarded; an emptied existing note goes to the trash ("Empty note moved to the trash"). Checklist: Enter adds the next item, Backspace on an empty item removes it, ticking moves the item to the end of "Completed" ("{n} completed item(s)"). Text to list = one item per line; list to text = items joined by `\n`. Mic append: list gets a new item, text gets `body.trimEnd() + "\n" + text`. Duplicate = title + " (copy)", images copied, no audio, no source. Copy text uses ☐/☑ for items.
- **Files**: images `images/yyyy/MM/yyyyMMdd-HHmmss-{6hex}{ext}`; dictation audio `audio/yyyy/MM/yyyyMMdd-HHmmss-fff.wav`; voice-note copy `audio/notes/{name}-{6hex}.wav`. Markdown export: frontmatter `created`, `updated`, `tags: [talkto, labels…, tone]`, `# Title`, `- [ ]`/`- [x]`; file `yyyy-MM-dd HHmm - <7-word slug>.md`, never overwrites (adds ` (2)`).
- **Dictation**: under 300 ms ignored; peak < 0.01 → "Didn't hear anything. Check your microphone." (no history row); warm-up 0.3 s silent clip if the engine idled > 4 min; empty result → "No speech detected." (status `empty`); history row saved before delivery; timer turns amber at 9:30, stops at 10:00.
- **Strings kept verbatim**: empty states ("Notes you add appear here", "Your archived notes appear here", "No notes in the trash / Notes you delete stay here for 7 days.", "No matching notes / Try other words, or turn off a filter.", `No notes with the label "{label}" yet`), snackbars ("Note archived", "Note moved to the trash", "Voice note saved. It sounded {tone}.", "Copied to the clipboard", "Saved {file}"), delete-forever dialog, Models page copy ("talkto ships without any speech model…", "Download ({size})", "Download paused…", "Use this model", "In use", "Remove {Name}?"), no-tone message ("No tone information for this recording: the model that heard it does not sense tone.").
- **Desktop bugs fixed here, not ported** (each gets a test): "Empty trash now" is reachable; the Trash batch bar offers only Restore and Delete forever; the selection outline is visible on every note colour; Archive view's action reads "Unarchive"; a voice note made inside a label view gets that label; the card's "Label" action opens a label picker; History shows the tone chips it computes; word-list and AI fixes also update `enrich_text` (word-level replace on the plain words, tags kept); the delete dialog uses singular for one note. The desktop REPORT gets a note listing them so the Windows app can follow.
- **Motion numbers from desktop `Motion.cs`**: ease `(0.2, 0, 0, 1)`; rise-in 220 ms from 12 dp with `min(i,14) × 28 ms` stagger (Android caps at 8 items × 18 ms); pop 200 ms from 0.96; glide 260 ms; overlay fade 150 ms; record-pill spring k 650, c 40. Grid: columns `clamp(floor((w+12)/252), 1, 6)` (in dp), gap 12, single column capped at 560 dp.

## 4. Screens, navigation and permissions

`MainActivity` (single activity, edge-to-edge, predictive back) hosts one `NavHost` inside `SharedTransitionLayout`.
| Route | Screen | Notes |
|---|---|---|
| `home` | Notes grid/list + `ModalNavigationDrawer` (Notes, Archive, Trash, labels, Edit labels, History, Word list, Models, Settings) | pinned section above "Others"; search bar; filter chips (Lists, Images, Voice, colour); FAB menu (Note, List, Voice) + record dock; selection mode swaps the top bar for the batch bar |
| `note/{id}?kind=` | Editor | card-to-editor container transform; predictive back |
| `labels/edit` | Edit labels | create, rename, delete |
| `history` | Dictation history | audio playback, copy, Save as note, delete, search |
| `wordlist` | Word list | find-and-replace entries |
| `models` | Models | sizes, download, progress, cancel, resume, switch, remove |
| `settings`, `settings/ai`, `settings/keepalive`, `settings/appearance` | Settings | theme, accent, AMOLED, language (English or auto), AI cleanup, Markdown folder, keep-alive guide |
| `onboarding` | First run | mic permission, pick + download a model, enable the keyboard, battery exemption |

Adaptive: window size classes drive structure (phone: drawer; tablet/foldable: permanent drawer or rail, two-pane list/editor); landscape works, no orientation lock.
Permissions: `RECORD_AUDIO`, `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MICROPHONE`, `POST_NOTIFICATIONS` (33+), `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `INTERNET`, `WAKE_LOCK`, `VIBRATE`; no storage permissions (Photo Picker, `TakePicture` via `FileProvider`, SAF tree for export).

## 5. Theme and design direction (impeccable + Material 3)

Mode: **Operate** (a task app). The desktop identity carries over: calm flat paper cards in 12 pastels, one living object (the orb) as the only drama, aurora-teal accent, ink panel `#14161C` behind the orb in both themes. Android rules from the impeccable Android reference: Material components only, system Back/predictive back, edge-to-edge insets, 48 dp targets, one FAB, snackbars for transient feedback, container transform card to editor, dark theme first-class, `sp` type, dynamic colour with a fallback.
- **Theme**: `MaterialExpressiveTheme` wrapped in one `TalktoTheme`; `MotionScheme.expressive()` for hero moments, standard for dense surfaces; system/light/dark; **Dynamic colour** (Android 12+) with a static fallback; **AMOLED** (true black surfaces); presets: Aurora teal (default fallback), Violet, Rose, Amber, Ocean, Forest. Note colours are data, not theme: the 12 names with the desktop's light/dark hexes, guarded by the ported contrast test (>= 4.5:1). Type: Material scale with one bundled, subsetted variable font (chosen at M4 with the `typeset` command; Roboto is the fallback), `sp` only. Reduced motion (animator scale 0) collapses springs to cross-fades and freezes the orb. Experimental Expressive APIs are used only behind `:core:designsystem` wrappers so a rename touches one module.
- **Impeccable runs** (at execution; its launcher downloads a binary on first run): `init` (PRODUCT.md, platform android), `shape` per major surface, `document` (DESIGN.md from the built code), `critique`/`audit` (native)/`polish` after M6, M9 and M13.
- **Motion principles** (Emil-style, written as numbers into `Motion.kt` and DESIGN.md): UI motion under 300 ms; springs for what a finger moves or what has weight (card to editor, FAB menu, drag), tweens only for opacity/colour; stiffness ~400 to 700, damping ratio 0.7 to 0.85; nothing grows from scale 0 (start 0.92 + fade); exits faster than entrances; no motion on repeated high-frequency actions (typing, ticking many items); first-load stagger 18 ms capped at 8 items; **haptics**: `GESTURE_START` on record start, `CONFIRM` on a saved voice note, `REJECT` on error, `SEGMENT_TICK` over reorder slots. Desktop numbers being ported: ease-out `(0.2, 0, 0, 1)`; rise-in 220 ms from 12 px; pop 200 ms from 0.96; layout glide 260 ms (becomes `animateItem()` springs); hover lift 2 px (becomes pressed elevation).
- **120 Hz**: stable keys, `derivedStateOf` for scroll-linked state, `graphicsLayer` lambdas for animation, no allocation in draw, Baseline Profile, Coil with size-bounded thumbnails; orb 60 fps while speaking, 30 fps at rest, not drawn when stopped.
- **Orb**: AGSL `RuntimeShader` (API 33+), a near line-for-line port of the desktop `OrbShader.cs` which I read in full: ball radius 0.74 in a -1..1 square on ink `#14161C`; glass body = haze pool + lit edge + soft highlight; 3 layers x 9 cells of drifting, twinkling dust (swirls while "thinking"); rim = halo + 3 crackling strands (3-harmonic wobble + hash jitter) + slow flare lobes + 3 sparks that fire more when you speak; tone-mapped. HLSL to AGSL is mechanical (`frac`->`fract`, `lerp`->`mix`, `atan2`->`atan(y,x)`, constant-bound loops). Uniforms `iResolution, iTime, iLevel, iSurge, iIntro, iSwirl, iTint, iHot, iPointer, iPointerPower` (the finger repels the dust). Motion maths is the ported `OrbDynamics` (JVM-tested); colour from `OrbTone`. Below API 33 or with animations off: a `drawBehind` radial-gradient + animated-rim fallback (tested on an API 29 AVD).
- **"How it sounded"** (`ToneRender.cs`): words inside an emotion/delivery span get a 4 dp rounded highlight of the tone tint at alpha 0x55 (**Calm is not tinted**); emphasis = weight (SemiBold/Bold/ExtraBold for 1/2/3+); pause = small glyph (long = larger); non-verbal event = outlined italic pill (`clear_throat` -> "clear throat"); tone chips = outlined pills with an 8 dp tint dot, one per distinct tone; label "Accent: american english"; cards show the dominant tone (`DominantTone`: emotions weigh x3, Calm needs 2+ words). Compose: `buildAnnotatedString` + `InlineTextContent`.

## 6. Android replacements for the desktop-only parts

**Rule that shapes everything** (Context7, developer.android.com): a `microphone` foreground service cannot be *created* from the background; it needs a visible activity, a widget tap or a notification tap. A Quick Settings tile click is not on the documented exemption list. So:
- **Voice note in the app**: the activity is visible, so start `RecordingService` (type `microphone`, `FOREGROUND_SERVICE_MICROPHONE` + `RECORD_AUDIO`). Ongoing notification with a Stop action, partial wake lock, keeps recording with the screen off, stays foreground through transcription, then posts "Voice note saved" and stops.
- **Quick Settings tile** `VoiceTileService`: click -> `startActivityAndCollapse(PendingIntent)` (API 34+) / `(Intent)` below, opening `MainActivity` with `ACTION_START_VOICE_NOTE`, which starts recording at once and shows the orb. `StatusBarManager.requestAddTileService` (API 33+) offers "Add tile" from Settings.
- **Home screen widget** (Glance 1.2; 2x1 mic button and a 4x1 New note / Voice variant): tap -> the same action. Widget taps are an exemption, but the activity route is the default because it also shows the orb and a visible Stop; both verified on the X200.
- **Voice keyboard (IME)** `TalktoImeService`: Compose in the IME window (lifecycle, saved-state and view-model-store owners set on the window decor view, which `ComposeView` requires). Keys: large mic, switch-keyboard (`switchToPreviousInputMethod()`, falling back to the picker), backspace, enter/action; state line with the desktop capsule's states: listening (live level), transcribing, done (shows the inserted words), error ("Didn't hear anything. Check your microphone."). Insert with `currentInputConnection.commitText`. Records in-process (an IME with a visible window may use the mic); if `RECORD_AUDIO` is missing it opens the app's `PermissionActivity` (an IME cannot show a dialog); mic disabled in password and no-personalised-learning fields; history saving skipped there. Haptics on start/stop.
- **Share target** `ShareReceiverActivity` (translucent): `ACTION_SEND` text/plain and image/\*, `ACTION_SEND_MULTIPLE` image/\*; creates the note (images copied into app storage) and opens it.
- **OriginOS keep-alive guide** (`settings/keepalive`, step 4 of onboarding): `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, then guarded deep links to vivo/iQOO pages (`com.vivo.permissionmanager`, `com.iqoo.secure`: background start / "High background power consumption"), each behind `resolveActivity` + try/catch with a fallback to the app-info page, and plain steps ("lock talkto in Recents", "allow background activity"). Menu names differ by OS version (dontkillmyapp.com, Biolovision and Salestrail guides disagree), so the exact path is verified on the X200 and unverifiable parts are listed in REPORT.md.

## 7. Speech engine on Android

**Build (all verified by reading the recipes; the build itself is M1).** The Kitten ASR SDK for Android is `git fetch` of llama.cpp at pin `9048bad8d6e3a0f9f1726e238e451181c7e02613` + `git apply models/kitten_asr/kasr/llama.cpp.patch` + `cmake -G Ninja` with the NDK toolchain (`ANDROID_ABI=arm64-v8a`, `GGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16`, `ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON`) + `cmake --install --component sdk`; then the engine's `android` CMake preset builds `libmultimodal.so` (Ninja, `android-24`, `c++_static`, `MM_CPU_ISA=NEON`, `MM_BUILD_SERVER=OFF`, `MM_BUILD_TESTS=OFF`; the preset's default `MM_MODELS` is `stub;kokoro`, so I **override it with `-DMM_MODELS="stub;kitten_asr"`**). The llama.cpp checkout uses `core.autocrlf=false` or the patch fails to apply. The SONAME is checked with `llvm-readelf -d` (must be unversioned `libmultimodal.so`). That is the same shape as the desktop `engine-setup.ps1`, with no bash-only logic. Only `packaging/android/build_aar.sh` is Linux-bound (`patchelf`, `linux-x86_64`, `zip`); I do not need an AAR: I copy the `.so` files into `jniLibs/arm64-v8a`, set the SONAME with a linker flag, compile `multimodal_jni.cc` with the NDK's Windows clang, and use the 4 Java files as source. Script: `scripts/engine/build-android.ps1`, pinned to the desktop's engine commit `02580f2` so both apps parse the same output.

**JNI API** (`Engine.java`/`Model.java`): `new Engine(threads, cpuset, lanesJsonPath)`, `engine.load(name, pack, mode, optionsJson)`, `model.transcribe(float[] pcm, 16000, language, prompt, Timestamps, controlJson)`; errors throw `MultimodalException`; blocking, not cancellable, no progress callback. Facts from reading the native side that shape the Kotlin wrapper:
- **`lanes.json` is mandatory**: copied from assets to `filesDir` and passed in; without it every load fails with `MM_ERR_NO_BACKEND`. Kitten uses mode `default`.
- **`threads` and `cpuset` in the `Engine` constructor are ignored** by `mm_engine_create`. Threads go per model in `optionsJson`: Kitten `{"runtime":"native","threads":N}`; Parakeet/Qwen3 `{"runtime":"speech_cpp","threads":N}`. N = performance-core count, ported from `tools/multimodal/android.cc` (CPUs whose `cpu_capacity` ≥ half the max), measured against the default (kasr: half the cores) on the X200.
- **Pack path**: Kitten = the precision **folder** (`manifest.json` format `kitten-asr-gguf-v1` + `encoder.gguf` + `decoder.gguf`); Parakeet/Qwen3/Whisper = the `.gguf` **file** (a folder makes Whisper silently open the f16 file).
- **`Engine.close()` during a transcribe is a use-after-free**: `SpeechEngineHolder` closes only on its own thread after the current call returns. Each Kitten model serves one request at a time (FIFO).
- **Limits**: Kitten input 8–48 kHz, 60 s per call, up to 600 s with `control_json {"max_chunk_sec":N}` (N in 10..300; I use 30); beyond 60 s without it → `MM_ERR_AUDIO_TOO_LONG`. Chunk texts are joined with no separator, so the wrapper inserts a space where a chunk boundary glues two words (unit-tested). Timestamps NONE or SEGMENT only. Parakeet/Qwen3 (sherpa): hard 60 s, no control, so longer clips are split by the app on silence. Whisper: exactly 16 kHz, 1800 s, `{"vad":bool}`.
- **CPU guard**: before `System.loadLibrary`, check `getauxval(AT_HWCAP)` for `asimddp` and `asimdhp` (a tiny JNI-free check via `/proc/cpuinfo` features as backup).

**The in-process JSON is not the HTTP server's JSON.** `transcribe` returns `{"text", "segments":[{start,end,text}], "fields":[{text, language, accent, enrich_text, emotions, delivery, word_level_annotations}]}` (the Kitten plugin sets `fields_json` to the annotated object). A straight port of the desktop `TranscriptionParser` (which reads `segments[].enrich_text`) would silently produce no tags, no tone chip, no orb colour. So the Kotlin parser accepts both shapes, each with a golden fixture, and **M1's exit test requires `fields[0].enrich_text` to carry an accent or a pause/Calm tag** (the desktop TTS clip produced both).

**Models** (Hugging Face `KittenML/multimodal.cpp-ggufs`, public and not gated; checked via the API just now): Tiny int4 = `KittenASR-Tiny-GGUF/int4/{encoder.gguf 110,208,352 B, decoder.gguf 245,095,872 B, manifest.json}`; Small int4 = encoder 214,392,384 B + decoder 396,700,544 B (about 611 MB, the desktop's "583 MB"); Medium int4 = encoder 355,709,248 B + decoder 1,107,404,672 B (about 1.46 GB); Parakeet v3 `…-q4_k.gguf` 363,627,424 B; Qwen3-ASR `…-q4_k.gguf` 511,168,128 B; Whisper Turbo `…-q4_k.gguf` 474,515,136 B. The Kotlin `ModelDownloader` reimplements `multimodal pull`: URL `https://huggingface.co/KittenML/multimodal.cpp-ggufs/resolve/9025ae152bcb1b31e920fb7471da9e5d773012a8/<file>` (pinned revision), per-file SHA-256 copied from the engine's `tools/gguf-release.json` into a Kotlin table, Range resume, `.part` then atomic rename, free-space check, cancel. Only Kitten Small and Medium sense tone (Tiny returns `{text, language}` only), shown on the Models page as on desktop. M1 uses an adb-pushed pack from the desktop cache; whether `pack` is the precision folder or a file for the Parakeet/Qwen3/Whisper runners is settled in M1/M7b.
**Extra runners (M7b)**: Parakeet and Qwen3 come from `speech.cpp`, Whisper from `whisper.cpp`, each with its own ggml. One process holding three ggml copies is untested ground (`build_aar.sh` insists on ggml linked statically inside `libspeech.so`); add them one at a time, check `llvm-readelf --dyn-syms` for exported `ggml_*` symbols, use one STL for every library (the preset says `c++_static`, `runners.json` says `c++_shared`), list a runner in `SupportedRunners` only after it really transcribes on the X200, and fall back to a second bound process if they clash. Failures are shown as "not available in this version" with the reason, like the desktop's Indic models.
**Performance expectation (to be measured, not assumed)**: engine docs list a Pixel 9 at 3.1 s (Tiny int4), 5.3 s (Small int4) and 9.4 s (Medium int4) for an 11 s clip, Parakeet 2.9 s; the X200 (Dimensity 9400) should be faster. Phone RAM: Small ~1.6 GB loaded, Medium ~3.1 GB (desktop catalog), so unload-on-idle and `onTrimMemory` matter on a phone that kills big processes.
**APK size**: native libs dominate; measured at M14 with compressed vs uncompressed `.so` packaging (`useLegacyPackaging`) and reported.

## 8. Risks (ranked) and how each is retired early

| # | Risk | Impact | Retire by |
|---|---|---|---|
| R1 | Building multimodal.cpp for Android on a Windows host | blocks speech | **M1 is an engine spike before any UI**. Fallbacks in order: (a) fix what the host breaks (path length, `core.autocrlf` on the patch, as the desktop run did); (b) upstream `android-arm64` release artifact; (c) ship the upstream server binary as `lib*.so` in `nativeLibraryDir` and talk over loopback exactly like the desktop (allowed by your rule; JNI stays the target) |
| R1b | In-process JSON lacks the server's `segments[].enrich_text` | silent loss of tone feature | two-shape parser + fixtures + M1 exit test (section 7) |
| R1c | Several ggml copies / mixed C++ runtimes in one process | blocks extra models | M7b procedure (section 7); Kitten alone ships first |
| R1d | Model packs/download on a phone: resume, partial files, space, checksum | shapes M7 | `ModelDownloader` described in section 7, unit-tested against a local HTTP server; foreground-only with a notification so it is cancellable |
| R1e | Engine calls cannot be cancelled | UX | request tokens, discard late results, one engine thread, load on mic open |
| R2 | Emulator cannot run arm64-only code at useful speed | limits evidence | UI/IME/service/storage on the emulator with `FakeSpeechEngine`; speech numbers on the X200 and labelled so; if the phone is not connected when a measurement is due I say so and continue |
| R3 | OriginOS kills app/service (screen-off recording, IME latency) | user-visible | FGS + wake lock + keep-alive guide; 10-minute **real-mic** screen-off test on the X200 |
| R4 | Phone RAM (Small ~1.6 GB, Medium ~3.1 GB) | kills | idle unload, `onTrimMemory`, Medium labelled "needs about 4 GB free", peak RSS (`VmHWM`) reported |
| R5 | Material 3 Expressive partly experimental | churn | stable M3 1.5.0 components by default; Expressive opt-in behind `:core:designsystem` |
| R6 | Room 3 and AGP 9 are new to me | low-medium | Context7 for every API; Room 2.8.5 and a pinned AGP are the fallbacks; no kapt |
| R7 | Gradle + KSP + Compose on 16 GB RAM with an emulator running | slow builds | `-Xmx3g` daemon, Kotlin daemon 2 GB, config cache, emulator capped near 3 GB / 4 cores; no Android Studio |
| R8 | OriginOS may block `adb install` (vivo "Install via USB", vivo account prompts) | blocks device tests | ask you at M0; fall back to `adb push` + on-device install |
| R9 | Kitten licence "not stated by the authors" | info | shown on the Models page like desktop; `THIRD-PARTY-NOTICES.md` |
| R10 | Scope: a multi-week product | schedule | independently committed milestones, each with an exit test; a failing milestone is reported, not cut |

## 9. Build order (each milestone: Context7 lookups -> failing tests first for logic -> implement -> build -> run on emulator/X200 -> `/code-review` + fixes -> exit test -> commit -> memory note)

| M | Name | Exit test (must be green, real numbers recorded) |
|---|---|---|
| M0 | Toolchain + skeleton | SDK/NDK/emulator installed by script; `./gradlew :app:assembleDebug` OK; app launches on emulator **and X200**; `git init`, first commit, CLAUDE.md, PRODUCT.md (impeccable init) |
| M1 | **Engine spike** | `libkasr.so`, `libmultimodal.so`, `libmultimodal_jni.so` built for arm64 here from engine commit `02580f2`; instrumented test on the X200 loads Kitten Small int4 (adb-pushed pack) and transcribes the desktop TTS clip; `fields[0].enrich_text` carries an accent or pause/Calm tag; golden fixture saved; time + `VmHWM` recorded; findings in CLAUDE.md |
| M2 | `:core:model` port + tests | ported desktop tests green on the JVM (section 10a) |
| M3 | Data layer | Room schema = desktop tables (+uid/sort_order/rev); repositories, FileStore, settings; Robolectric tests for CRUD, search, filters, trash purge, labels, reorder, interchange round-trip, migration |
| M4 | Design system + theme | theme switcher (system/light/dark/AMOLED/dynamic/presets); screenshot of all 12 note colours in both themes; contrast test |
| M5 | Notes home | grid/list, pinned/others, search, filters, drawer + labels, archive/trash, selection + batch, undo snackbar, empty states; Compose UI tests green on the emulator |
| M6 | Editor | text + checklist (ticked items move to "Completed"), images (picker, camera, share), colour, labels, autosave, card-to-editor transition, predictive back, **drag reorder** (grid + checklist), duplicate, copy text, Markdown export to the picked folder; UI tests green; impeccable critique |
| M7 | Models + download | list, download, cancel, resume, remove, switch with real sizes; downloader tested against a local server; one real model downloaded on the X200 |
| M7b | Extra models (Parakeet v3, Qwen3 ASR, Whisper Turbo) | per section 7; each proven on the X200 or shown "not available" with the reason |
| M8 | Recording + voice notes | `Recorder`, WAV, `RecordingService`, pipeline, voice note with playable audio, word list + AI cleanup; FakeSpeech UI tests on emulator; real speech on the X200 |
| M9 | Orb + "How it sounded" + player + History + Word list | orb on API 33+ and fallback on an API 29 AVD; tone-view screenshots; Save as note; find/replace; impeccable critique |
| M10 | Settings + onboarding + keep-alive guide | all settings persist; export folder picker; AI cleanup against a local fake server |
| M11 | Voice keyboard (IME) | types into Chrome (test page) + Messages on the emulator, and Chrome + Messages (+ WhatsApp with your go-ahead) on the X200, via the file audio source; screenshots |
| M12 | Tile + widget + share target | tile starts a voice note, widget starts one, text and image shares create notes |
| M13 | Motion, haptics, a11y, adaptivity | TalkBack labels, font scale 1.3, landscape + tablet AVD, reduced-motion path; impeccable audit + polish |
| M14 | Performance + release | Baseline Profile; Macrobenchmark cold start and scroll jank on a 500-note grid (X200); R8 release build, APK size, release launches |
| M15 | Proof + report | screenshots of every main screen in light and dark; speech benchmark (Small + Medium, 1-minute clip, peak RAM, WER); REPORT.md; `/simplify`; final commit |

### 10a. Desktop tests ported to Kotlin (names kept; counts from `tests/Talkto.Core.Tests`, 144 in total)
Ported (about 100): `AnnotatedTranscriptTests` 7 (incl. the real engine response fixture), `TranscriptionParserTests` 7, `WordListTests` 8, `MarkdownExporterTests` 7, `NoteStoreTests` 21 (v1-to-v2 upgrade becomes a Room migration test; round-trip; pinned order; archive/trash views; search needing every word with wildcard escaping; filters; delete returns files; shared audio file kept; deleted-while-editing becomes a new note; `Unreferenced`; **trash purge by age**; labels rename/delete/duplicate refusal; `IsEmpty`; **colour contrast >= 4.5:1 in both themes**; unknown colour -> Default; checklist to task-list Markdown; export never overwrites), `OrbDynamicsTests` 10, `WaveformTests` 5, `MiscTests` 15 (WAV header, settings round trip and corrupt-file backup, AI cleanup keeps the original on every failure), `StorageTests` 11 (history + word list). Replaced: `MasonryTests` 6 (Compose staggered grid -> layout smoke test), `PastePreviewTests` 6 (-> `InsertPreview`), `EngineClientTests` 14 (HTTP -> `NativeSpeechEngine` contract tests + golden JNI JSON). Dropped (Windows-only): `HotkeyTests` 15, `HandsFreeTests` 12.

## 10. Test plan (what runs where; numbers are reported, never guessed)

| What you asked for | How | Where |
|---|---|---|
| Unit tests: repositories, word list, Markdown export, trash expiry, tone-tag parsing | JUnit5 + Turbine; `:core:model` on the plain JVM, `:core:data` with Robolectric + `BundledSQLiteDriver` (in-memory Room); ported desktop cases first, then Android additions (sort order, uid, relative paths, interchange round trip) | PC, `./gradlew test` |
| Compose UI tests: notes, labels, search, multi-select, undo | `ui-test-junit4` + Hilt test rules, in-memory DB, `FakeSpeechEngine`; one class per feature | emulator, `./gradlew connectedDebugAndroidTest` |
| Speech engine: time for a 1-minute clip with Kitten Small and Medium, peak RAM, accuracy against a known text | instrumented `SpeechBenchmarkTest` with the 58.9 s Windows-TTS clip and reference text (same generator as desktop `make-test-audio.ps1`, Windows PowerShell 5.1 + SAPI), cold + 3 warm runs, `VmHWM` from `/proc/self/status`, WER from `Wer`; JSON pulled over adb | **X200** (stated in REPORT.md). A real human-voice clip is flagged "not tested" unless you record one |
| Keyboard types into Chrome, WhatsApp, Messages | UI Automator + `adb`: focus a field, `ime set app.talkto/.ime.TalktoImeService`, press the mic key, play the WAV through `FileAudioSource`, read the field back from a UI dump, screenshot. **Target rule (adapted from your desktop CLAUDE.md):** Chrome = a throwaway local test page I serve myself; Messages and WhatsApp hold your real conversations, so I **never press Send, never open a contact I did not create**, type only into a draft I clear afterwards; WhatsApp only if you open "Message yourself" and leave the cursor in the field, otherwise "run by you" | emulator: Chrome + Messages; X200: Chrome + Messages (+ WhatsApp with your go-ahead). Unverifiable = listed as not tested |
| Recording keeps going with the screen off for 10 minutes | **primary run with the real microphone** on the X200 (a clip played from this PC's speakers beside the phone, or you talking), because `FileAudioSource` never touches the mic and cannot detect Android silencing it. A watcher logs `AudioRecordingConfiguration.isClientSilenced()` and the RMS level every 5 s. Pass = WAV length within 1 s of 600 s, non-silent, never silenced, service still foreground, process alive. A second run on the emulator with `FileAudioSource` proves only the service/wake-lock logic | X200 (primary) + emulator |
| Macrobenchmark: cold start and scroll jank on a 500-note grid | `:benchmark` with `StartupTimingMetric` + `FrameTimingMetric`; a debug-only seeder inserts 500 mixed notes; Baseline Profile on/off comparison | **X200** (emulator numbers would mislead; if only the emulator is available the report says so) |
| Release build with R8: APK size, launches fine | `assembleRelease` with a throwaway local keystore, `apkanalyzer` size, install + launch + open every main screen via a UI Automator smoke script | emulator + X200 |
| Screenshots of every main screen, light and dark | `adb exec-out screencap` after `cmd uimode night yes/no` (also font scale 1.3); files in `docs/screenshots/`, listed in REPORT.md; I also offer a private Artifact gallery so you can view them on one page | emulator + X200 |

## 11. How I will execute, and what I need from you

1. On approval: `git init` in `D:\dev\personal\android\talkto`; commit this plan as `docs/plans/2026-12-13-talkto-android.md` plus a short `docs/superpowers/specs/2026-12-13-talkto-android-design.md` pointing at it (your brief is the spec). No remote and no push, since you did not ask for one.
2. Per milestone, in order: Context7 lookup of each API I am about to use -> failing test first where there is logic (superpowers TDD; the desktop tests are the oracle) -> implement, navigating with Serena (if its Kotlin language server will not start I say so and use Read/Edit) -> build -> install, run, screenshot and read logcat with the `rea` ADB tools (`install_adb_package`, `start_adb_app`, `capture_adb_screen`, `read_adb_logcat`; plain `adb` for `input`/`shell`/`pull`) -> `/code-review` + `pr-review-toolkit` on the milestone diff and fix findings -> `verification-before-completion` (re-run the exit test and read its output) -> one commit (`commit-commands`) stating the measured result -> a memory note. Failures: `systematic-debugging`. A milestone that cannot meet its exit test is reported as failed in REPORT.md.
3. Skills per step (all available now): `feature-dev` drives each UI feature (explore → architect → implement → review); `superpowers:test-driven-development` for logic; `tastemaker` + `impeccable` (shape, critique, audit, polish) for the visual direction at M4/M5 and the critiques at M6, M9, M13, translated to Compose/Material, never web code; `emil:emil-design-eng`, `emil:animate`, `emil:gestures` (drag reorder, predictive back, swipe), `emil:choreograph` (card→editor, FAB menu, orb intro) and `emil:animation-performance` (120 Hz) for motion; `code-review` + `pr-review-toolkit:review-pr` (silent-failure-hunter on the engine/download/recording code) after each milestone, findings fixed before the commit; `commit-commands:commit` for the milestone commits; `simplify` before the final report; `episodic-memory` + the memory folder for key decisions and measured results. A skill or tool that fails mid-run is named in REPORT.md and replaced by its plain equivalent.
4. CLAUDE.md (claude-md-management) created at M0 and revised at M1, M8, M11, M14 with the non-obvious bits (engine build quirks, FGS rules, OriginOS findings). Rules inherited from the desktop CLAUDE.md: never WSL/Ubuntu; report measured numbers only; look up current API docs before writing code; tests never touch real data (debug applicationId suffix, test data folder).
5. Device safety: I never uninstall or clear data of anything except `app.talkto*`; on the X200 I never touch your other apps, and any system setting I change (font scale, night mode, animation scales) is read first and restored; I only send keys or taps to talkto or to a test page I create.
6. **From you:** (a) now, accept the USB-debugging prompt on the X200 (tick "Always allow"); on vivo also enable "USB debugging (Security settings)" and "Install via USB" if present (some firmwares ask for a vivo account) and keep the screen unlocked while I install; (b) at M1, M8, M11, M14 keep the phone plugged in and unlocked, and leave it alone for the 10-minute run (one run plays audio from this PC's speakers; tell me if that is a problem); (c) WhatsApp only with your go-ahead; (d) the emulator takes about 4 GB RAM and 10 GB disk, capped so the PC stays usable.
7. Out of scope as you said: reminders, sync, sharing/collaboration, the Accessibility floating bubble.

## 12. Verification and deliverables
- End-to-end checks are the exit tests above plus the final pass in M15. `REPORT.md` (modelled on the desktop one) contains: summary table, measured numbers, what works, what failed, known issues, not-tested list, screenshots index, and the exact commands:
```powershell
# one-time toolchain (script installs SDK, NDK, CMake, emulator image into D:\dev\android-sdk)
pwsh scripts\setup-android-sdk.ps1
# native speech libraries (arm64) from the pinned engine commit
pwsh scripts\engine\build-android.ps1
# build, test, install, run
.\gradlew.bat :app:assembleDebug test
.\gradlew.bat connectedDebugAndroidTest           # emulator running
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n app.talkto.debug/app.talkto.MainActivity
# benchmarks and release
.\gradlew.bat :benchmark:connectedBenchmarkAndroidTest
.\gradlew.bat :app:assembleRelease
```
- Files this plan will create: the Gradle build and version catalog, the six modules, `scripts/` (SDK setup, engine build, test-audio generation, screenshot and smoke scripts), `docs/` (plan, spec, interchange, results, screenshots), `CLAUDE.md`, `PRODUCT.md`, `DESIGN.md`, `REPORT.md`, `THIRD-PARTY-NOTICES.md`.
- Reused from the desktop (ported, not invented): `NoteColors`, `AnnotatedTranscript`, `TranscriptionParser`, `WordList`, `NoteMarkdown`/`MarkdownExporter`, `ModelCatalog`, `OrbDynamics`/`OrbTone`, `Waveform`, `AiCleanupClient` prompt and fallback rules, the `NoteStore` query semantics, the 7-day trash rule, and the test suite.
