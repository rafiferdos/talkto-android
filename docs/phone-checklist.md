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

