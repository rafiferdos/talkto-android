# Phase 1: Foundation

> **For agentic workers:** REQUIRED SUB-SKILL: use superpowers:executing-plans (or superpowers:subagent-driven-development) and do the tasks in order. Tick each box when its check has passed, then update `docs/rn/PROGRESS.md`.

**Goal:** the app installs over 1.1.4 with all its data, opens a React Native Home, and every page that is not ported yet still opens in its old form.

**Architecture:** Expo SDK 58 is added to this repo without `prebuild`. `MainActivity` becomes the React Native window. Small Expo modules inside `:app` put the existing view models in front of JavaScript. Old Compose pages run inside one React Native page (`/old`).

**Spec:** `docs/rn/PLAN.md` holds the reasons and the inventory. This file holds everything you need to do the work.

## Before anything else

- Read `CLAUDE.md`. Its rules hold.
- If a check fails, fix the cause. If the cause lies outside this phase, write it in `PROGRESS.md` under "Open" and stop. Never go on with a red check.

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
| Expo / React Native / React | `expo ~58.1.5`, `react-native 0.88.2`, `react 19.3.0` |
| Animation | `react-native-reanimated 4.7.1`, `react-native-worklets 0.13.3` (a pair; never change one alone) |
| Drawing | `react-native-skia 3.15.1` (not `@shopify/react-native-skia`; never both) |
| Gestures | `react-native-gesture-handler ~3.3.0`, hook API only (`usePanGesture`, never `Gesture.Pan()`) |
| UI | `heroui-native ^1.1.2`, `uniwind ^1.14.1`, `tailwindcss ^4.3.5` |
| Build | Gradle **9.6.1**, AGP 9.5.3, Kotlin **2.4.20**, NDK 27.3.13750724, `minSdk 29`, `targetSdk 36` |
| App | id `app.talkto`, debug `app.talkto.debug`, versionCode **20**, versionName `2.0.0-p1` |
| Text styles for user words | line height at least 1.5 times the size, no letter spacing, never Skia `Text` |
| Test ids | the old test tags, unchanged |

## Review focus

1. A tile tap while the app is dead: recording must start before JavaScript is ready, and exactly once.
2. A note title or body with Bangla, emoji, 10,000 characters, or no text at all: the card neither clips nor grows without end.
3. The keyboard and the floating orb used after a restart of the phone, before the app was ever opened: they work and React Native is not loaded.
4. Back pressed twice fast, or during a transition: never an empty window, never a closed app by surprise.
5. Text size 200 % and animations removed: Home stays usable, nothing overlaps the orb.

Each has a test in the task that owns it (1 and 3: Task 7, 2 and 5: Task 11, 4: Task 10).

## Files this phase makes

```
package.json, pnpm-workspace.yaml, pnpm-lock.yaml        the workspace, at the repo root
rn/package.json, app.json, tsconfig.json, babel.config.js, metro.config.js, jest.config.js
rn/scripts/strings.mjs, tags.mjs                         strings.xml -> src/strings.ts; which old controls are still missing
rn/src/app/_layout.tsx, index.tsx, old.tsx               pages
rn/src/bridge/{shell,voice,home}.ts                      typed wrappers
rn/src/design/{tokens,motion,theme}.ts                   tokens, springs, theme from Kotlin
rn/src/orb/{dynamics.ts,OrbLayer.tsx}                    the orb
rn/src/ui/{Hero,Press,T,Dock,Drawer,Snack,NoteCard,Waveform,VoiceCard}.tsx
rn/src/nav.ts                                            which pages are ported
app/src/main/java/app/talkto/rn/{ReactRuntime,Vms,ComposePart,ShellModule,VoiceModule,HomeModule,OldPagesView}.kt
app/src/androidTest/java/app/talkto/upgrade/UpgradeTest.kt
app/src/debug/java/app/talkto/gallery/TestDeps.kt
app/src/androidTest/java/app/talkto/rn/{RnRule,HomeRnTest,LaunchRnTest,WithoutReactTest}.kt
scripts/rn/{measure,build,upgrade}.ps1
```

---

### Task 0: Branch and safety copies

- [ ] **Step 1:** `git status` must be clean. Then:

```powershell
git switch -c rn/phase-1
New-Item -ItemType Directory -Force rn-baseline | Out-Null
Copy-Item app\build\outputs\apk\release\app-release.apk rn-baseline\talkto-1.1.4-release.apk
```

- [ ] **Step 2:** add to `.gitignore`:

```
# React Native
node_modules/
rn/.expo/
rn/dist/
rn-baseline/
```

- [ ] **Step 3:** check that the copy is really 1.1.4 and signed with the real key, not the debug key. Write the certificate digest into `PROGRESS.md` (the digest is public, the key is not):

```powershell
& D:\dev\android-sdk\build-tools\36.0.0\aapt2.exe dump badging rn-baseline\talkto-1.1.4-release.apk | Select-String "^package"
& D:\dev\android-sdk\build-tools\36.0.0\apksigner.bat verify --print-certs rn-baseline\talkto-1.1.4-release.apk | Select-String "SHA-256"
```

Expected: `versionCode='19' versionName='1.1.4'`. If it is another version, build it: `.\gradlew.bat :app:assembleRelease` on commit `8c7afe0`.

- [ ] **Step 4:** install two parts of the SDK: CMake (React Native compiles a little C++) and the platform Expo's libraries compile against (the app itself stays on 37.2):

```powershell
pwsh scripts\setup-android-sdk.ps1 -Packages 'cmake/3.31.6,platforms/android-37.0'
```

- [ ] **Step 5:** write down every control the old pages have, before anything changes. `rn/scripts/tags.mjs`:

`rn/scripts/tags.mjs`

```js
// Which controls of the old pages have no place in the new ones yet. Every control of 1.1.4 that a test or a person can touch has a test tag.
// node rn/scripts/tags.mjs --take        once, in phase 1: writes docs/rn/tags-1.1.4.json from the Kotlin files
// node rn/scripts/tags.mjs ui/tasks      after a page is ported: lists the old tags of that folder or file that no file in rn/src (or a native view in rn/) uses
import { readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
const root = fileURLToPath(new URL('../../', import.meta.url)), list = root + 'docs/rn/tags-1.1.4.json', base = root + 'app/src/main/java/app/talkto/';
const files = (dir, ext) => readdirSync(dir, { recursive: true, withFileTypes: true }).filter((f) => f.isFile() && ext.test(f.name)).map((f) => (f.parentPath + '/' + f.name).replaceAll('\\', '/'));
if (process.argv[2] === '--take') {
  const all = {};
  for (const f of files(base, /\.kt$/)) {
    const tags = new Set();
    // every "word-word" of a file that sets test tags: they are often handed on to a helper ("format-bold", "drawer-notes")
    const kt = readFileSync(f, 'utf8'); if (kt.includes('testTag')) for (const line of kt.split('\n')) if (!/key = "|label = "|\$\{?[a-z.]+\}?-asr/.test(line) || line.includes('testTag')) for (const [, s] of line.matchAll(/"((?!act-|tpl-)[a-z][a-z0-9]{2,}(?:-[a-z0-9$][^"\s]*)+)"/g)) tags.add(s.replace(/\$.*$/, '*'));
    if (tags.size) all[f.slice(base.replaceAll('\\', '/').length)] = [...tags].sort();
  }
  writeFileSync(list, JSON.stringify(all, null, 1) + '\n'); console.log(`${Object.keys(all).length} files, ${new Set(Object.values(all).flat()).size} tags`);
} else {
  const old = JSON.parse(readFileSync(list, 'utf8')), code = [...files(root + 'rn/src', /\.tsx?$/), ...files(base + 'rn', /\.kt$/)].map((f) => readFileSync(f, 'utf8')).join('\n');
  const want = Object.entries(old).filter(([f]) => f.startsWith(process.argv[2] ?? '')); if (!want.length) { console.error('no old file starts with ' + process.argv[2]); process.exit(2); }
  const missing = want.flatMap(([f, tags]) => tags.filter((t) => !code.includes(t.endsWith('*') ? t.slice(0, -1) : t)).map((t) => `${f}  ${t}`));
  console.log(missing.length ? missing.join('\n') + `\n${missing.length} of ${want.flatMap(([, t]) => t).length} missing` : `all ${want.flatMap(([, t]) => t).length} there`); process.exit(missing.length ? 1 : 0);
}
```

Run `node rn/scripts/tags.mjs --take`. Expected: about 520 tags from 37 files, in `docs/rn/tags-1.1.4.json`. From now on `node rn/scripts/tags.mjs ui/tasks` says what the new Tasks page still lacks. A page is ported when its line says "all ... there", or when every missing one is explained in `PROGRESS.md`.

- [ ] **Step 6:** commit: "Start of the React Native work: safety copies, and a list of every control of 1.1.4".

### Task 1: Measure the old app

The numbers of 1.1.4 are the bar for all three phases. They must come from the same script and the same phone.

**Files:** Create `scripts/rn/measure.ps1`. A separate worktree gets a measuring patch; the app itself is not changed.

- [ ] **Step 1:** create `scripts/rn/measure.ps1`:

`scripts/rn/measure.ps1`

```powershell
# Measures start, memory and scrolling of an installed talkto build, the same way for the old and the new app.
# pwsh scripts\rn\measure.ps1 -Serial <id> -Pkg app.talkto.debug -Label 1.1.4 [-Starts 10] [-Swipes 6]
# Appends one JSON line to docs\rn\measurements.jsonl. The build must not be debuggable, or the numbers mean nothing: 1.1.4 with -Pperf -PminifyDebug, the new app from build.ps1 -Perf.
param([string]$Serial = '', [string]$Pkg = 'app.talkto.debug', [Parameter(Mandatory)][string]$Label, [int]$Starts = 10, [int]$Swipes = 6)
$ErrorActionPreference = 'Stop'
$adb = @('D:\dev\android-sdk\platform-tools\adb.exe', 'adb') | Where-Object { Get-Command $_ -ErrorAction SilentlyContinue } | Select-Object -First 1
$to = if ($Serial) { @('-s', $Serial) } else { @() }
function Sh([string]$c) { & $adb @to shell $c }
function Mid($a) { $s = @($a | Sort-Object); $s[[int][math]::Floor(($s.Count - 1) / 2)] }

$flags = (Sh "dumpsys package $Pkg | grep pkgFlags") -join ' '
if ($flags -match 'DEBUGGABLE') { Write-Warning 'This build is debuggable: do not compare its numbers with anything.' }
Sh 'input keyevent KEYCODE_WAKEUP' | Out-Null

# 1. cold start: Android's first frame, and the moment the app says its list is on screen (reportFullyDrawn)
$first = @(); $full = @()
for ($i = 0; $i -lt $Starts; $i++) {
    Sh "am force-stop $Pkg" | Out-Null; & $adb @to logcat -c; Start-Sleep -Milliseconds 700
    $r = (Sh "am start -W -n $Pkg/app.talkto.MainActivity") -join "`n"
    if ($r -match 'TotalTime: (\d+)') { $first += [int]$Matches[1] }
    for ($t = 0; $t -lt 25; $t++) {
        $l = (& $adb @to logcat -d -s ActivityTaskManager:I) -join "`n"
        if ($l -match "Fully drawn $([regex]::Escape($Pkg))/\S+ \+(?:(\d+)s)?(\d+)ms") { $full += [int]("0" + $Matches[1]) * 1000 + [int]$Matches[2]; break }
        Start-Sleep -Milliseconds 200
    }
}
function Assert-Alive { if (-not (Sh "pidof $Pkg")) { throw "$Pkg is not running any more. Read: adb logcat -d -s AndroidRuntime:E" } }
if ($full.Count -lt $Starts) { Write-Warning "only $($full.Count) of $Starts starts reported a list on screen" }
# 2. memory after ten quiet seconds on Home
Start-Sleep 10; Assert-Alive
$mem = (Sh "dumpsys meminfo $Pkg") -join "`n"
$pss = if ($mem -match 'TOTAL PSS:\s+(\d+)') { [int]($Matches[1] / 1024) } else { 0 }
# 3. scrolling Home, up and down
$size = (Sh 'wm size') -join ' '; $null = $size -match '(\d+)x(\d+)\s*$'; $x = [int]($Matches[1] / 2); $h = [int]$Matches[2]
Sh "dumpsys gfxinfo $Pkg reset" | Out-Null
for ($i = 0; $i -lt $Swipes; $i++) { Sh "input swipe $x $([int]($h*.7)) $x $([int]($h*.25)) 180" | Out-Null; Start-Sleep -Milliseconds 350 }
for ($i = 0; $i -lt $Swipes; $i++) { Sh "input swipe $x $([int]($h*.3)) $x $([int]($h*.75)) 180" | Out-Null; Start-Sleep -Milliseconds 350 }
Assert-Alive
$g = (Sh "dumpsys gfxinfo $Pkg") -join "`n"
$frames = if ($g -match 'Total frames rendered: (\d+)') { [int]$Matches[1] } else { 0 }
$late = if ($g -match 'Janky frames: \d+ \(([\d.]+)%\)') { [double]$Matches[1] } else { -1 }
$in8 = 0; $all = 0; if ($g -match '(?m)^HISTOGRAM: (.+)$') { foreach ($p in $Matches[1].Trim() -split '\s+') { $ms, $n = $p -split 'ms='; $all += [int]$n; if ([int]$ms -le 8) { $in8 += [int]$n } } }
$p = @{}; foreach ($q in 50, 90, 95, 99) { if ($g -match "$($q)th percentile: (\d+)ms") { $p["p$q"] = [int]$Matches[1] } }

$out = [ordered]@{ label = $Label; at = (Get-Date -Format s); device = ((Sh 'getprop ro.product.model') -join '').Trim(); android = ((Sh 'getprop ro.build.version.release') -join '').Trim(); pkg = $Pkg
    first_frame_ms = (Mid $first); full_ms = $(if ($full) { Mid $full } else { $null }); starts = $first; fulls = $full; pss_mb = $pss; frames = $frames; late_pct = $late; within_8ms_pct = $(if ($all) { [math]::Round(100 * $in8 / $all, 1) } else { $null }); ms = $p }
