# N0: Vivo X200 (V2415A, OriginOS 7, Android 17), measured 2026-12-15

Engine: Kitten Small enhanced, int4, `{"runtime":"native","threads":performance cores}`, clip `tts-10s` (9.855 s of speech), run inside the visible debug app
(`EngineBenchActivity`, debug source set). Reference text was transcribed exactly, with `[Pause_medium]` tone tags.

| run | time |
|---|---|
| cold (includes loading the model) | 3869 ms, and 6706 ms on a second launch |
| warm | 2419, 2125, 2202 ms, and 1990, 1910 ms |
| real-time factor (warm) | about 0.2 (2.1 s for 9.9 s of speech) |
| peak resident memory (VmHWM) | 1.59 to 1.72 GB |

So a sentence of 3 to 5 s is final in roughly 1 s after the pause, and the 0.8 s partial preview of an open sentence costs about the same as a final.
Kitten Tiny and Medium were not run (packs not on the phone). The other desktop models do not exist in the Android build yet (N4).

## Findings
- **The instrumented spike cannot run on this phone.** OriginOS's app freezer froze the test process 3.6 s after the model loaded
  (`am_app_frozen ... from fast_freezer`) and then killed it ("Process crashed"), with or without a deviceidle whitelist. Anything that must run on the
  X200 runs inside a visible app (`EngineBenchActivity`). The system freezer setting was deliberately not changed.
- **Spike A, bubble records in the background: works.** `BubbleService` is promoted to `specialUse|microphone` while talkto is on screen (dumpsys:
  `types=0x40000080`). Later, from the launcher, a tap on the bubble starts `VoiceController.startHere()` inside that service: the orange microphone
  indicator lights, live sentences appear in the overlay panel, and a second tap stops, saves a voice note and copies the text. No activity is shown.
- **Spike C, blur over other apps: works.** Twelve stacked `Dialog` windows of type `TYPE_APPLICATION_OVERLAY`, each with `setBackgroundBlurRadius(8 px)` and
  heights from 55% of the screen down to 1/12 of that, blur the launcher and a media player progressively (top blurriest).
- **Spike B, `VoiceTrampolineActivity` fallback: written, not exercised.** It is only used when Android restarts the bubble service in the background
  and the service therefore has no microphone type. Not reproduced on the phone yet.
- The overlay permission is a separate "Floating window" switch on OriginOS; `appops set` does not change it.
