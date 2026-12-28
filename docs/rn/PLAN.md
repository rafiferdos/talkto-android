# talkto on React Native: the plan

Written 28 December 2026 against commit `8c7afe0` (1.1.4). This is a plan: no app code was changed. The build set-up and the hard pieces were tried in a throwaway copy first; section 3 says exactly what ran and what did not.

| File | For |
|---|---|
| `PLAN.md` | why and how, the inventory, the risks |
| `phase-1.md`, `phase-2.md`, `phase-3.md` | the work, each complete in itself |
| `PROGRESS.md` | where it stands; read this first in a new session |

**To run a phase in a fresh session:** "Read `docs/rn/PROGRESS.md`, then do `docs/rn/phase-1.md` task by task."

## 1. Does it fit in three phases?

Yes, with these points said now rather than later:

1. **Phase 2 is as big as phases 1 and 3 together.** Search, editor, tasks (a small Todoist with 60 test cases), ten settings pages and models are about 7,000 lines of Compose. It is cut into seven parts that each end in a working app, so it can stop between parts.
2. **The app will not become "React Native only", ever.** The keyboard, the floating orb and its card, and the overlays are Compose windows that must live without React Native. Two views inside the new pages stay Compose as well: the note's rich text and the live words. So Compose and React Native both ship.
3. **The app gets bigger and starts slower than a pure Compose app.** Measured in the trial, on the emulator with release builds: the list is on screen after 0.86 s instead of 0.66 s, and Home needs about 190 MB more memory (240 instead of 50). In the trial the additions for one processor type (x86_64, release build) came to about 66 MB: 55 MB native libraries (Dawn 17, Skia 14, React Native 7), 6 MB compiled Kotlin, 5 MB JavaScript. 1.1.4 is 156 MB, so expect roughly 220 MB; the arm64 build itself was not made. Phones may differ, phase 1 measures them. If phase 1 misses its targets, that is the moment to decide whether to go on: 1.1.4 stays installable and nothing is lost.
4. **Calls stay one-sided** on phones like the K50i. No framework changes that.
5. **What I cannot promise from here:** anything about the Vivo X200 and the K50i. No phone was used while this was written (the X200 was reachable over Wi-Fi, but a plan has no business installing anything on it). Speech with a real model through the new window is proven only when phase 1, task 5, step 10 has run on a phone.

## 2. Versions, checked on 28 December 2026