$json = $out | ConvertTo-Json -Compress; $json
$dir = Join-Path $PSScriptRoot '..\..\docs\rn'; New-Item -ItemType Directory -Force $dir | Out-Null; Add-Content (Join-Path $dir 'measurements.jsonl') $json -Encoding utf8
```

- [ ] **Step 2:** make a measuring copy of 1.1.4. It only gains one line that tells Android when the list is on screen, and three log marks:

```powershell
git worktree add ..\talkto-base 8c7afe0
Copy-Item local.properties, keystore.properties ..\talkto-base\
foreach ($m in 'app','core\speech') { Copy-Item $m\src\main\jniLibs ..\talkto-base\$m\src\main\ -Recurse }
```

In `..\talkto-base\app\src\main\java\app\talkto\ui\home\HomeScreen.kt`, first line of the body of `HomeScreen` after `state` is read:

```kotlin
androidx.activity.compose.ReportDrawnWhen { state.loaded }
```

In `..\talkto-base\app\src\main\java\app\talkto\voice\VoiceController.kt` add `private fun mark(what: String) { android.util.Log.i("TalktoTime", "$what ${android.os.SystemClock.uptimeMillis()}") }` and call `mark("recording")` right after `_state.value = VoiceState.Recording(0)`, `mark("words")` where `_live.update { it.copy(partial = text) }` runs. In `..\talkto-base\core\designsystem\...\ToneSentences.kt`, in `ToneSentences`, log `drawn` once when the text first is not empty.

- [ ] **Step 3:** build it as people get it (not debuggable, minified) and keep the APK. For 1.1.4 its own switches do that; the React Native app needs `build.ps1 -Perf` instead, because a debug build of React Native keeps its developer parts whatever the switches say (trap 30):

```powershell
cd ..\talkto-base; .\gradlew.bat :app:assembleDebug -Pperf -PminifyDebug; cd ..\talkto
Copy-Item ..\talkto-base\app\build\outputs\apk\debug\app-debug.apk rn-baseline\talkto-1.1.4-perf.apk
```

- [ ] **Step 4:** fill the app with the same notes for every measurement. The debug id must hold 120 notes. On the emulator use `seed` from Task 2 four times; on a phone use the notes already there and write down how many (`HomeRnTest` prints it).
- [ ] **Step 5:** measure on the Redmi K50i when it is connected (`adb devices`; ask the user to connect it, it is their phone), and on the emulator in any case:

```powershell
adb -s <serial> install -r rn-baseline\talkto-1.1.4-perf.apk
pwsh scripts\rn\measure.ps1 -Serial <serial> -Label 1.1.4
```

- [ ] **Step 6:** time to the first words, five times, on a phone with a downloaded model: `adb logcat -c`, tap the orb, say one sentence, then `adb logcat -d -s TalktoTime`. Note `words - recording` and `drawn - words`. Also time the tile: `adb shell cmd statusbar click-tile app.talkto.debug/app.talkto.tile.VoiceTileService` after `am force-stop`, from the command to `recording`.
- [ ] **Step 7:** write the table in `PROGRESS.md` ("Baseline"): device, cold start to first frame, to list on screen, memory on Home, frames within 8 ms, late frames, tap to recording, recording to first words, words to screen. A number you could not take is "not measured", with the reason.
- [ ] **Step 8:** commit the script, `docs/rn/measurements.jsonl` and `PROGRESS.md`: "Numbers of 1.1.4, and the script that takes them".

### Task 2: The upgrade test

**Files:** Create `app/src/androidTest/java/app/talkto/upgrade/UpgradeTest.kt`, `scripts/rn/upgrade.ps1`.

**Interfaces:** Produces the three test methods `seed`, `remember`, `compare` that the end of every phase uses.

- [ ] **Step 1:** create `UpgradeTest.kt`. It uses only classes that are the same in both versions:

`app/src/androidTest/java/app/talkto/upgrade/UpgradeTest.kt`

```kotlin
package app.talkto.upgrade

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.data.BackupRepository
import app.talkto.data.DictationRepository
import app.talkto.data.MeetingRepository
import app.talkto.data.NoteRepository
import app.talkto.data.TalktoDatabase
import app.talkto.data.TaskRepository
import app.talkto.model.DictationRecord
import app.talkto.model.FileStore
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingLine
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingSummary
import app.talkto.model.Note
import app.talkto.model.NoteItem
import app.talkto.model.NoteKind
import app.talkto.model.Reminder
import app.talkto.model.RichHtml
import app.talkto.model.SummaryItem
import app.talkto.model.SummarySentence
import app.talkto.model.Task
import app.talkto.model.Wav
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.time.Instant

/**
 * Proves that a new build keeps what an old one stored. The same file is compiled into both. Order: old app `seed` (emulator only, it writes) and `remember`,
 * install the new app over it, new app `compare`. `remember` and `compare` only read, so they may run on a phone with real test data.
 */
@RunWith(AndroidJUnit4::class)
class UpgradeTest {
    private val c: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db by lazy { TalktoDatabase.open(c) }
    private val files = FileStore(c.filesDir)
    private val out = File(c.getExternalFilesDir(null), "upgrade").apply { mkdirs() }
    private val notes by lazy { NoteRepository(db) }
    private val dictations by lazy { DictationRepository(db) }
    private val tasks by lazy { TaskRepository(db) }
    private val meetings by lazy { MeetingRepository(db) }

    /** Everything in the database as the app's own export writes it, with a fixed clock so two runs can be compared. */
    private fun rows() = runBlocking { BackupRepository(db, notes, dictations, tasks, meetings).export("upgrade", Instant.EPOCH) }

    private fun sha(f: File): String { val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }; return d.digest().joinToString("") { "%02x".format(it) } }

    /** Recordings, pictures, meetings and models by path, size and hash. Files the app makes again by itself are left out. */
    private fun tree(): List<String> = listOf("audio", "images", "meetings", "models").flatMap { top -> File(c.filesDir, top).walkTopDown().filter { it.isFile }.map { "${it.relativeTo(c.filesDir).invariantSeparatorsPath} ${it.length()} ${sha(it)}" } }.sorted()

    private fun settings(): List<String> = listOf("settings", "speech", "launch", "litert", "llama").flatMap { p -> c.getSharedPreferences(p, Context.MODE_PRIVATE).all.map { (k, v) -> "$p/$k=${if (v is Set<*>) v.map { it.toString() }.sorted() else v}" } }.sorted()

    @Test fun seed() = runBlocking {
        val sound = Wav.toWavBytes(ByteArray(Wav.BYTES_PER_SECOND * 2) { (it % 251).toByte() })
        repeat(30) { i ->
            val audio = files.voiceNoteAudioPath("take $i").also { files.file(it).writeBytes(sound) }
            val dictation = dictations.insert(DictationRecord(0, Instant.ofEpochSecond(1_790_000_000L + i), 2000, "raw $i", "আজ আমরা কথা বলি $i", listOf("Happy"), "kitten-asr-small-enhanced", files.dictationAudioPath().also { files.file(it).writeBytes(sound) }, 900, "ok", null, "[Happy]আজ আমরা[/Happy] কথা বলি $i", "bubble"))
            notes.upsert(Note.blank().copy(title = "Note $i", body = "First line $i\nক্ষমতা ও বিজ্ঞান", bodyHtml = "<p>First <b>line</b> <span style=\"color: rgba(199, 75, 71, 1.0);\">$i</span></p>" + RichHtml.ofPlain("ক্ষমতা ও বিজ্ঞান"), enrichText = "[Happy]First line $i[/Happy] ক্ষমতা ও বিজ্ঞান", tone = "Happy",
                pinned = i % 7 == 0, archived = i % 11 == 1, labels = listOf("work", "ব্যক্তিগত").take(i % 3), color = if (i % 4 == 0) "Red" else "Default", audioPath = audio, sourceDictationId = dictation, model = "kitten-asr-small-enhanced", language = "bn"))
        }
        notes.upsert(Note.blank(NoteKind.List).copy(title = "Shopping", items = listOf(NoteItem(0, "milk", false), NoteItem(0, "ডিম", true))))
        notes.trash(notes.upsert(Note.blank().copy(title = "Thrown away")).id)
        dictations.addWord("kitten asr", "Kitten-ASR")
        val parent = tasks.upsert(Task(title = "Call the clinic", dueAt = 1_900_000_000_000, dueHasTime = true, remindAt = 1_900_000_000_000, repeat = "every 2 weeks", priority = 3, labels = listOf("health"), reminders = listOf(Reminder(offsetMin = 30))))
        tasks.upsert(Task(title = "Find the number", parentId = parent.id))
        val sheet = files.file("meetings/upgrade-seed.wav").also { it.parentFile!!.mkdirs(); it.writeBytes(sound) }
        meetings.create(Meeting(uid = "upgrade-seed", title = "Weekly", createdAt = 1_790_000_000_000, durationMs = 2000, audioPath = "meetings/${sheet.name}", status = MeetingStatus.Ready, step = MeetingStep.Done,
            lines = listOf(MeetingLine(1, 0, 1000, 0, "We ship on Friday", "en"), MeetingLine(2, 1000, 2000, 1, "ঠিক আছে", "bn")), names = mapOf(0 to "Sam"), notes = "my notes",
            summary = MeetingSummary(listOf(SummarySentence("They ship on Friday.", listOf(1))), listOf(SummaryItem(LineKind.Decision, "Ship on Friday", listOf(1))), "Weekly", "gemma", "en")))
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("onboarded", true).putString("app_theme", "plum").putString("accent", "rose").putInt("all_day_minute", 480).putString("orb_style", "halo").commit()
        assertTrue(rows().length > 10_000)
    }

    @Test fun remember() {
        File(out, "rows.json").writeText(rows()); File(out, "files.txt").writeText(tree().joinToString("\n")); File(out, "settings.txt").writeText(settings().joinToString("\n"))
        File(out, "version.txt").writeText(c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode.toString())
    }

    @Test fun compare() {
        val now = c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode
        assertTrue("the new build must be newer than ${File(out, "version.txt").readText()}", now > File(out, "version.txt").readText().toLong())
        assertEquals("rows", File(out, "rows.json").readText(), rows())
        assertEquals("files", emptyList<String>(), File(out, "files.txt").readLines().filter { it.isNotBlank() } - tree().toSet())
        assertEquals("settings", emptyList<String>(), File(out, "settings.txt").readLines().filter { it.isNotBlank() } - settings().toSet())
    }
}
```

- [ ] **Step 2:** copy it into `..\talkto-base` at the same path and build both packages there: `.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest`. Keep them as `rn-baseline\talkto-1.1.4-debug.apk` and `rn-baseline\talkto-1.1.4-debug-test.apk`.
- [ ] **Step 3:** create `scripts/rn/upgrade.ps1`:

`scripts/rn/upgrade.ps1`

```powershell
# Old app, its data, new app over it, compare. Never uninstalls. Emulator by default; on a phone only remember and compare, never seed.
# pwsh scripts\rn\upgrade.ps1 [-Serial emulator-5554] [-Only seed|remember|install|compare]
param([string]$Serial = 'emulator-5554', [ValidateSet('', 'seed', 'remember', 'install', 'compare')][string]$Only = '')
$ErrorActionPreference = 'Stop'
$root = Join-Path $PSScriptRoot '..\..'; $old = Join-Path $root 'rn-baseline'; $new = Join-Path $root 'app\build\outputs\apk'
$adb = 'D:\dev\android-sdk\platform-tools\adb.exe'; $phone = $Serial -notmatch '^emulator'
if ($phone -and $Only -in '', 'seed') { throw 'A phone holds real test data: run -Only remember, -Only install and -Only compare there.' }
function Adb { & $adb -s $Serial @args; if ($LASTEXITCODE) { throw "adb $args" } }
function Test-One([string]$name) {
    $r = (Adb shell am instrument -w -e class "app.talkto.upgrade.UpgradeTest#$name" app.talkto.debug.test/androidx.test.runner.AndroidJUnitRunner) -join "`n"
    if ($r -notmatch 'OK \(1 test\)') { Write-Host $r; throw "$name failed" }
    Write-Host "$name ok"
}
$steps = if ($Only) { @($Only) } else { 'seed', 'remember', 'install', 'compare' }
foreach ($s in $steps) {
    if ($s -eq 'seed') { Adb install -r "$old\talkto-1.1.4-debug.apk"; Adb install -r "$old\talkto-1.1.4-debug-test.apk"; Test-One seed }
    if ($s -eq 'remember') { if ($phone) { Adb install -r "$old\talkto-1.1.4-debug-test.apk" }; Test-One remember }
    if ($s -eq 'install') { Adb install -r "$new\debug\app-debug.apk"; Adb install -r "$new\androidTest\debug\app-debug-androidTest.apk" }
    if ($s -eq 'compare') { Test-One compare }
}
```

- [ ] **Step 4:** prove that the test can fail. On the emulator run `-Only seed`, then change one byte: `adb shell run-as app.talkto.debug sh -c 'echo x >> files/audio/...'` (any file), then `compare` with the same APK. Expected: it fails and names the file. Then clear only `app.talkto.debug` on the emulator.
- [ ] **Step 5: the way back.** In `..\talkto-base` set `versionCode = 90`, build `:app:assembleDebug`, keep it as `rn-baseline\talkto-1.1.4-back-debug.apk`, then put 19 back. It is used once, in Task 14: installed over the new build on the emulator, the old app must open with all its notes (`compare` with it must pass). This is what the user gets if they do not like the new app.
- [ ] **Step 6:** commit: "A test that an update keeps every note, file and setting".

### Task 3: The older build tools, with nothing else changed

React Native's and Expo's Gradle plugins are compiled with Kotlin 2.2, which cannot read Gradle 9.9's Kotlin 2.4. Expo's compiler plugin exists only up to Kotlin 2.4.20. So the tools go down first, alone, so that a problem here cannot be mistaken for a React Native problem.

**Files:** Modify `gradle/wrapper/gradle-wrapper.properties`, `gradle/libs.versions.toml`, `gradle.properties`, `build.gradle.kts`, `app/build.gradle.kts`, `core/data/build.gradle.kts`, `core/designsystem/build.gradle.kts`, `core/speech/build.gradle.kts`, `tools/fakecall/build.gradle.kts`.

- [ ] **Step 1:** wrapper: `gradle-9.6.1-bin.zip`. No newer: 9.7 embeds Kotlin 2.4. No older: AGP 9.5 needs 9.6.
- [ ] **Step 2:** `libs.versions.toml`: `kotlin = "2.4.20"`, and under `[plugins]` add `kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }`.
- [ ] **Step 3:** `gradle.properties`: add

```properties
# React Native's libraries bring their own Kotlin plugin and use the old Android DSL.
android.builtInKotlin=false
android.newDsl=false
```

- [ ] **Step 4:** add `alias(libs.plugins.kotlin.android)` right after the Android plugin in the five Android modules, and `alias(libs.plugins.kotlin.android) apply false` in the root file.
- [ ] **Step 5: check.** All must pass with the same counts as before this task (684 JVM tests; run them once on `main` first if in doubt):

```powershell
.\gradlew.bat :core:model:test :core:designsystem:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
git diff --stat main -- core/data/schemas   # must print nothing
```

- [ ] **Step 6:** install on the emulator, open the app, open a note, Settings and Tasks. Then commit: "Build tools that React Native 0.88 can live with (Gradle 9.6.1, Kotlin 2.4.20)".

### Task 4: Expo in the build, unused

**Files:** Create the root `package.json` and `pnpm-workspace.yaml`, `rn/package.json`, `rn/app.json`, `rn/tsconfig.json`, `rn/babel.config.js`, `rn/metro.config.js`, `rn/src/global.css`, `rn/src/css.d.ts`, `scripts/rn/build.ps1`. Modify the Gradle files.

- [ ] **Step 1:** root `package.json` and `pnpm-workspace.yaml`. They must be at the repo root: Expo's Gradle plugin looks for `expo` from the Gradle root before any setting can tell it otherwise.

`package.json`

```json
{ "name": "talkto", "private": true, "packageManager": "pnpm@12.30.1" }
```

`pnpm-workspace.yaml`

```yaml
packages:
  - rn
nodeLinker: hoisted
allowBuilds:
  '@parcel/watcher': false
