# Phone-only checks (Vivo X200), 0.7

When the phone is on USB, start with `docs/when-x200-is-available.md` and `pwsh scripts 0-checks.ps1` (the automatic part); this file is the long list.

Queued because the phone is not connected and speech does not run on the emulator. `phoneTested` stays false until these pass.

## P1
- Keyboard (IME) dictation: say a sentence in Messages (type into the draft, never Send); open History: the dictation has an audio file and plays.
- Keyboard dictation with language Bangla and the model set to Kitten: the keyboard says the model cannot hear the language and nothing is typed.
- Voice into a formatted note (bold a word first, then press the editor mic and speak): the new words show at once and stay after leaving and reopening the note; "Hear again" plays the old and the new speech.
- Notifications denied (Settings > Apps > talkto > Notifications off), microphone allowed: the mic starts recording (the logic is covered by `VoiceStarterTest`; this checks the real system dialog).

## P2
- Trace launcher icon on the X200 (OriginOS): circle and squircle masks do not clip the strokes, and the themed (monochrome) icon is readable.
- Trace as the notification small icon (recording service and reminders) is legible in the real status bar.

## P3
- Voice note on the X200 with Kitten Small: the tone lens paints underlay and emoji over the words; typing in the middle of a toned sentence keeps its colour; toggle off shows the same words.
- Model chip > "Hear this again": pick Kitten Medium or a sherpa model on a real recording; preview, Apply, Undo; real timing and memory with Kitten + the cleanup model loaded.
- Bangla note: the chip sheet greys out Kitten ("can't hear Bangla").

## P5
- Live page on the X200 with Kitten Small: pause after two spoken sentences; the pencil shows a ring for the real time Kitten needs to finish the last sentence, then turns into the pencil. Measure that wait (it was not measurable on the emulator, which has a fake engine).
- Edit a word, resume, speak, finish: the note is the edit plus the new words, the tones of the untouched sentences are still painted in the editor.
- Pause, edit, press the back arrow (minimise) and come back: the edit is still there. Stop the recording from the notification while the keyboard is open: the edit is saved.

## P6
- Refine sheet on the X200 with a downloaded cleanup model: each quick action (Polish, Shorter, Organize, Fix grammar, Message, Summarize, Translate) on an English and a Bangla note; note the real time and whether the Translate output is cut off (output budget `len*3+128`).
- Free prompt: tap the mic, say "make it shorter", tap again; the words land in the field and Run works. Check the microphone is free after Stop.
- Create a style, use it, reorder it by long-pressing the handle, edit it, delete it; the same list shows in Settings > AI.
- Apply, then Undo: the old text and its formatting come back; the tone colours still sit on the right sentences after Apply.

## P7
- Reminder on the X200: create a task with a reminder 2 minutes ahead (from the debug alarm test or, once P8 lands, by voice); lock the screen and wait: the notification arrives on time with Done, Snooze 10 min, Snooze 1 h. Do it with the "Alarms & reminders" switch on and off (Settings > Apps > talkto): off means it may be late (note by how much), and OriginOS battery limits (autostart off, background freeze) may stop it; note what you had to change.
- Restart the phone with a pending reminder: it still fires (the boot receiver). Change the time zone: it still fires at the right local time.
- Task extraction with a cleanup model on the phone: say "buy milk tomorrow and remind me to call mom at 6 pm" (English) and a Bangla sentence; note how long the model takes (`TaskExtractor` gives it 768 output tokens) and whether constrained decoding worked or the retry without it ran (logcat); the plain reader is the fallback and is measured on the PC.


## P8
- Tasks by voice on the X200: tap the orb on the Tasks page and say "buy milk tomorrow and remind me to call mom at 6 pm" with Kitten and, once with the cleanup model on, once with it off. Check two tasks, a bell only on the second, and the time it takes from Stop to the strip (model path vs plain reader).
- Say a Bangla sentence ("কাল সকাল ১০টায় ডাক্তারের কাছে যেতে হবে, মনে করিয়ে দিও") and a Romanised one ("kal bazar korte hobe"): titles and dates.
- The permission sheet on a fresh install: Allow notifications (system dialog), Alarms and reminders opens the system page; coming back shows both "Allowed" without reopening the sheet.
- Reminder under Doze on the X200: set a reminder 5 minutes ahead, lock the phone and leave it; the notification arrives (with and without the "Alarms & reminders" permission). Tap it: the Tasks page opens with that task's sheet. Done and Snooze from the notification change the page.
- Swipe both ways on the real screen (gesture conflicts with the back gesture at the screen edge), Undo from the strip.
- Make tasks from a long voice note and from the Refine sheet with the cleanup model: time, and whether the 768-token budget is enough.
- Leave the Tasks page while recording (home gesture, back): the recording continues, the card brings you back to the Tasks page, and the tasks appear.

