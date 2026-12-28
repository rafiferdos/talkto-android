# Phase 3: The rest, and the finish

> **For agentic workers:** REQUIRED SUB-SKILL: use superpowers:executing-plans (or superpowers:subagent-driven-development) and do the tasks in order. Tick each box when its check has passed, then update `docs/rn/PROGRESS.md`.

**Goal:** the last pages move, the old screens are deleted, the motion is finished, and the app is proven against 1.1.4: data, speed, memory.

**Architecture:** as in phases 1 and 2. After Task 6 nothing in the app opens a Compose page any more. Compose stays for the keyboard, the floating orb, the overlays, and the two native views `NoteBody` and `LiveWords`.

**Spec:** `docs/rn/PLAN.md` holds the reasons and the inventory. This file holds everything you need to do the work.

## Before anything else

- Phase 2 is finished: `docs/rn/PROGRESS.md` says so and the tag `v2.0.0-p2` exists. If not, stop.
- Branch: `git switch -c rn/phase-3` from `rn/phase-2`.
- Read `CLAUDE.md`, above all "1.0 rules worth keeping (Notetaker)" and "1.1 rules worth keeping".
- Copy the way of phase 2: one module per page over the old view model, one event, `Ported` and `nav.ts` to switch it over.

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
| App | versionCode **22**, versionName `2.0.0` |
| Versions of packages | unchanged from phase 2 |
| Text of the user | line height at least 1.5 times the size, no letter spacing, never Skia `Text` |
| Handwriting | Caveat, with Atma for Bangla: only a meeting's name and the headings on its page |
| Calls | never say that both sides are recorded: without the accessibility service Android gives silence, with it the K50i still removes the other person |
| Meetings | nothing is recorded without a tap; an edited summary is never overwritten, a new one is offered |
| Deleting old code | only code that nothing uses any more, proven by the build and by a search; tests go in the same commit as their screen |

## Review focus

1. A meeting of four hours (3,700 lines): opening, searching, scrolling and playing it.
2. A meeting that is still recorded, or being read, when its page opens, closes, or is deleted.
3. First run on a phone without a microphone permission, without network, and with 1 GB free.
4. Deleted code that something outside the pages still used: the overlay, the keyboard, a notification, a widget.
5. The React Native window closed while the floating orb goes on: its memory must come back.

Each has a test or a measurement in the task that owns it (1 and 2: Task 3, 3: Task 5, 4: Task 6, 5: Task 8).

---

### Task 1: Dictations and the word list

**Files:** `HistoryModule.kt`, `rn/src/bridge/history.ts`, `rn/src/app/history.tsx`, `rn/src/app/words.tsx`, `rn/src/history/{Row,Scrub}.tsx`.

**Interfaces:** event `history { query, saved, days: { title, rows: { id, time, origin, seconds, model, tookMs, runs: { text, tone }[], error, audio, language }[] }[] }`, functions `open`, `search(text)`, `saveAsNote(id)`, `remove(id)`, `copy(id)`, `refine(id, refinement)`. Event `words { rows: { id, find, replace }[], error }`, functions `saveWord(id, find, replace): Promise<boolean>`, `removeWord(id)`.

- [ ] **Step 1:** the pages. A row shows its toned words as nested `Text` with the tone's background, or plain. Open, it has player, copy, `history-refine`, save as note, hear again, delete (with Undo for six seconds: the delete is done when the strip goes, not before). A recording without words says so and offers another model.
- [ ] **Step 2: the standout animation:** the waveform is the player. Bars light up as it plays; a finger on them scrubs, with a light tick at each sentence (`usePanGesture`); letting go plays from there.
- [ ] **Step 3:** `Ported`: `"history"`, `"words"`.
- [ ] **Step 4: tests** (`HistoryRnTest`): every case of `WordListTest` and the History cases of `FlowAuditTest` and `KeyboardDictationTest` that open the page. Plus `a_dictation_without_its_sound_can_still_become_a_note`, `leaving_before_the_strip_goes_still_deletes`.
- [ ] **Step 5:** `node rn/scripts/tags.mjs ui/history` finds nothing missing (or `PROGRESS.md` says why); then commit: "Dictations and the word list on new pages".