```

- [ ] **Step 2:** `rn/package.json`:

`rn/package.json`

```json
{
  "name": "talkto-rn",
  "version": "1.0.0",
  "private": true,
  "main": "expo-router/entry",
  "scripts": {
    "start": "expo start",
    "tsc": "tsc --noEmit",
    "test": "jest"
  },
  "dependencies": {
    "@expo/ui": "~58.2.1",
    "@lodev09/react-native-true-sheet": "^4.1.0",
    "@shopify/flash-list": "~2.3.2",
    "expo": "~58.1.5",
    "expo-constants": "~58.0.0",
    "expo-font": "~58.0.12",
    "expo-haptics": "~58.0.8",
    "expo-linking": "~58.0.0",
    "expo-router": "~58.1.2",
    "expo-status-bar": "~58.0.6",
    "heroui-native": "^1.1.2",
    "react": "19.3.0",
    "react-native": "0.88.2",
    "react-native-gesture-handler": "~3.3.0",
    "react-native-keyboard-controller": "1.22.7",
    "react-native-reanimated": "4.7.1",
    "react-native-safe-area-context": "~5.11.1",
    "react-native-screens": "~4.31.0",
    "react-native-skia": "3.15.1",
    "react-native-svg": "15.16.0",
    "react-native-worklets": "0.13.3",
    "tailwind-merge": "^3.4.0",
    "tailwind-variants": "^4.0.2",
    "tailwindcss": "^4.3.5",
    "uniwind": "^1.14.1"
  },
  "devDependencies": {
    "@react-native/jest-preset": "0.88.2",
    "@types/jest": "^30.0.0",
    "@types/react": "~19.3.0",
    "jest": "^30.0.0",
    "jest-expo": "~58.0.18",
    "typescript": "~6.0.3"
  }
}
```

`expo-dev-client` is left out on purpose: its launcher screen takes the place of `MainActivity` in debug builds and swallows the tile, share, shortcut and reminder intents that this phase has to test. A debug build with Metro gives the same fast refresh. `expo-blur` is left out because it pulls a library from JitPack for an effect HeroUI uses only on iOS.

- [ ] **Step 3:** the other config files:

`rn/app.json`

```json
{ "expo": { "name": "talkto", "slug": "talkto", "scheme": "talkto", "version": "1.2.0", "platforms": ["android"], "userInterfaceStyle": "automatic", "android": { "package": "app.talkto" }, "plugins": [["expo-router", { "root": "src/app" }]], "experiments": { "typedRoutes": true } } }
```

`rn/tsconfig.json`

```json
{
  "extends": "expo/tsconfig.base",
  "compilerOptions": {
    "strict": true,
    "paths": {
      "@/*": [
        "./src/*"
      ]
    },
    "types": [
      "jest"
    ]
  },
  "include": [
    "**/*.ts",
    "**/*.tsx",
    ".expo/types/**/*.ts",
    "expo-env.d.ts"
  ]
}
```

`rn/babel.config.js`

```js
module.exports = (api) => { api.cache(true); return { presets: ['babel-preset-expo'] }; };
```

`rn/metro.config.js`

```js
const { getDefaultConfig } = require('expo/metro-config');
const { withUniwindConfig } = require('uniwind/metro');
module.exports = withUniwindConfig(getDefaultConfig(__dirname), { cssEntryFile: './src/global.css', dtsFile: './src/uniwind.d.ts' });
```

`rn/src/global.css`

```css
@import 'tailwindcss';
@import 'uniwind';
@import 'heroui-native/styles';
@source '../node_modules/heroui-native/lib';
```

`rn/src/css.d.ts`

```ts
declare module '*.css';
```

- [ ] **Step 4:** `pnpm install` in the repo root. Expected: exit 0, `node_modules` at the root (not in `rn/`).
- [ ] **Step 5:** `settings.gradle.kts`, whole file:

`settings.gradle.kts`

```kotlin
pluginManagement {
    // React Native's and Expo's Gradle plugins come from node_modules, so their versions follow rn/package.json.
    fun npm(pkg: String, from: String) = File(providers.exec {
        workingDir(rootDir)
        commandLine("node", "--print", "require.resolve('$pkg/package.json', { paths: [require.resolve('$from/package.json')] })")
    }.standardOutput.asText.get().trim()).parentFile
    includeBuild(npm("@react-native/gradle-plugin", "react-native").absolutePath)   // String on purpose: a File picks Settings.includeBuild, which registers no plugins
    includeBuild(npm("expo-modules-autolinking", "expo").resolve("android/expo-gradle-plugin").absolutePath)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("com.facebook.react.settings")
    id("expo-autolinking-settings")
}

dependencyResolutionManagement {
    // React Native's plugin adds repositories to every project, which FAIL_ON_PROJECT_REPOS refuses.
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories {
        google()
        mavenCentral()
    }
}

expoAutolinking { projectRoot = rootDir.resolve("rn") }
extensions.configure<com.facebook.react.ReactSettingsExtension> {
    autolinkLibrariesFromCommand(expoAutolinking.rnConfigCommand, rootDir.resolve("rn"), files("pnpm-lock.yaml"))
}
expoAutolinking.useExpoModules()
// One NDK for everything native that is built here: the one the speech engine uses.
expoAutolinking.useExpoVersionCatalog { version("ndkVersion", "27.3.13750724") }

rootProject.name = "talkto"
include(":app")
include(":core:data")
include(":core:designsystem")
include(":core:model")
include(":core:speech")
include(":tools:fakecall")
includeBuild(expoAutolinking.reactNativeGradlePlugin)
```

- [ ] **Step 6:** root `build.gradle.kts`, whole file:

`build.gradle.kts`

```kotlin
// Plugins are declared here (apply false) and applied per module; versions live in gradle/libs.versions.toml.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    id("com.facebook.react") apply false
    id("expo-root-project")
    id("com.facebook.react.rootproject") apply false
}

// Libraries look for React Native in ../node_modules (the usual android/ folder layout); here it is beside the Gradle root. Set before the next line,
// which evaluates every module at once.
extra["REACT_NATIVE_NODE_MODULES_DIR"] = rootDir.resolve("node_modules/react-native").absolutePath
extra["reactNativeAndroidRoot"] = rootDir.resolve("node_modules/react-native")   // the same, for react-native-keyboard-controller
apply(plugin = "com.facebook.react.rootproject")
```

- [ ] **Step 7:** `gradle.properties`: add

```properties
# React Native and Expo
newArchEnabled=true
# Both names on purpose: without the second, React Native's root plugin fails on nested modules (:core:data inherits it from :core and cannot set it).
react.newArchEnabled=true
hermesEnabled=true
edgeToEdgeEnabled=true
react.includeJitpackRepository=false
# Both: the phone and the emulator. The release build filters to arm64 as before.
reactNativeArchitectures=arm64-v8a,x86_64
android.minSdkVersion=29
android.compileSdkVersion=37
android.buildToolsVersion=36.0.0
expo.useLegacyPackaging=false

# The CMake that Android picks by itself brings a Ninja that cannot make long folders on Windows.
android.cmakeVersion=3.31.6
```

and change these lines that are there already (the configuration cache was only tried switched off; three workers are what 16 GB can take):

```properties
org.gradle.configuration-cache=false
org.gradle.workers.max=3
```

- [ ] **Step 8:** `app/build.gradle.kts`. Four changes:

1. `plugins { }`: add `id("com.facebook.react")` as the last line.
2. `android { }`: under `namespace` add `ndkVersion = "27.3.13750724"`; in `defaultConfig` add `buildConfigField("String", "REACT_NATIVE_RELEASE_LEVEL", "\"stable\"")`; under it `buildConfigField("boolean", "METRO", project.hasProperty("metro").toString())`; in `buildFeatures` add `buildConfig = true`; in `release { }` after the `emulatorAbis` line:

```kotlin
// -Pperf: the build people get, but as the test app, so it can be measured on a phone without touching the real one.
if (project.hasProperty("perf")) { applicationIdSuffix = ".debug"; signingConfig = signingConfigs.getByName("debug") }
```

3. Between the `android { }` block and the comment "Hilt 2.61 bundles":

```kotlin
extra["REACT_NATIVE_NODE_MODULES_DIR"] = rootProject.extra["REACT_NATIVE_NODE_MODULES_DIR"]

// JavaScript: bundled by the Expo CLI from rn/ into every APK.
val rnDir = rootDir.resolve("rn")
fun node(script: String) = providers.exec { workingDir(rnDir); commandLine("node", "--print", script) }.standardOutput.asText.get().trim()
fun npm(pkg: String, from: String) = File(node("require.resolve('$pkg/package.json', { paths: [require.resolve('$from/package.json')] })")).parentFile
react {
    root = rnDir
    entryFile = File(providers.exec { workingDir(rnDir); commandLine("node", "-e", "require('expo/scripts/resolveAppEntry')", rnDir.absolutePath, "android", "absolute") }.standardOutput.asText.get().trim())
    reactNativeDir = File(node("require.resolve('react-native/package.json')")).parentFile
    codegenDir = npm("@react-native/codegen", "react-native")
    hermesCommand = npm("hermes-compiler", "react-native").absolutePath + "/hermesc/%OS-BIN%/hermesc"
    cliFile = File(node("require.resolve('@expo/cli', { paths: [require.resolve('expo/package.json')] })"))
    debuggableVariants = emptyList()   // every build carries its JavaScript, a -Metro build too
    bundleCommand = "export:embed"
    enableBundleCompression = false
    autolinkLibrariesWithApp()
}
```

4. `dependencies { }`: add

```kotlin
implementation("com.facebook.react:react-android")
implementation("com.facebook.react:hermes-android")
implementation("androidx.appcompat:appcompat:1.7.1")   // ReactActivity is an AppCompat activity
```

- [ ] **Step 9:** create `scripts/rn/build.ps1`, the only way to build from now on:

`scripts/rn/build.ps1`

```powershell
# Builds talkto. The JavaScript is bundled alone first: beside the Kotlin compiler the bundler runs out of memory on this PC and dies with 0xC0000005.
# pwsh scripts\rn\build.ps1 [-Release] [-Perf] [-Emulator] [-Metro]
#   (none)     the test app app.talkto.debug
#   -Perf      the release build as app.talkto.debug, signed with the debug key: the only build whose speed and memory may be measured
#   -Release   the real app
#   -Emulator  with -Perf or -Release: for the x86_64 emulator instead of a phone
#   -Metro     a test app that takes its pages from "pnpm --dir rn start" (fast refresh)
param([switch]$Release, [switch]$Perf, [switch]$Emulator, [switch]$Metro)
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..\..')
node rn/scripts/strings.mjs; if ($LASTEXITCODE) { exit 1 }
$kind = if ($Release -or $Perf) { 'Release' } else { 'Debug' }
$more = @(); if ($Emulator) { $more += '-PemulatorAbis' }; if ($Perf) { $more += '-Pperf' }; if ($Metro) { $more += '-Pmetro' }
# Hilt's last step always starts fresh: after a change between a normal and a -Perf build it fails on its own leftovers ("Attempt to recreate a file").
foreach ($task in @(":app:createBundle${kind}JsAndAssets"), @(":app:hiltJavaCompile$kind", '--rerun', ":app:assemble$kind")) {
    & .\gradlew.bat @task @more --console=plain
    if ($LASTEXITCODE) { Write-Host "$task failed"; exit 1 }
}
Get-ChildItem "app\build\outputs\apk\$($kind.ToLower())\*.apk" | ForEach-Object { '{0}  {1:n1} MB' -f $_.FullName, ($_.Length / 1MB) }
```

- [ ] **Step 10:** give the bundler something to bundle: `rn/src/app/_layout.tsx` with `export { Slot as default } from 'expo-router';` and `rn/src/app/index.tsx` with an empty `View`.
- [ ] **Step 11: check.** `pwsh scripts\rn\build.ps1` ends with `BUILD SUCCESSFUL`. Install it: the app must look and behave exactly as before, because `MainActivity` is still the Compose one. Then `pwsh scripts\rn\build.ps1 -Perf -Emulator`, the minified build: only there Android checks that all libraries fit together (trap 28). Do not wait for the end of the phase with it.
- [ ] **Step 12: check the manifest.** Expo's plugins may change permissions. Compare the merged manifest with the one of Task 3:

```powershell
& D:\dev\android-sdk\build-tools\36.0.0\aapt2.exe dump permissions app\build\outputs\apk\debug\app-debug.apk
```

Expected new entries: none may stay. The trial found three: `READ_EXTERNAL_STORAGE` and `WRITE_EXTERNAL_STORAGE` (from `expo-file-system`, which comes with `expo`) and `ACCESS_LOCAL_NETWORK` (from React Native's debug library). Remove them in the manifest with `<uses-permission android:name="..." tools:node="remove" />` (and `xmlns:tools`); `ACCESS_LOCAL_NETWORK` only in release, Metro may need it in debug. `FOREGROUND_SERVICE_DATA_SYNC` must still carry `maxSdkVersion='34'`. Anything else new is removed with `tools:node="remove"`.

- [ ] **Step 13:** commit: "Expo SDK 58 is part of the build".

### Task 5: The spike: speech through a React Native window

This is the go or no-go of the whole plan. **If this task cannot be made to pass, stop, write down why in `PROGRESS.md`, and tell the user. Do not start Task 6.**

**Files:** Create `ReactRuntime.kt`, `VoiceModule.kt`, `core/designsystem/.../OrbSource.kt`, `rn/src/bridge/voice.ts`. Modify `TalktoApp.kt`, `MainActivity.kt`, `AndroidManifest.xml`, `themes.xml`, `rn/src/app/index.tsx`.

**Interfaces:** Produces `ReactRuntime.ensure(app)`, `ReactRuntime.host(app)`, JavaScript module `TalktoVoice`.

- [ ] **Step 1:** `ReactRuntime.kt`. React Native loads with the first window and not before. The list `ours` names all bridge modules of this phase; put only `VoiceModule::class.java` there now. `ShellModule` joins in Task 6, `HomeModule` in Task 9, `EditorModule` in phase 2:

`app/src/main/java/app/talkto/rn/ReactRuntime.kt`

```kotlin
package app.talkto.rn

import android.app.Application
import app.talkto.BuildConfig
import app.talkto.design.R
import com.facebook.react.PackageList
import com.facebook.react.ReactHost
import com.facebook.react.ReactNativeApplicationEntryPoint.loadReactNative
import com.facebook.react.ReactPackage
import com.facebook.react.common.assets.ReactFontManager
import expo.modules.ApplicationLifecycleDispatcher
import expo.modules.ExpoModulesPackage
import expo.modules.ExpoReactHostFactory
import expo.modules.adapters.react.ModuleRegistryAdapter
import expo.modules.adapters.react.ReactModuleRegistryProvider
import expo.modules.kotlin.ExpoModulesHelper
import expo.modules.kotlin.ModulesProvider
import expo.modules.kotlin.modules.Module

/** React Native, loaded with the first window. The keyboard, the floating orb, the tile and the services run in this process too and never pay for it. */
object ReactRuntime {
    @Volatile var loaded = false
        private set

    fun ensure(application: Application) {
        if (loaded) return
        loaded = true
        loadReactNative(application)
        // the font files of core:designsystem, so none is shipped twice
        ReactFontManager.getInstance().run {
            addCustomFont(application, "Bricolage", R.font.bricolage_grotesque)
            addCustomFont(application, "Flex", R.font.roboto_flex)
            addCustomFont(application, "Mono", R.font.jetbrains_mono)
        }
        ApplicationLifecycleDispatcher.onApplicationCreate(application)
    }

    fun host(application: Application): ReactHost {
        ensure(application)
        val packages: List<ReactPackage> = PackageList(application).packages.map { if (it is ExpoModulesPackage) TalktoModulesPackage() else it }
        // without this a debug build looks five seconds for a development server at every start
        return ExpoReactHostFactory.getDefaultReactHost(application, packages, useDevSupport = BuildConfig.METRO)
    }
}

/** Expo's own modules plus the ones of this app. They live in :app, next to the controllers they talk to, so they are listed by hand. */
private object AppModules : ModulesProvider {
    private val linked = checkNotNull(ExpoModulesHelper.modulesProvider) { "Expo's module list was not generated" }
    private val ours = listOf(ShellModule::class.java, VoiceModule::class.java, HomeModule::class.java, EditorModule::class.java)
    override fun getModulesMap(): Map<Class<out Module>, String?> = linked.getModulesMap() + ours.associateWith { null }
    override fun getServices() = linked.getServices()
}

