# Phase 2: Core flows

> **For agentic workers:** REQUIRED SUB-SKILL: use superpowers:executing-plans (or superpowers:subagent-driven-development) and do the tasks in order. Tick each box when its check has passed, then update `docs/rn/PROGRESS.md`.

**Goal:** speaking, writing, finding, tasks, settings and models all happen on new React Native pages, with nothing lost against 1.1.4.

**Architecture:** one Expo module per page in `app/src/main/java/app/talkto/rn/`, each a thin wrapper over the view model the old page used. Two native Compose views sit inside React Native pages: `NoteBody` (the rich editor) and `LiveWords` (toned words with voice ink). Each ported page is switched over by one name in `Ported` (`OldPagesView.kt`) and one line in `rn/src/nav.ts`.

**Spec:** `docs/rn/PLAN.md` holds the reasons and the inventory. This file holds everything you need to do the work.

**This is the biggest phase.** It has seven parts that each end in a working, installable app. If the work has to pause, it pauses after a part, never inside one.

## Before anything else

- Phase 1 is finished: `docs/rn/PROGRESS.md` says so and the tag `v2.0.0-p1` exists. If not, stop.
- Branch: `git switch -c rn/phase-2` from `rn/phase-1`.
- Read `CLAUDE.md` (its rules hold) and `docs/flow.md` (how a recording becomes a note).
- Look at how phase 1 did it before you write something new: `HomeModule.kt`, `Vms.kt`, `RnRule.kt`, `tokens.ts`, `motion.ts`, `Press.tsx`, `Hero.tsx`, `OrbLayer.tsx`.

## What you must know (the same text in all three phase files)

**The app.** talkto is a voice-first note taker for Android: speech becomes text on the phone, with the tone it was said in. Around the notes there are tasks with reminders, a Notetaker for meetings, a voice keyboard, a floating orb over other apps, a tile, widgets, and downloadable models. English and Bangla. It is used daily with real data.

**The move.** The pages are rebuilt in React Native (folder `rn/`). Everything else stays Kotlin. A page never decides what Kotlin already decides: it shows the state of the old view model and calls its functions.

```
rn/src/app/*            pages (Expo Router)            app/src/main/java/app/talkto/rn/*Module.kt   Expo modules, thin
rn/src/bridge/*.ts      their types                    app/.../ui/**/<X>ViewModel.kt                logic, unchanged
rn/src/{design,orb,ui}  tokens, orb, parts             core/{data,speech,model,designsystem}        database, engines, pure logic, theme
```

**This machine.** Windows 11, PowerShell 7 (`pwsh`), Git Bash, 16 GB of memory, Node 24, pnpm 12, JDK 17. Android SDK `D:\dev\android-sdk`, emulator images `D:\dev\android-avd`. No WSL, ever.

| To | Run (in the repo root) |
|---|---|
| install packages | `pnpm install` |
| build | `pwsh scripts\rn\build.ps1`: the test app. `-Perf`: the release build under the test app's name, the only one to measure. `-Release`: the real app. `-Emulator` with one of the two: for x86_64 |
| work on pages with fast refresh | `pwsh scripts\rn\build.ps1 -Metro` once and install it, `pnpm --dir rn start`, `adb reverse tcp:8081 tcp:8081`, open the app. All tests run on a build without `-Metro` |
| check types, JavaScript tests, words | `pnpm --dir rn tsc`, `pnpm --dir rn test`, `node rn/scripts/strings.mjs --check` |
| start the emulator | `$env:ANDROID_AVD_HOME='D:\dev\android-avd'; & D:\dev\android-sdk\emulator\emulator.exe -avd talkto_api36 -no-snapshot -gpu host` |
| one app test class | `adb -e shell am instrument -w -e class app.talkto.rn.HomeRnTest app.talkto.debug.test/androidx.test.runner.AndroidJUnitRunner` |
| JavaScript log | `adb logcat -s ReactNativeJS:*` |

Long commands (a build, a full test run) go into the background with their output in a file. The build bundles JavaScript first and compiles afterwards, never both at once: with no memory left the bundler dies with `0xC0000005`. Close the emulator before a full build.

**Never**

