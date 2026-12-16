# talkto for Android

Phone version of the Windows app in `D:\dev\personal\desktop\talkto`: voice-first Keep-style notes, local speech-to-text (KittenML multimodal.cpp over JNI) that also senses tone. Everything stays on the phone. The approved plan is `docs/plans/2026-12-13-talkto-android.md`; read its section 9 (milestones) before starting work.

## Rules
- **Phase execution is complete or it is failed, never partial.** When the user asks to execute a phase of a plan, finish every item of that phase yourself: no leftovers for later phases, no "remaining" list, no decisions pushed to the user. Fix every bug you find on the way in that phase's area, write the tests, run the exit test, and fix what is red. When a decision is needed, ask the advisor and act on it. Only a real external block (a device that is not connected, a permission only the user can give) may stay open, and then the phase is reported as failed for that item with the reason, not as done.
- Never use or suggest WSL or Ubuntu. Windows host: PowerShell, Git Bash, CMake + Ninja + the NDK's Windows clang.
- Report measured numbers only. A milestone that misses its exit test is reported as failed.
- Look up current API docs (Context7) before writing code that uses a library. Versions here postdate older knowledge.
- Tests never touch real data: debug build is `app.talkto.debug`; only uninstall or clear `app.talkto*` packages on a device.
- Never press Send in Messages or WhatsApp; type into drafts only. Models are downloaded in the app, never bundled.