private class TalktoModulesPackage : ReactPackage by ModuleRegistryAdapter(ReactModuleRegistryProvider(ExpoModulesPackage.packageList, null), AppModules)
```

- [ ] **Step 2:** `TalktoApp.kt`: the class also implements `com.facebook.react.ReactApplication` and gets

```kotlin
override val reactHost: com.facebook.react.ReactHost by lazy { app.talkto.rn.ReactRuntime.host(this) }
```

Do **not** call `loadReactNative` or `ApplicationLifecycleDispatcher` in `onCreate`, although every guide says so: the keyboard and the floating orb would pay for it.

- [ ] **Step 3:** `MainActivity.kt`, whole file. The old `setContent { ... }` goes out of this file; what it did comes back in Task 8 as `OldPagesView` (until then the app has only the bare page, so nothing between here and Task 8 is given to anybody):

`app/src/main/java/app/talkto/MainActivity.kt`

```kotlin
package app.talkto

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import app.talkto.rn.ReactRuntime
import app.talkto.ui.settings.SettingsRepository
import com.facebook.react.ReactActivity
import com.facebook.react.ReactActivityDelegate
import com.facebook.react.defaults.DefaultReactActivityDelegate
import dagger.hilt.android.AndroidEntryPoint
import expo.modules.ReactActivityDelegateWrapper
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ReactActivity() {
    @Inject lateinit var settings: SettingsRepository

    override fun getMainComponentName() = "main"

    override fun createReactActivityDelegate(): ReactActivityDelegate =
        ReactActivityDelegateWrapper(this, true, object : DefaultReactActivityDelegate(this, mainComponentName, true) {})

    override fun onCreate(savedInstanceState: Bundle?) {
        ReactRuntime.ensure(application)   // the keyboard, the orb and the services never pay for React Native: it loads with the first window
        enableEdgeToEdge()
        super.onCreate(null)
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.foreground.value = true
        app.talkto.bubble.BubbleService.ensure(this, settings)
    }

    override fun onStop() { AppVisibility.foreground.value = false; super.onStop() }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent) }
}
```

- [ ] **Step 4:** in the manifest `MainActivity` keeps its name, `exported`, `singleTask` and `adjustResize`, and gains `android:configChanges="keyboard|keyboardHidden|orientation|screenSize|screenLayout|uiMode|smallestScreenSize"` and `android:theme="@style/Theme.Talkto.React"`. In `themes.xml`:

```xml
<!-- The React Native window: ReactActivity is an AppCompat activity. The ink ground shows until the first frame. -->
<style name="Theme.Talkto.React" parent="Theme.AppCompat.DayNight.NoActionBar">
    <item name="android:windowBackground">#0C0D12</item>
    <item name="android:enforceNavigationBarContrast">false</item>
    <item name="android:enforceStatusBarContrast">false</item>
</style>
```

- [ ] **Step 5:** `OrbSource.kt` in `core/designsystem` (the shaders stay in one place, the floating orb and React Native both use them):

`core/designsystem/src/main/kotlin/app/talkto/design/OrbSource.kt`

```kotlin
package app.talkto.design

/** The shader of one of talkto's own orbs, for React Native: the floating orb and the app draw from one source. */
fun orbSource(id: String): String? = OrbShaders.source(id)
```

- [ ] **Step 6:** `VoiceModule.kt`:

`app/src/main/java/app/talkto/rn/VoiceModule.kt`

```kotlin
package app.talkto.rn

import app.talkto.refine.Refiner
import app.talkto.voice.Origin
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.functions.Coroutine
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** The one [VoiceController] for React Native: what it is doing, the words so far, and how loud it is. No sound ever crosses. */
class VoiceModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun voice(): VoiceController; fun refiner(): Refiner }

    private val deps by lazy { EntryPointAccessors.fromApplication(checkNotNull(appContext.reactContext).applicationContext, Deps::class.java) }
    private val voice get() = deps.voice()
    private var scope: CoroutineScope? = null

    override fun definition() = ModuleDefinition {
        Name("TalktoVoice")
        Events("state", "live", "level")
        OnStartObserving {
            scope?.cancel()
            val s = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scope = it }
            s.launch { voice.state.collect { sendEvent("state", map(it)) } }
            s.launch { voice.live.collect { l -> sendEvent("live", mapOf("text" to l.noteText(), "partial" to l.partial, "sentences" to l.segments.size, "tone" to l.segments.lastOrNull()?.tone)) } }
            // the loudness, 30 times a second and only while it listens
            s.launch { voice.state.collectLatest { v -> if (v is VoiceState.Recording && !v.paused) while (true) { sendEvent("level", mapOf("v" to voice.micLevel())); delay(33) } else sendEvent("level", mapOf("v" to 0f)) } }
        }
        OnStopObserving { scope?.cancel(); scope = null }
        OnDestroy { scope?.cancel() }

        Function("start") { appendTo: Long? -> voice.requestStart(appendTo) }
        Function("stop") { voice.stop() }
        Function("pause") { voice.pause() }
        Function("resume") { voice.resume() }
        Function("discard") { voice.discard() }
        Function("acknowledge") { voice.acknowledge() }
        Function("warm") { voice.warm() }
        Function("models") { deps.refiner().modelsForLanguage().map { mapOf("id" to it.id, "name" to it.name) } }
        AsyncFunction("retry") Coroutine { audio: String, model: String, noteId: Long?, dictationId: Long -> voice.retryWith(audio, model, noteId, dictationId); Unit }
        Function("orbShader") { id: String -> app.talkto.design.orbSource(id) }
    }

    private fun map(s: VoiceState): Map<String, Any?> = when (s) {
        is VoiceState.Recording -> mapOf("kind" to "recording", "seconds" to s.seconds, "paused" to s.paused, "forTasks" to (voice.originFlow.value == Origin.Tasks))
        VoiceState.Transcribing -> mapOf("kind" to "transcribing", "forTasks" to (voice.originFlow.value == Origin.Tasks))
        is VoiceState.Done -> mapOf("kind" to "done", "noteId" to s.noteId, "dictationId" to s.dictationId, "tone" to s.tone, "appended" to s.appended, "forTasks" to (s.origin == Origin.Tasks))
        is VoiceState.Failed -> mapOf("kind" to "failed", "why" to s.kind.name, "audio" to s.audioPath, "noteId" to s.noteId, "dictationId" to s.dictationId)
        VoiceState.NoModel -> mapOf("kind" to "noModel")
        VoiceState.Idle -> mapOf("kind" to "idle")
    }
}
```

- [ ] **Step 7:** `rn/src/bridge/voice.ts`:

`rn/src/bridge/voice.ts`

```ts
import { NativeModule, requireNativeModule } from 'expo';
export type VoiceState =
  | { kind: 'idle' | 'transcribing' | 'noModel' }
  | { kind: 'recording'; seconds: number; paused: boolean }
  | { kind: 'done'; noteId: number; dictationId: number; tone: string | null; appended: boolean; forTasks: boolean }
  | { kind: 'failed'; why: 'Meeting' | 'Busy' | 'TooShort' | 'Silent' | 'Empty' | 'Microphone' | 'Engine' | 'Language'; audio: string | null; noteId: number | null; dictationId: number };
export type Live = { text: string; partial: string; sentences: number; tone: string | null };
type Events = { state(s: VoiceState & { forTasks?: boolean }): void; live(l: Live): void; level(l: { v: number }): void };
declare class VoiceNative extends NativeModule<Events> {
  /** False when it cannot start; the reason then comes as a state. */
  start(appendTo: number | null): boolean; stop(): void; pause(): void; resume(): void; discard(): void; acknowledge(): void;
  /** A finger is on the orb: gets the model ready. */
  warm(): void;
  models(): { id: string; name: string }[]; retry(audio: string, model: string, noteId: number | null, dictationId: number): Promise<void>;
  orbShader(id: string): string | null;
}
export const Voice = requireNativeModule<VoiceNative>('TalktoVoice');
```

- [ ] **Step 8:** a bare page in `rn/src/app/index.tsx`: the state (`testID="state"`), the live text (`testID="live"`), one Skia canvas with `Voice.orbShader('pearl')`, one Bangla line ("আজকে ক্ষমতা, বিজ্ঞান, শ্রীমঙ্গল"), one button (`testID="mic"`) that starts and stops.
- [ ] **Step 9: check on the emulator** (demo voice): press the button, words appear, stop, state becomes `done` with a note id. `adb logcat -d -s ReactNativeJS:* AndroidRuntime:E` has no error.
- [ ] **Step 10: check on a phone with a real model.** Say a sentence. Write the time from `recording` to the first words in `PROGRESS.md`. If no phone is connected, ask the user once to connect it. Without a phone the spike counts as passed for the demo engine only, and `PROGRESS.md` says so.
- [ ] **Step 11:** commit: "Speech to text through a React Native window".

**What the trial already showed** (emulator, demo voice, 28 December 2026): the button starts the recording, words arrive while speaking, Stop saves the note with a title, and its card appears on Home. **What it did not show:** a real speech model, a phone. So step 10 is the real question of this task.

---

### Task 6: Colours, type, words and motion

**Files:** Create `ShellModule.kt`, `Vms.kt` (used in Task 9), `rn/src/bridge/shell.ts`, `rn/src/design/{look.tsx,tokens.ts,motion.ts}`, `rn/src/ui/T.tsx`, `rn/scripts/strings.mjs`, `rn/jest.config.js`. Add `ShellModule::class.java` to `AppModules`.

**Interfaces:**
- Consumes: `colorSchemeFor`, `isDark` (Theme.kt), `ToneStyle.of`, `OrbLook.paletteOf`, `SettingsRepository.theme`.
- Produces: `useLook(): Look`, `mix(a, b, t)`, `type`, `space`, `radius`, `tint`, `press | move | grow`, `go(to, spring, reduced, done?)`, `S`, `P`, `fmt`, `plural`, component `T`.

- [ ] **Step 1:** `ShellModule.kt`. `OldPagesView` comes in Task 8; leave its `View { }` block out until then:

`app/src/main/java/app/talkto/rn/ShellModule.kt`

```kotlin
package app.talkto.rn

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.talkto.LaunchRequest
import app.talkto.design.colorSchemeFor
import app.talkto.design.isDark
import app.talkto.model.OrbLook
import app.talkto.model.OrbTone
import app.talkto.model.Rgb
import app.talkto.model.ToneStyle
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** What the window was asked to open (a notification, a share, a tile without the microphone permission), until JavaScript takes it. */
object Launches { val waiting = MutableStateFlow<LaunchRequest?>(null) }

/** The app around the pages: what to open, the colours, and the old pages. */
class ShellModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun settings(): SettingsRepository }

    private val context: Context get() = checkNotNull(appContext.reactContext)
    private val settings by lazy { EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java).settings() }
    private var scope: CoroutineScope? = null

    override fun definition() = ModuleDefinition {
        Name("TalktoShell")
        Events("launch", "look")
        OnStartObserving {
            scope?.cancel()
            val s = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scope = it }
            s.launch { Launches.waiting.filterNotNull().collect { sendEvent("launch", emptyMap<String, Any>()) } }
            s.launch { combine(settings.theme, settings.toneTheme, settings.palette, settings.orbStyle, settings.orb) { _, _, _, _, _ -> look() }.collect { sendEvent("look", it) } }
        }
        OnStopObserving { scope?.cancel(); scope = null }
        OnDestroy { scope?.cancel() }

        /** The request, once: a second call gets null. */
        Function("takeLaunch") { Launches.waiting.value?.let { r -> Launches.waiting.value = null; map(r) } }
        Function("look") { look() }
        Property("onboarded") { settings.onboarded }
        /** Tells Android that the first page is complete (what `measure.ps1` waits for). */
        AsyncFunction("fullyDrawn") { appContext.currentActivity?.reportFullyDrawn(); Unit }.runOnQueue(Queues.MAIN)

        View(OldPagesView::class) {
            Events("onLeave", "onElsewhere")
            Prop("route") { v: OldPagesView, r: String? -> v.route = r }
            OnViewDestroys { v: OldPagesView -> v.dispose() }
        }
    }

    private fun map(r: LaunchRequest) = when (r) {
        LaunchRequest.StartVoice -> mapOf("kind" to "start")
        LaunchRequest.ShowLive -> mapOf("kind" to "live")
        is LaunchRequest.OpenNote -> mapOf("kind" to "note", "id" to r.id)
        is LaunchRequest.OpenTask -> mapOf("kind" to "task", "id" to r.id)
        is LaunchRequest.OpenMeeting -> mapOf("kind" to "meeting", "id" to r.id)
    }

    private fun look(): Map<String, Any?> {
        val t = settings.theme.value
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val wall: ((Boolean) -> ColorScheme)? = if (Build.VERSION.SDK_INT >= 31) ({ d -> if (d) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context) }) else null
        val s = colorSchemeFor(t, night, wall)
        val tones = settings.toneTheme.value
        return mapOf(
            "dark" to isDark(t.mode, night),
            "colors" to mapOf(
                "background" to s.background, "text" to s.onSurface, "quiet" to s.onSurfaceVariant, "card" to s.surfaceContainer, "raised" to s.surfaceContainerHigh, "top" to s.surfaceContainerHighest,
                "line" to s.outlineVariant, "outline" to s.outline, "accent" to s.primary, "onAccent" to s.onPrimary, "accentSoft" to s.primaryContainer, "onAccentSoft" to s.onPrimaryContainer,
                "inverse" to s.inverseSurface, "onInverse" to s.inverseOnSurface, "inverseAccent" to s.inversePrimary, "chosen" to s.secondaryContainer, "danger" to s.error, "onDanger" to s.onError,
            ).mapValues { (_, c) -> hex(c) },
            "tones" to ToneStyle.tones.associateWith { name -> ToneStyle.of(name, tones)!!.let { l -> mapOf("emoji" to l.emoji, "bg" to hex(l.bg), "fg" to hex(l.fg), "orb" to list(OrbTone.tint(name))) } },
            "orb" to mapOf("style" to settings.orbStyle.value, "speed" to settings.orb.value.speed, "glow" to settings.orb.value.glow, "palette" to OrbLook.paletteOf(settings.palette.value).let { listOf(list(it.a), list(it.b), list(it.c)) }),
        )
    }

    private fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)
    private fun hex(c: Rgb) = hex(Color(c.r, c.g, c.b))
    private fun list(c: Rgb) = listOf(c.r, c.g, c.b)
}
```

- [ ] **Step 2:** `rn/src/bridge/shell.ts`:

`rn/src/bridge/shell.ts`

```ts
import { NativeModule, requireNativeModule, requireNativeView } from 'expo';
import type { ViewProps } from 'react-native';
export type Rgb = [number, number, number];
export type Tone = { emoji: string; bg: string; fg: string; orb: Rgb };
export type Colors = Record<'background' | 'text' | 'quiet' | 'card' | 'raised' | 'top' | 'line' | 'outline' | 'accent' | 'onAccent' | 'accentSoft' | 'onAccentSoft' | 'inverse' | 'onInverse' | 'inverseAccent' | 'chosen' | 'danger' | 'onDanger', string>;
export type Look = { dark: boolean; colors: Colors; tones: Record<string, Tone>; orb: { style: string; speed: number; glow: number; palette: [Rgb, Rgb, Rgb] } };
export type Launch = { kind: 'start' | 'live' } | { kind: 'note' | 'task' | 'meeting'; id: number };
declare class ShellNative extends NativeModule<{ launch(): void; look(l: Look): void }> { takeLaunch(): Launch | null; look(): Look; readonly onboarded: boolean; fullyDrawn(): Promise<void> }
export const Shell = requireNativeModule<ShellNative>('TalktoShell');
/** The old Compose pages, started on one route of nav/AppNav.kt. Goes away in phase 3. */
export const OldPages = requireNativeView<ViewProps & { route: string; onLeave(): void; onElsewhere(e: { nativeEvent: { route: string } }): void }>('TalktoShell');
```

- [ ] **Step 3:** `rn/src/design/look.tsx`. Never write a hex colour in a page; take it from `useLook()`:

`rn/src/design/look.tsx`

```tsx
import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { Uniwind } from 'uniwind';
import { Shell, type Look } from '../bridge/shell';

/** Theme, accent, black mode, wallpaper colours and tone colours all come from Kotlin (Theme.kt, ToneStyle.kt): the keyboard and the floating orb wear the same. */
const Ctx = createContext<Look | null>(null);
export const useLook = () => useContext(Ctx)!;

