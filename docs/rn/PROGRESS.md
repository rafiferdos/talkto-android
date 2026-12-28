# React Native: where it stands

Read this first in every new session. Whoever works on a phase keeps it true: after each task, one line.

**Now:** phase 1 running (the user said yes on 2026-12-28). **Next:** the first task below without a tick.

| Phase | Branch | State | Tag |
|---|---|---|---|
| Plan | `main` | written 2026-12-28, approved 2026-12-28 | |
| 1 Foundation | `rn/phase-1` | running | |
| 2 Core flows | `rn/phase-2` | not started | |
| 3 The rest | `rn/phase-3` | not started | |

## How to go on after /clear

1. Read this file, then the file of the current phase. `PLAN.md` sections 3, 5, 6 and 7 if you have not seen them.
2. `git status` and `git log --oneline -5` must agree with the table below. If they do not, believe git and correct this file.
3. Take the first task without a tick. Do its steps in order. Tick a step only after its check has passed.
4. After each task: tick, one line in the log, commit.
5. Stop and tell the user when a check cannot be made to pass, when a phone is needed, or when something asks for a decision that is theirs (look, their own data, publishing).

## Tasks

| Task | State | Commit |
|---|---|---|
| 1.0 Branch and safety copies | done | 5ae0905 |
| 1.1 Measure the old app | done | 6d096f9 |
| 1.2 The upgrade test | done | 2eebc47 |
| 1.3 The older build tools | done | d963101 |
| 1.4 Expo in the build | done | 681931f |
| 1.5 The spike (go or no-go) | passed with the demo voice; real model on a phone not yet tried | |
| 1.6 Colours, type, words, motion | done | |
| 1.7 Ways into the app | done; tap-to-recording against 1.1.4 is measured in 1.14 (perf builds) | |
| 1.8 The old pages in the new window | done | |
| 1.9 The Home bridge | done; the 500-note timing is taken in 1.11, when a page listens | |
| 1.10 The orb and the transitions | | |
| 1.11 Home | | |
| 1.12 The recording card | | |
| 1.13 Reanimated 4.9? | | |
| 1.14 Close phase 1 | | |
| 2.1 Live words | | |
| 2.2 The recording page | | |
| 2.3 Nothing is lost | | |
| 2.4 Search | | |
| 2.5 The note's words and bridge | | |
| 2.6 The editor | | |
| 2.7 Refine, hear again, labels | | |
| 2.8 The tasks bridge | | |
| 2.9 The Tasks page | | |
| 2.10 The settings bridge | | |
| 2.11 The Settings pages | | |
| 2.12 Models | | |
| 2.13 Look at it as a person | | |
| 2.14 Close phase 2 | | |
| 3.1 Dictations, word list | | |
| 3.2 Notetaker list, recording page | | |
| 3.3 The meeting page | | |
| 3.4 Links between pages | | |
| 3.5 First run | | |
| 3.6 Old pages out | | |
| 3.7 The finish | | |
| 3.8 Speed and memory | | |
| 3.9 Everything once more | | |
| 3.10 Documents | | |

## Baseline (1.1.4)

Taken 2026-12-28 with `scripts/rn/measure.ps1` (raw lines in `measurements.jsonl`), release-like build (`-Pperf -PminifyDebug`), 10 cold starts, middle value.

| Device | First frame | List on screen | Memory on Home | Only the orb | Within 8 ms | Late | Orb to recording | Recording to words | Words to screen | Tile to recording |
|---|---|---|---|---|---|---|---|---|---|---|
| Emulator API 36, 128 notes | 290 ms | 338 ms | 47 MB | not measured (emulator has no orb permission) | 0 % (p50 17 ms, p95 31 ms) | 1.39 % | not measured (demo voice) | not measured (demo voice) | not measured (demo voice) | not measured (demo voice) |

Release certificate SHA-256 of 1.1.4: `9f45026b530d213e53177f4856b1db218e61c958ef4d62a2aab60c8edc107fc0`

## Old tests and their new ones

Filled in while the pages are ported. An old screen test is deleted only when every case has a new one here.

| Old test | Case | New test |
|---|---|---|

## Open

- Baseline on a phone: not measured. The X200 had the measuring build installed but the user was using the phone.
- For the user: is about 190 MB more memory with the window open acceptable (`PLAN.md` section 8)? To be decided with the phone numbers of phase 1.

## What the user said about the look

Nothing yet.

## Rulings made while running

- `mix()` is in `rn/src/design/mix.ts` (re-exported by `look.tsx`): jest cannot load Uniwind. Cost if wrong: none.
- This file is the progress ledger of the executing-plans skill (no second ledger under `.superpowers/`). Cost if wrong: none.
- `docs/rn/` was untracked on `main`; it is committed first on `rn/phase-1`. Cost if wrong: the plan is on the branch, not on `main`, until merged.
- Upgrade test, task 2 step 4: with the same APK `compare` stops at the version check, so `version.txt` was set to 1 for the proof. It then named the changed file. Cost if wrong: none.
- Task 2 `seed` run four times stops at the word list in runs 2 to 4, after it has written the notes: 128 notes, tasks and meeting once. Cost if wrong: none for measuring.

- Tasks 7 and 8 are one commit: the reminder, note and meeting tests need the old pages. Cost if wrong: none.
- Task 7: "before JavaScript" is measured as "before JavaScript first asked for a launch" (`Launches.asked`): the JavaScript context object exists before any code runs in it. Debug build, emulator, real tile: recording service about 0.7 s after the tap, JavaScript 0.9 s later. Cost if wrong: the order is checked a little more loosely than the plan asked.
- Task 7: the reminder test reads the sheet's own words: a bottom sheet is its own window, where test ids are not resource ids. Cost if wrong: none.
- Task 8: added `Voice.current()` (a page that listens late would miss a recording begun by the tile), first run uses `router.replace`, home uses `dismissTo`, and Back from a page with nothing under it closes the app. Cost if wrong: small.
- Task 8, a bug found: an old page was composed again after `dispose()` and its Back handler then took every later Back. `ComposePart.dispose` empties the content first; `OldPagesRnTest.back_still_works_after_several_old_pages` failed without the fix and passes with it.
- The placeholder Home has a button per page (`go-*`, `new-text`) until task 11 replaces it. Cost if wrong: none.
- Task 9: the time from `page()` to the JavaScript listener is measured with the real Home in task 11; nothing listens before that. Cost if wrong: a slow page is found two tasks later.
- Security review after tasks 7 and 8, both fixed with a test that failed first: an intent replayed from Recents is ignored, and `+native-intent.ts` sends every outside link to Home. Cost if wrong: none.

## Log

- 2026-12-28: plan written. Trial build in a throwaway copy outside the repo; results in `PLAN.md`, section 3. On the emulator: speech with the demo voice, the native editor, an old page, and an update from 1.1.4 with all data equal. Measured there: list on screen 857 ms against 658 ms, memory on Home about 240 MB against 50 MB.
- 2026-12-28: tasks 0 to 5. 684 JVM tests pass on Gradle 9.6.1. On the emulator the button records, words arrive, Stop saves a note. Real model on a phone: not tested yet.
- 2026-12-28: tasks 6 to 8. On the emulator: LaunchRnTest 6, WithoutReactTest 3, OldPagesRnTest 2 pass; the quick tile, every old page, a dialog, the picture picker, a live theme change and a true first start checked by hand.