## P9
- Live type in WhatsApp and Messenger (typing only, never Send): turn on talkto in Accessibility, tap a message box, long-press the bubble > Live type, speak three short phrases with a pause between each. Each phrase should appear in the box about a second after the pause (note the delay), with a space before it and a capital after a full stop. Stop with a tap on the orb; nothing is typed twice and nothing is sent. Do not press Send.
- Same in Bangla (no capital, a space between phrases) and in a field that already holds text (the phrase goes at the cursor).
- Move to another chat or field while speaking: typing stops, a toast says the rest is copied, and pasting gives the words said after you left.
- Live type with the accessibility service off: the item reads "Turn on Live type" and opens Accessibility settings. A password field is never typed into.
- Note whether the fast cut (400 ms of quiet, 5 s longest) splits a normal sentence too often with Kitten on the phone; the numbers are in `Segmenter.fast()`.

## P10
- Run every new or re-ranked Bangla model on the X200 through `EngineBenchActivity` (`am start -n app.talkto.debug/app.talkto.gallery.EngineBenchActivity -e model <id> -e clip <fixture> -e lang bn --ei runs 3`, logcat tag `Bench`), **together with Kitten and the cleanup model in one process**, before its card loses "Tested on a computer; not yet tried on a phone." (`phoneTested` stays false until this is done). The PC numbers on the cards (CER, WER, x real time) are from `scripts/eval-bangla.ps1`; the phone's real time per model is the unmeasured part.
- The Models page on the real screen: the language switch (English / বাংলা / All) starts on the Settings language; the "In use" block names the model that hears the next recording; Switch changes it; a download shows its line, percent and cancel, and cancelling keeps the `.part` file for the next try. Check the three meters are readable in sunlight.
- Bangla punctuation: with Smart cleanup on and a downloaded multilingual cleanup model (Gemma 4 E2B), dictate a Bangla sentence and a Bangla question into a note: the sentence ends with । and the question with ?, no word changed. Note how often the small model changes a word (the guard keeps the spoken words when it does) and the time it adds.
- "Measure on this phone" on the Models page with the Bangla models downloaded: the "x real time (this phone)" figure replaces the PC one on each card.
- Short Bangla clips with IndicConformer: say a five-second sentence ("আমি আগামীকাল সকালে ঢাকায় যাব এবং বিকেলে একটি গুরুত্বপূর্ণ বৈঠকে অংশ নেব") ten times. On the emulator, in the app's own engine, its output for the 5.4 s `bn-a` fixture lacked the leading "আমি" that FastConformer's output had (the fixture has no stored reference text); on 150 FLEURS clips (11 of them under 8 s) no model lost a first word. Count how often it happens on the phone, with both models.

## P11
- Pick each theme on the X200 (Settings > Appearance): the 220 ms cross-fade looks smooth, not a flash; the keyboard and the floating bubble change with the theme without a restart.
- The home-screen widget takes the theme's dark panel and accent (Android 12 and up; on 10 and 11 it keeps the old panel).
- Settings > Tasks and reminders: "Fix" opens the system "Alarms and reminders" page on the X200 (OriginOS may word or place it differently); after allowing it the row says Allowed when you come back.
- Set the all-day time to a minute or two ahead, with an all-day task that has a reminder for today: it rings at that time (the emulator test checks the time stored and the alarm set, not the real ring).
- Snooze buttons on a real reminder show the chosen lengths.

## P12
- Repeating reminders: snooze a daily reminder, then let the snoozed one ring: the next day's reminder still rings (not skipped). Switch the phone off across a daily reminder's time and on again: the task moves to its next time and rings then.
- Cleanup server on your own network (`http://192.168...:11434/v1`, Settings > AI): a cleanup works; `http://10.example.com` is refused.
- Tap a reminder notification, change the task, Save: the sheet does not open again.
- Swipe a repeating task right: it moves to its next time; Undo puts back today's time.