/** HeroUI's components read these names. */
function dress({ dark, colors: c }: Look) {
  const theme = dark ? 'dark' : 'light';
  Uniwind.updateCSSVariables(theme, {
    '--background': c.background, '--foreground': c.text, '--muted': c.quiet, '--surface': c.card, '--surface-secondary': c.raised, '--surface-tertiary': c.top, '--overlay': c.raised, '--overlay-foreground': c.text,
    '--default': c.raised, '--default-foreground': c.text, '--accent': c.accent, '--accent-foreground': c.onAccent, '--border': c.line, '--separator': c.line, '--segment': c.top, '--segment-foreground': c.text,
    '--field-background': c.raised, '--field-foreground': c.text, '--field-placeholder': c.quiet, '--danger': c.danger, '--danger-foreground': c.onDanger,
  });
  Uniwind.setTheme(theme);
}
export function LookProvider({ children }: { children: ReactNode }) {
  const [look, setLook] = useState(() => { const l = Shell.look(); dress(l); return l; });
  useEffect(() => { const s = Shell.addListener('look', (l) => { dress(l); setLook(l); }); return () => s.remove(); }, []);
  return <Ctx.Provider value={look}>{children}</Ctx.Provider>;
}
/** `a` with `t` of `b` in it, for "#RRGGBB". */
export function mix(a: string, b: string, t: number) {
  const p = (h: string, i: number) => parseInt(h.slice(i, i + 2), 16);
  return '#' + [1, 3, 5].map((i) => Math.round(p(a, i) * (1 - t) + p(b, i) * t).toString(16).padStart(2, '0')).join('');
}
```

- [ ] **Step 4:** `rn/src/design/tokens.ts` and `rn/src/design/motion.ts`:

`rn/src/design/tokens.ts`

```ts
import type { TextStyle } from 'react-native';
export const space = { xs: 4, s: 8, m: 12, l: 16, xl: 20, xxl: 24, huge: 32, vast: 48 } as const;
export const radius = { card: 28, sheet: 32, field: 24, picture: 16, full: 999 } as const;
export const tint = { dark: 0.14, light: 0.1, line: 0.22 } as const;
export const ORB = { home: 88, live: 220 } as const;
// "Bricolage", "Flex" and "Mono" are registered in ReactRuntime.kt from the font files of core:designsystem.
// Styles marked "words" may hold what the user said: their line height is at least 1.5 times the size, or Bangla vowel signs are cut off.
export const type = {
  display: { fontFamily: 'Bricolage', fontVariationSettings: { wght: 800 }, fontSize: 44, lineHeight: 48 },
  title: { fontFamily: 'Bricolage', fontVariationSettings: { wght: 800 }, fontSize: 26, lineHeight: 32 },
  noteTitle: { fontFamily: 'Flex', fontVariationSettings: { wght: 700 }, fontSize: 28, lineHeight: 42 },        // words
  cardTitle: { fontFamily: 'Flex', fontVariationSettings: { wght: 650 }, fontSize: 19, lineHeight: 29 },        // words
  body: { fontFamily: 'Flex', fontVariationSettings: { wght: 400 }, fontSize: 16, lineHeight: 26 },             // words
  label: { fontFamily: 'Flex', fontVariationSettings: { wght: 550 }, fontSize: 14, lineHeight: 21 },            // words
  small: { fontFamily: 'Flex', fontVariationSettings: { wght: 450 }, fontSize: 13, lineHeight: 20 },            // words
  clock: { fontFamily: 'Mono', fontSize: 15, lineHeight: 20 },
} satisfies Record<string, TextStyle>;
```

`rn/src/design/motion.ts`

```ts
import { Easing, useReducedMotion, withSpring, withTiming } from 'react-native-reanimated';
// mass is written out on purpose: Reanimated 4 uses 4 when it is missing, and every spring then feels heavy.
export const press = { mass: 1, stiffness: 600, damping: 34 } as const;
export const move = { mass: 1, stiffness: 380, damping: 36 } as const;
export const grow = { mass: 1, stiffness: 240, damping: 28 } as const;
export const FADE = 160;
type Spring = { mass: number; stiffness: number; damping: number };
/** A spring, or a short fade when the phone has animations removed. Call it inside worklets and handlers alike. */
export function go(to: number, spring: Spring, reduced: boolean, done?: (finished?: boolean) => void) {
  'worklet';
  return reduced ? withTiming(to, { duration: 120, easing: Easing.out(Easing.quad) }, done) : withSpring(to, spring, done);
}
export const useReduced = useReducedMotion;
```

- [ ] **Step 5:** `rn/src/ui/T.tsx`: `T({ kind, tone, numberOfLines, style, ...TextProps })`, where `kind` is a key of `type` (default `body`) and `tone` is `'text' | 'quiet' | 'accent' | 'onInverse' | 'danger'` (default `text`). It is the only place that puts a font on a `Text`. `display` and `title` get `maxFontSizeMultiplier={1.3}`, everything else grows freely.
- [ ] **Step 6:** `rn/scripts/strings.mjs`, then `node rn/scripts/strings.mjs`. Expected: `883 strings, 14 plurals`. New wording goes into `strings.xml` first, then this runs again:

`rn/scripts/strings.mjs`

```js
// The app's words live in one place, strings.xml (the keyboard, the orb and the notifications use them too). This turns them into rn/src/strings.ts.
// Run: node rn/scripts/strings.mjs            Check only: node rn/scripts/strings.mjs --check
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
const at = (p) => fileURLToPath(new URL(p, import.meta.url));
const xml = readFileSync(at('../../app/src/main/res/values/strings.xml'), 'utf8').replace(/<!--[\s\S]*?-->/g, '');
const text = (s) => s.replace(/<\/?[a-z][^>]*>/g, '').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&amp;/g, '&').replace(/\\u([0-9a-fA-F]{4})/g, (_, h) => String.fromCharCode(parseInt(h, 16))).replace(/\\n/g, '\n').replace(/\\(['"@?\\])/g, '$1');
const strings = [...xml.matchAll(/<string name="([^"]+)"[^>]*>([\s\S]*?)<\/string>/g)].map(([, k, v]) => [k, text(v)]);
const plurals = [...xml.matchAll(/<plurals name="([^"]+)"[^>]*>([\s\S]*?)<\/plurals>/g)].map(([, k, v]) => [k, Object.fromEntries([...v.matchAll(/<item quantity="([^"]+)">([\s\S]*?)<\/item>/g)].map(([, q, t]) => [q, text(t)]))]);
const out = `// Made by rn/scripts/strings.mjs from strings.xml. Do not edit.
export const S = ${JSON.stringify(Object.fromEntries(strings), null, 2)} as const;
export const P = ${JSON.stringify(Object.fromEntries(plurals), null, 2)} as const;
/** fmt(S.voice_saved_tone, 'Happy') */
export function fmt(s: string, ...args: (string | number)[]) { let i = 0; return s.replace(/%(?:(\\d+)\\$)?(\\.\\d+)?([sdf])|%%/g, (m, n, p, k) => m === '%%' ? '%' : k === 'f' && p ? Number(args[n ? +n - 1 : i++]).toFixed(+p.slice(1)) : String(args[n ? +n - 1 : i++])); }
/** plural(P.selected_count, 3) */
export function plural(p: { one?: string; other: string }, n: number, ...args: (string | number)[]) { return fmt(n === 1 && p.one ? p.one : p.other, ...(args.length ? args : [n])); }
`;
if (process.argv.includes('--check')) { if (readFileSync(at('../src/strings.ts'), 'utf8') !== out) { console.error('rn/src/strings.ts is old: run node rn/scripts/strings.mjs'); process.exit(1); } }
else writeFileSync(at('../src/strings.ts'), out);
console.log(`${strings.length} strings, ${plurals.length} plurals`);
```

- [ ] **Step 7:** `rn/jest.config.js` and the first test:

`rn/jest.config.js`

```js
module.exports = { preset: 'jest-expo', testMatch: ['**/__tests__/**/*.test.ts?(x)'] };
```

`rn/src/design/__tests__/tokens.test.ts`

```ts
import { P, S, fmt, plural } from '../../strings';
import { type } from '../tokens';
const words = ['noteTitle', 'cardTitle', 'body', 'label', 'small'] as const;
test.each(words)('%s has room for Bangla vowel signs', (k) => { const s = type[k]; expect(s.lineHeight / s.fontSize).toBeGreaterThanOrEqual(1.5); expect(s).not.toHaveProperty('letterSpacing'); });
test('words from strings.xml', () => { expect(fmt(S.voice_saved_tone, 'Happy')).toBe('Voice note saved. It sounded Happy.'); expect(plural(P.selected_count, 3)).toBe('3 selected'); expect(S.empty_trash_text).toContain("can't"); });
```

- [ ] **Step 8:** in `MainActivity`, follow the theme for the parts outside React Native. In `onCreate` after `super`: collect `settings.theme` in `lifecycleScope`, set `WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars` and `isAppearanceLightNavigationBars` to `!dark`, and the window background to the scheme's `background`.
- [ ] **Step 9: check:** `pnpm --dir rn tsc`, `pnpm --dir rn test`, build, install. Change the theme in the old build's settings file (`adb shell run-as ... ` on the emulator, or wait for Task 8 and use the old Settings page): the React Native page changes at once, light and dark, all six themes. Add a jest check that every `card` + tone tint pair keeps 4.5:1 with `text` **and with `quiet`** (the second line of a card is quiet text on the tint) for the 13 tones and both modes, with the colours of `Look` copied from `adb logcat` into a fixture `rn/src/design/__tests__/looks.json` (12 looks: six themes, dark and light).
- [ ] **Step 10:** commit: "Theme, type, words and springs for the new pages, from the same source as the keyboard".

### Task 7: Ways into the app, and recording that does not wait for JavaScript

**Files:** Modify `MainActivity.kt`, `AppVisibility.kt` (no change expected, check only). Create `rn/src/nav.ts`, `rn/src/ask.ts`, `app/src/debug/java/app/talkto/gallery/TestDeps.kt`, `app/src/androidTest/java/app/talkto/rn/{RnRule,LaunchRnTest,WithoutReactTest}.kt`.

**Interfaces:**
- Consumes: `LaunchRequest.from(context, intent)`, `VoiceController.requestStart()`, `Launches.waiting`.
- Produces: `open(route)`, `routes`, `launch(l, recordingForTasks)`, `askVoice(): Promise<boolean>`, test rule `RnRule`.

- [ ] **Step 1:** `MainActivity`: inject `voice: VoiceController`, add

```kotlin
private var startWhenSeen = false

/** The tile, a share, a notification. A recording begins here, in Kotlin, the moment the window may use the microphone; JavaScript only shows it. */
private fun take(intent: Intent?) {
    when (val r = LaunchRequest.from(this, intent)) {
        null -> Unit
        LaunchRequest.StartVoice -> startWhenSeen = true
        else -> Launches.waiting.value = r
    }
}

override fun onResume() {
    super.onResume()
    if (!startWhenSeen) return
    startWhenSeen = false
    when {
        voice.state.value is VoiceState.Recording || voice.state.value is VoiceState.Transcribing -> Launches.waiting.value = LaunchRequest.ShowLive
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> voice.requestStart()
        else -> Launches.waiting.value = LaunchRequest.StartVoice   // JavaScript asks for the microphone, then starts
    }
}
```

Call `take(intent)` in `onCreate` only when `savedInstanceState == null` (a restart by Android must not record again) and in `onNewIntent`.

- [ ] **Step 2:** `rn/src/nav.ts` and `rn/src/ask.ts`:

`rn/src/nav.ts`

```ts
import { router } from 'expo-router';
import type { Launch } from './bridge/shell';

/** Every place in the app, by the route names of nav/AppNav.kt. A page that is not in React Native yet opens in its old form. */
const ported: Record<string, (rest: string) => string> = {
  home: () => '/',
};
export function open(route: string) {
  const [path = '', query = ''] = route.split('?'); const [name = '', rest = ''] = path.split(/\/(.*)/);
  const page = ported[name];
  if (page) router.navigate(page(rest + (query ? `?${query}` : '')) as never); else router.push({ pathname: '/old', params: { route } });
}
export const routes = {
  note: (id: number) => `note/${id}`, newNote: (kind: 'Text' | 'List', label: string | null) => `note/0?kind=${kind}&label=${encodeURIComponent(label ?? '')}`,
  tasks: (id = 0) => `tasks?open=${id}`, meeting: (id: number) => (id ? `meeting/${id}` : 'meetings'), settings: (page = '') => `settings?page=${page}`,
  live: 'live', models: 'models', history: 'history', words: 'words', labels: 'labels/edit', meetings: 'meetings', onboarding: 'onboarding',
} as const;
export function launch(l: Launch, recordingForTasks: boolean) {
  switch (l.kind) {
    case 'note': return open(routes.note(l.id));
    case 'task': return open(routes.tasks(l.id));
    case 'meeting': return open(routes.meeting(l.id));
    case 'live': return open(recordingForTasks ? routes.tasks() : routes.live);
    case 'start': return;   // the caller asks for the microphone and starts
  }
}
```

`rn/src/ask.ts`

```ts
import { PermissionsAndroid, Platform } from 'react-native';
const { RECORD_AUDIO, POST_NOTIFICATIONS } = PermissionsAndroid.PERMISSIONS;
/** Asks for the microphone (and, from Android 13, notifications). The microphone is checked afterwards, not read from the answer: an answer about notifications alone says nothing about it. */
export async function askVoice(): Promise<boolean> {
  const want = [RECORD_AUDIO, ...(Number(Platform.Version) >= 33 ? [POST_NOTIFICATIONS] : [])];
  const missing: typeof want = [];
  for (const p of want) if (!(await PermissionsAndroid.check(p))) missing.push(p);
  if (missing.length) await PermissionsAndroid.requestMultiple(missing);
  return PermissionsAndroid.check(RECORD_AUDIO);
}
```

- [ ] **Step 3:** in `_layout.tsx`, a component `Arrivals`: on mount and on every `launch` event call `Shell.takeLaunch()`; `start` → `askVoice()` then `Voice.start(null)`; everything else → `launch(l, forTasks)`. It also watches `Voice` state: when a recording begins that is not for Tasks and the current page is not the live page or `/old`, it opens `routes.live`. On first mount with `!Shell.onboarded` it opens `routes.onboarding` instead of Home.
- [ ] **Step 4:** `RnRule.kt`, the base of all React Native tests, and `TestDeps.kt`, what a test takes from the running app. Add `androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")`:

`app/src/debug/java/app/talkto/gallery/TestDeps.kt`

```kotlin
package app.talkto.gallery

import app.talkto.data.NoteRepository
import app.talkto.data.TaskRepository
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.VoiceController
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** What the React Native tests take from the running app. It is here and not in androidTest, because Hilt only knows the entry points the app itself was built with. */
@EntryPoint @InstallIn(SingletonComponent::class)
interface TestDeps { fun notes(): NoteRepository; fun voice(): VoiceController; fun tasks(): TaskRepository; fun settings(): SettingsRepository }
```

`app/src/androidTest/java/app/talkto/rn/RnRule.kt`

```kotlin
package app.talkto.rn

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import app.talkto.MainActivity
import app.talkto.gallery.TestDeps
import dagger.hilt.android.EntryPointAccessors
import org.junit.Assume.assumeTrue
import org.junit.rules.ExternalResource

/**
 * Drives the real window. The test runs in the app's process, so it reads and writes through the app's own repositories. A testID is the view's resource id.
 * It changes the app's real database, so it runs on the emulator only.
 */
class RnRule : ExternalResource() {
    val app: Context = ApplicationProvider.getApplicationContext()
    val deps: TestDeps by lazy { EntryPointAccessors.fromApplication(app, TestDeps::class.java) }
    val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    override fun before() {
        assumeTrue("emulator only", Build.SUPPORTED_ABIS.first() == "x86_64")
        Configurator.getInstance().waitForIdleTimeout = 0   // a moving orb is never idle, and every look would wait ten seconds for it
        device.executeShellCommand("settings put global hide_error_dialogs 1")   // the emulator's own services crash now and then, and their dialog would cover the app
        for (p in listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)) device.executeShellCommand("pm grant ${app.packageName} $p")
    }

    fun open(intent: Intent = Intent(app, MainActivity::class.java)) { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); see("home", 30_000) }
    fun see(id: String, ms: Long = 8_000): UiObject2 = checkNotNull(device.wait(Until.findObject(By.res(id)), ms)) { "no view with the id $id" }
    fun gone(id: String, ms: Long = 8_000) = check(device.wait(Until.gone(By.res(id)), ms) == true) { "$id is still there" }
    fun text(words: String, ms: Long = 8_000): UiObject2 = checkNotNull(device.wait(Until.findObject(By.textContains(words)), ms)) { "nobody says $words" }
    fun tap(id: String) = see(id).click()
    /** For a row further down: pinned notes come first, and only what is on the screen can be found. */
    fun scrollTo(id: String): UiObject2 { repeat(12) { device.findObject(By.res(id))?.let { return it }; device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight * 2 / 5, 24); device.waitForWindowUpdate(null, 400) }; return see(id, 500) }
    /** Types with the hardware keyboard, then puts the screen keyboard away. */
    fun type(words: String) { device.executeShellCommand("input text ${words.replace(" ", "%s")}"); if (keyboardOpen()) device.pressBack() }
    private fun keyboardOpen() = "mInputShown=true" in device.executeShellCommand("dumpsys input_method")
}
```