Read from the packages themselves (npm, Maven, Google's SDK list), not from articles.

| Package | Use | Note |
|---|---|---|
| `expo` | 58.1.x | pins the versions marked * |
| `react-native` / `react` | 0.88.2* / 19.3.0* | 0.89.1 exists; SDK 58 does not use it |
| `react-native-reanimated` / `worklets` | 4.7.1* / 0.13.3* | 4.9.0 needs worklets 0.15 and allows React Native 0.87 to 0.89. Shared element transitions are stable from 4.8 |
| `react-native-skia` | 3.15.1 | Graphite on Vulkan 1.1, Android 8 and newer; without Vulkan the canvas stays blank and `Skia.gpu.isAvailable` is false. SDK 58 still pins the old `@shopify/react-native-skia` 2.14; never install both |
| `react-native-gesture-handler` | 3.3.x* | hook API |
| `react-native-screens` / `safe-area-context` / `svg` | 4.31 / 5.11 / 15.16.0* | |
| `heroui-native` / `uniwind` / `tailwindcss` | 1.1.2 / 1.14.1 / 4.3.5 | |
| `@lodev09/react-native-true-sheet` | 4.1 | HeroUI's bottom sheet needs it |
| `react-native-keyboard-controller` | 1.22.7* | Reanimated's own keyboard hook is deprecated in its favour |
| `@shopify/flash-list` | 2.3* | |
| `@expo/ui` | 58.2* | only the date and time pickers |
| `typescript` | 6.0 | what Expo's own template uses; 7.1 is out |
| Gradle / AGP / Kotlin | **9.6.1** / 9.5.3 / **2.4.20** | down from 9.9.4 and 2.5.0, see section 3 |

**Not taken:** `rive` (no design needs it), `expo-dev-client` (its launcher swallows the tile, share and reminder intents), `expo-blur` (pulls a JitPack library for an iOS effect), Expo Modules 2.0 (beta), inline modules (experimental), an audio package (the native player stays).

## 3. What was tried, and what was not

On 28 December 2026 a copy of the repo outside your folder got Expo, four bridges and four bare pages. Your repo was not touched, and nothing was installed on a phone. All files shown in the phase files as whole files come from this copy as they were compiled.

| Tried | Result |
|---|---|
| Expo SDK 58 inside this repo, without `prebuild`, all modules, KSP, Hilt, Room and the C++ parts | builds: debug, x86_64 |
| `rn/scripts` and the type check, 9 jest tests, `strings.xml` to `strings.ts` (883 texts, 14 plurals) | pass |
| Home in React Native: Skia on Vulkan, the pearl orb from the app's own shader, the app's fonts, Bangla conjuncts, tone tint, state from `HomeViewModel` | seen on the emulator |
| Tap the orb, the recording page grows out of it, live words, stop, a note with its title in the database and as a card | works on the emulator with the **demo voice** |
| The app's own rich editor as a view in a React Native page: old formatting shown, typing, tone colours | works on the emulator |
| An old page (Settings) inside the new window: open, go into a sub-page, Back, Back | works on the emulator, after a real bug was found and fixed (trap 26) |
| **Update from 1.1.4:** the unchanged 1.1.4 filled with 32 notes, 60 recordings, tasks, a meeting and settings; the trial build (version code 20) installed over it; every database row, every file's hash and every setting compared | equal. The old notes, the plum theme and the halo orb showed in the new Home |
| A process without a window has no React Native in memory (reminder receiver woken by itself) | true. The keyboard and the floating orb were not tried this way yet |
| The last run, with the code exactly as it stands in the phase files: `UpgradeTest` 3, `WithoutReactTest` 1, three trial tests (record, editor, old page and Back) | 7 of 7 pass |
| The minified release build (R8, not debuggable), on the emulator | builds, starts, shows Home |
| **Old and new measured the same way**, same emulator, same 32 notes, 8 cold starts, middle value, release builds: | |
| · window appears / list on screen | 1.1.4: 563 / **658 ms**, trial: 242 / **857 ms** (1.3 times) |
| · memory on Home (PSS) | 1.1.4: **45 to 52 MB**, trial: **225 to 240 MB**. The same trial without Skia: 165 to 175 MB. So React Native costs about 115 MB and Skia about 60 |
| · scrolling, late frames | 1.1.4: 0.8 %, trial: 0.3 % (with a very simple Home) |

**Not tried, so not promised:**

- a real speech model through the new window (the emulator has only the demo voice): phase 1, task 5, step 10;
- any phone: Vivo X200, Redmi K50i, their Vulkan drivers, OriginOS;
- a build with the real key, and any arm64 build;
- the voice keyboard, the floating orb, the tile, share and reminders with the new `MainActivity`;
- `HomeModule` with 500 notes, HeroUI beyond a button, a sheet, a list with recycling, `LiveWords`, all pages of phases 2 and 3: they are designed, not built;
- `upgrade.ps1` as a whole (its steps were run one by one), and Reanimated 4.9.

**Traps.** Each of these cost time once. The phase files repeat the list, so nobody has to find them again.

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

## 4. Inventory: every feature, where it goes, in which phase

"Moves" means the screen is rebuilt in React Native. The Kotlin class that holds its logic stays and is called through a bridge.
P1, P2, P3 are the phases. "Stays" means the code is not touched, except where a line says so.

### 4.1 Screens

| Screen (route in `nav/AppNav.kt`) | What it does today | Goes to | Phase |
|---|---|---|---|
| Home (`home`) | notes by day, pinned first, compact view, labels, sections Notes / Archive / Trash (emptied after 7 days, "Empty trash" with a question), empty states, voice-note waveform and length, picture thumbnail, tone, checklist preview | RN, logic stays in `HomeViewModel` | P1 |
| Home, selecting | long press, select all, pin, colour, archive, trash, restore, delete forever (asks), make a copy, copy text, Undo for six seconds | RN | P1 |
| Home, drawer | sections, labels, new checklist, compact view, Dictations, Word list, Models, Settings | RN | P1 |
| Home, toolbar | Notetaker, Tasks with today's number, Note, and the orb | RN | P1 |
| Home, search | facets with counts (voice, lists, pictures, tones, colours), marked words, filter chips, long text shown near the hit, Back clears everything | RN; until then P1 opens the old one | P2 |
| Recording card and messages (`VoiceHost`) | "Listening" card on other screens, saved, failed, "Try another model", "No model" | RN | P1 |
| Live page (`live`) | big words as you speak, toned sentences, voice ink, waves, pause, edit while paused (final), discard (asks), copy, text size (button and pinch), model chip, tone hint, light status icons, screen kept on | RN; the words themselves are the native view `LiveWords` | P2 |
| Editor (`note/{id}`) | title, rich body, checklist with completed items, colours, labels, pictures, pin, archive, trash, text to list and back, autosave after 600 ms, locked while a recording adds to it, copy with formatting, add by voice | RN; the body is the native view `NoteBody` | P2 |
| Format bar | undo, redo, bold, italic, underline, strike, size S/M/L/XL, colour, highlight, H1 to H3, code, lists, link, clear; recent colours | RN buttons that drive `NoteBody` | P2 |
| Tone lens, tone toggle | underlay and emoji over the words, never stored | inside `NoteBody` | P2 |
| Voice panel in a note | play, seek, length | RN over the native player | P2 |
| Model chip and sheet | hear the recording again with another model, preview, Apply, Undo | RN | P2 |
| Refine sheet | free prompt (typed or spoken), eight quick actions, own styles (add, edit, delete, reorder), word diff, Apply, Retry, Undo, Make tasks | RN, logic stays in `Refiner` | P2 |
| Labels (`labels/edit`) | create, rename, delete, name clash | RN | P2 |
| Tasks (`tasks`) | sections, quick add with live reading, voice capture, review strip with Undo, "which task did you mean", swipe both ways, sub-tasks, comments with picture or voice, reminders, repeats, priority, deadline, duration, labels, projects (list, board, calendar), sections, filters, saved filters, templates, sort, group, week with calendar events, activity, goals and streaks, reschedule all, permission sheet | RN, logic stays in `TasksViewModel`, `TaskEngine`, `TaskList` | P2 |
| Settings (`settings`) | ten pages and a search: Appearance, Voice, Emotion, AI cleanup, Bubble, Keyboard, Notetaker, Tasks, Privacy (Markdown export), About | RN, values stay in `SettingsRepository` | P2 |
| Models (`models`) | sets, three jobs, helpers, one download bar, mobile-data question, long list with search and language switch, meters, details, delete, Benchmark, writing models | RN, logic stays in `ModelsViewModel` | P2 |
| Dictations (`history`) | by day, search, tone runs, play, copy, save as note, refine, hear again, delete | RN | P3 |
| Word list (`words`) | find and replace pairs, clash message | RN | P3 |
| Notetaker list (`meetings`) | list, search, start sheet with language, missing models, waiting reason, delete | RN | P3 |
| Meeting page (`meeting/{id}`) | summary first, decisions, actions, questions, key points, possible actions, transcript with filters, speakers (rename, merge), line sheet, own notes, marks, player with speeds and skip silence, tape, search, ask, tasks from actions, newer summary offer, Markdown share, run now, again, delete | RN, logic stays in `MeetingViewModel` | P3 |
| Meeting recording page | clock, pause, mark with a note, "Android gives silence" warning, stop, discard | RN | P3 |
| First run (`onboarding`) | welcome, microphone, model set, bubble; every step can be skipped | RN | P3 |

### 4.2 Things that never get a React Native version

| Part | Files | Phase work |
|---|---|---|
| Speech engines, JNI, sherpa, diarizer, voice gate | `core/speech`, `jniLibs` | none |
| Writing models (LiteRT-LM, llama.cpp), server cleanup, sealed key | `app/.../cleanup` | none |
| Database, migrations, repositories | `core/data` (Room schema 6) | none; the schema must stay byte for byte |
| All pure logic | `core/model` | none |
| Dictation, recorder, recording service, Live Update notification | `app/.../voice`, `core/speech` | bridge only |
| Meetings: controller, processor, queue, job, service, detection | `app/.../meeting` | bridge only |
| Model downloads, job, service | `ui/models/ModelDownloads.kt`, `DownloadJob.kt` | bridge only |
| Voice keyboard | `app/.../ime` | none; must work with React Native never loaded |
| Floating orb, its card, meeting overlay, Live type | `app/.../bubble` | none; same rule |
| Accessibility service | `bubble/KeyboardWatchService.kt` | none |
| Quick Settings tile, voice widget, tasks widget, launcher shortcut | `tile`, `widget`, `Shortcuts.kt` | they open `MainActivity`, whose name must not change |
| Reminders (fire, done, snooze, boot, clock change) | `app/.../tasks` | none |
| Share target (text, pictures) | `share/ShareReceiverActivity.kt` | none; the note then opens in the app |
| Invisible starters | `VoiceTrampolineActivity`, `MeetingStartActivity`, `ime/PermissionActivity` | none |
| Compose design system | `core/designsystem` | stays for the keyboard, the orb, the overlays and the two native views; unused parts go in P3 |
| Debug pages and `tools/fakecall` | `app/src/debug`, `tools` | stay; gallery sections of removed screens go in P3 |

### 4.3 Every way into the app

| Entry | Intent it sends to `MainActivity` | What must happen |
|---|---|---|
| Launcher icon | MAIN | Home, or the first run |
| Tile, widget, shortcut, bubble fallback | `app.talkto.START_VOICE_NOTE` + token | recording starts natively at once, before JavaScript is ready (new in P1) |
| Recording notification, orb "open" | `app.talkto.SHOW_LIVE` | the live page, or Tasks when the recording is for Tasks |
| Reminder notification | extra `ReminderReceiver.EXTRA_ID` | Tasks with that task open |
| Share target, saved note | extra `app.talkto.NOTE_ID` | that note |
| Meeting notifications | `app.talkto.OPEN_MEETING` + id (0 = list) | that meeting or the list |
| Download notification, tasks widget | plain start | Home (or whatever page was open) |

`LaunchRequest.from` stays the only reader of these intents. It checks the token, so another app still cannot switch the microphone on.

## 5. Architecture

```
MainActivity (now the React Native window; same class name, launcher, singleTask)      outside the window, without React Native
  rn/src/app/*       pages (Expo Router)                                                 voice keyboard, floating orb and its card,
  rn/src/app/old     one page that shows OldPagesView: the old Compose navigation          meeting overlay, tile, widgets, reminders,
                     inside this window, for pages not ported yet (goes in phase 3)        share target, services, download job
  rn/src/orb         the orb, one Skia canvas above all pages                                            |
  rn/src/bridge/*    typed wrappers                                                                      |
        |  small events and calls, never sound or model data                                             |
app/src/main/java/app/talkto/rn/*Module.kt   (Expo modules inside :app)                                  |
        |                                                                                                |
        +------ the same Hilt singletons and view models: VoiceController, MeetingController, TaskCapture,
                Refiner, ModelDownloads, SettingsRepository, HomeViewModel, EditorViewModel, ...
        |
core:data (Room 6)   core:speech (engines, JNI)   core:model (pure logic)   core:designsystem (theme, orb shaders, tone text)
```

**Rules**

1. One brain. A React Native screen never decides what Kotlin already decides. It shows the state a view model gives and calls its functions. If JavaScript needs a rule (a date label, a search hit, a tone colour), the bridge sends the answer.
2. The bridge modules live in `:app`, package `app.talkto.rn`, because the controllers and view models live there. They are added to Expo's list by hand (`AppModules` in `ReactRuntime.kt`), so 15,000 lines do not have to move to a library first.
3. View models are made by Hilt exactly as before, through `Vms.kt`, and thrown away when the screen closes.
4. What crosses: ids, strings, numbers, small lists. Paths of pictures are fine. Sound, transcripts being computed, model files and tensors never cross.
5. React Native loads with the first window (`ReactRuntime.ensure`), never in `Application.onCreate`. The keyboard, the floating orb, the tile, the widgets, reminders and the meeting job run without it. A test checks this.
6. A recording asked for from outside (tile, widget, shortcut) starts in Kotlin as soon as the window is visible. JavaScript only shows it.
7. Two pieces of the UI stay native views inside React Native pages, because they need things React Native does not have:
   - `NoteBody`: the rich editor. Notes store its exact HTML with text colour, highlight and size. `react-native-enriched-html` 1.3.1 has none of the three, so it would lose formatting. The tone lens is painted from the text layout, also native.
   - `LiveWords`: toned sentences flowing in one paragraph with voice ink. It reads the controller directly, so words do not wait for JavaScript.
8. Theme, tone colours, orb shaders and all words (strings) have one source, in Kotlin or `strings.xml`. The keyboard and the floating orb use them too, so the two worlds cannot drift apart.
9. Until a screen is ported, its route opens the page `/old`, which holds the old navigation as a native view. It is not a second activity: `MainActivity` is `singleTask`, so a tap on the app icon would throw a second activity away together with what was typed in it. When a screen is ported, one line in `rn/src/nav.ts` and one name in `Ported` (`OldPagesView.kt`) move it over, and the old UI opens the new page instead of its own.

**Bridges**

| JavaScript name | Kotlin file | Wraps | Phase |
|---|---|---|---|
| `TalktoShell` | `ShellModule.kt` | what the window was asked to open, theme, tones, system pages, old pages | P1 |
| `TalktoVoice` | `VoiceModule.kt` | `VoiceController`, retry through `Refiner` | P1, view `LiveWords` in P2 |
| `TalktoHome` | `HomeModule.kt` | `HomeViewModel` | P1, search facets in P2 |
| `TalktoEditor` | `EditorModule.kt`, `NoteBodyView.kt` | `EditorViewModel`, rich editor | P2 |
| `TalktoRefine` | `RefineModule.kt` | `Refiner`, `WordDiff` | P2 |
| `TalktoPlayer` | `PlayerModule.kt` | `MeetingPlayer` | P2 |
| `TalktoTasks` | `TasksModule.kt` | `TasksViewModel`, `TaskList`, `TaskSyntax` | P2 |
| `TalktoSettings` | `SettingsModule.kt` | `SettingsRepository`, `ModelStore`, `SettingsViewModel` | P2 |
| `TalktoModels` | `ModelsModule.kt` | `ModelsViewModel` | P2 |
| `TalktoLabels` | `LabelsModule.kt` | `LabelsViewModel` | P2 |
| `TalktoHistory` | `HistoryModule.kt` | `HistoryViewModel`, `WordListViewModel` | P3 |
| `TalktoMeetings` | `MeetingsModule.kt` | `MeetingsViewModel`, `MeetingViewModel`, `MeetingController` | P3 |

**Testing**

- The 684 JVM tests and every test that drives a controller, a repository or a service stay as they are.
- A React Native screen is tested on the emulator with UiAutomator from `app/src/androidTest`, in the same process as the app, so a test can put notes in the database first. A `testID` shows up as the view's resource id, so the old test tags are kept as they are (`new-voice`, `note-<id>`, `tasks-screen`, ...).
- Pure JavaScript logic (motion, diffing, formatting) has jest tests.
- A Compose screen test is deleted only in the commit that deletes its screen, and only when the list in the phase file shows which new test covers each case.

## 6. Design direction

The words of the brief: a dark, calm canvas, the orb as the hero, cards softly tinted by tone, big expressive type, springs, one standout animation per screen.

This replaces three rules of today's `DESIGN.md`: "never a card per note", "glass on the top bar" and the toolbar with the orb at its right end. Everything else in it holds: six ink themes with light versions, one accent for what is live, tone colours only where a tone was heard, no ornament without a use a stranger would guess (you rejected the 1.1.1 strip and horizon), and no OriginOS look (you rejected that in 0.9). `DESIGN.md` is rewritten at the end of phase 3 from what shipped.

**Tokens** (`rn/src/design/tokens.ts`)

| What | Value |
|---|---|
| Ground | theme colour `background`; nothing is drawn on it except the light of the orb |
| Card | radius 28, padding 20, gap 10, side margin 12; no shadow; `surfaceContainer` with the tone mixed in |
| Tone tint | 14 % of the tone colour in dark, 10 % in light; 22 % for the hairline. With more than one tone, a left-to-right gradient in spoken order, widths by words |
| Radii | card 28, sheet 32, field 24, chip and button full, picture 16 |
| Spacing | 4, 8, 12, 16, 20, 24, 32, 48 |
| Display | Bricolage Grotesque 800, 44/48, shrinks to 22/28 in the bar while scrolling |
| Title | Bricolage Grotesque 800, 26/32 |
| Note title | Roboto Flex 650, 28/42 |
| Card title | Roboto Flex 650, 19/29 |
| Body | Roboto Flex 400, 16/26 |
| Small | Roboto Flex 450, 13/20 |
| Clock | JetBrains Mono, only a running time or a place in a recording |
| Touch | 48 dp at least, the orb 88 dp |

**Bangla.** Every style that can hold the user's words has a line height of at least 1.5 times its size, no letter spacing, and is drawn by React Native `Text` or Compose, never by Skia `Text` (Skia's simple text does not join letters and has no fallback font). Animation splits words at spaces only, never inside a word.