- change `core/data` or `core/data/schemas`, a file path in `FileStore` or `ModelStore`, a preferences name, `applicationId`, the signing lines, or the class name of anything in the manifest (`app.talkto.MainActivity` is on the user's home screen);
- run `expo prebuild`, `expo run:android` or `eas`: they write their own Android project over this one;
- uninstall the app on a phone, or run `connectedDebugAndroidTest` there (it uninstalls). `adb install -r` only. The real app `app.talkto` on the user's phones is not touched at all, only `app.talkto.debug`;
- press Send in a messenger;
- call something working that you did not see running. Not measured is written as "not measured".

**Traps, each found by running into it**

| # | What happens | Why, and what to do |
|---|---|---|
| 1 | "compiled with an incompatible version of Kotlin" while Gradle compiles `settings-plugin` | React Native's and Expo's Gradle plugins compile with Kotlin 2.2, which reads Kotlin up to 2.3. Gradle 9.7 and newer embed 2.4. AGP 9.5 needs Gradle 9.6. So Gradle **9.6.1**, nothing else |
| 2 | "Could not find pika-compiler:1.1.0-2.5.0" | Expo's compiler plugin in SDK 58 exists for Kotlin up to **2.4.20** |
| 3 | "Plugin com.facebook.react.settings was not found" | in `pluginManagement` only `includeBuild(String)` registers plugins; with a `File` Kotlin picks another function of the same name and nothing is said. Use `.absolutePath` |
| 4 | `Process 'command node' finished with non-zero exit value` when `expo-autolinking-settings` is applied | it looks for `expo` from the Gradle root before `projectRoot` can be set. `node_modules` must be in the repo root, so the root is a pnpm workspace |
| 5 | "Could not set unknown property 'react.newArchEnabled' for project ':core:data'" | nested modules inherit it from `:core`. Put both `newArchEnabled` and `react.newArchEnabled` in `gradle.properties` |
| 6 | "unable to locate React Native" from a library | the libraries expect an `android/` folder. Set the two `extra` values in the root build file **before** `com.facebook.react.rootproject` is applied, because that line evaluates every module |
| 7 | "NDK ... did not have a source.properties file" | `:app` compiles C++ now and needs its own `ndkVersion` |
| 8 | `ninja: error: mkdir(...)`, or "Compatibility with CMake < 3.5 has been removed" | CMake 3.22 cannot make long folders on Windows, CMake 4 refuses Skia's old minimum. `android.cmakeVersion=3.31.6` |
| 9 | exit code `-1073741819` (`0xC0000005`) in `createBundle...JsAndAssets` | no memory left. Bundle alone, then build |
| 10 | "Build was configured to prefer settings repositories" | React Native adds repositories to each module: `PREFER_PROJECT`. JitPack stays off with `react.includeJitpackRepository=false` |
| 11 | `ERR_PNPM_IGNORED_BUILDS`, exit 1 | pnpm 12 wants an answer for `@parcel/watcher`: `allowBuilds: { '@parcel/watcher': false }` |
| 12 | three new permissions in the APK | `expo-file-system` (part of `expo`) adds read and write storage, React Native's debug library adds `ACCESS_LOCAL_NETWORK`. This app promises privacy: remove all three in the manifest |
| 13 | "Unresolved reference 'talkto' on receiver of type 'Application'" | a parameter called `app` hides the package `app`. Call it `application` |
| 14 | red screen "Cannot locate windowRecomposer; ComposeView is not attached to a window" | React Native measures a view before it is on the window. Every Compose view inside a page extends `ComposePart` |
| 15 | a second note shows the first one | Android remembers a view model's arguments by its name. `Vms.open` gives a new name every time; never go around it |
| 16 | the keyboard process grows by React Native | every guide says to load it in `Application.onCreate`. Here it loads with the window (`ReactRuntime.ensure`), and a test guards that |
| 17 | `Property 'measureInWindow' does not exist` | refs in React Native 0.88 are `ComponentRef<typeof View>`, not `View` |
| 18 | springs feel heavy | Reanimated 4 takes `mass: 4` when none is given. Always write `mass: 1` |
| 19 | `className` unknown, or the import of `global.css` fails in `tsc` | the types in `src/uniwind.d.ts` are written by the first bundle; `src/css.d.ts` declares `*.css` |
| 20 | a UI test waits ten seconds at every step | the moving orb is never idle: `Configurator.getInstance().waitForIdleTimeout = 0` (in `RnRule`). `adb shell uiautomator dump` fails for the same reason while something records |
| 21 | the page below shines through the words | a transparent page needs an opaque ground once it has arrived |
| 22 | `ClassCastException ... cannot be cast to ...Deps` in a test | a Hilt `@EntryPoint` written in `androidTest` is not part of the app. The tests' entry point is `TestDeps` in `app/src/debug` |
| 23 | `SecurityException: Permission Denial: not allowed to send broadcast` in a test | apps may not send system broadcasts. Send an intent that names the receiver's class and has no action. Calling `onReceive` by hand crashes: `goAsync()` gives nothing then |
| 24 | a square grey frame over a round card or button | Android's focus highlight, seen with a keyboard or a switch. `overflow: 'hidden'` on the rounded part |
| 25 | the tone's emoji is cut off at the top of the note | the lens draws it above the first line. The text inside `NoteBody` has 10 dp of room on top |
| 26 | after Back an empty hole where a card was, and Home does not answer | `BackHandler` also calls pages that are covered. Listen inside `useFocusEffect`, never in `useEffect` (seen in the trial: the note under the old Settings closed itself) |
| 27 | "no view with the id ..." in every test, and a dialog on the screen | a service of the emulator crashed ("Bluetooth keeps stopping"). `RnRule` sets `hide_error_dialogs` |
| 28 | `checkDebugAarMetadata FAILED ... compiled against android-36`, only in a minified or release build | Expo's libraries need compile SDK 37: `android.compileSdkVersion=37` and the platform `android-37.0`. The normal debug build does not check it |
| 29 | `hiltJavaCompileDebug FAILED ... Attempt to recreate a file for type app.talkto.TalktoApp_GeneratedInjector` | leftovers, after a change between a normal and a `-Perf` build. `build.ps1` always runs that step fresh; by hand: `gradlew :app:hiltJavaCompileDebug --rerun` |
| 30 | six seconds of empty window at every start, later "no field mHybridData in class CxxInspectorPackagerConnection" | the build type `debug` always contains React Native's developer parts, also with `-Pperf -PminifyDebug`: they look five seconds for a development server, and R8 breaks them. Measure the release build under the test app's id (`build.ps1 -Perf`); `useDevSupport` follows the switch `-Metro` |

**A new page, step by step**

1. Kotlin: `XModule.kt` in `app.talkto.rn`, added to `ours` in `ReactRuntime.kt`. It opens the old view model with `Vms.open(key, X::class.java, args)` on `Queues.MAIN` and closes it when the page goes.
2. State leaves as **one** event for the page, mapped on `Dispatchers.Default`, never sent twice when equal. The page adds its listener first and then calls `open()`.
3. TypeScript: the types in `rn/src/bridge/x.ts`, by hand, next to `requireNativeModule`.
4. The page in `rn/src/app/`. Colours from `useLook()`, text through `T`, touch through `Press`, movement through `motion.ts`, words from `strings.ts` (made from `strings.xml`; new wording goes there first).
5. Switch it over: its name in `Ported` (`OldPagesView.kt`) and in `ported` (`nav.ts`). Then `node rn/scripts/tags.mjs ui/<folder>` must find no old control missing.
6. Whatever answers Back or repeats (a loop, a timer) lives in `useFocusEffect`, so a covered page does nothing. Listeners for state stay in `useEffect`: Home must know a new note while the editor covers it.
7. Tests with `RnRule` on the emulator. `testID` is the view's resource id; keep the old test tags. List every case of the old screen test with its new test in `PROGRESS.md`.

**Design.** Dark, calm ground; the orb is the hero; cards tinted by the tone they were said in; big type; springs. Light mode, six themes, black mode and wallpaper colours all work.

| | |
|---|---|
| Card | radius 28, padding 20, gap 10, side margin 12, no shadow. Tone mixed into the card colour: 14 % dark, 10 % light |
| Radii / spacing | sheet 32, field 24, picture 16, chips full / 4 8 12 16 20 24 32 48 |
| Type | `display` 44/48 and `title` 26/32 Bricolage 800 for the app's own words; `noteTitle` 28/42, `cardTitle` 19/29, `body` 16/26, `label` 14/21, `small` 13/20 Roboto Flex for anything the user may have said; `clock` JetBrains Mono for running times only |
| Bangla | line height at least 1.5 times the size, no letter spacing, never Skia `Text`, animated only as whole words |
| Colour | the accent marks what is live or chosen, nothing else. Tone colours only where a tone was heard. Late tasks and diffs are neutral. No hex values in pages |
| Springs | `press` 600/34 (finger down, scale 0.96), `move` 380/36 (rows, sheets), `grow` 240/28 (orb and card into page), fades 160 ms, always `mass: 1` |
| Animations off | springs become a 120 ms fade, loops stop, the orb is a still picture |
| Touch | 48 dp at least, one haptic per event |
| Not wanted | ornament without a use a stranger would guess, the OriginOS look, a card in a card, glass |

## Global constraints

| What | Exact value |
|---|---|
| Versions | as in `rn/package.json`; no new package without a line in `PROGRESS.md` saying why |
| App | versionCode **21**, versionName `2.0.0-p2` |
| Gestures | hook API of gesture-handler 3 (`usePanGesture({ onUpdate, onDeactivate })`, `useSimultaneousGestures`) |
| Words of the user | line height at least 1.5 times the size, no letter spacing, never Skia `Text`, animated only as whole words |
| A text field | owns its text (`useState`) and pushes it to Kotlin; it is never fed back from a state event while it has the focus |
| Saving | every keystroke goes to the view model; leaving a page calls `flush` and waits for it |
| Tone | a lens only; it never enters `body_html` |
| Test ids | the old test tags |
| Motion | `press`, `move`, `grow`, `FADE`; one standout animation per page; all stop with reduced motion |

## More bridge rules

1. Functions that suspend use `AsyncFunction("x") Coroutine { ... }`; those that touch a view model run on `Queues.MAIN`.
2. Kotlin throws with a sentence a person can read; the page shows it in a snack.
3. An id is `Long` in Kotlin and `number` in JavaScript. A time crosses as a string made in Kotlin, or as milliseconds in a `Double`.

## Review focus

1. Back, a call, or Android closing the app one letter after typing in a note or on the live page: no letter is lost.
2. A note made by an old version with colours, highlights, sizes, links and lists: opening and closing it changes nothing in `body_html`.
3. A recording into a note that is open in the editor: the editor is locked until the new words are shown.
4. Bangla in every field: joined letters stay joined while typing, selecting and searching; the caret moves by whole letters.
5. A task swiped twice fast, or a repeating task ticked: one change, one Undo, the alarm follows.

Each has a test in the task that owns it (1: Tasks 3 and 6, 2 and 3: Task 5, 4: Tasks 4 and 5, 5: Task 9).

---

## Part A: The recording page

### Task 1: `LiveWords`, the words as a native view

**Files:** Create `app/src/main/java/app/talkto/rn/LiveWordsView.kt`. Modify `VoiceModule.kt`, `rn/src/bridge/voice.ts`.

**Interfaces:** Consumes `VoiceController.live`, `.ink`, `ToneSentences(live, size, color, modifier, fadeTop, ink)`, `ComposePart` from phase 1. Produces native view `LiveWords { size: number, editing: boolean, onSize(e), onEdit(e) }`.

- [x] **Step 1:** the view reads the controller itself, so a word is on screen without a detour through JavaScript:

```kotlin
class LiveWordsView(context: Context, appContext: AppContext) : ComposePart(context, appContext) {
    var size by mutableStateOf(38f); var editing by mutableStateOf(false)
    val onSize by EventDispatcher()
    private val voice = EntryPointAccessors.fromApplication(context.applicationContext, VoiceModule.Deps::class.java).voice()
    init {
        show {
            val live by voice.live.collectAsStateWithLifecycle(); val ink by voice.ink.collectAsStateWithLifecycle()
            TalktoTheme(ThemeSettings(mode = ThemeMode.Dark)) {   // this page is dark in every theme
                if (editing) EditField(remember { TextFieldState(live.noteText()) }, live.tones(), size, Modifier.fillMaxSize())
                else ToneSentences(live, size.sp, Paper, Modifier.fillMaxSize(), fadeTop = false, ink = ink.strokes)
            }
        }
    }
}
```

Move `EditField`, `fadeEdges` and the pinch handling from `ui/live/LiveScreen.kt` into this file unchanged (pinch reports `onSize`). `editing` shows `EditField`, whose every change calls `voice.editHead(text)`.

- [x] **Step 2:** `VoiceModule`: `View(LiveWordsView::class)` with the props above and `OnViewDestroys`; new functions `beginEdit` (`Coroutine`, returns Boolean), `copyLive`, `textSize` (get) and `setTextSize`, and in the `state` event for a recording also `pending` (from `pendingCount`), `model` (from `modelNote`: `{ used, wanted, language, demo, only, failing } | null`) and `sensesTone` (the expression of `LiveViewModel.sensesTone`).
- [x] **Step 3: check:** `VoiceInkTest` and `LiveEditTest` still pass. On the emulator the view shows the demo words and the ink inside a bare React Native page.
- [x] **Step 4:** commit: "The words you speak, as a native view for the new page".

### Task 2: The page

**Files:** Create `rn/src/app/live.tsx`, `rn/src/ui/Waves.tsx`, `rn/src/live/arrive.ts`.

What the page is:

| Part | Exactly |
|---|---|
| How it opens | `HeroStage` of the page below sinks (scale 0.94, opacity 0.45), the ground `#090A0E` fades in over 200 ms, and the orb travels from its place on Home to the middle of the lower third, 88 to 220 dp, with `grow`. The page is a transparent modal without its own animation |
| Head | `live-minimize` (keeps recording), state word, the clock (`type.clock`, amber from 9:30), model chip (`voice-model-chip`, wording as in `VoiceModelChip.kt`), and at the right `live-edit` while paused (a ring `live-pending` until `pending` is 0), `live-size`, `live-copy` |
| Words | `LiveWords`, full width, 24 dp at the sides; before the first word `live_speak_hint`, and the tone hint with its link when the model does not sense tone |
| Waves | `Waves`: the shader of `GradientWaves.kt` through `Voice.orbShader('waves')` (export it next to `orbSource`), drawn at a third of the resolution, only while recording; its colour follows the tone |
| Foot | `live-pause` / resume, the orb (`live-done`, "Done: save the voice note"), `live-discard` (asks, `live-discard-confirm`) |
| Haptics | medium at the start and the end, a light tick for each finished sentence |
| Editing | the waves fade to 35 %, the words become the field, the orb says Resume (`live-resume`), `live-edit-done` closes; the hint shows once for four seconds |

**The standout animation: a sentence lands.** It is in `ToneSentences` already (rise, colour sweep). What is new: when a sentence ends (`sentences` grows), the orb gets a pulse (`surge = 1`) and takes the tone's colour in 350 ms, and a soft ring of that colour leaves the orb once.

**When it is done:** state `transcribing` turns the orb to `thinking`. On `done` the page does not simply close: the orb shrinks to 40 dp and flies to the top of the list on Home, the new card grows out of it, and the note opens from that card (`HeroCard` rectangle = the card's place). For an appended note it goes straight back to that note. With reduced motion: fade, then the note. On `failed` or `noModel` the page closes and `VoiceCard` shows the message.

- [x] **Step 1:** `Waves.tsx`, then the page, then the arrival (`arrive.ts`: `arrive(noteId)` waits until Home's state holds the note, at most 600 ms, measures its card, runs the flight, opens the note). Pinned notes stand above the new one, so its card is often below the screen: Home scrolls to it first, without animation, while the recording page still covers it. If there is still no place for it after 600 ms, the note opens out of the orb itself.
- [x] **Step 2:** keep the screen on and the status icons light while the page is in front (`ShellModule.stage(on: Boolean)`: `FLAG_KEEP_SCREEN_ON` and `isAppearanceLightStatusBars = false`, undone when it closes).
- [x] **Step 3:** `Ported`: add `"live"`. `nav.ts`: `live: () => '/live'`. The old pages now open the new live page.
- [x] **Step 4: tests** (`LiveRnTest`, emulator, demo voice): every case of `LiveScreenTest`, `LiveEditTest` (the page part) and `LiveRecordingTest`, listed old to new in `PROGRESS.md`. Plus `minimised_it_goes_on_and_the_card_leads_back`, `discard_asks_and_keeps_nothing`, `a_recording_started_by_the_tile_shows_here`.
- [x] **Step 5:** `node rn/scripts/tags.mjs ui/live` finds nothing missing (or `PROGRESS.md` says why); then commit: "The new recording page".

### Task 3: Nothing said or typed is lost

- [x] **Step 1: tests** (`LiveSafetyRnTest`): `an_edit_survives_home_and_back`, `an_edit_survives_stop_from_the_notification` (send `RecordingService`'s stop intent while editing), `the_app_closed_in_the_middle_keeps_what_1_1_4_kept` (kill the process with `am kill` after a stop; the dictation is in History), `back_during_the_flight_opens_the_note_once`, `with_ten_pinned_notes_the_new_one_still_opens_from_its_card`.
- [ ] **Step 2:** measure on a phone with a model, as in phase 1: tap to `recording`, `recording` to first words, words to drawn. It must not be slower than the baseline.
- [x] **Step 3:** commit: "What was said stays, whatever closes the page".

---

## Part B: Finding

### Task 4: Search on the new Home

**Files:** `HomeModule.kt`, `rn/src/bridge/home.ts`, `rn/src/app/index.tsx`, `rn/src/home/{Search.tsx,marks.ts}`.

**Interfaces:** Adds to `HomePage`: `search: string`, `chips: { lists, images, voice, color: string | null, tone: string | null }`, `facets: { voice, lists, images, tones: [string, number][], colours: [string, number][] }`, and per row `marks: { title: [number, number][], text: [number, number][] }`. Adds to `Home`: `search(text)`, `chip(kind, value?)`, `endSearch()`.

- [x] **Step 1:** Kotlin: facets as `SearchStart.kt` counts them; marks with `MeetingSearch.places`; the row's text cut near the hit with `near` from `NoteCard.kt` (make it `internal`). JavaScript does no matching of its own.
- [x] **Step 2:** the page: the search button grows into a field (`search`) at the bottom, above the keyboard (`KeyboardStickyView`), where the thumb is. Before a word is typed: the facets (`search-start`, `find-voice`, `find-tone-<name>`, ...). After: the same cards with the found words marked (30 % accent), the number found (`search-count`), and the filter chips (`filter-row`). Back or `search-close` clears words and filters, and only then leaves.
- [x] **Step 3: the standout animation:** rows that stay slide together with `move`, rows that go shrink and fade in 160 ms, and a mark sweeps in from the left once.
- [x] **Step 4:** `Ported.has` and `nav.ts`: `home?search=1` is new now. Remove the parameter `searching` that phase 1 added to `HomeRoute`.
- [x] **Step 5: tests** (`SearchRnTest`): every case of `HomeSearchTest`, plus `a_bangla_word_is_found_and_marked_whole`, `typing_fast_never_loses_a_letter`, `there_is_no_hidden_filter_after_leaving`.
- [x] **Step 6:** commit: "Search on the new Home". Delete `HomeSearchTest` only now, with the table in `PROGRESS.md`.

---

## Part C: The editor

### Task 5: `NoteBody` and the editor bridge

**Files:** Create `NoteBodyView.kt`, `EditorModule.kt`, `rn/src/bridge/editor.ts`. Modify `ui/editor/RichBody.kt` only if a parameter is missing.

**Interfaces:**

```ts
export type Note = {
  loaded: boolean; id: number; kind: 'Text' | 'List'; title: string; html: string | null; body: string; rev: number; enrich: string | null;
  items: { key: number; text: string; checked: boolean }[]; focus: number | null; color: string; labels: string[]; allLabels: string[]; images: { path: string; uri: string }[];
  pinned: boolean; archived: boolean; audio: string | null; model: { id: string; name: string; tones: boolean } | null; language: string | null; recording: boolean; modelUndo: boolean;
};
declare class EditorNative extends NativeModule<{ note(e: { key: string; note: Note }): void }> {
  open(id: number, kind: 'Text' | 'List', label: string): Promise<string>;      // a key for this page; the state follows as an event
  title(key: string, t: string): Promise<void>; words(key: string, body: string, html: string): Promise<void>;
  item(key: string, what: 'text' | 'toggle' | 'after' | 'remove', row: number, text?: string): Promise<void>;
  set(key: string, what: 'colour' | 'label' | 'pin' | 'archive' | 'kind' | 'removeImage', value?: string): Promise<void>;
  addImage(key: string): Promise<void>;                                          // opens the photo picker
  copy(key: string, lens: boolean): Promise<void>;
  flush(key: string): Promise<{ trashedEmpty: boolean }>;                        // resolves when it is saved
  trash(key: string): Promise<void>; close(key: string): Promise<void>;
}
export type NoteBodyRef = { format(what: Format, value?: string | number): Promise<void>; focusEnd(): Promise<void> };
export type FormatState = { undo: boolean; redo: boolean; bold: boolean; italic: boolean; underline: boolean; strike: boolean; heading: 0 | 1 | 2 | 3; code: boolean; bullets: boolean; numbers: boolean; link: string | null; size: number | null; color: string | null; highlight: string | null };
// view NoteBody: props html, body, rev, enrich, lens, readOnly, hint, top (px kept free above the words); events onWords {body, html}, onFormat FormatState, onScroll {y}, onHasLens {on}
```

- [ ] **Step 1:** `NoteBodyView.kt`. This is the version that was tried; add the props `readOnly`, `hint`, `top`, and the events `onFormat`, `onScroll`, `onHasLens`. The spans are worked out off the main thread, as `EditorScreen.kt` does with `produceState`:

`app/src/main/java/app/talkto/rn/NoteBodyView.kt`

```kotlin
package app.talkto.rn

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.talkto.design.TalktoTheme
import app.talkto.model.ToneAnchor
import app.talkto.ui.editor.RichBody
import app.talkto.ui.editor.rememberBodyState
import com.mohamedrejeb.richeditor.model.RichTextState
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.EventDispatcher

/** The note's words: the rich editor the app always had (its HTML is what is stored), as one view inside a React Native page. */
class NoteBodyView(context: Context, appContext: AppContext) : ComposePart(context, appContext) {
    var html by mutableStateOf<String?>(null); var body by mutableStateOf(""); var rev by mutableStateOf(0); var lens by mutableStateOf(false); var enrich by mutableStateOf<String?>(null)
    /** `loaded` once the page has given the words: before that the editor must not take an empty text for the note's. */
    var loaded by mutableStateOf(false)
    val onWords by EventDispatcher()
    var editor: RichTextState? = null

    init {
        show {
            TalktoTheme {
                val state = rememberBodyState(loaded, html, body, rev) { plain, rich -> onWords(mapOf("body" to plain, "html" to rich)) }
                editor = state
                val scheme = MaterialTheme.colorScheme
                RichBody(state, "Note", scheme.onSurface, scheme.onSurfaceVariant, Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 10.dp), spans = ToneAnchor.anchor(enrich, state.annotatedString.text), lens = lens)
            }
        }
    }
}
```

- [ ] **Step 2:** `format(what, value)` calls the functions that `FormatBar.kt` uses today (`toggleSpanStyle`, `setSize`, `toggleHeading`, `clearColour`, `clearAll`, ...). Move those helpers from `FormatBar.kt` to `ui/editor/Formats.kt` as `internal`, unchanged, and call them from both.
- [ ] **Step 3:** `EditorModule.kt`: a view model per open page (`vms.open("note", EditorViewModel::class.java, bundleOf("id" to id, "kind" to kind, "label" to label))`). `flush` awaits `vm.flush()`. `OnActivityEntersBackground` flushes every open note.
- [ ] **Step 4: tests** (`NoteBodyTest`, with a Compose rule on the view's content, and `EditorBridgeTest`): `opening_and_closing_changes_nothing` for ten stored bodies (bold, colours, highlight, sizes, H1 to H3, lists, links, code, Bangla, empty): the row's `body_html` and `rev` are the same after; `every_format_gives_the_html_of_1_1_4` (the expected strings are written by running the old `FormatBar` once and saved as a fixture `app/src/androidTest/assets/rn/formats.json`); `the_lens_never_enters_the_html`; `locked_while_a_recording_adds_to_it`; `bangla_letters_stay_joined`.
- [ ] **Step 5:** commit: "The note's words and their bridge".

### Task 6: The page

**Files:** `rn/src/app/note/[id].tsx`, `rn/src/editor/{Head,FormatBar,Checklist,Voice,Labels,Colours,More}.tsx`, `PlayerModule.kt`, `rn/src/bridge/player.ts`.

| Part | Exactly |
|---|---|
| How it opens | `HeroPage` out of the card (the standout animation). A new note grows out of the Write button. Back, the system back gesture, or a drag down from the top edge puts it back; the drag follows the finger and lets go with its speed |
| Ground | the card's tinted colour at the start, the plain ground when open; the tone stays as a soft light behind the title |
| Head | back (`editor-back`), pin, archive, menu (list or text, copy `editor-copy`, make tasks `editor-make-tasks`, delete). The title (`editor-title`, `type.noteTitle`) shrinks into this bar while the words scroll (`onScroll`) |
| Under the title | pictures (full width, 320 dp at most, a cross to remove), the player (`play`), the model chip (`editor-model-chip`) and the tone switch (`editor-view-tones` / `editor-view-plain`), labels (`editor-label-<name>`), and "Recording into this note" (`editor-recording`) |
| Words | `NoteBody`; a new text note has the cursor in it and the keyboard up |
| Checklist | open items, then "Completed (n)"; Enter makes a new item, Backspace on an empty one removes it; drag by a grip to reorder (new, `sort` is the order of `items`); a tick moves the row with `move` |
| Foot | above the keyboard: format (`editor-format`), refine (`editor-refine`), speak (`editor-voice`), picture, labels, colour. The format bar opens as a row above it with the ids `format-*`, scrolling sideways, recent colours kept in the preferences `recentTextColours` and `recentHighlights` as today |

`PlayerModule` wraps `MeetingPlayer` (`ui/meeting/MeetingParts.kt`): `open(path): { ms }`, `toggle()`, `seek(ms)`, `speed()`, `close()`, event `at { ms, playing }` ten times a second while it plays. The file is opened by its path in Kotlin; JavaScript never gets sound.

- [ ] **Step 1:** the page in this order: head and words, checklist, foot and format bar, player, colours, labels, pictures, menu. A commit after each that works.
- [ ] **Step 2:** `Ported`: `"note"`. `nav.ts`: `note: (rest) => `/note/${rest}``.
- [ ] **Step 3: tests** (`EditorRnTest`): every case of `EditorTest`, `FormatBarTest`, `EditorToneLensTest` and `FlowAuditTest` that touches the page, old to new in `PROGRESS.md`. Plus `one_letter_then_back_is_saved`, `one_letter_then_the_app_is_killed_is_saved` (after 700 ms), `an_empty_new_note_leaves_nothing`, `a_dragged_page_can_be_caught_and_put_back`.
- [ ] **Step 4:** `node rn/scripts/tags.mjs ui/editor` finds nothing missing (or `PROGRESS.md` says why); then commit: "The new editor".

### Task 7: Refine, hear again, labels

**Files:** `RefineModule.kt`, `LabelsModule.kt`, `rn/src/refine/{RefineSheet,Diff,Styles}.tsx`, `rn/src/editor/ModelSheet.tsx`, `rn/src/app/labels.tsx`.

**Interfaces:** `Refine.ready(): boolean`, `run(action, text)`, `custom(instruction, text)`, `title(text)` each give `{ text: string, error: string | null, parts: { text: string, kind: 'Same' | 'Insert' | 'Delete' }[] }` (`WordDiff.diff` in Kotlin); `listen(): boolean`, `heard(): Promise<string>`, `cancelListening()`; `styles()`, `saveStyles(list)`; `models(language)`, `suggested()`, `hearAgain(audio, model, language)`; `makeTasks(text): Promise<number>`. Apply and Undo go through `Editor` (`apply(key, refinement)`, `undoRefine(key)`, `applyModel(key, model, heard)`, `undoModel(key)`), which call the view model's `applyRefinement`, `applyModel` and `undoModel`.

- [ ] **Step 1:** the sheet (HeroUI bottom sheet) with every row, id and rule of `RefineSheet.kt` and `RefineStyleList.kt`: `refine-prompt`, `refine-mic`, `refine-run`, `refine-action-<name>`, `refine-style-*`, `refine-diff`, `refine-apply|retry|discard|undo`, `refine-not-ready`, `refine-error`. A diff uses neutral fill and underline for new words and strike-through for old ones, never the accent.
- [ ] **Step 2:** `ModelSheet` (`model-row-<id>`, `model-preview`, `model-apply`, `model-error`), with "can't hear Bangla" greyed out as today.
- [ ] **Step 3:** labels page (`label-create`, `label-<name>`, `label-draft`, `label-rename`, clash message). `Ported`: `"labels"`.
- [ ] **Step 4: tests:** every case of `RefineSheetTest`, `LabelsTest` and the model sheet cases of `EditorToneLensTest`; `RefineTest` and `BanglaCleanupServiceTest` do not touch a page and stay.
- [ ] **Step 5:** `node rn/scripts/tags.mjs refine` finds nothing missing (or `PROGRESS.md` says why); then commit: "Refine, hear again and labels on the new pages".

---

## Part D: Tasks

### Task 8: The tasks bridge

**Files:** `TasksModule.kt`, `rn/src/bridge/tasks.ts`.

**Interfaces:** one event `tasks` with everything the open page shows, built in Kotlin so the rules stay in one place:

```ts
export type TaskRow = { id: number; title: string; detail: string; done: boolean; due: string | null; late: boolean; bell: boolean; repeat: string | null; priority: 0 | 1 | 2 | 3; labels: string[]; deadline: string | null; project: { id: number; name: string; color: string } | null; subs: { done: number; all: number }; comments: number; isNew: boolean };
export type TasksPage = {
  view: string;                       // TaskView.key
  title: string; summary: string; manual: boolean; sort: string | null; group: string | null;
  blocks: { key: string; title: string; sectionId: number | null; count: number; canReschedule: boolean; rows: TaskRow[] }[];
  projects: { id: number; name: string; color: string; depth: number; count: number; favorite: boolean; archived: boolean; layout: 'list' | 'board' | 'calendar' }[];
  labels: { name: string; color: string; favorite: boolean; count: number }[]; filters: { name: string; query: string }[]; templates: string[];
  week: { day: string; name: string; tasks: number; events: string[] }[] | null; month: { day: string; tasks: number }[] | null;
  activity: { id: number; at: string; kind: string; title: string }[] | null;
  goals: { today: number; week: number; daily: number; weekly: number; streak: number; vacation: boolean; daysOff: number[] } | null;
  status: { kind: 'idle' | 'finding' | 'nothing' } | { kind: 'added'; ids: number[]; reminder: boolean } | { kind: 'said'; text: string } | { kind: 'changed'; text: string; which: { phrase: string; options: { id: number; title: string }[]; canAdd: boolean } | null };
  exactAlarms: boolean; permissionExplained: boolean; calendar: boolean;
};
```

Functions: `open()`, `go(view)`, `read(text): { tag: string; value: string }[]` and `marks(text): [number, number][]` (what `QuickAddField` computes), `add(text)`, `speak()`, `tick(id, done): Promise<number>` (a change number for Undo), `remove(id): Promise<number>`, `revert(change)`, `undoStatus()`, `dismiss()`, `choose(id)`, `addAsNew()`, `move(id, by)`, `detail(id): Promise<TaskDetail>`, `save(detail): Promise<number>`, `comment(id, text)`, `speakComment(id)`, `attach(id)`, `removeComment(id)`, `duplicate(id)`, `org(name, args)` for the `Org` commands (a `when` over the class names in `TaskCommands.kt`), `sort(key)`, `group(key)`, `goal(change)`, `calendar(on)`.

`TaskDetail` carries every field of `TaskSheetActions` and `TaskEditSheet.kt`: title, detail, due (ms) and hasTime, deadline, duration, remind, reminders (minutes before), repeat, repeatFromDone, priority, projectId, sectionId, labels, subs (id, title, done), comments (id, text, picture uri, has sound).

- [ ] **Step 1:** write the module. The blocks come from `TaskList.build(view, board, now, sort, group)` and, for the first page, `TaskGroups.page`. Nothing about dates is decided in JavaScript.
- [ ] **Step 2: tests** (`TasksBridgeTest`, no window needed for the mapping functions; make them `internal` and call them directly): one per view of `TaskView`, `overdue_all_day_and_timed`, `a_bangla_date_is_read_while_typing`, `a_change_can_be_taken_back_with_its_alarm` (`ReminderScheduler.isSet`).
- [ ] **Step 3:** commit: "Tasks for the new page".

### Task 9: The page

**Files:** `rn/src/app/tasks.tsx`, `rn/src/tasks/{Row,QuickAdd,Views,Board,Month,Week,Goals,Filters,Projects,Sheet,Which,Recording,Permission}.tsx`.

| Part | Exactly |
|---|---|
| Head | "Tasks" as `display`, the summary under it (`tasks-summary`), the views as a row of chips (`tasks-view-<name>`) |
| Row | check circle 26 dp in a 56 dp touch area (`task-check-<id>`), title, one quiet line (due, bell, repeat, sub-tasks, labels, project dot). Priority is a thin ring colour from the neutral ramp plus "P1" in text, never red. Overdue keeps the inverse chip |
| Swipe | right: done. Left: opens "when" (today, tomorrow, weekend, next week, pick). Far left: delete. Same Undo strip as today (`tasks-snack`, `tasks-undo`) |
| Quick add | above the keyboard (`task-new-field`), what it understood lights up while you type and stands under it (`quickadd-*`) |
| Speaking | the orb (`tasks-mic`) grows in place, the page sinks behind it (`tasks-recording-scrim`), words and `tasks-stop` on top, then "Finding your tasks" (`tasks-finding`) and the review strip (`tasks-review`), or `tasks-which-*` |
| Sheet | `task-edit-sheet` with every field and id of `TaskEditSheet.kt`; the date and time pickers are `@expo/ui` Compose `DatePicker` and `TimePicker` (the one place a real Compose control is needed) |
| Projects | list, board (columns, drag with a lifted card) and month, `project-*`, `board-column-<id>`, `calendar-day-<iso>`, `task-grip-<id>` |
| Week, goals, filters, search, templates, activity | as today, ids unchanged |
| Permission | `reminder-permission-sheet`, once |

**The standout animation: a tick.** The ring fills from the finger in 180 ms, the tick draws itself, a line strikes through the title from left to right, a light haptic, and after 350 ms the row folds away with `move`. Unticking within that time plays it backwards.

- [ ] **Step 1:** in this order, with a commit after each: row, first page and quick add; speaking and the strips; the sheet; projects with board and month; week, filters, search, goals, templates, activity; permission sheet.
- [ ] **Step 2:** `Ported`: `"tasks"`. A reminder tap opens `/tasks?open=<id>` with its sheet.
- [ ] **Step 3: tests** (`TasksRnTest`): every case of `TasksScreenTest` and `TasksParityTest`, old to new in `PROGRESS.md`; `docs/todoist-parity.md` names tests by `Class.method`, and `TodoistParityTest` checks that they exist: change the names there in the same commit. Plus `ticking_twice_fast_is_one_change`, `a_dragged_task_lands_where_it_was_dropped_and_stays_there_after_a_restart`.
- [ ] **Step 4:** `TasksWidgetTest` and `ReminderAlarmTest` still pass.
- [ ] **Step 5:** `node rn/scripts/tags.mjs ui/tasks` finds nothing missing (or `PROGRESS.md` says why); then commit: "The new Tasks page".

---

## Part E: Settings

### Task 10: The settings bridge

**Files:** `SettingsModule.kt`, `rn/src/bridge/settings.ts`.

- [ ] **Step 1:** simple values go through one table, so no setting can be forgotten and none gets a second home:

```kotlin
private val simple: Map<String, KMutableProperty0<*>> by lazy { with(settings) { listOf(
    ::toneSensitivity, ::toneShow, ::language, ::orbPalette, ::bubbleSizeDp, ::bubbleTap, ::bubbleMode, ::typeIntoField, ::cleanupOn, ::cleanupStyle, ::cleanupCustom, ::cleanupModel, ::cleanupGpu,
    ::cleanupSource, ::cleanupUrl, ::cleanupServerModel, ::taskCalendar, ::allDayMinute, ::snoozeShort, ::snoozeLong, ::meetingBetter, ::meetingKeepFreeMb, ::meetingLanguage, ::meetingSummaryLanguage,
    ::meetingDetect, ::meetingCalendar, ::meetingPhoneCalls, ::meetingKeepAudio, ::micDeviceId, ::autoTitle, ::micBoost, ::imeColour, ::liveTextSp,
) }.associateBy { it.name } }

@Suppress("UNCHECKED_CAST")
private fun set(name: String, v: Any) {
    val p = checkNotNull(simple[name]) { "no setting called $name" }
    when (p.get()) { is Int -> (p as KMutableProperty0<Int>).set((v as Number).toInt()); is Float -> (p as KMutableProperty0<Float>).set((v as Number).toFloat()); is Boolean -> (p as KMutableProperty0<Boolean>).set(v as Boolean); else -> (p as KMutableProperty0<String>).set(v as String) }
    if (name == "allDayMinute") capture.retimeAllDay()
    if (name.startsWith("bubble") && settings.bubbleOn) { BubbleService.stop(context); BubbleService.start(context) }
    send()
}
```

`capture.retimeAllDay()` and the bubble restart are what the old page did after those two kinds of change.

- [ ] **Step 2:** the rest by name: `theme({ mode, theme, accent, dynamicColor, amoled })` (a theme tile also writes its accent), `toneTheme`, `orbStyle`, `orb(speed, glow)`, `meetingWhen`, `speechBackend` (+ `retryGpu`), `autoProfile`, `serverKey(text)` (sealed by `SecretBox`; the event only says `hasKey`), `testCleanup()`, `exportFolder()` (opens the folder picker), `exportNotes()`, `exportDictations()`, `runMeetings()`, `downloadMeetingModels()`.
- [ ] **Step 3:** the state event also carries what the pages show but cannot change: `summaries` (one line per page, from `SettingsList`'s `summary`), `microphones`, `overlayAllowed`, `keyboardOn`, `accessibilityOn`, `batteryExempt`, `exactAlarms`, `version`, `gpuStatus` (a string), `languageNote`, `meetingNeeds`, `meetingWaiting`. It is sent again on `OnActivityEntersForeground`, because most of these change on a system page.
- [ ] **Step 4:** `Shell.system(page)`: `'overlay' | 'battery' | 'appInfo' | 'accessibility' | 'keyboards' | 'chooseKeyboard' | 'alarms' | 'notifications' | 'bubbleChannel'`, with the intents of `SettingsScreen.kt`.
- [ ] **Step 5: test** (`SettingsBridgeTest`): `every_setting_of_the_repository_has_a_way_in` lists all `var` of `SettingsRepository` by reflection (test only) and fails for one that is neither in `simple` nor in the named list; `a_number_from_javascript_becomes_an_int`; `the_server_key_never_leaves`. Put every changed setting back in `@After`.
- [ ] **Step 6:** commit: "Settings for the new pages".

### Task 11: The pages

**Files:** `rn/src/app/settings/index.tsx`, `rn/src/app/settings/[page].tsx`, `rn/src/settings/<page>.tsx` (ten files), `rn/src/settings/index.ts` (the search list).

- [ ] **Step 1:** the list (`settings-cat-<id>` with its summary, search `settings-search`, `settings-result-<n>`, `settings-empty`). A search result opens the page and flashes the row it means.
- [ ] **Step 2:** the ten pages with every control of `SettingsScreen.kt`, `ThemeGrid.kt`, `AnimationAndMic.kt`, `EmotionControls.kt`, `CleanupGroup.kt`, `NotetakerSettings.kt`, `TasksSettings.kt`, `ExportGroup.kt`. Controls are HeroUI (`Switch`, `Slider`, `Tabs`, `Chip`, `TextField`). Ids unchanged.
- [ ] **Step 3: the standout animation:** a new theme spreads. On a tap on `theme-<id>` a circle in the new ground colour grows from the tile over the page in 420 ms (`grow`), the look changes when it covers the page, and it fades. The orb gallery shows the living orb for the chosen look only; the others are still pictures.
- [ ] **Step 4:** `Ported`: `"settings"`.
- [ ] **Step 5: tests** (`SettingsRnTest`): every case of `SettingsScreenTest` and `ThemeShotsTest` that is not a picture. `ThemeSetTest` stays.
- [ ] **Step 6:** `node rn/scripts/tags.mjs ui/settings` finds nothing missing (or `PROGRESS.md` says why); then commit: "The new Settings".

---

## Part F: Models

### Task 12: Bridge and page

**Files:** `ModelsModule.kt`, `rn/src/bridge/models.ts`, `rn/src/app/models/{index,all}.tsx`, `rn/src/models/{Set,Job,Card,Details,Meters,Download}.tsx`.

**Interfaces:** event `front { sets, jobs, helpers, language }`, event `page { inUse, switchTo, sections, auto, tab, language, query, cleanup, measuring }`, event `batch { name, index, count, at, mb } | null`, event `errors`. The rows are `ModelSetRow`, `ModelJobRow`, `ModelPart`, `ModelRow`, `CleanupRow` and `Meter` field by field; numbers that were not measured cross as `null` and are shown as "not measured". Functions are those of `ModelsViewModel`: `useSet`, `usePart`, `use`, `download`, `cancel`, `cancelAll`, `remove`, `benchmark`, `measureAll`, `useOwnChoice`, `tab`, `language`, `query`, `downloadCleanup`, `useCleanup`, `removeCleanup`. `Models.metered(): boolean` says whether the phone is on mobile data.

- [ ] **Step 1:** the front (sets, jobs, helpers) and `JobSheet`, then the long list with details and Benchmark, then the writing models. All ids of `ModelsScreen.kt` and `ModelsFront.kt` stay.
- [ ] **Step 2:** mobile data asks first, with the size (`download-mobile-ok`), as `rememberDownloadGuard` does.
- [ ] **Step 3: the standout animation:** a set fills like a glass while it downloads: the card's lower part is the accent at 16 %, its edge a slow wave (Skia, 30 frames a second, still with reduced motion), the percent in `type.title` counts up. Done: the wave settles and a tick draws itself.
- [ ] **Step 4:** `Ported`: `"models"`.
- [ ] **Step 5: tests** (`ModelsRnTest`): every case of `ModelsScreenTest`; `ModelDownloadsTest` and `ModelStoreTest` stay. Plus `leaving_the_page_does_not_stop_a_download`, `a_model_too_big_for_this_phone_is_not_offered`.
- [ ] **Step 6:** `node rn/scripts/tags.mjs ui/models` finds nothing missing (or `PROGRESS.md` says why); then commit: "The new Models page".

---

## Part G: Close the phase

### Task 13: Look at it as a person

- [ ] **Step 1:** walk through `docs/flow.md` section 9 (every path and its test) on the emulator, with the new pages.
- [ ] **Step 2:** every page in: dark, light, AMOLED, wallpaper colours; text 100 %, 130 %, 200 %; animations off; 320 dp and 900 dp wide; TalkBack on (`adb shell settings put secure enabled_accessibility_services ...` on the emulator only): each control has a name, the order makes sense, the orb says what it does.
- [ ] **Step 3:** screenshots into `docs/screenshots/2.0-p2/` and send them to the user. Do what they say before Task 14.
- [ ] **Step 4:** ten minutes of use without a reload: `adb shell dumpsys meminfo` at the start and the end. More than 60 MB of growth is a leak: find it (a listener that stays, a `Vms` that is not closed).
- [ ] **Step 5:** commit: "What was found by using it".

### Task 14: Close

- [ ] **Step 1:** `versionCode = 21`, `versionName = "2.0.0-p2"`.
- [ ] **Step 2: build:** `pwsh scripts\rn\build.ps1` and `-Release`.
- [ ] **Step 3: all tests:**

```powershell
.\gradlew.bat :core:model:test :core:designsystem:testDebugUnitTest
pnpm --dir rn tsc; pnpm --dir rn test; node rn/scripts/strings.mjs --check
.\gradlew.bat :app:assembleDebugAndroidTest
adb -e install -r app\build\outputs\apk\debug\app-debug.apk; adb -e install -r app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
adb -e shell am instrument -w -e notClass app.talkto.upgrade.UpgradeTest app.talkto.debug.test/androidx.test.runner.AndroidJUnitRunner
git diff --stat main -- core/data   # must print nothing
```

- [ ] **Step 4: upgrade test:** 1.1.4 to this build with `scripts\rn\upgrade.ps1`, and phase 1 to this build (install the phase 1 APK, `remember`, install, `compare`).
- [ ] **Step 5: a real phone:** ask the user to connect it. `remember`, install with `-r`, `compare`. Then by hand with a real model: a Bangla and an English note, a note with formatting made in 1.1.4, add by voice, Refine, three tasks by voice with one reminder two minutes ahead, a theme change seen by the floating orb and the keyboard, a model download left in the background.
- [ ] **Step 6: numbers:** `measure.ps1 -Label p2`, and the first-words times. Same targets as phase 1, plus: opening a note, 20 times, late frames not above the baseline.
- [ ] **Step 7:** the exit report into `PROGRESS.md`, new rules into `CLAUDE.md`, commit, tag `v2.0.0-p2`. Do not push or publish unless the user asks.

## Exit report (fill in, never leave a line out)

| | Result |
|---|---|
| Build (debug, release), APK size | |
| JVM, jest, app tests: passed / failed / skipped | |
| Upgrade: 1.1.4 to p2, p1 to p2; emulator debug, emulator release, phone | |
| Installed on (device, Android version) | |
| Numbers against 1.1.4 and p1 | |
| **Works** (each seen running, say where) | |
| **Failed** | |
| **Not tested** (and why) | |

Old pages still in use after this phase: dictations, word list, Notetaker with its pages, first run.