- [ ] **Step 5: tests** (`LaunchRnTest`): `a_tile_tap_records_once_before_javascript_is_ready` (start the activity with `ACTION_START_VOICE` and the token, poll `VoiceController.state` every 20 ms: `Recording` must come before `ReactRuntime` has a JavaScript context, and `requestStart` must not run twice), `a_wrong_token_records_nothing`, `a_reminder_opens_its_task`, `a_shared_note_opens`, `a_meeting_notification_opens_the_list`, `a_restart_by_android_does_not_record_again`.
- [ ] **Step 6: `WithoutReactTest`.** Run it alone, in a fresh process:

`app/src/androidTest/java/app/talkto/rn/WithoutReactTest.kt`

```kotlin
package app.talkto.rn

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.TalktoApp
import app.talkto.tasks.RescheduleReceiver
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The keyboard, the floating orb and the receivers live in the same process and must not load React Native. Run this class alone: another test may have opened the window. */
@RunWith(AndroidJUnit4::class)
class WithoutReactTest {
    @Test fun a_process_without_a_window_has_no_react_native() {
        val app = ApplicationProvider.getApplicationContext<TalktoApp>()
        app.sendBroadcast(Intent(app, RescheduleReceiver::class.java)); Thread.sleep(2_000)   // by name and without an action: Android refuses system broadcasts from an app
        assertFalse(ReactRuntime.loaded)
        assertFalse(File("/proc/self/maps").readLines().any { "libreactnative" in it || "librnskia" in it || "libhermes" in it })
    }
}
```

Add two more cases of the same kind: the voice keyboard shown in `LiveTypeTargetActivity` (`ime enable`, `ime set`, focus the field), and `BubbleService.start` with its orb on the screen.

- [ ] **Step 7: check:** run both classes, then by hand: `adb shell cmd statusbar expand-settings`, tap the tile with the app dead. Compare tap to `recording` with the baseline: it must not be slower.
- [ ] **Step 8:** commit: "Every way into the app leads to the new window, and a tile tap records at once".

### Task 8: The old pages, inside the new window

**Files:** Create `ComposePart.kt`, `OldPagesView.kt`, `rn/src/app/old.tsx`. Modify `nav/AppNav.kt`, `ShellModule.kt` (the `View` block).

**Interfaces:** Produces `ComposePart` (`show { }`, `dispose()`), `Ported.has(route)`, native view `OldPages { route, onLeave, onElsewhere }`. Phase 2 and 3 add names to `Ported` and to `ported` in `nav.ts`.

- [ ] **Step 1:** `AppNav.kt`: three new parameters at the end, `start: String? = null, onExit: () -> Unit = {}, elsewhere: (String) -> Boolean = { false }`. All navigation goes through one local function, `back` leaves the window when there is nothing under the page, and `start` is the first page:

```kotlin
// [elsewhere] takes the pages that live in React Native now; the rest open here
fun go(route: String, options: androidx.navigation.NavOptionsBuilder.() -> Unit = {}) { if (!elsewhere(route)) nav.navigate(route, options) }
val back = { if (nav.previousBackStackEntry != null) nav.popBackStack() else onExit(); Unit }
// NavHost(startDestination = start ?: if (settings.onboarded) Routes.HOME else Routes.ONBOARDING, ...)
```

Replace every other `nav.navigate(` in the file by `go(`. Nothing else in the file changes.

- [ ] **Step 2:** `ComposePart.kt`, the base of every Compose view inside a React Native page, and `OldPagesView.kt`:

`app/src/main/java/app/talkto/rn/ComposePart.kt`

```kotlin
package app.talkto.rn

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.views.ExpoView

/** Compose inside a React Native page: the note's words, the live words, the old pages. The parent gives it its size; it scrolls by itself. */
abstract class ComposePart(context: Context, appContext: AppContext) : ExpoView(context, appContext) {
    override val shouldUseAndroidLayout = true
    private var measureAgain = false
    private val compose = ComposeView(context).also { v ->
        v.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        // the activity owns it, not the page: react-native-screens takes a page off the window and puts it back, and its state must stay
        val activity = appContext.currentActivity
        if (activity is LifecycleOwner && activity is SavedStateRegistryOwner) {
            v.setViewTreeLifecycleOwner(activity); v.setViewTreeSavedStateRegistryOwner(activity)
            v.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(activity.lifecycle))
        }
        addView(v)
    }

    /** Call it last in `init`: the content reads the fields of the view. */
    protected fun show(content: @Composable () -> Unit) = compose.setContent(content)

    /** Call it from OnViewDestroys; nothing else ends the composition. */
    fun dispose() = compose.disposeComposition()

    // React Native measures a view before it is on the window, and a ComposeView throws then ("Cannot locate windowRecomposer").
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (isAttachedToWindow) return super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        measureAgain = true
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { if (isAttachedToWindow) super.onLayout(changed, l, t, r, b) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (measureAgain) { measureAgain = false; post { requestLayout() } } }
}
```

`app/src/main/java/app/talkto/rn/OldPagesView.kt`

```kotlin
package app.talkto.rn

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.design.LocalOrbPalette
import app.talkto.design.LocalOrbPrefs
import app.talkto.design.LocalOrbStyle
import app.talkto.design.LocalToneTheme
import app.talkto.design.TalktoTheme
import app.talkto.model.FileStore
import app.talkto.model.OrbLook
import app.talkto.nav.AppNav
import app.talkto.ui.LocalFileStore
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.EventDispatcher

/** The pages that are not in React Native yet: the old navigation, started on [route], inside one React Native page. Goes away in phase 3. */
@OptIn(ExperimentalComposeUiApi::class)
class OldPagesView(context: Context, appContext: AppContext) : ComposePart(context, appContext) {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun settings(): SettingsRepository; fun files(): FileStore }

    var route by mutableStateOf<String?>(null)
    /** The old navigation is at its first page and Back was asked for. */
    val onLeave by EventDispatcher()
    /** A page was wanted that lives in React Native now. */
    val onElsewhere by EventDispatcher()

    init {
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
        val s = deps.settings()
        show {
            val theme by s.theme.collectAsStateWithLifecycle(); val orb by s.orb.collectAsStateWithLifecycle(); val style by s.orbStyle.collectAsStateWithLifecycle()
            val palette by s.palette.collectAsStateWithLifecycle(); val tones by s.toneTheme.collectAsStateWithLifecycle()
            TalktoTheme(theme) {
                CompositionLocalProvider(LocalFileStore provides deps.files(), LocalOrbPrefs provides orb, LocalOrbStyle provides style, LocalOrbPalette provides OrbLook.paletteOf(palette), LocalToneTheme provides tones) {
                    route?.let { r -> key(r) { Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) { AppNav(start = r, onExit = { onLeave(emptyMap<String, Any>()) }, elsewhere = { to -> Ported.has(to).also { if (it) onElsewhere(mapOf("route" to to)) } }) } } }
                }
            }
        }
    }
}

/** Routes of the old navigation that are React Native pages now. One name is added here when a page is ported. */
object Ported {
    private val names = setOf("home")
    fun has(route: String) = route.substringBefore('?').substringBefore('/') in names
}
```

- [ ] **Step 3:** `rn/src/app/old.tsx`:

`rn/src/app/old.tsx`

```tsx
import { router, useLocalSearchParams } from 'expo-router';
import { OldPages } from '../bridge/shell';
import { open } from '../nav';
/** The pages that are not in React Native yet. */
export default function Old() {
  const { route } = useLocalSearchParams<{ route: string }>();
  return <OldPages testID="old-page" style={{ flex: 1 }} route={route} onLeave={() => router.back()} onElsewhere={(e) => open(e.nativeEvent.route)} />;
}
```

- [ ] **Step 4: check by hand on the emulator**, each opened from React Native: `settings?page=`, `settings?page=notetaker`, `models`, `tasks?open=0`, `note/<id>`, `note/0?kind=List&label=`, `history`, `words`, `labels/edit`, `meetings`, `live` while recording, `onboarding`. For each: it draws under the status bar correctly, the keyboard does not cover the field, a dialog and a bottom sheet open, the picture picker returns, Back goes one step and then to Home, the first-run "Open talkto" lands on Home.
- [ ] **Step 5: test** `OldPagesRnTest.typing_in_an_old_note_is_kept_after_back`: open a new note through `open()`, type, press Back, the note is in the repository with that text.
- [ ] **Step 6:** commit: "Pages that are not rebuilt yet open inside the new window".

### Task 9: The Home bridge

**Files:** Create `Vms.kt`, `HomeModule.kt`, `rn/src/bridge/home.ts`. Modify `HomeViewModel.kt` (one-note actions).

**Interfaces:** Produces `Home` with `HomePage`, `Row`, `Snack`, `Act` (exact types below).

- [ ] **Step 1:** `Vms.kt`:

`app/src/main/java/app/talkto/rn/Vms.kt`

```kotlin
package app.talkto.rn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.annotation.MainThread
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.MutableCreationExtras
import expo.modules.kotlin.modules.Module

/** The view models the Compose screens used, made by Hilt for a React Native screen and kept until [close]. */
internal class Vms(private val module: Module) {
    private val stores = HashMap<String, ViewModelStore>()
    @MainThread fun <T : ViewModel> open(key: String, type: Class<T>, args: Bundle = Bundle()): T {
        val activity = module.appContext.currentActivity as ComponentActivity
        val extras = MutableCreationExtras(activity.defaultViewModelCreationExtras).apply { set(DEFAULT_ARGS_KEY, args) }
        // a new name every time: Android remembers a view model's arguments by its name, so a reused name would open the previous note
        return ViewModelProvider(stores.getOrPut(key) { ViewModelStore() }, activity.defaultViewModelProviderFactory, extras)["$key#${serial++}", type]
    }
    @MainThread fun close(key: String) { stores.remove(key)?.clear() }
    @MainThread fun clear() { stores.values.forEach { it.clear() }; stores.clear() }
    private companion object { var serial = 0 }
}
```

- [ ] **Step 2:** `HomeViewModel.kt`: a swipe acts on one note without selecting it. Give `pinSelected`, `archiveSelected` and `trashSelected` a private twin that takes the notes (`private fun archive(sel: List<Note>)`, the old body), keep the old functions as `= archive(selectedNotes())`, and add

```kotlin
private fun only(id: Long) = state.value.let { s -> (s.pinned + s.others).filter { it.id == id } }
fun pin(id: Long) = pin(only(id)); fun archive(id: Long) = archive(only(id)); fun trash(id: Long) = trash(only(id))
```

- [ ] **Step 3:** `HomeModule.kt`. Add `AsyncFunction("one") { id: Long, what: String -> ... }` for the three new functions, on the main queue like the others:

`app/src/main/java/app/talkto/rn/HomeModule.kt`

```kotlin
package app.talkto.rn

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import app.talkto.model.FileStore
import app.talkto.model.Mood
import app.talkto.model.Note
import app.talkto.model.NoteKind
import app.talkto.model.WavPeaks
import app.talkto.ui.home.HomeEffect
import app.talkto.ui.home.HomeUiState
import app.talkto.ui.home.HomeViewModel
import app.talkto.ui.home.Section
import app.talkto.ui.home.dayLabel
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.functions.Coroutine
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/** Home for React Native: [HomeViewModel] as it is, its state as plain values. */
class HomeModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun files(): FileStore }

    private val context: Context get() = checkNotNull(appContext.reactContext)
    private val files by lazy { EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java).files() }
    private val vms = Vms(this)
    private var vm: HomeViewModel? = null
    private var watching: Job? = null
    private val undos = HashMap<Int, suspend () -> Unit>()
    private var serial = 0

    override fun definition() = ModuleDefinition {
        Name("TalktoHome")
        Events("state", "snack")
        /** Begins (or begins again) to send the page. */
        AsyncFunction("open") {
            val m = vm ?: vms.open("home", HomeViewModel::class.java).also { vm = it }
            watching?.cancel()
            watching = m.viewModelScope.launch {
                launch { combine(m.state, m.tasksToday, ::page).flowOn(Dispatchers.Default).collect { sendEvent("state", it) } }
                launch { m.effects.collect(::effect) }
            }
        }.runOnQueue(Queues.MAIN)
        AsyncFunction("section") { name: String -> vm?.openSection(Section.valueOf(name)) }.runOnQueue(Queues.MAIN)
        AsyncFunction("label") { name: String -> vm?.openLabel(name) }.runOnQueue(Queues.MAIN)
        AsyncFunction("compact") { vm?.toggleListView() }.runOnQueue(Queues.MAIN)
        AsyncFunction("select") { id: Long -> vm?.toggleSelect(id) }.runOnQueue(Queues.MAIN)
        /** Something done to the selected notes. */
        AsyncFunction("act") { what: String ->
            vm?.run { when (what) { "none" -> clearSelection(); "all" -> selectAll(); "pin" -> pinSelected(); "archive" -> archiveSelected(); "trash" -> trashSelected(); "restore" -> restoreSelected(); "forever" -> deleteSelectedForever(); "copy" -> copySelectedText(); "duplicate" -> duplicateSelected(); "emptyTrash" -> emptyTrash(); else -> error(what) } }
            Unit
        }.runOnQueue(Queues.MAIN)
        AsyncFunction("colour") { name: String -> vm?.colourSelected(name); Unit }.runOnQueue(Queues.MAIN)
        AsyncFunction("undo") Coroutine { id: Int -> undos.remove(id)?.invoke(); Unit }
        /** The shape and length of a recording, for the small waveform. Null when the file is gone. */
        AsyncFunction("clip") Coroutine { path: String -> withContext(Dispatchers.IO) { runCatching { WavPeaks.read(files.resolve(path), 28) }.getOrNull()?.let { mapOf("bars" to it.bars.map { b -> b.toFloat() }, "seconds" to it.seconds) } } }
        OnDestroy { appContext.mainQueue.launch { vms.clear() } }
    }

    private fun effect(e: HomeEffect) = when (e) {
        is HomeEffect.Snack -> { val id = ++serial; undos.clear(); e.undo?.let { undos[id] = it }; sendEvent("snack", mapOf("id" to id, "kind" to e.kind.name, "count" to e.count, "undo" to (e.undo != null))) }
        is HomeEffect.CopyText -> context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("talkto", e.text))
    }

    private fun page(s: HomeUiState, today: Int): Map<String, Any?> {
        val zone = ZoneId.systemDefault(); val now = LocalDate.now(zone)
        fun group(key: String, title: String, notes: List<Note>) = mapOf("key" to key, "title" to title, "rows" to notes.map { row(it, zone) })
        val sections = listOfNotNull(s.pinned.takeIf { it.isNotEmpty() }?.let { group("pinned", context.getString(app.talkto.R.string.section_pinned), it) }) +
            s.others.groupBy { it.updatedAt.atZone(zone).toLocalDate() }.map { (day, notes) -> group(day.toString(), dayLabel(context, day, now), notes) }
        return mapOf("section" to s.section.name, "label" to s.label, "narrowed" to s.narrowed, "loaded" to s.loaded, "compact" to s.listView, "labels" to s.labels, "selected" to s.selected.toList(), "tasksToday" to today, "sections" to sections)
    }

    private fun row(n: Note, zone: ZoneId): Map<String, Any?> = mapOf(
        "id" to n.id, "title" to n.title, "text" to n.body.take(240), "time" to n.updatedAt.atZone(zone).toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) }, "pinned" to n.pinned, "tone" to n.tone, "color" to n.color,
        "mood" to Mood.of(n.enrichText).takeIf { Mood.hasTone(it) }?.map { mapOf("tone" to it.tone, "words" to it.words) },
        "items" to if (n.kind == NoteKind.List) n.items.filter { !it.checked && it.text.isNotBlank() }.map { it.text }.let { open -> mapOf("open" to open.take(4), "more" to (open.size - 4).coerceAtLeast(0), "done" to n.items.count { it.checked && it.text.isNotBlank() }) } else null,
        "labels" to n.labels.take(3), "image" to n.images.firstOrNull()?.let { p -> runCatching { Uri.fromFile(files.resolve(p)).toString() }.getOrNull() }, "audio" to n.audioPath,
    )
}
```