**Motion** (`rn/src/design/motion.ts`)

| Name | Spring or time | For |
|---|---|---|
| `press` | stiffness 600, damping 34, to scale 0.96 | any finger down |
| `move` | stiffness 380, damping 36 | rows, chips, sheets, dragging back |
| `grow` | stiffness 240, damping 28 | the orb and a card becoming a page |
| `fade` | 160 ms, ease out | content inside something that moves |
| stagger | 28 ms, eight items at most | first show of a list only |

With "remove animations" on, springs become a 120 ms fade, loops stop, and the orb is a still picture. Loops also stop when the page is not in front.

**One standout animation per screen**

| Screen | Its moment |
|---|---|
| Home | tap the orb: it grows and rises into the recording page while the cards sink back and dim |
| Recording | a sentence lands: it rises a little and its tone sweeps through it left to right, and the orb takes the colour |
| Done | the orb shrinks into the new card at the top of the list, which opens from it |
| Editor | the tapped card grows into the page; Back or a drag down puts it back into the list |
| Search | the list narrows with rows sliding together, the found words light up |
| Tasks | a tick draws itself, the line strikes through, the row folds away |
| Settings | a new theme spreads over the page from the tile you touched |
| Models | a set fills up like a glass while it downloads |
| Dictations | the waveform plays: bars light up under the finger and scrub |
| Notetaker | tap a statement: the page travels to the sentence and marks it with a highlighter |
| First run | one orb travels through all pages and changes with each |

