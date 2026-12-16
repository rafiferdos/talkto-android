# Phone-only checks (Vivo X200), 0.7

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