- [ ] **Step 4:** `rn/src/bridge/home.ts` (add `one(id: number, what: 'pin' | 'archive' | 'trash'): Promise<void>`):

`rn/src/bridge/home.ts`

```ts
import { NativeModule, requireNativeModule } from 'expo';
export type Row = {
  id: number; title: string; text: string; time: string; pinned: boolean; tone: string | null; color: string;
  /** The tones in spoken order, with how many words each covers. */
  mood: { tone: string | null; words: number }[] | null;
  items: { open: string[]; more: number; done: number } | null; labels: string[]; image: string | null; audio: string | null;
};
export type HomePage = { section: 'Notes' | 'Archive' | 'Trash'; label: string | null; narrowed: boolean; loaded: boolean; compact: boolean; labels: string[]; selected: number[]; tasksToday: number; sections: { key: string; title: string; rows: Row[] }[] };
export type Snack = { id: number; kind: 'Archived' | 'Unarchived' | 'Trashed' | 'Restored' | 'Deleted' | 'Copied' | 'Duplicated' | 'TrashEmptied'; count: number; undo: boolean };
export type Act = 'none' | 'all' | 'pin' | 'archive' | 'trash' | 'restore' | 'forever' | 'copy' | 'duplicate' | 'emptyTrash';
declare class HomeNative extends NativeModule<{ state(p: HomePage): void; snack(s: Snack): void }> {
  open(): Promise<void>; section(s: HomePage['section']): Promise<void>; label(name: string): Promise<void>; compact(): Promise<void>;
  select(id: number): Promise<void>; act(what: Act): Promise<void>; colour(name: string): Promise<void>; undo(id: number): Promise<void>; clip(path: string): Promise<{ bars: number[]; seconds: number } | null>;
}
export const Home = requireNativeModule<HomeNative>('TalktoHome');
```

- [ ] **Step 5: check:** the existing `HomeSelectionTest`, `HomeNotesTest` and `HomeToneTest` still pass (they test the view model through the old page). Measure how long 500 notes take from `page()` to the JavaScript listener (log both ends). More than 16 ms on the phone: send only the sections that changed
- [ ] **Step 6:** commit: "Home's state for React Native".

### Task 10: The orb and the two transitions

**Files:** Create `rn/src/orb/dynamics.ts`, `rn/src/orb/OrbLayer.tsx`, `rn/src/ui/Hero.tsx`, `rn/src/orb/__tests__/dynamics.test.ts`.

**Interfaces:** Produces `OrbProvider`, `OrbSpot({ size, mode, tone, onPress, testID, label })`, `useOrb()`, `HeroProvider`, `HeroStage`, `HeroCard({ href, color })`, `HeroPage({ color, children(close) })`.

- [ ] **Step 1:** the test first. The numbers must be the ones of `OrbDynamics` in `core/model/.../Orb.kt`:

`rn/src/orb/__tests__/dynamics.test.ts`

```ts
import { rest, sample, step, type OrbMode, type Palette } from '../dynamics';
const run = (n: number, mode: OrbMode, raw: number) => { let s = rest(); for (let i = 0; i < n; i++) s = step(s, 0.016, mode, raw, null, 1); return s; };
test('rises fast and falls slowly', () => { const loud = run(15, 'listening', 0.33); expect(loud.level).toBeGreaterThan(0.9); let s = loud; for (let i = 0; i < 10; i++) s = step(s, 0.016, 'idle', 0, null, 1); expect(s.level).toBeGreaterThan(0.4); });
test('a broken number never sticks', () => { const s = step(step(rest(), NaN, 'listening', NaN, null, 1), 0.016, 'listening', 0.2, null, 1); expect(Number.isFinite(s.level) && Number.isFinite(s.time)).toBe(true); });
test('the palette is a loop', () => { const p: Palette = [[1, 0, 0], [0, 1, 0], [0, 0, 1]]; expect(sample(p, 1)).toEqual(sample(p, 0)); expect(sample(p, -1e-17)).toEqual(sample(p, 0)); });
```

- [ ] **Step 2:** `rn/src/orb/dynamics.ts`:

`rn/src/orb/dynamics.ts`

```ts
// The orb's motion, the same numbers as OrbDynamics in core/model/Orb.kt (the floating orb uses that one). Pure, so jest tests it.
export type Rgb = [number, number, number];
export type OrbMode = 'idle' | 'listening' | 'thinking';
export type Palette = [Rgb, Rgb, Rgb];
export type OrbState = { time: number; phase: number; level: number; surge: number; intro: number; swirl: number; tint: Rgb; mix: number };
export const rest = (): OrbState => ({ time: 9, phase: 9, level: 0, surge: 0, intro: 1, swirl: 0, tint: [0.36, 1, 0.78], mix: 0 });
export function approach(v: number, to: number, dt: number, tau: number) { 'worklet'; return v + (to - v) * (1 - Math.exp(-dt / tau)); }
export function lerp3(a: Rgb, b: Rgb, t: number): Rgb { 'worklet'; return [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t]; }
/** A colour on the loop a, b, c, a; x in turns. */
export function sample(p: Palette, x: number): Rgb {
  'worklet';
  let f = x - Math.floor(x); if (f >= 1) f = 0;
  const s = f * 3, i = Math.floor(s); let t = s - i; t = t * t * (3 - 2 * t);
  return i === 0 ? lerp3(p[0], p[1], t) : i === 1 ? lerp3(p[1], p[2], t) : lerp3(p[2], p[0], t);
}
export function step(s: OrbState, dtRaw: number, mode: OrbMode, raw: number, tone: Rgb | null, speed: number): OrbState {
  'worklet';
  const dt = Math.min(Math.max(Number.isFinite(dtRaw) ? dtRaw : 0, 0), 0.25), r = Number.isFinite(raw) ? raw : 0;
  const want = mode === 'listening' ? Math.sqrt(Math.min(Math.max(r * 3, 0), 1)) : mode === 'thinking' ? 0.38 : 0;
  const level = approach(s.level, want, dt, want > s.level ? 0.04 : 0.25);
  return {
    time: s.time + dt * speed, phase: s.phase + dt * speed * (1 + 1.6 * level), level, surge: approach(s.surge, 0, dt, 0.5), intro: Math.min(1, s.intro + dt / 2.2),
    swirl: approach(s.swirl, mode === 'thinking' ? 1 : 0, dt, 0.4), tint: tone ? lerp3(s.tint, tone, 1 - Math.exp(-dt / 0.35)) : s.tint, mix: approach(s.mix, tone ? 1 : 0, dt, 0.35),
  };
}
/** The uniforms every orb shader takes (OrbShaders.kt). */
export function uniforms(s: OrbState, px: number, p: Palette, glow: number) {
  'worklet';
  const drift = s.time * 0.02 - 0.18, m = s.mix * 0.7;
  return { iResolution: [px, px], iTime: s.time, iPhase: s.phase, iLevel: s.level, iSurge: s.surge, iIntro: s.intro, iSwirl: s.swirl, iGlow: glow, c0: lerp3(sample(p, drift), s.tint, m), c1: lerp3(sample(p, drift + 1 / 3), s.tint, m), c2: lerp3(sample(p, drift + 2 / 3), s.tint, m) };
}
```

- [ ] **Step 3:** `rn/src/orb/OrbLayer.tsx`. One canvas above all pages. Refs in React Native 0.88 are typed `ComponentRef<typeof View>`, not `View`:

`rn/src/orb/OrbLayer.tsx`

```tsx
import { useIsFocused } from 'expo-router';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ComponentRef, type ReactNode } from 'react';
import { Pressable, StyleSheet, View, type StyleProp, type ViewStyle } from 'react-native';
import Animated, { useAnimatedStyle, useFrameCallback, useSharedValue, withTiming, type SharedValue } from 'react-native-reanimated';
import { Canvas, Fill, Shader, Skia } from 'react-native-skia';
import { Voice } from '../bridge/voice';
import { useLook } from '../design/look';
import { FADE, go, grow, press, useReduced } from '../design/motion';
import { rest, step, uniforms, type OrbMode, type Palette, type Rgb } from './dynamics';

/** The canvas has one size and is scaled, so growing never makes a new surface. */
const FULL = 320;
type Orb = { x: SharedValue<number>; y: SharedValue<number>; size: SharedValue<number>; level: SharedValue<number>; squeeze: SharedValue<number>; show(id: number, x: number, y: number, size: number, mode: OrbMode, tone: Rgb | null): void; leave(id: number): void };
const Ctx = createContext<Orb | null>(null);
export const useOrb = () => useContext(Ctx)!;

export function OrbProvider({ children }: { children: ReactNode }) {
  const x = useSharedValue(0), y = useSharedValue(0), size = useSharedValue(0), level = useSharedValue(0), squeeze = useSharedValue(1), seen = useSharedValue(0);
  const reduced = useReduced(); const [mode, setMode] = useState<OrbMode>('idle'); const tone = useSharedValue<Rgb | null>(null); const holder = useRef(0); const placed = useRef(false);
  const orb = useMemo<Orb>(() => ({
    x, y, size, level, squeeze,
    show(id, cx, cy, s, m, t) {
      holder.current = id; tone.value = t; setMode(m);
      if (!placed.current) { placed.current = true; x.value = cx; y.value = cy; size.value = s; } else { x.value = go(cx, grow, reduced); y.value = go(cy, grow, reduced); size.value = go(s, grow, reduced); }
      seen.value = withTiming(1, { duration: FADE });
    },
    leave(id) { if (holder.current === id) requestAnimationFrame(() => { if (holder.current === id) { holder.current = 0; seen.value = withTiming(0, { duration: FADE }); } }); },
  }), [reduced]);
  useEffect(() => { const s = Voice.addListener('level', (l) => { level.value = withTiming(l.v, { duration: 60 }); }); return () => s.remove(); }, []);
  const box = useAnimatedStyle(() => ({ opacity: seen.value, transform: [{ translateX: x.value - FULL / 2 }, { translateY: y.value - FULL / 2 }, { scale: (size.value / FULL) * squeeze.value }] }));
  return (
    <Ctx.Provider value={orb}>
      {children}
      <Animated.View pointerEvents="none" style={[styles.layer, box]}><Picture mode={mode} level={level} tone={tone} still={reduced} /></Animated.View>
    </Ctx.Provider>
  );
}

function Picture({ mode, level, tone, still }: { mode: OrbMode; level: SharedValue<number>; tone: SharedValue<Rgb | null>; still: boolean }) {
  const { palette, speed, glow, style } = useLook().orb; const colours: Palette = palette;
  const effect = useMemo(() => Skia.RuntimeEffect.Make(Voice.orbShader(style) ?? Voice.orbShader('pearl')!)!, [style]);
  const state = useSharedValue(rest()); const u = useSharedValue(uniforms(rest(), FULL, colours, glow));
  const frame = useFrameCallback((f) => { const s = step(state.value, (f.timeSincePreviousFrame ?? 0) / 1000, mode, level.value, tone.value, speed); state.value = s; u.value = uniforms(s, FULL, colours, glow); }, false);
  useEffect(() => { frame.setActive(!still && mode !== 'idle'); return () => frame.setActive(false); }, [still, mode]);   // at rest it is a still picture and costs nothing
  useEffect(() => { u.value = uniforms(state.value, FULL, colours, glow); }, [palette, glow]);
  return <Canvas style={{ width: FULL, height: FULL }}><Fill><Shader source={effect} uniforms={u} /></Fill></Canvas>;
}

let nextId = 1;
/** Where a page wants the orb. It is also the button: the picture above takes no touches. */
export function OrbSpot({ size, mode = 'idle', tone = null, onPress, testID, label, style }: { size: number; mode?: OrbMode; tone?: Rgb | null; onPress?: () => void; testID?: string; label: string; style?: StyleProp<ViewStyle> }) {
  const orb = useOrb(); const ref = useRef<ComponentRef<typeof View>>(null); const id = useRef(nextId++).current; const focused = useIsFocused(); const reduced = useReduced();
  const place = useCallback(() => ref.current?.measureInWindow((x, y, w, h) => { if (w > 0) orb.show(id, x + w / 2, y + h / 2, size, mode, tone); }), [orb, size, mode, tone]);
  useEffect(() => { if (focused) place(); else orb.leave(id); }, [focused, place]);
  useEffect(() => () => orb.leave(id), []);
  return <Pressable ref={ref} testID={testID} accessibilityRole="button" accessibilityLabel={label} onLayout={() => focused && place()} onPress={onPress} style={[{ width: size, height: size, borderRadius: size / 2 }, style]}
    onPressIn={() => { orb.squeeze.value = go(0.92, press, reduced); }} onPressOut={() => { orb.squeeze.value = go(1, press, reduced); }} />;
}
const styles = StyleSheet.create({ layer: { position: 'absolute', left: 0, top: 0, width: FULL, height: FULL } });
```

- [ ] **Step 4:** `rn/src/ui/Hero.tsx`:

`rn/src/ui/Hero.tsx`