**How the two big transitions work.** They do not use shared element transitions, so nothing depends on Reanimated 4.8. The orb is one Skia canvas in the root layout, above all pages (`OrbLayer`); pages only say where it should be. A card's page is a transparent modal without its own animation; it measures the card, starts at that rectangle and grows (`Hero.tsx`). Both can be reversed halfway. A spike in phase 1 measures Reanimated 4.9 as well, and only a measured gain changes the choice.

## 7. Data safety

What must survive, and where it is:

| Data | Place | Kept by |
|---|---|---|
| Notes, tasks, dictations, meetings, words | `databases/talkto.db`, Room schema 6, auto-migrations 1 to 6 | `core/data` is not changed in any phase; `core/data/schemas/*.json` must have no diff |
| Recordings, pictures, meetings | `files/audio`, `files/images`, `files/meetings` | paths come from `FileStore`, unchanged |
| Models (up to several GB) | `files/models/<pack>` | `ModelStore`, unchanged |
| Settings and choices | `shared_prefs`: `settings`, `speech`, `launch`, `litert`, `llama` | the bridge writes through the same classes |
| Sealed server key | Android Keystore + `settings/cleanup_key` | `SecretBox`, unchanged |
| The app itself | id `app.talkto`, debug `app.talkto.debug`, the release key in `keystore.properties` | build files keep both lines |
| Home-screen icon, shortcut, widgets, tile, keyboard, accessibility switch | component names in the manifest | no component is renamed; `MainActivity` stays the launcher |

