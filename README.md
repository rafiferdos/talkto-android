# talkto for Android

Voice-first notes with fully local speech-to-text that also hears how you said it. No account, no cloud, no sync. See `REPORT.md` for what works and what is untested, `docs/plans/` for the plan.

**Install:** download the APK from the latest GitHub release and open it on an ARM64 Android 10+ phone (allow "install unknown apps" for your browser). Open **Models**, download Kitten Small (about 583 MB), then use the mic button. Speech needs a phone with ARMv8.2 dot-product and FP16 (most phones from 2019 on).

## 1.0: Notetaker
Record a meeting and get notes that are written on the phone, with no account and no server:

- **Summary first**, then decisions, actions with who and when, and open questions. Tap any statement to hear the moment it came from.
- **Important lines are coloured** in the transcript: decision, action, open question, key point, and moments you marked yourself.
- **Speakers are told apart.** Rename one once and it changes everywhere.
- **It notices meetings.** When a call or a calendar meeting starts, the floating orb asks whether to record. It never records without a tap.
- **English, Bangla, or both** in one meeting.
- **You decide when it works:** a quick summary now and a better one when the phone is free, only when it is free, only on the charger, or when you press the button. You choose how much memory stays free for your other apps.
- Player with speeds and skip-silence, your own notes, search, "ask this meeting", actions sent to Tasks, export to Markdown.

| Transcript | Summary | It notices a meeting | You decide |
|---|---|---|---|
| ![Coloured transcript](docs/screenshots/1.0/transcript.png) | ![Summary](docs/screenshots/1.0/summary.png) | ![Meeting detected](docs/screenshots/1.0/noticed.png) | ![Record this meeting?](docs/screenshots/1.0/ask.png) |

**What to expect.** The models are separate downloads of about 3.3 GB together (Settings, Notetaker, or the Models page). Recording during a call needs talkto's accessibility service, and a phone may still keep the other person's voice away from the microphone, even on loudspeaker: then only your side is written down (the test phone, a Redmi K50i, did so in a pretend call). Meetings in a room and meetings on a laptop beside the phone have no such limit. Always tell the others that you are recording. Measured accuracy, times and memory are in [`docs/results/meeting-eval.md`](docs/results/meeting-eval.md) and [`docs/results/call-recording.md`](docs/results/call-recording.md).

## 0.3: speak and watch
Starting a voice note opens a full-screen page: waves behind you, your words appearing as you speak in very big type, coloured by the tone the model hears (red for anger, yellow for laughing...). A floating orb (Settings, "Floating bubble") starts a note from any app; a home-screen widget, a launcher shortcut and the Quick Settings tile do the same. Tone colours need the Small or Medium model.