```tsx
import { router, useFocusEffect } from 'expo-router';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, type ComponentRef, type ReactNode } from 'react';
import { BackHandler, Pressable, useWindowDimensions, View, type PressableProps } from 'react-native';
import Animated, { interpolate, useAnimatedStyle, useSharedValue, type SharedValue } from 'react-native-reanimated';
import { scheduleOnRN } from 'react-native-worklets';
import { go, grow, useReduced } from '../design/motion';

type Rect = { x: number; y: number; w: number; h: number; r: number; color: string };
type Hero = { from: SharedValue<Rect>; p: SharedValue<number> };
const Ctx = createContext<Hero | null>(null);
const useHero = () => useContext(Ctx)!;
export function HeroProvider({ children }: { children: ReactNode }) {
  const from = useSharedValue<Rect>({ x: 0, y: 0, w: 1, h: 1, r: 28, color: '#171A21' }), p = useSharedValue(0);
  return <Ctx.Provider value={useMemo(() => ({ from, p }), [])}>{children}</Ctx.Provider>;
}
/** The page behind: sinks back while something grows out of it. */
export function HeroStage({ children }: { children: ReactNode }) {
  const { p } = useHero(); const s = useAnimatedStyle(() => ({ transform: [{ scale: interpolate(p.value, [0, 1], [1, 0.94]) }], opacity: interpolate(p.value, [0, 1], [1, 0.45]) }));
  return <Animated.View style={[{ flex: 1 }, s]}>{children}</Animated.View>;
}
/** A card that can become a page. */
export function HeroCard({ href, color, radius = 28, children, ...rest }: PressableProps & { href: string; color: string; radius?: number; children: ReactNode }) {
  const { from } = useHero(); const ref = useRef<ComponentRef<typeof View>>(null);
  return <Pressable ref={ref} {...rest} onPress={() => ref.current?.measureInWindow((x, y, w, h) => { from.value = { x, y, w, h, r: radius, color }; router.push(href as never); })}>{children}</Pressable>;
}
/** The page that grew out of the card. Its route is a transparent modal without an animation of its own. */
export function HeroPage({ color, children }: { color: string; children: (close: () => void) => ReactNode }) {
  const { from, p } = useHero(); const { width, height } = useWindowDimensions(); const reduced = useReduced(); const leaving = useRef(false);
  const close = useCallback(() => { if (leaving.current) return; leaving.current = true; p.value = go(0, grow, reduced, () => { 'worklet'; scheduleOnRN(router.back); }); }, [reduced]);
  useEffect(() => { p.value = 0; p.value = go(1, grow, reduced); return () => { p.value = 0; }; }, []);
  // only while it is in front: a page above this one gets its own Back, or this one closes underneath it and leaves a dead page over Home
  useFocusEffect(useCallback(() => { const b = BackHandler.addEventListener('hardwareBackPress', () => { close(); return true; }); return () => b.remove(); }, [close]));
  const box = useAnimatedStyle(() => { const f = from.value, t = Math.min(Math.max(p.value, 0), 1); return { left: interpolate(t, [0, 1], [f.x, 0]), top: interpolate(t, [0, 1], [f.y, 0]), width: interpolate(t, [0, 1], [f.w, width]), height: interpolate(t, [0, 1], [f.h, height]), borderRadius: interpolate(t, [0, 1], [f.r, 0]) }; });
  const inside = useAnimatedStyle(() => ({ opacity: interpolate(p.value, [0.15, 0.6], [0, 1], 'clamp') }));
  return <Animated.View style={[{ position: 'absolute', overflow: 'hidden', backgroundColor: color }, box]}><Animated.View style={[{ width, height }, inside]}>{children(close)}</Animated.View></Animated.View>;
}
```

- [ ] **Step 5:** the root layout, in this order. The orb sits above the pages and below dialogs and toasts:

`rn/src/app/_layout.tsx`

```tsx
import '../global.css';
import { Stack } from 'expo-router';
import { GestureHandlerRootView } from 'react-native-gesture-handler';
import { HeroUINativeProvider } from 'heroui-native';
import { LookProvider } from '../design/look';
import { OrbProvider } from '../orb/OrbLayer';
import { HeroProvider } from '../ui/Hero';
const ground = { backgroundColor: '#0C0D12' };
const over = { presentation: 'transparentModal', animation: 'none', contentStyle: { backgroundColor: 'transparent' } } as const;
export default function Root() {
  return <GestureHandlerRootView style={{ flex: 1, ...ground }}><LookProvider><HeroUINativeProvider><HeroProvider><OrbProvider>
    <Stack screenOptions={{ headerShown: false, contentStyle: ground }}><Stack.Screen name="note" options={over} /><Stack.Screen name="live" options={over} /></Stack>
  </OrbProvider></HeroProvider></HeroUINativeProvider></LookProvider></GestureHandlerRootView>;
}
```

- [ ] **Step 6:** the seven Mirage looks (`OrbStyles.all` with `mirage = true`) have no shader of ours. For them `Picture` shows a native view `OrbView` (add it to `ShellModule` as `View("Orb")` a `ComposePart` with `TalktoOrb`, props `mode`, `tone`, reading `VoiceController.micLevel` itself). `Voice.orbShader(style) == null` decides.
- [ ] **Step 7:** without Vulkan (`Skia.gpu.isAvailable === false`) use `OrbView` for every look. In the manifest remove the Play Store filter Skia adds: `<uses-feature android:name="android.hardware.vulkan.version" tools:node="remove" />`.
- [ ] **Step 8: check:** `pnpm --dir rn test`. By hand: open a note card and press Back before it has finished growing: it turns round from where it is. Press Back twice fast: Home stays. With `adb shell settings put global animator_duration_scale 0` everything fades and the orb stands still; put the value back afterwards.
- [ ] **Step 9: tests** `HomeRnTest.back_during_the_transition_returns_to_home_once` and `back_on_a_page_above_a_note_leaves_the_note_open` (open a note, from there `settings?page=` in the old pages, a settings page, Back, Back: the note is in front and usable. This went wrong in the trial).
- [ ] **Step 10:** commit: "The orb above all pages, and cards that grow into pages".

### Task 11: Home

**Files:** `rn/src/app/index.tsx`, `rn/src/ui/{Press,NoteCard,Waveform,Dock,Drawer,Snack,SelectionBar}.tsx`, `app/src/androidTest/java/app/talkto/rn/HomeRnTest.kt`.

**Interfaces:** Consumes everything above. Produces `Press`, `Dock`, `Snack`, `Waveform({ path })` for later phases.

What the page is:

| Part | Exactly |
|---|---|
| Head | the section as `display` ("Notes", "Archive", "Trash", or the label), under it one quiet line: number of notes, and "3 tasks today", which opens Tasks. It shrinks to a 22 sp bar while the list scrolls, from 0 to 96 px |
| Left of the bar | menu button `home-menu`; right: search button `home-search` (opens the old Home's search in this phase, see Step 5) |
| Groups | `sections` from the bridge, the day as a small head, sticky |
| Card | `HeroCard`, radius 28, padding 20. Colour: `card` with the tones mixed in (`tint.dark` or `tint.light`), one colour for one tone, a gradient by words for several (`experimental_backgroundImage`, `linear-gradient(90deg, ...)`, four stops at most). First line: time, tone with its emoji, pin. Then `cardTitle`, then text (three lines; one when compact), or open list items (four, then "+3 more", then "2 completed"), then `#labels`. A picture is 64 dp at the end. A voice note has its `Waveform` with its length. `overflow: 'hidden'` on every rounded part that can be pressed: with a keyboard or a switch Android draws a square focus frame over round corners |
| A note with its own colour and no tone | a 5 dp bar of that colour at the left, no tint |
| Swipe | `ReanimatedSwipeable`, right: pin, left: archive, further left (past 60 %): trash. The colour and icon under the card say which; a light haptic when the choice changes. In Archive and Trash the actions are unarchive or restore, and delete forever (asks) |
| Long press | selects; `SelectionBar` replaces the head: count, close, pin, colour, archive, trash, and a menu with select all, make a copy, copy text |
| Dock | orb 88 in the middle (`OrbSpot`, `new-voice`), left Notetaker (`open-meetings`) and Tasks (`open-tasks`, with today's number), right Write (`new-text`) and Search (`home-search`). Every button has its name under it. While scrolling down the four fold into the orb, which never moves; scrolling up opens them. With TalkBack they stay open |
| Drawer | `ReanimatedDrawerLayout` from `react-native-gesture-handler`, 288 dp, at most 75 % of the width; the same entries, order and ids as today: `drawer-notes`, `drawer-label-<name>`, `drawer-edit-labels`, `new-list`, `home-view`, `drawer-history`, `drawer-words`, `drawer-models`, `drawer-archive`, `drawer-trash`, `drawer-settings` |
| Empty | the texts `empty_*` of `strings.xml`, big, in the middle; on Home an arrow is not needed, the orb is right below |
| Snack | above the dock, six seconds, one at a time, with Undo when `undo` is true (`snack`, `snack-undo`) |
| Trash | a line on top: kept for 7 days, button `trash-empty` that asks |

- [ ] **Step 1:** `Press.tsx`: a `Pressable` that scales with `press`, with `haptic?: 'light' | 'medium'`, role button, at least 48 dp. `Waveform.tsx`: `Home.clip(path)` once per path (keep results in a `Map`, 300 at most), bars as plain views.
- [ ] **Step 2:** `NoteCard.tsx`, `memo` on the row's contents. Test ids: `note-<id>`, `mood-strip` on a tinted card.
- [ ] **Step 3:** the list with `@shopify/flash-list` 2 (`maintainVisibleContentPosition` off, `keyExtractor` by id). New and removed rows move with `move`; only the first eight rows stagger, once per app start.
- [ ] **Step 4:** head, dock, drawer, selection bar, snack.
- [ ] **Step 5:** search in this phase: `open('home?search=1')`. In `AppNav.kt` give `Routes.HOME` an argument `search` (default false) and `HomeRoute` a parameter `searching: Boolean = false` that sets the initial value of its `open` state. Leaving that page goes back to the new Home. In `Ported.has` and `nav.ts` a route `home?search=1` counts as old.
- [ ] **Step 6: tests** (`HomeRnTest`, emulator). Each case of the old Home tests must appear here. Fill this table in `PROGRESS.md` while you write them, old test on the left, new on the right; nothing may be missing: `HomeNotesTest`, `HomeSelectionTest`, `HomeToneTest`, `HomeBarTest`. `HomeSearchTest` stays on the old page until phase 2. Add: `ten_thousand_letters_and_none_at_all`, `bangla_title_is_not_cut` (the text's visible height is at least its line height), `text_at_200_percent_keeps_the_orb_free` (`settings put system font_scale 2.0`, put back after), `swipe_left_archives_and_undo_brings_it_back_pinned`, `the_orb_does_not_move_when_the_dock_folds`.
- [ ] **Step 7: check:** all of them, `pnpm --dir rn test`, `node rn/scripts/tags.mjs ui/home` (only the search tags of `SearchStart.kt` and `EditLabelsScreen.kt` may be missing), then look at it: dark and light, two themes, 0, 3 and 500 notes (`UpgradeTest.seed` several times), Bangla and English, compact and not.
- [ ] **Step 8: show it.** Take screenshots of Home in dark and light and a short screen recording of the orb and a card (`adb shell screenrecord`), save them in `docs/screenshots/2.0-p1/`, and send them to the user with one question: is this the direction? The user has rejected looks before (0.9, 1.1.1), so they see it early. Go on with Task 12 meanwhile; what they say goes into `PROGRESS.md` and is done before Task 14.
- [ ] **Step 9:** commit: "The new Home".

### Task 12: The recording card and the messages

**Files:** `rn/src/ui/VoiceCard.tsx`, in `_layout.tsx` under `OrbProvider`.

- [ ] **Step 1:** the behaviour of `VoiceHost.kt`, in React Native. Not shown on the live page, on `/old`, or (for a Tasks recording) on Tasks:

| State | Shown | Ids |
|---|---|---|
| recording | small orb, "Listening" or "Paused", the time (amber from 9:30), Stop; tap opens the live page | `voice-card`, `voice-stop` |
| transcribing | "Transcribing…" | `voice-card` |
| done, not for Tasks | `voice_saved` or `voice_saved_tone`, action Open; `acknowledge()` after 6 s or on tap | `voice-message` |
| failed | the text of its reason (`Failure.message()` in `ui/voice/VoiceModelChip.kt` maps them); for Engine and Empty with a saved recording the action is "Try another model" with a list (`retry-<id>`), and an Engine failure does not go away by itself; for Language the action is Models | `voice-message` |
| no model | `voice_no_model`, action Models | `voice-message` |

- [ ] **Step 2:** tests in `VoiceRnTest` with the demo engine: `a_finished_recording_says_so_and_opens_the_note`, `a_failed_one_offers_another_model` (make `VoiceController.sourceFactory` give silence for the Empty case), `without_a_model_it_leads_to_the_models_page`.
- [ ] **Step 3:** commit: "What a recording is doing, on every new page".

### Task 13: Would Reanimated 4.9 be better?

Half a day at most, on a throwaway branch `rn/spike-reanimated-49`. The default is **no**.

- [ ] **Step 1:** set `react-native-reanimated` 4.9.0 and `react-native-worklets` 0.15.0 (the pair HeroUI recommends), `pnpm install`, build. If it does not build or Expo's `expo-modules-core` complains about worklets, write the message in `PROGRESS.md` and stop.
- [ ] **Step 2:** replace `HeroCard`/`HeroPage` by `sharedTransitionTag` and `SharedTransitionBoundary` for the card only. Measure both on the same phone: 20 openings and closings of a note, `dumpsys gfxinfo` late frames and the 95th percentile, and look at an interrupted Back.
- [ ] **Step 3:** decide by numbers: move only if late frames fall by a third or more **and** Back can still be interrupted. Write the numbers and the decision in `PROGRESS.md` on `rn/phase-1` and commit: "Reanimated 4.9: measured, and the decision". Delete the branch `rn/spike-reanimated-49`.

### Task 14: Close the phase

- [ ] **Step 1:** the release build shrinks code (R8). In the trial the minified build started and showed Home without any extra rule; recording, the editor and old pages were only tried in the debug build. Add to `app/proguard-rules.pro` what a crash proves is missing, nothing by guess. Walk through every page of this phase in the `-Perf -Emulator` build; tests cannot run on it.
- [ ] **Step 2:** `versionCode = 20`, `versionName = "2.0.0-p1"`.
- [ ] **Step 3: build everything:** `pwsh scripts\rn\build.ps1 -Release`. Note the APK size next to 1.1.4's 156 MB.
- [ ] **Step 4: all tests**, emulator running, each line on its own:

```powershell
.\gradlew.bat :core:model:test :core:designsystem:testDebugUnitTest
pnpm --dir rn tsc; pnpm --dir rn test; node rn/scripts/strings.mjs --check
.\gradlew.bat :app:assembleDebugAndroidTest
adb -e install -r app\build\outputs\apk\debug\app-debug.apk; adb -e install -r app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
adb -e shell am instrument -w -e notClass app.talkto.upgrade.UpgradeTest app.talkto.debug.test/androidx.test.runner.AndroidJUnitRunner
```

- [ ] **Step 5: upgrade test.** On the emulator `pwsh scripts\rn\upgrade.ps1`: `seed`, `remember`, `install`, `compare` all say ok. Then open the app and look at five notes, the theme, the reminder in `adb -e shell dumpsys alarm`, and the tasks widget. Then the two signed release builds, by eye, because a release build cannot be read from outside: install `rn-baseline\talkto-1.1.4-release.apk`, make three notes and change the theme by hand, `adb -e install -r` the new release APK, look. (The emulator is x86_64: build both with `-PemulatorAbis`; the 1.1.4 one in `..\talkto-base`.) Last the way back: `adb -e install -r rn-baseline\talkto-1.1.4-back-debug.apk`, then `upgrade.ps1 -Only compare`.
- [ ] **Step 6: a real phone.** Ask the user to connect the K50i (and the X200 if they want). Install with `-r` over the debug app, `remember` before and `compare` after. Then by hand: record a note, open it, keyboard in another app, floating orb from the launcher, tile, a reminder two minutes ahead, share a picture into the app.
- [ ] **Step 7: numbers:** `build.ps1 -Perf` (with `-Emulator` for the emulator), install, `measure.ps1 -Label p1` on the same devices as the baseline. Targets: cold start to list at most 1.3 times the baseline, memory on Home at most 200 MB more (the trial needed 190 on the emulator), late frames at most one point more, tile tap to recording not slower, first words not slower. A missed target is written as missed, with the reason, and one honest try to fix it. On each phone also dictate once with the biggest speech model and read one short meeting with the best writing model, with the window open: both must still be allowed to load (`MeetingGate`), as in 1.1.4.
- [ ] **Step 8:** write the end report (below) into `PROGRESS.md`, add the React Native section to `CLAUDE.md` (build commands, the traps of `PLAN.md` section 3, where bridges live), commit, tag `v2.0.0-p1`. Do not push and do not publish a release unless the user asks.

## Exit report (fill in, never leave a line out)

| | Result |
|---|---|
| Build (debug, release), APK size | |
| JVM tests, jest tests, app tests: passed / failed / skipped | |
| Upgrade test: emulator debug, emulator release, phone | |
| Installed on (device, Android version) | |
| Numbers against 1.1.4 | |
| **Works** (each seen running, say where) | |
| **Failed** | |
| **Not tested** (and why) | |

Old pages still in use after this phase: search, live page, editor, labels, tasks, settings, models, dictations, word list, Notetaker, first run. The app is complete with them.
