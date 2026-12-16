# Deviations from the plan

Where execution differs from `docs/plans/2026-12-13-talkto-android.md`, with the reason. Newest last.

| When | Plan said | Done instead | Why |
|---|---|---|---|
| M0 | compileSdk 36 | compileSdk 37.2 (`release(37) { minorApiLevel = 2 }`), targetSdk 36 | Compose UI 1.13 and core-ktx 1.19 require compileSdk 37.1+ |
| M0 | NDK "r28+" | NDK r27d (27.3.13750724) | the engine's own CI builds with r27c/r27d |
| M0 | Hilt 2.61 as is | `kotlin-metadata-jvm` forced to the Kotlin version on all configurations | Hilt 2.61 reads metadata only up to 2.4; Kotlin 2.5 writes 2.5 |
| M1 | exit test on the X200 | build half done and committed; transcription test pending the phone | `adb devices` lists no device |
| M2 | wrapper inserts a space where Kitten glued two chunks (unit-tested) | not built | only an engine-source reading, the app cannot see chunk boundaries; to be tested with a >60 s clip on the phone and fixed only if it shows |
| M2 | desktop emphasis tags any "(...)" | emphasis is one word in 1-3 pairs of parentheses, same as the transcript view | the desktop's tag list and its own view disagreed ("(the other number)" became a tag) |
| M2 | desktop tag clean-up replaced `:` and spaces | tags keep only letters, digits, `_`, `/`, `-`; empties dropped; case-insensitive dedup | labels with `,` `]` produced invalid YAML front matter |
| M2 | `Wav.parse`, export loop as ported | unsigned chunk sizes, clamped; export gives up after 1000 names | review found a hang on hostile WAVs and an endless loop on a refusing sink |
| M3 | repository tests with Robolectric on the JVM | instrumented tests on the emulator with `BundledSQLiteDriver` | Room 3's host-JVM path needs the KMP artifacts; the emulator runs real SQLite and needs no extra framework |
| M3 | settings (DataStore) in M3 | moved to M10 | the settings screens define what is stored; building the store first would be guesswork |
| M3 | migration test | schema exported to `core/data/schemas/` only | version 1 is the first schema; a migration test needs a version 2 |
| M3 | `docs/port-spec.md` with the full string table at M2 | the table stays in plan section 3b; strings land in `strings.xml` with the screens (M5 on) | one source of truth, no copy to keep in step |
| M3 | `FileStore` and `Interchange` in `:core:data` | in `:core:model` | pure JVM, so they get fast JUnit 5 tests; `:core:data` keeps only what needs Room |
| M4 | one bundled variable font chosen with `typeset` | Roboto Flex subset (opsz, wght, wdth; Latin; 467 KB, OFL) | the variable face Material 3 Expressive is drawn for; keeps the Android feel while theming a brand-quality face through the type scale |
| M4 | preset accent schemes authored by hand | seed colours through MaterialKolor 5.0.1 (`dynamicColorScheme`) | full M3 tonal schemes from one seed; every accent is contrast-tested in light, dark and AMOLED |
| 0.3 | native streaming speech-to-text | sentences are cut on silence and each is transcribed as it closes; the open sentence is re-transcribed about every 0.8 s as a preview | the engine only transcribes whole clips (`Model.java`: only TTS streams). If any sentence fails, the whole clip is transcribed at the end, so nothing said is lost |
| 0.3 | move to Expo / React Native for the React Bits effects | stay native Kotlin and Compose; shaders in AGSL | both effects are single fragment shaders, which Android runs natively; the engine, keyboard, tile, services and overlay are native anyway, and the 200+ tests would be thrown away |
| 0.3 | port React Bits "Gradient Waves" and "Strands" | Strands is a port of the desktop app's own shader; Waves is an original shader with the same look | React Bits is MIT + Commons Clause, which forbids redistributing the components or a port; this repository is public |
| 0.3 | bubble long-press menu (New note, Open talkto, Hide) | long-press opens talkto; drag onto the cross hides | a menu inside an overlay window needs a third window; the two gestures cover the same actions |
| 0.3 | Glance widget | plain `AppWidgetProvider` with RemoteViews | one button needs no extra library |
| 0.3 | static launcher shortcut | dynamic shortcut, published at app start | its intent carries the per-install start token, which a static XML file cannot hold |
| 0.3 | Quick Settings tile, widget and bubble start recording in the background | they open the app, which starts recording | a microphone service cannot be created from the background; on Android 15 an overlay does not lift this for while-in-use permissions |
| 0.4 | the bubble opens the live page | a tap records in the bubble's own service and the top of the screen becomes the live text (blurred gradient, tone sentences, chips); long-press is now a menu | the user asked for a Siri-style overlay that never opens the app. The bubble service is promoted to `specialUse|microphone` while talkto is on screen, which keeps microphone access in the background (measured on the X200); an invisible activity is the fallback and was not exercised |
| 0.4 | emotion colour per word | emotion colour per sentence: a solid background in the tone's colour with the tone's emoji at the top-start corner | the user's description ("a red background for the entire sentence with an angry emoji"). Contrast of every pair is tested |
| 0.4 | all desktop speech models usable | all 18 are in the catalogue with pinned, verified downloads, sort and filter; only Kitten runs | Parakeet, Qwen3 and Whisper need their runners built with static, hidden ggml (the build gate is documented in CLAUDE.md); nothing was built or measured on a phone for them, so they show "not available in this version" |
| 0.4 | cleanup models run in Ollama (desktop) | 13 Q4_K_M GGUFs from ungated mirrors are downloadable; running them on the phone needs a llama.cpp build that is not done, so cleanup works today through the user's own OpenAI-compatible server | Ollama does not exist on a phone; google/ and meta-llama/ repositories are gated. The cleanup logic (prompts, styles, guard, fallbacks) is ported and tested |
| 0.4 | Models page sorts by speed, accuracy and memory | sorts by recommended, smallest and most languages | the desktop's speed and accuracy numbers were measured on a PC; the phone has one measurement (Kitten Small) |
| 0.4 | Keep-style pastel cards in a staggered grid | a day-grouped log of ruled rows with a tone spine; note colour is the spine when a note has no tone | the user rejected the Keep look. The grid/list switch became detailed/compact |
| 0.4 | drag to reorder | not built | day grouping makes a manual order mean little; the data layer still supports `sort_order` |
| 0.6 | Parakeet, Qwen3 and Whisper through whisper.cpp / speech.cpp builds with static, hidden ggml (CLAUDE.md M7b) | sherpa-onnx 2.0.4 (ONNX Runtime) with prebuilt arm64 and x86_64 libraries; the ggml gate (`llvm-nm`) reads 0 for all five shipped libraries | sherpa covers Whisper, Parakeet, Qwen3, SenseVoice, Omnilingual, Dolphin and the Bangla models with one Apache-2.0 runtime, needs no ggml and runs on the emulator, so the models could be run for real. They are not marked tested on a phone |
| 0.6 | cleanup models as GGUF run by llama.cpp | LiteRT-LM (`.litertlm` files from litert-community) | llama.cpp was never built; LiteRT-LM is on Maven, has GPU and CPU backends and needs no NDK work |
| 0.6 | speed and accuracy ranks from phone measurements only | PC reference figures from the desktop (labelled PC) until "Measure on this phone" is pressed | one measurement on the phone existed; without references the new models could not be ranked at all |
| 0.6 | Cohere Transcribe as a large model | dropped | its sherpa export fails in 2.0.4 (empty text on the PC too) |
| 0.4 | dynamic colour on by default, theme follows the system | the ink palette, dark by default; dynamic colour is an option | the design direction (docs/ and DESIGN.md) |