Expo's `prebuild` is never run: it would overwrite the Android project. `allowBackup` stays `false`.

**Version codes:** 1.1.4 is 19. Phase 1 is 20 (`2.0.0-p1`), phase 2 is 21 (`2.0.0-p2`), phase 3 is 22 (`2.0.0`).

**Upgrade test**, at the end of every phase (`UpgradeTest`, full code in `phase-1.md`):

1. Build 1.1.4 from its commit (`8c7afe0`) in a separate worktree, with the same test class added.
2. On the emulator: install it, run `seed` (32 notes, Bangla, formatting, tones, recordings, tasks with reminders, a meeting, changed settings), then `remember` (all rows, a hash of every file, all settings).
3. Install the new build over it with `adb install -r`. Never uninstall.
4. Run `compare`: rows, files and settings must be equal, and the version code higher. Then open the app and look at five notes, the theme, a reminder in `dumpsys alarm`, and the widget.
5. Repeat step 3 with the two signed release builds, checked by eye (a release build cannot be read from outside).
6. On a phone, only with the debug id, and only `remember` and `compare`, so downloaded models are part of the check.

**Going back.** Each phase ends in a tag. The schema does not change, so an older app can read the data. But Android refuses a lower version code over a higher one, so the old app is built once more with a higher number, signed with the same key (not tried yet; phase 1, task 2 tries it on the emulator):

