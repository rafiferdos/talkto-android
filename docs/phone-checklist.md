# Phone-only checks (Vivo X200), 0.7

Queued because the phone is not connected and speech does not run on the emulator. `phoneTested` stays false until these pass.

## P1
- Keyboard (IME) dictation: say a sentence in Messages (type into the draft, never Send); open History: the dictation has an audio file and plays.
- Keyboard dictation with language Bangla and the model set to Kitten: the keyboard says the model cannot hear the language and nothing is typed.
- Voice into a formatted note (bold a word first, then press the editor mic and speak): the new words show at once and stay after leaving and reopening the note; "Hear again" plays the old and the new speech.
- Notifications denied (Settings > Apps > talkto > Notifications off), microphone allowed: the mic starts recording.
- Engine failure path: not reproducible on purpose; the fake-engine test covers the logic.