## Toolchain (this PC)
- SDK `D:\dev\android-sdk` (set `sdk.dir` in the git-ignored `local.properties`), AVDs in `D:\dev\android-avd` (`ANDROID_AVD_HOME`). Install or extend with `pwsh scripts\setup-android-sdk.ps1 -Packages 'a,b'` (comma string, not an array; `sdkmanager` is deprecated and uses `platforms/android-37.2` style ids).
- NDK `27.3.13750724` (r27d, what the engine's CI uses). JDK 17 (Temurin).
- Emulator `talkto_api36` (x86_64 Play image, 3 GB, 4 cores): `emulator -avd talkto_api36 -no-window -no-audio -gpu host -no-snapshot`. Speech only runs on the arm64 phone; the emulator uses a fake engine.
- Build: `.\gradlew.bat :app:assembleDebug`; install with `adb install -r app\build\outputs\apk\debug\app-debug.apk`; run `adb shell am start -n app.talkto.debug/app.talkto.MainActivity`.

## Build quirks found (keep)
- AGP 9 has built-in Kotlin: do **not** apply `org.jetbrains.kotlin.android`. Use `compileSdk { version = release(37) { minorApiLevel = 2 } }`: current Compose UI 1.13 and core-ktx 1.19 require compileSdk 37.1+. `targetSdk` stays 36.
- Hilt 2.61 (latest) bundles kotlin-metadata-jvm 2.4.x and fails on Kotlin 2.5 ("maximum supported version is 2.4.0"). `app/build.gradle.kts` forces `kotlin-metadata-jvm` to the Kotlin version on every configuration. Drop that block once Hilt ships a newer reader.
- Gradle 9.9.4, Kotlin 2.5.0, KSP 2.3.15, Compose BOM 2026.12.00; pins live in `gradle/libs.versions.toml`.
- Gradle daemon is capped (`-Xmx3g`, Kotlin 2 GB): 15 GB RAM shared with the emulator.

## Live page, bubble (0.3), rules worth keeping
- Live text is chunked, not streamed: `Segmenter` (core:model) cuts sentences on 700 ms of quiet (12 s max, cut at the quietest frame), `VoiceController` transcribes each when it closes and previews the open one every 0.8 s. Any failed sentence means the whole clip is transcribed at the end.
- Every start path goes through the visible activity (a mic service cannot be created from the background; an overlay does not change that). The bubble, tile, widget and shortcut send `ACTION_START_VOICE` with the per-install token.
- Shader composables stop their frame loop with reduced motion (or `animate = false`): Compose tests must provide `LocalReducedMotion = true` or they never go idle. A parked bubble is a still picture.
- `ksp.incremental=false` in `gradle.properties`: the incremental KSP snapshot kept failing ("Number of loaded files in snapshots differs"). If it still happens, delete `*/build/kspCaches`.
- `adb shell input` and uiautomator work for driving the emulator; `python` cannot see Git Bash `/tmp`, use the scratchpad.

## Overlay (0.3.5), rules worth keeping
- A tap on the bubble does not open the app. `BubbleService` records in its own process (`VoiceController.startHere`): it is promoted to `specialUse|microphone` whenever talkto is on screen (only when RECORD_AUDIO is granted), which keeps microphone access in the background. Without the microphone type a tap goes through `VoiceTrampolineActivity` (invisible, finishes at once) and `RecordingService`.
- The voice panel is 12 stacked blur `Dialog` windows (`TYPE_APPLICATION_OVERLAY`, `setBackgroundBlurRadius`) plus one Compose window with the gradient and `ToneSentences`, plus a chips window. It is touchable on purpose (Android 12+ drops touches that pass through another app's opaque overlay): a tap on it stops, or puts the result away.
- Sentences use `ToneStyle` (solid background, white or ink text at 4.5:1, emoji at the top-start corner). `ToneColors` is only the bright-on-ink tint for waves, orb and strips.
- OriginOS freezes background test processes (`am_app_frozen`): never run the instrumented engine spike on the X200. Use the debug `EngineBenchActivity` (`am start -n app.talkto.debug/app.talkto.gallery.EngineBenchActivity -e model <id> -e clip tts-10s --ei runs 3`, result in logcat tag `Bench`). The overlay permission there is a "Floating window" switch in Settings; `appops set` does not work.

## Design (0.4), rules worth keeping
- The world is "a late-night session log" (`.impeccable/surfaces/*.md` has the direction contract, `DESIGN.md` the tokens). Neutrals come only from the ink ramp in `core/designsystem/.../Ink.kt`; saturated colour is the accent (live and active state) and the tone colours, nothing else. Display type is Bricolage Grotesque, times and counts JetBrains Mono, text Roboto Flex. Icons are Lucide (`com.composables.icons.lucide`), never Material icons. Frosted glass (Haze, `Glass.kt`) only on a screen's top bar and the dock.
- Every secondary screen uses `TalktoScreen` (glass bar, content padded by `slot.topPad`, `slot.source` on the scrolling list) and `Group`. Tests find things by tag: keep `new-text`, `new-list`, `new-voice`, `note-<id>`, `mood-strip`, `drawer-*`.
- The tone spine (`ToneSpine`) and the tone blocks (`ToneSentence`, `ToneRunList`) are the signature; they use `ToneStyle` (solid background, emoji, text colour at 4.5:1). Do not colour words individually.
- Cleanup: `CleanupService` runs after transcription and the word list, never throws, keeps the spoken words on any failure and says so (`VoiceState.Done.cleanupNote`). On-device inference is `LocalCleanup` (a stub until llama.cpp is built in); the server option is `RemoteCleanup` (https, or plain http only inside your own network; the key is sealed with `SecretBox`).
- Native runners other than Kitten (whisper.cpp, speech.cpp, llama.cpp) must be built with Windows NDK only (no WSL), ggml static and hidden (`-fvisibility=hidden`, `-Wl,--exclude-libs,ALL`), and every shipped `.so` must pass `llvm-nm -D --defined-only <lib> | grep -c " ggml_"` = 0 (checked for libkasr and libmultimodal*: 0). Then load Kitten, the new runner and the cleanup model one after another in one process on the phone before the model is marked supported.

## Capture and 0.5 rules worth keeping
- Words go missing in transcription, not in storage (the full WAV is always kept). `Segmenter` judges frames by RMS against the room's noise floor (`MIN_THRESHOLD`/`MAX_THRESHOLD`, estimates not yet tuned on the phone), sentences are contiguous, and `Gain` lifts a quiet voice before every `engine.transcribe`. Keep spans contiguous and never drop a sentence silently.
- `VoiceController.origin`: only `Origin.App` makes a note; bubble, keyboard and tile save a dictation only (`DictationRecord.origin`, `enrichText`). Undo deletes the dictation.
- `ToneParagraph` draws toned sentences inline in one text (backgrounds from `TextLayoutResult`, emoji on the corner): never one row per sentence. `ToneRunList` stays for History and the IME.
- Editor (0.7 P3): one text, tone is a lens. `ToneAnchor.anchor(enrichText, liveText)` maps the model's tags onto the words as they stand; the editor paints a 40 % underlay + emoji from `onTextLayout` (`RichBody(spans, lens)`), never `addSpanStyle`, so tone never enters `body_html`. Toggle tags `editor-view-tones` (lens on) / `editor-view-plain` (off) move with state; shown only if `ModelCatalog` tones flag (null model counts as yes) and spans are non-empty. `ToneAnchor.dominant` sets `note.tone` on save (editor, cleanup, append). Model chip `editor-model-chip` opens `ModelSheet` (hear again, preview, Apply, Undo).
- Format bar (0.7 P4, `FormatBar.kt`): flat pill, tags `format-*` (`format-bold`, `format-colour`, `format-swatch-<name>`, `format-size-s|m|l|xl`, ...). It scrolls sideways: tests `performScrollTo()` before clicking. No Quote (library has none). Every format goes through one `RichTextState` call, so lens on or off is the same format.
- Tests that make a `SettingsRepository` change the process-wide `ToneRules.current`; restore it in `@After` (HomeToneTest broke on this).
- Orb looks live in `OrbStyles` (core:model) and `TalktoOrb` (designsystem); call `TalktoOrb`, not `StrandsOrb`, so the user's choice (`LocalOrbStyle`) applies. HypnoticCanvas shaders are CC BY-NC-SA: do not add them.
- `ModelStore.active()` is the model for a recording (Auto quality/speed or the user's choice); do not read `selected` directly when transcribing.
- `KeyboardWatchService` (accessibility) only reads window types and the focused field to type a result; never password fields.

## 0.6 rules worth keeping
- Speech models other than Kitten run on sherpa-onnx (`SherpaSpeechEngine`, packs in `SherpaPacks`, routed by `RoutingSpeechEngine`); every file is pinned to a Hugging Face revision and SHA-256. Check any new model by running it for real (the debug `EngineBenchActivity` downloads and times a model: `-e model <id> -e clip <fixture> -e lang bn`) before adding it to `ModelCatalog`. A model is not `phoneTested` until it has run on the X200 together with Kitten and the cleanup engine in one process.
- `pwsh scriptsetch-sherpa.ps1` downloads the sherpa `.so` files (the jniLibs folders are not committed). The sherpa Kotlin API files in `com/k2fsa/sherpa/onnx` are copied from the v2.0.4 tag, not written by hand; update them together with the `.so` files. R8 must keep `com.k2fsa.sherpa.onnx.**` and `com.google.ai.edge.litertlm.**`.
- Cleanup on the phone is LiteRT-LM (`LiteRtCleanup`): GPU first, a crash marker falls back to the CPU. Tone tags are never sent to a cleanup model.
- Tones: `ToneRules` decides which of a model's tags are believed (stretch length, share of the words, Settings > Emotion). Parse with `AnnotatedTranscript.parse`, never read tags raw. A model with `tones = false` shows no tone UI.
- Notes keep `body` (plain, what search/export/cleanup read) and `body_html` (formatting). Never write one without the other.
- Editing a Kotlin file from a script: the tool call turns a doubled backslash into one, so write backslash-n as `chr(92)+'n'` in Python.

## Live edit (0.7 P5), rules worth keeping
- While paused the live page can edit the finished text. The edit is **final**: `LiveTranscript.head = EditedHead(text, enrich, coversSegments, sampleEnd)`; the text is the head exactly as typed (`EditedHead.then(tail)` joins), never `AnnotatedTranscript.parse(head.enrich).plainText()` (the parser eats typed `(word)` and `[tag]`). `AnnotatedTranscript.serialize` drops typed square brackets.
- Every write of `VoiceController._live` is `_live.update { }` (worker, partial look, edit). `LiveTranscript.plus` must stay a `copy`, or the first sentence after Resume erases the head.
- `editHead` is allowed only paused with `pendingCount == 0`, and is called on every keystroke so no exit path loses an edit. `beginEdit` re-hears a failed sentence first. With a head, `finishLive` goes to `finishEdited`: re-hearing only `pcm[sampleEnd..]`, cleanup only on the words after the head, head kept verbatim.
- New `LiveContent` parameters go at the end with defaults (`LiveScreenTest` calls it positionally). Edit field is `BasicTextField(TextFieldState)` (the `TextFieldValue` overload is deprecated); tone underlay reuses `paintTone`/`paintEmoji` from `RichBody.kt`.

## Refine sheet (0.7 P6), rules worth keeping
- `RefineSheet` rows: the free prompt (`refine-prompt`, `refine-mic`, `refine-run`), quick actions (`refine-action-<name>`, `RefineAction` + `RefineActions` in core:model), the user's styles (`RefineStyleList`, stored as JSON in `settings` under `refineStyles`, same list in Settings > AI), preview (`refine-diff` from `WordDiff`, `refine-apply|retry|discard`), `refine-undo`. The sheet scrolls: tests `performScrollTo()` a row before `performClick()` (not for `refine-undo`, which is outside the scroll, or for popup menu items).
- A model call from the sheet is `CleanupService.custom(prompt, text, outputBudget)`: `Refiner.run(action, text)` or `Refiner.custom(instruction, text)`. Built-in prompts keep the dictation tag (the guard rejects a reply that changes too much); Grammar and Translate/Summarize/custom prompts have no tag and may rewrite freely. `LocalCleanup.run` takes `outputBudget` (null = the old `len/2+96`); Translate asks for `len*3+128` because Bangla needs many more tokens.
- `EditorViewModel.applyRefinement` sets `body` and `body_html` together (`RichHtml.ofPlain`) and never touches `enrich_text`, so the tone lens re-anchors; `Refinement(undo = true)` restores the saved body and html.
- `Refiner` takes the application `Context` as its last constructor argument (tests pass `fx.context`); `Refiner.micSource` is replaceable (tests use `DemoSource`). Make tasks stays off (`Refiner.MAKE_TASKS_READY = false`) until P8 §5 wires `onMakeTasks`: there is no Tasks page before P8.

## Tasks engine (0.7 P7), rules worth keeping
- Time words are read only by `WhenParser` (core:model, pure, needs `now` and a zone), never by a model: a model copies the words that say when (`when_phrase`, must be a substring of the transcript) and the parser resolves them. Always `WhenParser.fold` text first (NFC + Bangla digits): য় is U+09DF or য + nukta depending on the keyboard, and NFC splits it. Rules are in the class comment; the table test `WhenParserTest` (94 cases) is the spec.
- A reminder exists only when `ReminderIntent` finds an explicit ask ("remind me", "মনে করিয়ে দিও") **in the clause of that task**, and the task has a time. A due date alone never makes one; a model's `remind_phrase` counts only if it is in the transcript, passes `ReminderIntent`, and belongs to the same clause as the task. "remind me to call mom" with no time has no `remindAt`. All-day tasks alert at 09:00 (`Repeats.alertAt`).
- `TaskExtraction.extract` (core:model) takes an `ask` seam: model first (one repair turn), then the plain reader (`fallback`). The app's `TaskExtractor` passes `CleanupService.ask`, which returns the model's reply **untouched** (the `custom`/`finish` path tidies and guards text and would damage JSON). `LocalCleanup.run(..., jsonSchema)` asks LiteRT-LM for constrained decoding and retries without it if the engine throws; its top level must be an object, so the answer is `{"tasks":[...]}` (the reader also takes a bare array).
- Eval: `core/model/src/test/resources/tasks/*.json` (40 utterances, expected values written from the meaning, clock fixed Wed 2026-12-16 10:00 Asia/Dhaka). `TaskEvalTest` runs the plain reader; `pwsh scripts/eval-tasks.ps1` runs the same prompt through Ollama and writes `docs/results/tasks-eval.md`.
- Reminders: `ReminderScheduler` (AlarmManager, request code = task id, title in the extras so a notification never needs the database), `ReminderReceiver` (fire, Done, Snooze 10 / 60; a repeating task's next time is set on fire; a past reminder is never set), `RescheduleReceiver` (boot, package replaced, time, zone, exact-alarm permission change). Permission is `SCHEDULE_EXACT_ALARM` (user-granted), not `USE_EXACT_ALARM`; without it alarms are inexact and Android 12+ may deliver them up to an hour late. Hilt receivers must not call `super.onReceive` in Kotlin.
- Emulator test: `ReminderAlarmTest` grants `POST_NOTIFICATIONS` and `appops set ... SCHEDULE_EXACT_ALARM allow` through the shell, sets an alarm 60 s ahead, checks `dumpsys alarm`, waits for it in `dumpsys notification` (takes about a minute).

## Status
M0 to M9 and parts of M10 to M12 built, plus 0.3 (live page, Strands bubble, waves, tone colours); see REPORT.md for results and the not-tested list, docs/deviations.md for departures from the plan. The Vivo X200 was never connected, so real speech timing is unmeasured.