### Task 2: The Notetaker list and the recording page

**Files:** `MeetingsModule.kt`, `rn/src/bridge/meetings.ts`, `rn/src/app/meetings.tsx`, `rn/src/meeting/{Paper,Row,Start,Recording}.tsx`.

**Interfaces:** event `meetings { query, rows: { id, title, when, length, status, waiting, progress, counts: { decisions, actions, questions }, found }[] | null, needs: { missing: { name, mb }[], progress, error }, language }`, event `recording { id, seconds, paused, silenced, app, origin } | null`, event `level` (as in `VoiceModule`, 30 a second, only while it records), event `notice` (`MeetingNotice`). Functions: `search`, `speak(language)`, `record()`, `pause()`, `mark(note)`, `stop()`, `discard()`, `download()`, `cancelDownload()`, `remove(id)`.

- [ ] **Step 1: `Paper.tsx`, the ruled sheet.** The Notetaker stays a notepad; it was accepted in 1.1. One line is `29 * fontScale` rounded to whole pixels. Every text on the sheet has this line height or a whole multiple of it, every other element is a whole number of lines high, and the rules are one repeating picture behind the list that scrolls with it. Margin line `#E5484D` at 42 %. Register Caveat and Atma in `ReactRuntime.kt` next to the others.
- [ ] **Step 2:** test `paper_stays_on_its_lines`: on the emulator, for text sizes 100 %, 130 % and 200 %, the top of every row (`getVisibleBounds`) minus the top of the first is a multiple of the line, within one pixel.
- [ ] **Step 3:** the list (`meetings-list`, `meeting-<id>`, `meeting-status-<id>`, `meetings-search-open`), the start sheet (`meeting-start-sheet`, languages, missing models, `meeting-start`), the empty page.
- [ ] **Step 4:** the recording page: the orb at 160 dp follows `level`, clock (`meeting-clock`), `meeting-mark` with a note (`meeting-note-field`), `meeting-pause`, `meeting-stop`, `meeting-discard` (asks), and the warning `meeting-silenced` with the wording of today. **Its animation:** a mark drops as a coloured pin onto a tape that grows from the left while you speak.
- [ ] **Step 5:** `MeetingStartActivity` and the notifications still start and open everything without React Native being there first. Test `a_meeting_started_from_the_orb_shows_here`.
- [ ] **Step 6:** `Ported`: `"meetings"`. Tests: the list and recording cases of `MeetingScreensTest`. Commit: "The Notetaker list and recording page".

### Task 3: The meeting page

**Files:** `rn/src/app/meeting/[id].tsx`, `rn/src/meeting/{Summary,Transcript,Tape,Player,Sheets,Ask}.tsx`.

**Interfaces:** `Meetings.openMeeting(id): Promise<string>` (a key), event `meeting { key, head, summary, offer, speakers, marks, notes, status, needs, tape: { lanes: [number, number][][], ticks: [number, string][] } }`. The transcript does **not** come in the event: `lines(key, from, count, filter, query): Promise<{ id, at, speaker, text, kind, marks }[]>` gives 100 at a time and `lineCount(key, filter, query)` the number, so four hours of lines never cross at once. Functions of `MeetingViewModel` by name: `title`, `notes`, `rename`, `merge`, `markLine`, `lineSpeaker`, `lineText`, `mark`, `deleteMark`, `answerOffer`, `editItem`, `editSentence`, `drafts`, `addTasks`, `ask`, `runNow`, `again`, `remove`, `share` (the Markdown of `markdownOf`, move that function to `ui/meeting/Markdown.kt` as `internal`).