## 0.8 P1
- Models: turn Settings > Speed and quality to Quality, press Use on a model that Auto would not pick: a recording uses that model (the live page shows no chip), and the Auto banner is gone. Delete the chosen model: the next recording says no model is chosen and offers the Models page. With Bangla set and Kitten chosen: the live page, Tasks panel and bubble panel show "Using X: Kitten ... doesn't hear বাংলা".
- Tasks recording: tap the orb on the X200: it flies to the middle and grows, the page blurs, the words and the Stop pill sit below it; tap the orb or Stop; it flies back. Check the blur on the real GPU and the 60 fps flight. Try with animations off in Settings: it fades in place.
- Say on the phone, with Kitten: "Call the dentist at 5 p.m. tomorrow." (one task due tomorrow 17:00), "mark buy milk done" (no new task), "move the dentist to Friday", "two tasks both named Call" then "mark call done" (asks which).
- Bubble: long-press shows "Dictate" or "Save as note" (the one the tap does not do), Live type, Hide bubble. The blur behind the voice panel ends softly with no line mid-screen (OriginOS and another phone if available).

## 0.8 P2
- Add the Tasks widget to the X200 home screen: today and overdue show, a tap opens Tasks, ticking a task in the app updates it.
- Upcoming > "Show calendar events": allow access; today's events appear under the right day; refuse: the switch stays off.
- "add a task to stand up at <5 minutes ahead> and remind me 2 minutes before": both reminders ring with the screen off.
- Drag a task by its grip between sections and past another task; the list scrolls while you drag if it is long.
- Task sheet > comment mic: speak, stop, play it back. Attach a picture: it shows.
- Board and calendar layouts on the real screen; say "show project <name> as a calendar".
- Bangla by voice (Kitten or the Bangla model): "<task> তে অফিস লেবেল দাও", "<task> এর ডেডলাইন শুক্রবার", "আসছে কাজ দেখাও", "<project> প্রজেক্ট দেখাও".

## 0.8 P3
- First: Kitten on CPU (Run speech on: CPU) still transcribes with tone tags. Every Kitten dictation now goes through a rebuilt `libmultimodal_jni.so` that has never run on any device.
- Settings > Voice and language > Run speech on: Auto. Download a sherpa model; its card says GPU or CPU after the self-check. Speak the same sentence with CPU and with GPU: same words, compare the time.
- Kitten on Vulkan: force-stop talkto, open it, Models > Benchmark on Kitten Small BEFORE any recording. The score line says GPU or CPU; Settings says why. Then record a sentence with tone and check words and tags against CPU.
- With Kitten on the GPU, `adb shell run-as app.talkto.debug cat /proc/<pid>/maps` shows `libkasr_vk.so` and no `libkasr.so`.
- A GPU driver crash: the next start must run that model on the CPU and Settings must say it crashed.
- Models > Benchmark all on this phone with 3 or more models: progress counts up, every card gets a score.
- Speak quietly from arm's length and compare the note with the recording (see `docs/results/english-eval.md`, very quiet audio).
- Try one new model per kind you care about (a Tiny one, a live one, one in another language); memory and speed are unmeasured on a phone.

## 0.8 P4
- Cleanup with a mixture-of-experts model: Models > Cleanup > LFM2 8B-A1B (or Granite 4.0 H Tiny). The card says "MoE: 8.3 B total, 1.5 B active". On a phone with less than 7 GB RAM it must not be offered; it must be offered with 8 GB or more.
- Dictate with the MoE chosen, then check the cleaned text against the spoken words: no word added or dropped. Time the first reply (the model loads on the first call) and a second one (warm).
- Qwen3 0.6B / dense comparison: the reply must not start with reasoning text (the llama path adds an empty think block).
- Load together on the phone: Kitten, a sherpa model and an MoE model used one after another in one process (dictate with each, then again with Kitten). Watch for a crash, a wrong words result, or a memory kill.
- Task voice commands with the MoE model: "buy milk tomorrow at five" makes one task; "mark buy milk done" completes it, with no new task.
- A crash while loading a GGUF: the next try must say "stopped the app before"; clear the app data to try it again.
- Measured MoE speed and memory on the X200 are not in any results file; add them to REPORT.md after this check.
## 1.0 (Notetaker)
- A real WhatsApp or Discord call on loudspeaker with talkto's accessibility service on: the orb offers to record, and the transcript shows whether the other person is heard. Test every new phone; on the K50i a pretend call recorded the user's side only.
- A meeting in a room that mixes Bangla and English inside sentences: read the transcript next to the sound.
- The X200 (never tested with 1.0): record ten minutes with the screen locked (OriginOS stops background apps), and let Gemma 4 E4B write the better summary; note its time and the memory left free.
- An hour of recording and reading without a charger: note the battery before and after.
