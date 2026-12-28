# React Native: where it stands

Read this first in every new session. Whoever works on a phase keeps it true: after each task, one line.

**Now:** plan written, nothing started. **Next:** phase 1, task 0.

| Phase | Branch | State | Tag |
|---|---|---|---|
| Plan | `main` | written 2026-12-28, waits for the user's yes | |
| 1 Foundation | `rn/phase-1` | not started | |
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
| 1.0 Branch and safety copies | | |
| 1.1 Measure the old app | | |
| 1.2 The upgrade test | | |
| 1.3 The older build tools | | |
| 1.4 Expo in the build | | |
| 1.5 The spike (go or no-go) | | |
| 1.6 Colours, type, words, motion | | |
| 1.7 Ways into the app | | |
| 1.8 The old pages in the new window | | |
| 1.9 The Home bridge | | |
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

Not measured yet (phase 1, task 1).

| Device | First frame | List on screen | Memory on Home | Only the orb | Within 8 ms | Late | Orb to recording | Recording to words | Words to screen | Tile to recording |
|---|---|---|---|---|---|---|---|---|---|---|

Release certificate SHA-256 of 1.1.4:

## Old tests and their new ones

Filled in while the pages are ported. An old screen test is deleted only when every case has a new one here.

| Old test | Case | New test |
|---|---|---|

## Open

- For the user: is about 190 MB more memory with the window open acceptable (`PLAN.md` section 8)? To be decided with the phone numbers of phase 1.

## What the user said about the look

Nothing yet.

## Log

- 2026-12-28: plan written. Trial build in a throwaway copy outside the repo; results in `PLAN.md`, section 3. On the emulator: speech with the demo voice, the native editor, an old page, and an update from 1.1.4 with all data equal. Measured there: list on screen 857 ms against 658 ms, memory on Home about 240 MB against 50 MB.
