# talkto for Android

Voice-first notes with fully local speech-to-text that also hears how you said it. No account, no cloud, no sync. See `REPORT.md` for what works and what is untested, `docs/plans/` for the plan.

**Install:** download the APK from the latest GitHub release and open it on an ARM64 Android 10+ phone (allow "install unknown apps" for your browser). Take a set of models when talkto asks (Light is 0.5 GB, Everyday about 3.3 GB), then use the mic button. Speech needs a phone with ARMv8.2 dot-product and FP16 (most phones from 2019 on).

## 1.1.4: laughs and coughs are not words
- **Noise stays out while you record.** Laughs, coughs, sneezes, sighs and other sounds no longer turn into words, whichever speech model you use: in dictation, the voice keyboard and the Notetaker. Of 299 real ones, Parakeet v2 used to write words for 46 and now does for 12; Whisper Tiny went from 299 to 16.
- **Whispers, quiet voices and slow speech are still heard.** How it was measured, and its limits: `docs/results/noise-eval.md`.
- "Um", "hmm" and "ha ha ha" are left out of the text.
- A recording in which no words were found stays in History, where it can be heard again.

## 1.1.3: safer dictation
- **The app no longer closes while you talk.** In 1.1.0 to 1.1.2 this could happen when new words started on a new line, and the recording was lost.
- **"Remind me" always sets a reminder** when you also say when; the writing model could lose it. Times written as words ("tomorrow at five PM") are understood. Noise no longer fills a note with "no, no, no".
- A new note is ready to type in, and Undo stays above the keyboard.

## 1.1.2: a calmer home screen
- **Search that helps you look.** Tap the search bar to see your voice notes, lists, pictures, moods and colours, each with how many there are. Type, and the found words are marked in every note.
- **One toolbar, with names.** Notetaker, Tasks (with the number for today) and a new note float at the bottom, and the orb stands beside them. While you read on, the toolbar folds away and only the orb stays.
- **Notes in groups, one for each day.**
- **The Notetaker's search is an icon** in its top bar. A meeting found by something that was said shows that sentence.
- **One job for each font:** handwriting only for meeting names and the headings on a meeting's page, the typewriter font only for clocks and places in a recording.

| Home | Light | Search | Found |
|---|---|---|---|
| ![Home](docs/screenshots/1.1.2/home.png) | ![Home in light mode](docs/screenshots/1.1.2/home-light.png) | ![The search before a word is typed](docs/screenshots/1.1.2/search.png) | ![Found notes with the words marked](docs/screenshots/1.1.2/found.png) |

## 1.1: a notepad, model sets, no waiting
- **The Notetaker looks like a notepad:** ruled lines the words stand on, a red margin with the times, handwritten headings, highlighter marks for what matters. White paper in light mode, dark paper in dark mode.
- **Models are chosen as a set.** Take one (Everyday, Light, Feelings, Many languages, Biggest) and English, Bangla, writing and the Notetaker are all taken care of. Or change one of the three yourself. Nothing is downloaded before you have seen its name, its job and its size.
- **Downloads go on when you leave talkto**, one after another with one bar, and warn you on mobile data.
- **The orb answers at once.** The model loads from the moment you touch it, and your voice is written as ink until its words take its place.
- **Kitten works with Auto-detect** again.

| The list | A meeting | What was said | Models |
|---|---|---|---|
| ![Notepad list](docs/screenshots/1.1/list.png) | ![Notepad page](docs/screenshots/1.1/page.png) | ![Transcript](docs/screenshots/1.1/transcript.png) | ![Model sets](docs/screenshots/1.1/models.png) |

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
Starting a voice note opens a full-screen page: waves behind you, your words appearing as you speak in very big type, coloured by the tone the model hears (red for anger, yellow for laughing...). A floating orb (Settings, "Floating bubble") starts a note from any app; a home-screen widget, a launcher shortcut and the Quick Settings tile do the same. Tone colours need the Feelings set of models.

