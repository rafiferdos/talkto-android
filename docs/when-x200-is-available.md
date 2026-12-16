# When the Vivo X200 is available for USB testing

Everything built so far was tested on the PC and the emulator only. The emulator has no real microphone, no OriginOS, and its speech runs on an x86_64 CPU, so the items here are the ones only the phone can answer. When you have the phone for an hour, do the steps in order. Step 2 is automatic.

## 0. Before you plug it in (2 minutes)
- On the phone: Settings > About > tap the build number 7 times; Developer options > USB debugging on (also "Install via USB" and "USB debugging (Security settings)" if OriginOS shows them). Keep the screen on and unlocked; Developer options > Stay awake.
- Settings > Battery: set **talkto (debug)** to "No restrictions" and allow autostart and background activity, or OriginOS freezes it (`am_app_frozen`) and the timings and reminders come out wrong.
- Free about 6 GB of storage (models download inside the app) and use Wi-Fi.
- On the PC: close the emulator (`adb emu kill`). Only `app.talkto.debug` is ever touched, never the real `app.talkto` install.

## 1. Plug in and check
```
adb devices                              # the X200 must say "device", not "unauthorized"
adb shell getprop ro.product.cpu.abi     # arm64-v8a
```

## 2. Run the automatic checks
```
pwsh scripts\x200-checks.ps1
```
It finds the phone (ignores the emulator), stops if it is not arm64, builds and installs the debug app, then runs `EngineBenchActivity` for each speech model (Kitten Small and Tiny, Parakeet, IndicConformer, FastConformer, Bangla Vosk, Omnilingual 300M and 1B, Dolphin) on the English and Bangla fixtures, 3 warm runs each, downloading a model the first time. Result: `docs/results/x200-bench.md` (cold ms, warm ms, peak memory, the text returned). A model that fails prints why. Expect 20 to 40 minutes, mostly downloads. Do not touch the phone while it runs.

What it settles:
- the real time per model on the phone (the Models page cards say "x real time (PC)" until "Measure on this phone" is used in the app);
- whether `fastconformer-bn` and `indic-bn` work on arm64 (both loaded and ran on x86_64);
- the short-clip first-word question for IndicConformer (`bn-a` is 5.4 s; on the emulator its output lacked the leading "আমি").

After it finishes, in the app: Models page > **Measure on this phone** with the Bangla models downloaded, and copy those numbers into `x200-bench.md`.

## 3. By hand (about 40 minutes), in this order
1. **One process, three engines.** In the debug app download Kitten Small, one Bangla model and the cleanup model Gemma 4 E2B. Dictate an English note, a Bangla note with AI cleanup on, then another English one, without leaving the app. Nothing should crash or run out of memory. Only then set `phoneTested = true` for that Bangla model in `Catalog.kt`.
2. **Bangla punctuation.** Smart cleanup on; say a Bangla sentence and a Bangla question: । and ? appear and no word changes. Note the extra seconds.
3. **Live type** (`docs/phone-checklist.md` P9): WhatsApp or Messenger, typing only, never Send.
4. **Reminders** (P7, P8): a reminder 5 minutes ahead, lock the phone, wait; with "Alarms & reminders" on and off; restart the phone with one pending.
5. **Bubble, tile, keyboard, accessibility** (P5, P9): the overlay permission is a "Floating window" switch in Settings.
6. **Models page on the real screen:** language switch, In use, Switch, a download with cancel, meters readable in sunlight.
7. Everything else in `docs/phone-checklist.md` (P5 to P10).

## 4. What to send back
`docs/results/x200-bench.md`, anything that failed with its exact message, and the answers to the checklist items. They go into `docs/deviations.md` and the "not tested" list in `REPORT.md` (phase 12 does that).

## Known limits
- The bench uses 5 to 10 second fixtures; real dictations are longer.
- No Whisper model is offered for Bangla (74 to 117 % CER on the PC). Whether raising sherpa's Whisper token limit helps large-v3 was never measured.
- Two older emulator tests fail in the current emulator session, on the P9 commit as well as P10: `LivePipelineTest.a_failed_sentence_after_the_edit_hears_only_the_audio_after_the_head` and `TasksScreenTest.swiping_right_finishes_and_undo_brings_it_back`. Worth a look in phase 12.