- [ ] **Step 1:** in this order, a commit after each: head with name and status; summary, decisions, actions, questions, key points, possible actions (`tag` per statement as today); transcript with filters and speakers; player with tape, speeds, skip silence; sheets (line, statement, speaker, tasks); search; ask; own notes; menu with share, again, delete.
- [ ] **Step 2: the standout animation:** a tap on a statement. The page travels to its line with `grow`, a highlighter stroke in the colour of its kind sweeps over the words from left to right in 320 ms, and the recording plays from there.
- [ ] **Step 3:** `Ported`: `"meeting"`.
- [ ] **Step 4: tests** (`MeetingRnTest`): every case of `MeetingScreensTest`. Plus `four_hours_open_in_a_second` (3,700 made-up lines; first content within 1,000 ms on the emulator, scrolling to the end without an empty screen longer than 200 ms), `a_page_open_while_it_is_read_fills_in`, `deleting_while_it_is_read_closes_the_page`, `a_title_typed_and_left_at_once_is_saved`, `bangla_and_english_in_one_transcript`. `MeetingProcessorTest` stays.
- [ ] **Step 5:** `node rn/scripts/tags.mjs ui/meeting` finds nothing missing (or `PROGRESS.md` says why); then commit: "The new meeting page".

### Task 4: Settings page Notetaker and links

- [ ] **Step 1:** `settings/notetaker` opens from the list, its models link opens Models and comes back. All links between pages now stay in React Native: search for `/old` in `rn/src`; only first run may be left.
- [ ] **Step 2:** commit if anything changed.

### Task 5: First run

**Files:** `rn/src/app/welcome.tsx`, `rn/src/welcome/Pages.tsx`.

- [ ] **Step 1:** four pages in a pager with the texts `onboarding_*`: what it is, microphone, model set (the parts of the Models front), floating orb. Ids `onboarding-*` unchanged. Every step can be skipped. `Settings.set('onboarded', true)` at the end or on Skip (add the property to the table of `SettingsModule`).
- [ ] **Step 2: the standout animation:** one orb for all pages. The finger moves it (`useAnimatedScrollHandler`): big in the middle, then listening to a pretend voice while it asks for the microphone, then small at the top while the sets come up, then it leaves the frame at the right edge as the floating orb and comes back as the button of Home.
- [ ] **Step 3:** the permission is asked with `askVoice()`; refused twice, the button opens the app's system page. Without network the set shows its error and "Later" works.
- [ ] **Step 4:** `Ported`: `"onboarding"`. `MainActivity` needs nothing: `_layout.tsx` opens `/welcome` when `!Shell.onboarded`.
- [ ] **Step 5: tests** (`WelcomeRnTest`): `skip_from_every_page_lands_on_home`, `a_refused_microphone_does_not_block`, `no_network_says_so_and_later_works`, `an_upgraded_app_never_shows_it` (the setting is already true).
- [ ] **Step 6:** `node rn/scripts/tags.mjs ui/onboarding` finds nothing missing (or `PROGRESS.md` says why); then commit: "The new first run".

### Task 6: Take the old pages out

Nothing opens them any more. Work from the outside in, build after each step.

