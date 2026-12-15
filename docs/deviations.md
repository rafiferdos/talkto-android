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