```powershell
git worktree add ..\talkto-back 8c7afe0
Copy-Item local.properties, keystore.properties ..\talkto-back\
foreach ($m in 'app','core\speech') { Copy-Item $m\src\main\jniLibs ..\talkto-back\$m\src\main\ -Recurse }
cd ..\talkto-back
(Get-Content app\build.gradle.kts) -replace 'versionCode = 19', 'versionCode = 90' | Set-Content app\build.gradle.kts
.\gradlew.bat :app:assembleRelease      # then: adb install -r app\build\outputs\apk\release\app-release.apk
```

After that every new version needs a code above 90.

## 8. Baseline: how the old and the new app are compared

One script (`scripts/rn/measure.ps1`, full text in `phase-1.md`), the same phone, the same 120 notes, builds that are not debuggable: `-Pperf -PminifyDebug` for 1.1.4, `build.ps1 -Perf` (a real release build under the test app's id) for the new app. A debuggable build is several times slower and says nothing.

| Number | How | Ten or more times |
|---|---|---|
| Cold start to the first frame | `am start -W` after `am force-stop`, `TotalTime` | yes, the middle one counts |
| Cold start to the list on screen | `reportFullyDrawn`, read from logcat ("Fully drawn"). 1.1.4 gets this one line in a separate worktree only | yes |
| Memory on Home | `dumpsys meminfo`, total PSS after ten quiet seconds | |
| Memory with only the floating orb | the same, with the window closed | |
| Scrolling Home | `dumpsys gfxinfo`: late frames, share within 8 ms, 50 / 90 / 95 / 99 % | six swipes each way |
| Tap on the orb to recording, recording to first words, words to screen | log marks `TalktoTime`, a real model, the same sentence | five times |
| Tile tap to recording, app dead | the same marks | five times |
| APK size | file size, arm64 release | |

Known numbers of today to check against (REPORT.md, Redmi K50i): scrolling Home 78 to 87 % within 8 ms and 1.5 to 2.4 % late frames; ink 150 to 175 ms after the touch; first words after 2,280 ms with no model loaded; APK 156 MB.

**Targets for every phase:** list on screen at most 1.3 times the baseline; memory on Home at most 200 MB more; late frames at most one point more; recording and first words not slower. These are targets, not measurements. A missed one is written down as missed.

Two of them are tight already. The trial, with a much simpler Home, needed 1.3 times the time and 190 MB more on the emulator. React Native alone takes about 115 of them. If 200 MB is too much for you, the choice is the orb as a native view instead of Skia (about 60 MB less, less freedom for the look). Decide it with the phone numbers of phase 1.

## 9. Risks

| # | Risk | How likely, how bad | What the plan does |
|---|---|---|---|
| 1 | An update loses data | unlikely, worst | `core/data` never changes; `UpgradeTest` compares every row, setting and file hash after every phase; the user's own `app.talkto` is never touched by an agent |
| 2 | Kotlin has to go back from 2.5.0 to 2.4.20, Gradle from 9.9.4 to 9.6.1 | certain | done alone, first, with all tests (phase 1, task 3). Every library was compiled against it in the trial |
| 3 | Rich text loses formatting | certain with any React Native editor looked at | the native editor stays, with a test that opening and closing changes nothing |
| 4 | Slower start, more memory next to 1.7 GB speech models | certain, medium: about 190 MB more in the trial | measured per phase; React Native loads only with a window and is let go when the window closes (phase 3, task 8). A model that just fits today may be refused by `MeetingGate` while the window is open: phase 1, task 14 checks the biggest model that runs on each phone |
| 5 | The keyboard or the orb pull React Native in by accident | possible, bad | `WithoutReactTest` looks at the loaded libraries |
| 6 | Skia and Kitten's GPU mode use Vulkan at the same time | unknown | tried on a phone in phase 3, task 8, with a way out |
| 7 | A phone without Vulkan 1.1 shows a blank orb | rare on Android 10 and newer | `OrbView`, the native orb, takes over |
| 8 | Old and new pages mixed in phases 1 and 2 feel odd | certain, small | they share theme, words and view models; the old ones run inside the new window |
| 9 | After Android closes the app in the background it opens on Home, not on the page it was on | certain, small | nothing typed is lost (saved at every pause). 1.1.4 came back to the page; React Native does not restore pages |
| 10 | Bangla cut off or taken apart | possible, bad for this user | line-height rule with a test, no Skia text, words animated whole, tests with real Bangla |
| 11 | `singleTask` and a second activity | was a real trap | old pages are a view in the one window, not an activity of their own |
| 12 | This PC runs out of memory while building | seen in the trial | bundle first, build second, three workers, emulator closed |
| 13 | A look the user does not like, found late | happened twice (0.9, 1.1.1) | pictures and clips go to the user in the middle of every phase |
| 14 | An experimental style prop (`experimental_backgroundImage`) for tone gradients changes | possible, small | used in one file; one flat colour is the fallback |

## 10. Decisions, and where this differs from the brief

| Brief | Plan | Why |
|---|---|---|
| "@expo/ui only where a real Compose component is needed" | our own two Compose views (`NoteBody`, `LiveWords`) as well | the notes' stored HTML and the toned words need them; `@expo/ui` has neither |
| "development build" | a debug build with Metro, without `expo-dev-client` | its launcher takes the entry points this app lives from |
| Go to Reanimated 4.8+ only if a spike proves it | the transitions are written without shared elements, so the answer changes nothing; the spike is phase 1, task 13 | less risk, and both can be interrupted |
| Screens not ported open in the old Compose UI | yes, as a view inside the React Native window | one activity: no lost page when the icon is tapped again, one Back |
| Note cards tinted by tone | yes; this overrules "never a card per note" in `DESIGN.md` | your newer word counts |
| Everything moves to React Native | Notetaker keeps its notepad look | it was made in 1.1 and never rejected; say so if you want it plain |
| Search is phase 2 | in phase 1 the search button opens the old search | as you asked |