- [ ] **Step 1:** delete `rn/src/app/old.tsx`, `OldPagesView.kt` with its `View` block and `Ported` (not `ComposePart.kt`), the `/old` branch in `nav.ts`, then `nav/AppNav.kt`.
- [ ] **Step 2:** delete the screens: `ui/home/{HomeScreen,HomeBar,NoteCard,SearchStart,EditLabelsScreen}.kt`, `ui/live/LiveScreen.kt`, `ui/editor/{EditorScreen,FormatBar,ModelSheet,VoiceNotePanel}.kt`, `refine/{RefineSheet,RefineStyleList}.kt`, `ui/tasks/{TasksScreen,TaskViewPages,TaskEditSheet,QuickAdd}.kt`, `ui/settings/{SettingsScreen,AnimationAndMic,CleanupGroup,EmotionControls,ExportGroup,NotetakerSettings,TasksSettings,ThemeGrid}.kt`, `ui/models/{ModelsScreen,ModelsFront}.kt`, `ui/history/HistoryScreens.kt`, `ui/meeting/{MeetingsScreen,MeetingScreen,RecordingPage,MeetingSheets,MeetingParts}.kt`, `ui/onboarding/OnboardingScreen.kt`, `ui/voice/{VoiceHost,VoiceModelChip}.kt`. **First** move out what the bridges use from them into files of their own, unchanged: view models (`HistoryViewModel`, `WordListViewModel`, `LabelsViewModel`, `RefineViewModel`, `SettingsViewModel`), `dayLabel`, `near`, `Refinement`, `SafSink`, `MeetingPlayer`, `Tape`, `MeetingColours`, `markdownOf`, `Failure.message()`.
- [ ] **Step 3:** delete the Compose tests of those screens. For each one `PROGRESS.md` must already name the new test of every case. A case without one is written now, not dropped.
- [ ] **Step 4:** `core/designsystem`: delete what only the screens used. Ask the compiler, not your memory: remove one file at a time (`SearchField.kt`, `Screen.kt`, `Glass.kt`, `Paper.kt`, `Take.kt`, `GradientWaves.kt` except its shader text), build, put back what the keyboard, `BlurCard`, `BubbleService`, `MeetingOverlay`, `NoteBody` or `LiveWords` needs.
- [ ] **Step 5:** dependencies nobody uses any more: `navigation-compose`, `hilt-navigation-compose`, `haze`, `coil-compose` and others the build does not miss. `rich-editor`, `mirage`, `material-kolor`, Compose UI and Material 3 stay.
- [ ] **Step 6:** debug pages: `DesignGalleryActivity` keeps the orbs, the overlay and the keyboard; sections of deleted screens go, `scripts/shoot-gallery.ps1` with them.
- [ ] **Step 7: check:** build debug and release; the keyboard, the floating orb with its card, the meeting overlay and Live type by hand on the emulator (`KeyboardServiceTest`, `KeyboardDictationTest`, `LiveTypeTest` on the emulator only); `git grep -n "hiltViewModel\|NavHost"` prints nothing in `app/src/main`.
- [ ] **Step 8:** note the APK size before and after. Commit: "The old screens are gone".

### Task 7: The finish

- [ ] **Step 1:** go through every page with this list and fix what is not true: nothing appears without coming from somewhere; every movement can be caught and turned round; nothing moves longer than 450 ms; no layout jumps when text or a picture arrives; the same thing moves the same way everywhere; one haptic per event, never two; with animations off everything is there at once.
- [ ] **Step 2:** the start: the window's ground and a still orb at its place (a drawable made from the pearl shader, `windowBackground` in `Theme.Talkto.React`) stand until the first frame, so the orb seems to be there from the first moment. `Shell.fullyDrawn()` still marks the real list.
- [ ] **Step 3:** predictive Back on Android 14 and newer: `android:enableOnBackInvokedCallback="true"` only if `HeroPage`, sheets and the drawer follow the finger; test it, else leave it out and write that down.
- [ ] **Step 4:** record every standout animation on the phone (`adb shell screenrecord`), put the clips into `docs/screenshots/2.0/`, send them to the user, and do what they say.
- [ ] **Step 5:** commit: "Motion and details".

### Task 8: Speed and memory

- [ ] **Step 1:** `measure.ps1 -Label p3a` on all devices next to the baseline. For each missed target find the cause first (`adb shell perfetto`, React Native DevTools profiler), then change one thing, then measure again. Write each try and its number in `PROGRESS.md`, also the ones that did not help.
- [ ] **Step 2: the memory of a closed window.** The floating orb keeps the process alive, so React Native would stay in memory after the window is gone. In `MainActivity.onDestroy` when `isFinishing`, and in `TalktoApp.onTrimMemory(level >= TRIM_MEMORY_BACKGROUND)` when no window is there, call `reactHost.destroy("no window", null)`. Opening the app again must work ten times in a row. Measure `dumpsys meminfo` with only the orb: 1.1.4, before this change, after it. If it is not stable, leave it out and write the numbers down.
- [ ] **Step 3: the graphics chip has two users now.** Skia draws with Vulkan and Kitten's GPU mode computes with it. On a phone where Settings says the GPU is used: dictate ten times on the live page with the waves on. Look for a stuck picture, a crash, a slower model (`GPU_SLOWER`). If they disturb each other, stop the waves (not the orb) while the model computes.
- [ ] **Step 4:** a long day: 500 notes, 200 tasks, a meeting of an hour; use it for ten minutes; memory at the start and the end; no growth over 60 MB.
- [ ] **Step 5: battery:** ten minutes on Home without touching it: the frame counter of `dumpsys gfxinfo` must stand still. The same with the live page paused.
- [ ] **Step 6:** commit: "Faster and lighter: what was measured".

### Task 9: Everything once more

- [ ] **Step 1:** `versionCode = 22`, `versionName = "2.0.0"`.
- [ ] **Step 2: all tests:**

```powershell
.\gradlew.bat :core:model:test :core:designsystem:testDebugUnitTest
pnpm --dir rn tsc; pnpm --dir rn test; node rn/scripts/strings.mjs --check
pwsh scripts\rn\build.ps1; pwsh scripts\rn\build.ps1 -Release
.\gradlew.bat :app:assembleDebugAndroidTest :core:data:assembleDebugAndroidTest
adb -e install -r app\build\outputs\apk\debug\app-debug.apk; adb -e install -r app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
adb -e shell am instrument -w -e notClass app.talkto.upgrade.UpgradeTest app.talkto.debug.test/androidx.test.runner.AndroidJUnitRunner
git diff --stat main -- core/data   # must print nothing
```

- [ ] **Step 3: upgrade test:** 1.1.4 to 2.0.0, p1 to 2.0.0, p2 to 2.0.0 on the emulator (debug), 1.1.4 to 2.0.0 with the signed release builds, 1.1.4 debug to 2.0.0 debug on a phone with its models.
- [ ] **Step 4: the inventory.** Go through every line of `PLAN.md` section 4 on a real phone and write next to it in `PROGRESS.md`: works, failed, or not tested with the reason. All three tables, no line left out.
- [ ] **Step 5: the user's own app.** `app.talkto` on their phones holds real notes. Do not install over it yourself. Give the user the signed APK and tell them: make a copy first (Settings, Privacy, Export), what changed, how to go back (the commands in `PLAN.md` section 7; build that APK for them too, `versionCode 90`).
- [ ] **Step 6:** commit: "2.0.0 tested against 1.1.4".

### Task 10: Documents

- [ ] **Step 1:** `DESIGN.md` written new from what shipped (tokens, motion, pages, do and don't). `PRODUCT.md`: platform line. `README.md`: what is new, new pictures. `REPORT.md`: 2.0.0 with the measured tables and the not-tested list. `docs/deviations.md`: where this differs from `docs/rn/PLAN.md`. `docs/flow.md`: symbols of the new pages, table 9 with the new tests. `THIRD-PARTY-NOTICES.md`: the new packages with their licences.
- [ ] **Step 2:** `CLAUDE.md`: sections about deleted screens go or become one line; add "React Native (2.0)": build commands, the traps of `PLAN.md` section 3, where bridges live, how to add a page, how to test one.
- [ ] **Step 3:** commit: "2.0.0", tag `v2.0.0`. Do not merge into `main`, push or publish a release unless the user asks.

## Exit report (fill in, never leave a line out)

| | Result |
|---|---|
| Build (debug, release), APK size against 1.1.4 | |
| JVM, jest, app tests: passed / failed / skipped | |
| Upgrades: 1.1.4, p1, p2 to 2.0.0; debug, release, phone | |
| Installed on (device, Android version) | |
| Cold start, memory, frames, first words against 1.1.4 | |
| Inventory lines: works / failed / not tested | |
| **Works** (each seen running, say where) | |
| **Failed** | |
| **Not tested** (and why) | |
