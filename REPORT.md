# talkto for Android: report

Phone version of the Windows talkto: voice-first notes (a day-grouped log, no longer Keep cards) with local speech-to-text and tone sensing. Built 2026-12-15; 0.3.0 (live voice page) and 0.3.5 (Siri-style overlay) the same week; 0.4.0 (new design, model catalogue, AI cleanup) on 2026-12-15/16 (the phone clock). Numbers below were measured; anything not measured is under "Not tested".

## What was built
| Area | State |
|---|---|
| Notes home | masonry grid / list, pinned and others, search, Lists/Images/Voice/Colour chips, drawer with labels, Archive, Trash (7-day purge, "Empty trash"), multi-select (pin, colour, archive, trash, restore, delete forever, select all, copy, duplicate), 6-second undo, empty states |
| Editor | text and checklist notes (ticked items move to Completed), 12 colours, labels, pictures (Photo Picker), pin, archive, trash, autosave (600 ms), text<->list conversion |
| Voice | record button, microphone foreground service (wake lock, Stop notification), pipeline (ignores < 300 ms, reports silence, word list, history row, audio, note with tone), playable audio, "How it sounded" view (tinted words, emphasis, pauses, sounds, tone chips, accent) |
| Models | in-app download of Kitten Tiny / Small / Medium: resumable, SHA-256 verified, free-space check, https only; select, remove |
| Speech engine | KittenML multimodal.cpp built for arm64 with the NDK on Windows, called over JNI; CPU guard (needs dot-product + FP16), performance-core thread count, lazy load, unload after 5 idle minutes and on memory trim. A demo engine is used on non-arm64 (emulator) |
| Voice keyboard | input method with mic key, switch-keyboard, backspace, enter; off in password fields |
| Live voice page (0.3) | recording opens a full-screen page: Gradient Waves behind, your words in very big type as you speak (sentence by sentence, the open sentence pale and italic), each word coloured by the tone Kitten heard (red anger, yellow laughing, orange excitement, blue sad, ...), pause / done / discard / copy / text size, haptic tick per sentence |
| Floating bubble (0.3) | Strands orb over other apps (draggable, parks on an edge, drop on the cross to hide, tap to dictate, long-press opens talkto); still picture when idle |
| More (0.3) | tone filter chip and a mood strip on voice-note cards, "add by voice" to continue a note, launcher shortcut, 2x1 home-screen widget |
| Other entry points | Quick Settings tile (opens the app, which starts recording), share target (text and images) |
| History / Word list | dictation history with search, copy, save as note, delete; find-and-replace word list |
| Settings | theme (system/light/dark), dynamic colour, AMOLED, 6 accents, speech language, keep-alive guide for OriginOS, privacy note |
| Data | Room 3 on the desktop's table layout (+ uid, sort_order, rev), relative file paths, `talkto-export-v1.json` (docs/interchange.md) |

## What 1.1.4 changed (laughs, coughs and noise are no longer written)
Every speech model wrote words for a laugh or a cough, because only loudness decided what it got to hear. A voice gate now judges every quarter of a second while you speak (`VoiceGate`; method, numbers and limits in `docs/results/noise-eval.md`).

| | Before | Now |
|---|---:|---:|
| 299 coughs, laughs, sighs, sneezes, sniffs, throat clearings written as words: whisper-tiny-en / sense-voice / parakeet-v2 | 299 / 145 / 46 | 16 / 18 / 12 |
| Whispered sentences of unknown people still written (30) | 30 | 29 |
| Cost on the X200 | | 23 ms for a second of sound, 6.6 MB in the app |

It works in dictation, live words, the keyboard, Refine's microphone and meetings. "Um", "hmm", "ha ha ha" and Whisper's "[coughing]" are taken out of every model's text. A recording in which no words were found now stays in History and can be heard again without the gate. Tests: 684 unit tests and 344 app tests on the emulator, 0 failures; live recording and 480 clips on the X200. Not tested: the K50i (battery empty), and real coughs into a real microphone.

## What 1.1.3 changed (used like a person on two phones)
Both phones over wireless debugging: a Vivo X200 set up from nothing (first run, the Light set, a note, search, dictation, tasks, a meeting) and the Redmi K50i.

| Where | What was wrong |
|---|---|
| **Live words** | **the app closed itself while you talked**, and the recording was lost, when new words started on a new line (`ToneParagraph`: the space that ends a wrapped line gave a box narrower than nothing). Twice within half a minute of talking on the X200; since 1.1.0 |
| Small models and noise | Canary wrote "no, no, no, ..." for lines, or a lone "." before the first word (`Stuck`) |
| Tasks by voice | "to morrow" and hours in words ("at five PM") were not read as a time, so the reminder was lost |
| **Reminders by voice** | **"remind me to call the clinic tomorrow at 5" made the task without a reminder** when the writing model did not repeat "remind me" in its answer. The spoken words decide now (`TaskExtraction.fromReply`); "no need to remind me" makes none. The model also gave a priority nobody had said |
| Tasks, typing | "Added 1 task, Undo" stood behind the keyboard |
| New note | no cursor and no keyboard until you tapped the page |
| Meeting without a writing model | "Run now" did nothing; it is hidden until there is a model |
| Texts | "Start talking" only opened Home (now "Open talkto"); the hint about moods names the Feelings set; one model had two sizes (2.3 and 2.4 GB) |

Tests: 673 unit tests, 0 failures, 1 skipped. K50i: 330 screen tests, 0 failures (live typing, reminder alarm and keyboard tests left out); after that only the task reader changed, and its task and voice tests were repeated. X200: 91 screen tests, one at a time (OriginOS freezes the app between two tests), 0 failures; its full suite was not run.

Known: words that are being recorded are lost if Android ends the app before you press Done. Not verified: the floating orb on the X200 (it needs a permission only its owner should give); TalkBack was not listened to.

## What 1.1.2 changed (Home on Material's parts)
- **Home:** the strip of notes and the drawn horizon of 1.1.1 are gone; the user rejected them. Now Material 3 Expressive: a search app bar, one segmented group of notes per day, the floating toolbar (Notetaker, Tasks with today's number, Note, each named) that folds into the orb while you read on.
- **Search:** opens a page with what your notes have (voice, lists, pictures, moods, colours, each with a count), marks the found words, and leaves no hidden filter behind. One search field for the whole app (`SearchField`).
- **Notetaker and meeting:** the search is an icon in the top bar.

### Bugs found and fixed
| Where | What was wrong |
|---|---|
| Menu | Back with the menu open left the app instead of closing the menu (also in 1.1.1) |
| Search on Home | Back hid the filters but kept the words, so the list could stay narrowed |
| A note found by a word deep in its text | the row showed its beginning, without the word; a found item of a long list could be hidden behind "more items" |
| Four Models page tests | passed on the 3 GB emulator only when another test had set the memory before them |

### Measured on the Redmi K50i, 2026-12-23
Scrolling Home with the same 120 made-up notes, both builds not debuggable, six runs each: 1.1.1 in turns with a nearly final 1.1.2 (77 to 84 % within 8 ms), then the final 1.1.2 alone.

| | 1.1.1 | 1.1.2 |
|---|---|---|
| Late frames (Android's count) | 1.7 to 2.6 % | 1.5 to 2.4 % |
| Frames within 8 ms | 85 to 87 % | 78 to 87 % |

So as few late frames as before, and a little less room to spare in each (the graphics chip works 0.1 to 0.2 ms longer per frame).

### Tests
K50i: 331 screen tests, 0 failures (the live typing and reminder alarm tests are left out there). Emulator: 334, plus 3 reminder tests; the only failures were the Models tests above, fixed and repeated. Unit tests: 659, 0 failures, 1 skipped. After that the drawing of the rows and the bottom bar changed, and the compact view moved into the drawer; the Home, label and Notetaker tests (61) were repeated on the final build on both.

Not verified: the Vivo X200; large text (1.3 and 2.0), landscape, a small screen and animations off were looked at on the emulator only; TalkBack was not listened to.

## What 1.1.1 changed (Home, paper search, fonts)
- **Home:** the search is a line over a strip of all notes (`NoteStrip`), the bottom is a horizon with the orb behind it and drawn things on it (`Horizon`). The task slip counts what the Tasks page shows for today.
- **Notetaker:** the search is a line on the paper, in the list and inside a meeting; what it finds is underlined, and a meeting found by its text shows the sentence.
- **Fonts:** one job each; the typewriter font can only be reached through `clockStyle`.

### Bugs found and fixed
| Where | What was wrong |
|---|---|
| Notetaker search | also searched the field names of the stored summary: "text" or "overview" found every meeting |
| Editing on the live page | the field had no font set and used the phone's own |
| Notetaker list | with large text "1:00:30" was cut off in the margin (made and fixed in this version) |

### Measured on the Redmi K50i, 2026-12-23
Home with the same 120 made-up notes, both builds not debuggable, nine runs of 1.1.0 and three of the final 1.1.1. The ranges overlap: not worse, probably a little better.

| | 1.1.0 | 1.1.1 |
|---|---|---|
| Scrolling, frames within 8 ms | 76 to 86 % | 82 to 91 % |
| Scrolling, late frames (Android's count) | 2.1 to 2.7 % | 1.4 to 2.1 % |
| Dragging along the strip, frames within 8 ms | not there | 79 to 82 % |
| Dragging along the strip, late frames | not there | 6.0 to 6.4 % |

Not verified: the Vivo X200; large text, landscape, a 360 dp screen and animations off were looked at on the emulator only.

## What 1.1.0 changed (notepad, model sets, no waiting, fixes)
- **Notetaker as a notepad**, **models as sets**, **downloads that go on**, **voice ink on the orb and the live page**, a drawer of 288 dp (at most 75 % of the screen).

### Bugs found and fixed
| Where | What was wrong |
|---|---|
| Kitten | with the language on Auto-detect the engine refused every recording |
| Automatic choice | did not know Parakeet v2, the best measured for English, and could pick the Notetaker's small helper for dictation |
| A failing model | was silent until Stop; now the chip says so while you speak |
| Graphics-chip check | ran after every download, also during a dictation; now only from Benchmark |
| Microphone | dictation, keyboard, Refine and meetings did not all check for each other; a fast double start could open two recorders |
| Failed microphone | left the note still marked as the one being added to, and the model's name on show, until the next recording |
| Keyboard | choosing another keyboard while talkto's was open crashed the whole app, with the orb and any meeting being recorded; an app that restarted the field's input left the keyboard idle with the microphone still on; Enter sent the message in chat fields that ask for a new line; Backspace cut an emoji in half; closing or switching the keyboard while speaking lost the words; a late result reset a recording that had already begun in another field; the wrong message without a model |
| Downloads | stopped when talkto was left; several at once each checked the free space alone; deleting a model did not wait for its download |
| Notetaker | downloaded its own fixed models without saying what each is for |
| History | "Save as note" and "Try again" crashed when the recording was no longer on the phone (after a backup was read) |
| Backup | notes and dictations could name files outside their folders; two tasks that were each other's parent were lost, and deleting their project crashed |
| Home | a copy of a note lost its formatting and its tone colours |
| Orb | changed sides when the phone was turned; a meeting noticed during a dictation was never offered |

### Measured on the Redmi K50i, 2026-12-23
| | Result |
|---|---|
| First look at the words after the model was prepared | Kitten Small 2,153 to 726 ms, Parakeet v2 3,167 to 144 ms, IndicConformer 783 to 95 ms |
| Orb touched with no model loaded | ink after 150 to 175 ms; first words after 2,280 ms (2,791 ms without loading from the touch) |
| Orb card opening with no model loaded | 85 to 93 % of frames within 8 ms, one frame in a hundred took 73 to 129 ms; target 95 % **missed** |
| Orb card while listening, the model loading beside it | 89 to 93 % within 8 ms, one in a hundred 17 to 23 ms; target 95 % **missed** |
| Meeting list of 40, scrolling, same made-up content | 87 to 88 % within 8 ms (1.0.0: 80 to 82 %) |
| Meeting page of 930 lines, scrolling, same made-up content | 90 to 91 % (1.0.0: 89 to 93 %) |
| Kitten Small deleted, downloaded again (583 MB in about 20 s) and dictated with on Auto-detect | same words as with English on both test clips |
| Canary on Auto-detect, FastConformer and IndicConformer in Bangla | wrote their clips |
| A meeting recorded through the pages (2 min 33 s, a mark and a note), then a dictation with the orb at once | both worked |
| A set of 330 MB, talkto left during the download | went on as a user-initiated job and was in use when talkto was opened |

Not verified: the Vivo X200; the download service for Android 10 to 13 (both test devices run Android 16, there Android's own download job is used); Gemma 4 E4B.

## What 1.0.0 added (Notetaker)
- **Notetaker:** records a meeting for up to four hours straight to disk and writes it down on the phone: speakers, words, then a summary that comes first on the page, with decisions, actions, open questions and key points. Every statement plays the moment it came from; important lines are coloured; actions go to Tasks after a look.
- **It notices meetings:** calls (when a call app takes the phone into call mode) and calendar meetings. The floating orb shows "Meeting detected", a tap opens one blurred card, and nothing is recorded without a tap. "Never for this app" is remembered. When the call ends it offers to stop.
- **When it works is yours:** quick now and better later, only when the phone is free, only on the charger, or on "Run now", with the memory to keep free. It steps aside for calls, recordings, dictation, heat and a low battery, and says what it is waiting for.
- **Home:** the dock is Notetaker, orb, Tasks; the new-note button is a round plus apart at the right.
- **Models page:** a Notetaker tab with one model per job.

### Measured on the Redmi K50i, 2026-12-22 and 23
Times, memory and accuracy: `docs/results/meeting-eval.md`. Calls: `docs/results/call-recording.md`. In short: a 60.8 minute recording was written down and summarised in 9 min 45 s with at least 672 MB left free.

| Survives | Result |
|---|---|
| App crashed while the summary was being written | came back by itself and went on from the saved part (18 %, later 27 %) |
| App crashed while telling speakers apart, and while writing down the words | nothing brought it back at first; now a job at Android's scheduler does (started by hand in the test, it is due after ten minutes). The words went on at line 177 of 243, and both meetings ended complete |
| The scheduler's safety job fired twice during a running recording (emulator) | the recording went on without a gap and the job stayed ready; a crash after that was repaired by it |
| App crashed seven seconds into a recording | the seven seconds were kept and read |
| Ten minutes of recording with the screen locked, the phone told it had no charger and in its deep sleep | 611.7 s kept of 612 s by the clock; Android's own estimate of the battery used is 1 mAh |
| "Only when the phone is free", 17.5 minutes of sound | started by the scheduler, not by a tap, with 512 MB to keep free; the summary followed the two crashes above |
| Recording started while the summary model was answering | recording ran within a second; the model's memory was free about two seconds later |
| Dictation started while the summary model was answering | dictation started at once; the summary went on after it |

Frames finished within 8 ms on the optimised build (target 95 %, as for 0.9):

| | Within 8 ms | 95 % of frames | Slowest | Target |
|---|---:|---:|---:|---|
| Start sheet, open and close | 95.8 % | 8 ms | 97 ms | met |
| Meeting list, scrolling | 90.3 % | 9 ms | 30 ms | missed |
| Meeting page of an hour (930 lines), scrolling | 71 to 75 % | 11 ms | 20 ms | missed |
| Orb: pill and card, open and close | 69.5 % | 36 ms | 109 ms | missed |

Android itself counted 41 of 1,527 frames of the meeting page as late (2.7 %). The card's slow frames are its first ones, when its window is made.

Found by these runs and fixed before release: "only when the phone is free" could wait for ever on an 8 GB phone; a crash could leave a meeting unfinished until talkto was opened; the meeting notice was shown twice; overview sentences could miss their link; "I'll press the button" woke the phone every five minutes for nothing; a phone that lost power right after a download or after packing a recording could keep a cut-short file (tried by switching the emulator off hard: the model is now whole or not there); a long meeting's summary left out its end; a recording started during a summary began several seconds late; a recording that began while a crash was being cleaned up could have been deleted; a meeting that ended during a question waited for the next start of the app; the last letters of a title could be lost; the keyboard and the Refine microphone did not know that a meeting was recording.

Not verified: a real call with another person, a real meeting that mixes Bangla and English, the X200, Gemma 4 E4B on a phone with 16 GB.

## What 0.9.0 changed (0.8 design kept and improved, new orbs, smoothness, heard twice)
- **Undone:** an OriginOS-styled 0.9 was built, tried and rejected; the 0.8 design is back. Kept from it: one Back per screen, typing never hidden behind the editor's bar, solid bars, the recording notification, the lit Quick Settings tile.
- **Orbs:** Strands and the nine Kraft looks are gone. Five new ones drawn by our own shaders (Pearl is the default, then Eclipse, Halo, Droplet, Ember) and the seven from Mirage.
- **Floating orb:** one window that moves and one orb that the GPU scales; it springs off with the finger's speed. The panel is one blurred card instead of 16 stacked windows (20 windows before, 3 now).
- **Dictation:** every recording names the model that hears it, History shows how long it took, and after Stop the same model hears the whole clip again when that takes under 2.5 s (English, and models without tone, only: in Bangla that lost a first word). talkto never calls the phone's own speech service.
- **Screens:** solid dock with a larger orb, no grey bar beside notes without a tone, length and waveform on voice notes, a quiet Tasks page with three sentences to try when it is empty, notes that open out of their row.

### Measured on the Redmi K50i (MT6895, Android 16), 2026-12-22
Frames finished within 8 ms (`dumpsys gfxinfo`, screen up to 144 Hz). The target was 95 % within 8.3 ms.

| | 0.8, debug build | 0.9, debug build | 0.9, optimised build (`-Pperf -PminifyDebug`) | Target |
|---|---|---|---|---|
| Floating orb, listening | 14 to 16 % | 93 to 98 % | 98.5 % | met |
| Floating orb, closing | 20 to 42 % | 86 to 90 % | 96.7 % | met |
| Floating orb, opening | 0 to 5 % (typical frame 48 to 550 ms) | 92 % (5 ms) | 81 to 94 % (5 ms) | missed |
| Floating orb, dragging | 86 to 91 % | 91 % | 75 to 91 % | missed |
| Home, scrolling | 70 to 71 % | 73 to 78 % | 90 to 93 % | missed |
| Live page | 13 % | 60 to 65 % | 83 to 93 % | missed |

A miss is a few frames of 9 to 12 ms, not a freeze; the first frames of the orb opening still reach 48 to 77 ms. Opening a note (four samples of about 38 frames): 60 to 72 %, slowest frames 24 to 32 ms, missed. 0.8 was not measured as an optimised build, so only the two debug columns compare the versions.

| Speech model (0.8 engine, debug build) | Cold | Warm | Clip | Peak memory |
|---|---|---|---|---|
| Kitten Small | 3.8 s | 2.08 s | 9.86 s | 1.70 GB |
| Parakeet v2 | 3.4 s | 0.65 to 0.68 s | 9.86 s | 1.23 GB |
| IndicConformer Bangla | 0.83 s | 0.28 s | 5.4 s | 0.54 GB |

Recorded speech through the whole recording path (`RealModelTest`, debug build), all with the right words:

| Model | Clip | Wait after Stop |
|---|---|---|
| Parakeet v2, heard twice | 21.8 s, two sentences | 1.7 s |
| Kitten Small | 12.5 s | 0.07 s |
| IndicConformer Bangla | 12.3 s, two sentences | 0.08 s |

Not verified on the phone: the Quick Settings tile and the widgets (adding them changes the user's own panels), `LiveTypeTest`, a live human voice.

## What 0.7.0 changed (voice, tone lens, tasks, Live type, Bangla, Settings v2)
| Phase | What shipped |
|---|---|
| P1 | flow map (`docs/flow.md`), data-loss bugs fixed (stale body_html, stale editor overwrite, permission check, lost audio, language and model pinned per recording), Room schema v4 |
| P2 | design direction for every 0.7 surface (no app code) |
| P3 | the editor is one text and tone is a lens (`ToneAnchor`), model chip and "hear this again" |
| P4 | format bar (bold, colour, size, lists) with `body_html` |
| P5 | edit the finished text while a recording is paused (final, `EditedHead`) |
| P6 | Refine sheet v2: quick actions, free prompt by voice, your own styles, word diff, Undo |
| P7 to P8 | tasks: `WhenParser` (English, Bangla, romanised), `ReminderIntent`, AlarmManager reminders, the Tasks page with voice capture and a permission sheet |
| P9 | Live type from the bubble (types each phrase into the field, never Send) |
| P10 | measured Bangla accuracy (FLEURS), FastConformer Bangla, Models page v2, Bangla punctuation in cleanup |
| P11 | the Trace launcher and status-bar icons, Settings v2 (nine categories, search), six themes with a 220 ms cross-fade, Trace icon with the safe-zone check, all-day time and snooze lengths |
| P12 | flow audit, a four-area code review (14 defects fixed with tests, see `docs/deviations.md`), version 0.7.0 |

**Measured for 0.7.0 (emulator `talkto_api36`, this PC, 2026-12-17):** `:core:model:test` 454 tests, 0 failures; `:core:designsystem` unit tests 17, 0 failures; `:app:connectedDebugAndroidTest` 217 tests, 0 failures; `:core:data:connectedDebugAndroidTest` 45 tests, 0 failures; `:core:speech:connectedDebugAndroidTest` 10 tests, 0 failures (`ModelStoreTest`, `RoutingEngineTest`); `:app:assembleDebug` and `:app:assembleRelease` (R8, arm64) succeed, release APK 63.3 MB. The release build uses no `@Serializable` class at run time (the backup JSON in `Interchange` is not called by any screen; cleanup requests use `buildJsonObject`), so the keep rules needed no change.

**Not run:** `EngineSpikeTest.transcribesFixtureWithRealEngine` (core:speech) needs a phone CPU with dot-product and FP16; it fails on the emulator with its own message and is queued in `docs/when-x200-is-available.md`. Everything that needs speech on the phone, Doze delivery of reminders, OriginOS behaviour, the launcher masks of a real launcher, the widget on a launcher and the keyboard in other apps is in `docs/phone-checklist.md` (sections P1 to P11); none of it has run, so `phoneTested` stays false.

**Known limit:** a monthly task due on the 29th to 31st settles on the last day of a shorter month (`docs/deviations.md`).

## What 0.7 P7 added (tasks engine, no page yet)
- `WhenParser` (English, Bangla, romanised; 94 table cases), `ReminderIntent`, `TaskExtraction` (model JSON checked against the words, plain reader as fallback), `TaskExtractor`, AlarmManager reminders (`ReminderScheduler`, `ReminderReceiver`, `RescheduleReceiver`).
- **Measured** (JVM, 40 utterances, clock fixed): plain reader count 92.5 %, reminders 100 %, titles 97.7 %, times 100 %, repeats 100 %, no reminder without an ask. With Ollama on the PC (`docs/results/tasks-eval.md`): qwen3:0.6b titles 77.3 %, times 86.4 %, reminders 97.5 %; qwen3:1.7b 86.4 / 86.4 / 95; gemma3:1b 68.2 / 81.8 / 90; llama3.2:1b 86.4 / 93.2 / 95; none made a reminder nobody asked for. The plain reader beat every small model, so it stays the fallback and the checks stay strict.
- **Measured on the emulator:** `ReminderAlarmTest` (3 tests): the alarm is in `dumpsys alarm`, the notification is in `dumpsys notification` about 60 s later.
- **Not tested:** the model path on the phone (LiteRT-LM constrained decoding, timing), reminders on the X200 and OriginOS battery limits (see `docs/phone-checklist.md`, P7).

## What 0.4 added
| Area | State |
|---|---|
| Overlay | tapping the bubble does not open the app: the orb docks at the bottom, the top half becomes a blurred black gradient with the live sentences (each on its tone colour with an emoji), chips Discard / Pause while listening and Copy / Open note / Undo afterwards. Verified on the Vivo X200 |
| Design | new visual world (ink palette, Bricolage Grotesque, JetBrains Mono, Lucide icons, Haze glass): home as a day-grouped log with tone spines, editor with tone blocks, grouped Settings, ruled Models and History, onboarding |
| Models | all 18 desktop speech models in the catalogue with pinned URLs and SHA-256 (checked against Hugging Face), sort and filter, Auto pick; only Kitten runs |
| AI cleanup | the desktop's styles, prompts and guard in Kotlin, 13 cleanup models as downloadable Q4_K_M GGUFs, an optional OpenAI-compatible server (key sealed in the keystore); runs in the voice pipeline and the keyboard. On-phone inference is not built |
| Parity | Markdown export to a picked folder, orb speed and glow, microphone choice, keyboard tone colours |

## What 0.5 added
- **Dictations outside the app go to their own page**, not to Notes: the bubble and the keyboard save a dictation (text, tone marks, recording, where it came from) and the bubble copies the text when you stop. "Save as note" and Undo are on the result chips. The page is **Dictations** (drawer), by day, with how it sounded, playback, Copy, Save as note, Refine and Delete. The database moved to version 2 (two new columns, automatic migration); a 0.4.1 database was upgraded on the emulator with its data intact.
- **Bubble only while typing** (optional): an accessibility service you switch on yourself tells the bubble when a keyboard is open; the finished text is also typed into the field (never a password field). Without the service the bubble shows all the time. Tested on the emulator over the Google search field. The bubble notification can be swiped away; Settings has a button to its channel switch. **Not tested on the X200**: whether OriginOS keeps the service alive, and what the system's Active apps list still shows.
- **Refine with AI** (sparkles, in the editor and on a dictation): hear the recording again with another downloaded model, clean up the text in a style, write a title; each result is shown first, with Apply and Undo. Cleanup and AI titles need a server (Settings, AI cleanup) until the on-phone model is built; the title otherwise comes from the first words. New voice notes get a title automatically.
- **Auto speed and quality** (Settings): Auto best quality takes the biggest downloaded model that fits free memory, Auto fastest the smallest that senses tone. Only Kitten models run today, so the choice is between Tiny, Small and Medium.
- **17 orb looks** (Strands, 7 from Mirage, 9 from Kraft) in a live gallery; the choice applies to the bubble, the dock, the live page, onboarding and the keyboard.
- **Motion and design**: screens glide and fade between each other, the live page rises, a new sidebar (sections, sliding accent bar, press squeeze), a new voice keyboard (the orb is the key, tone highlights of the last result, hold-to-delete), the dock steps away when you scroll down, lists animate in and out.
- **Not done**: GPU (Vulkan) speech, on-phone cleanup, Parakeet/Qwen3/Whisper, drag to reorder, the card-to-editor shared element, scroll parallax, paragraph breaks at long pauses. The Vulkan spike needs the X200 for its measured gate (the engine's Android build is CPU-only and its JNI hard-codes the CPU).
- 192 JVM, 63 app emulator and 37 data emulator tests pass.

## What 0.6.0 changed (models, Bangla, cleanup on the phone, rich notes, icon)
- **Speech models that run.** Fifteen models from the app, none of them "not available" any more: Kitten (Tiny, Small, Medium) and, through sherpa-onnx 2.0.4 (ONNX Runtime, Apache-2.0), Parakeet v3, Whisper (Tiny, Small, Medium, Turbo, Large v3), Qwen3 ASR, SenseVoice (it also names the mood: happy, sad, angry, fearful, disgusted, surprised), Omnilingual 300M and 1B, Dolphin Small, IndicConformer Bangla and Bangla Vosk. Every file is pinned to a Hugging Face revision and SHA-256 and downloaded in the app one file at a time (no archives); all pinned hashes matched real downloads.
- **Measured here** (emulator, x86_64, 3 GB, sherpa 2.0.4, the 9.9 s test sentence; warm time / memory the process reached): Whisper Tiny 0.6 s / 0.5 GB, Whisper Small 2.9-3.3 s / 1.2 GB, Whisper Turbo 3.8-4.0 s / 1.8 GB, Parakeet v3 0.55-0.74 s / 1.1 GB, SenseVoice 0.3 s / 0.5 GB, Qwen3 ASR 2.2-2.4 s / 1.8 GB, Omnilingual 300M 1.3-1.4 s / 0.85 GB, Omnilingual 1B 6.3-14.9 s / 1.4 GB. These transcribed the sentence exactly except Omnilingual 1B ("at r o'clock"). Whisper Medium loaded (2.3 GB) and was then killed by the emulator; Whisper Large v3 did not fit. Both give the exact sentence on the PC with the same sherpa version (8 s and 15.6 s on 4 threads), so the files are good, but they were not run on a phone or in the emulator. The English-only check is a synthesised sentence: it proves the wiring, not accuracy on people.
- **Dropped:** Cohere Transcribe (its export fails in sherpa 2.0.4: empty text, "invalid dimensions for input", also on the PC), Qwen3 ASR q8, distil-whisper and the gguf/whisper.cpp files (no runner). Whisper Tiny, Small, Medium, Large v3 and Turbo are the multilingual ONNX int8 exports.
- **Bangla.** The language setting has English, বাংলা and Detect automatically. Two synthetic Bangla sentences (23 words, a Microsoft neural voice) through every model that claims Bangla: Bangla Vosk 0 % word errors, Dolphin Small 4.3 %, Omnilingual 1B 8.7 %, Omnilingual 300M 13.0 %, IndicConformer 13.0 % (17.4 % without half a second of silence before the speech), Whisper Small 100 % (wrong script, so Whisper is not offered for Bangla). Two clean clips are far too few to rank models; the order the app uses (Dolphin, Vosk, Omnilingual 1B, Omnilingual 300M, IndicConformer) puts the bigger, better-trained model first by judgment. Nothing was tested with a real Bangla voice. Vosk and Omnilingual write no punctuation. The Cleanup models are told to keep Bangla in Bangla script, and the cleanup guard and the word list now treat Bangla vowel signs as part of a word.
- **Ranking, as on the desktop.** Sort by Recommended (average position over speed, accuracy and memory), Fastest, Most accurate, Lightest, Smallest, Most languages; crowns on the best of each; a Bangla filter. Accuracy is the desktop's word-error rate on 40 LibriSpeech clips (PC, English, same model family, not always the same file). Speed and memory are PC reference figures until you press "Measure on this phone", which runs the bundled test clip through each downloaded model and shows the real numbers (tried on the emulator for seven models). Models without a figure rank after the measured ones.
- **Cleanup on the phone.** LiteRT-LM 0.20.1 (Apache-2.0): CPU or GPU, GPU first, with a marker so a native crash on the GPU start makes the next start use the CPU. Models: Qwen3 0.6B (327 MiB), Qwen2.5 1.5B (1.5 GB), Gemma 4 E2B (2.4 GB), Gemma 4 E4B (3.3 GB), Phi-4 mini (3.7 GB); all `.litertlm` files from Google's ungated `litert-community`. The prompt now carries the word list as "names and terms", the language, and the sentence before, so it can fix misheard words from context. The old thirteen GGUF files are gone (no llama.cpp).
- **Notes.** A rich editor (compose-rich-editor 1.3.0): bold, italic, underline, strikethrough, text colour, highlight, headings, lists, clear, undo and redo; stored as HTML next to the plain body (DB v3, `body_html`), so search, export and cleanup read the plain text. One "Tones | Plain" switch replaces the duplicated "How it sounded" list, and one Copy button copies what the switch shows (tone backgrounds and emoji as HTML plus plain text, or the note's own formatting).
- **Icon.** New launcher icon "Pulse" (a listening ring that is not quite closed, with a dot) with its own themed layer; four other candidates are in `docs/icons`.

## What 0.5.1 changed (bubble, top bar, tones, orb controls)
- **Bubble:** the long-press menu is one card with three rows, "Save as note", "Dictate" and "Hide bubble", each label on one line (the old row of three chips wrapped letter by letter). "Save as note" records into a note; "Dictate" copies the words, types them into the field and saves them in Dictations. A setting chooses what a plain tap does. A result now shows for one second and folds away (a failure for 3.5 s). The size is a slider from 40 to 140 dp; the orb grows to at most 96 dp while recording so the microphone sign stays readable. The overlay is taller (62 %), blurred harder (12 bands of 16 px) and its scrim is nearly black at the top and fades out towards the bottom; the words are kept in the dark half.
- **Bubble bugs fixed:** a finished dictation was handled again whenever the keyboard opened or the app came forward, typing the words into the field a second time; the keyboard-watcher setting was read 20 times a second; a drag while listening still counted as a tap or a pause; the saved position was not re-clamped; stopping the service mid-recording lost the recording (it is now stopped and saved).
- **Top bar:** on the emulator a bar at tint 0.72 let the content under it show through almost unblurred (text and hairlines ghosting under the title). Bars are now 94 % tinted, have no hairline and no grain, and melt into the content with a 16 dp fade (`GlassEdge`). The selection bar is transparent over the glass instead of opaque.
- **Tones:** a tag is believed only when its stretch is long enough (emotion 3 words, delivery 5) and the winning tone covers 40 % of the words (Settings > Emotion: Strict, Balanced, Everything, or off). A single guessed word no longer colours a sentence. The word list no longer rewrites text inside `[Tag]`s. The Live page hint reads the model the recording really uses. Three colour themes for the tone backgrounds (Highlighter, Deep, Chalk), every pair at 4.5:1.
- **Orb:** colour and glow now act on every look (glow scales saturation and brightness of the colours given to Mirage and Kraft; the sentence's tone tints the first colour); the palette chips moved into Animation and update the preview, bubble, keyboard, dock and drawer at once. The bubble and keyboard follow the style, speed, glow and palette without a restart.
- **Not verified on the X200** (not connected): the blur and scrim on OriginOS, the real size slider range, the tone thresholds with real speech.

## What 0.4.1 changed (missing words, paragraph tone)
- **Why words went missing** (found by reading the code, not yet measured on the phone): the audio was always saved in full, but only the stretches the sentence splitter marked as speech were transcribed. Its test was a fixed peak of 0.02 on a microphone source with no automatic gain, so a voice from about 30 cm or more never counted, and the note was built only from detected sentences. Soft starts and endings were also cut (60 ms before, 90 ms after).
- **Fix:** adaptive speech detection (RMS against the room's noise floor), sentences that join end to end so no audio falls between them, 300 ms lead-in and tail, a quiet voice lifted before transcription (`Gain`, at most x20, never louder than full scale), the phone's automatic gain control while recording (Settings > Microphone > Boost quiet voices), and no more silent drops at a peak of 0.01.
- **Tests:** the real 10 s clip scaled to x1, x0.1 and x0.05 is covered end to end by the sentences with no gap (JVM); a quiet pretend voice (peak 0.0076) yields every scripted sentence (emulator). 187 JVM and 59 emulator tests pass.
- **Not measured:** the thresholds (`Segmenter.MIN_THRESHOLD`, `MAX_THRESHOLD`) are estimates. A real read-aloud at 30 cm and 1 m on the X200, old build against new, is still to do.
- **Tone layout:** toned sentences are highlighted inside one flowing paragraph (one text node; a rounded background per line fragment, the emoji on the top-start corner), with no extra padding and no line break after a full stop. Paragraph breaks at long pauses are not done: the sentences carry no timing.

## Measured on the Vivo X200 (OriginOS 7, Android 17), 2026-12-15
| Check | Result |
|---|---|
| Kitten Small, 9.9 s clip | cold 3.9 s and 6.7 s, warm 1.9 to 2.4 s (real-time factor about 0.2), peak memory 1.59 to 1.72 GB (`docs/results/n0-x200-bench.md`) |
| Bubble records in the background | yes: service promoted to `specialUse|microphone` while talkto was visible; tap from the launcher recorded with the microphone indicator on |
| Overlay blur over other apps | works (12 stacked `Dialog` windows with `setBackgroundBlurRadius`), over the launcher and a media player |
| Live tone from real speech | seen: sentences coloured and tagged (lavender, pink, green, orange, amber) from people talking near the phone; no systematic test |
| Instrumented tests on the phone | not possible: OriginOS freezes the test process (`am_app_frozen`), so a visible debug screen (`EngineBenchActivity`) does the timing |

## Measured
| Check | Result |
|---|---|
| 0.6 tests (emulator, 2026-12-16) | 214 JVM pass, 66 app instrumented pass (0.6 added the rich editor, the Tones/Plain switch, formatting kept as HTML), 37 database pass. The upgrade from the published 0.5.1 kept a note (Room v2 to v3), the minified build ran sherpa and LiteRT, the release APK is 65.7 MB (native libraries stored uncompressed) |
| `:core:model` JVM tests | 158 pass, 0 fail (0.4 added tone style and runs, model choice, cleanup styles, guard and server client) |
| `:core:designsystem` JVM tests | 10 pass (every accent readable >= 4.5:1 on 10 role pairs in light, dark, AMOLED; note colours >= 4.5:1) |
| `:core:data` instrumented (API 36 emulator) | 37 pass |
| `:app` instrumented tests (emulator) | 58 pass (0.4 added cleanup in the pipeline): notes, search/filters, tone filter, multi-select, undo, labels, editor, voice pipeline, live pipeline (sentences, pause, discard, fallback, append), live page, word list |
| Downloader tests (local server) | 5 pass: full download, resume after a dropped connection, bad checksum removed, https-only, remove |
| Release APK (R8, arm64 only) | 12.2 MB, signed with a local key. Debug APK 85.7 MB |
| Native libraries | libkasr 6.24 MB, libmultimodal 0.85 MB, libmultimodal_jni 0.45 MB (stripped), SONAME unversioned, 16 KiB aligned |
| Cold start | 2.15 s on the x86_64 emulator running the arm64 release build through translation (not a phone figure) |

## Not tested in 0.6 (needs the Vivo X200, or was not built)
- Every sherpa-onnx model on the real phone: speed, memory, and whether the Kitten, sherpa and LiteRT libraries load one after another in one process (the CLAUDE.md rule), so no model is marked "tested on a phone". Accuracy on real speech, including Bangla, for every model.
- The cleanup models on the GPU (the emulator has none): only the code path and the CPU fallback were exercised. How good Qwen3 0.6B is in Bangla.
- Whisper Medium and Large v3 in the app (the emulator ran out of memory). SenseVoice's mood tags on real emotional speech.
- The release build with R8: the keep rules for sherpa and LiteRT were written, not proven on a phone.
- GPU speed-up for the speech models, MoE, drag to reorder, the card-to-editor transition, scroll parallax, paragraph breaks at long pauses (still not built).

## Not tested (needs the Vivo X200, or was not built)
- **0.4:** the invisible `VoiceTrampolineActivity` fallback (used only when the bubble service restarts in the background); the Android 10 to 12 look of the panel (no blur there, a darker gradient); Kitten Tiny and Medium timings; the keyboard's tone colours and cleanup in real apps; the microphone choice with a headset; Markdown export into a real Obsidian folder (SAF); the real-device look of the new screens (reviewed on the emulator and, for the overlay and editor, on the phone).
- **Not built in 0.4:** the Parakeet, Qwen3 and Whisper runners and the on-phone cleanup engine (llama.cpp). They need static, hidden-ggml builds with the Windows NDK, checked with `llvm-nm`, then a phone run; see CLAUDE.md.
- **Live transcription on the real engine** (0.3): the live page was run end to end on the emulator with a pretend voice and the scripted demo engine (screenshots in `docs/screenshots/v0.3/`). Not measured: how long a partial look at an open sentence takes with Small or Medium, whether it slows the final transcripts, CPU and battery during a long recording, and the real emotion colours from a human voice. Run `pwsh scripts\run-speech-spike.ps1`, then speak for a minute.
- The floating bubble on OriginOS (overlay permission screens, background-start rules) and on Android 13+ phones other than the emulator; the Android 10 to 12 fallbacks (plain glow and layered waves) were written but not rendered on a device.
- The home-screen widget was registered but not placed on a launcher; the shortcut was only checked in `dumpsys shortcut`.
- **Real transcription on a phone**: time for a 1-minute clip with Small and Medium, peak RAM, accuracy against a reference. The engine loads on the emulator but crashes at the first dot-product/FP16 instruction (the emulator's CPU translation lacks them), so only a real phone can run it. `pwsh scripts\run-speech-spike.ps1` runs the check and writes numbers to `docs/results/`.
- Voice keyboard typing into Chrome, WhatsApp and Messages; the keyboard renders and its keys are wired, but dictation through it was not exercised.
- 10-minute screen-off recording with the real microphone; OriginOS behaviour.
- Macrobenchmark (cold start, scroll jank on 500 notes), TalkBack, font scale 1.3, landscape/tablet.
- Quick Settings tile click (needs a live shade); the share target was tested through adb.
- Parakeet, Qwen3 ASR and Whisper Turbo are listed as "not available in this version yet": each must first transcribe on the phone.

## Not built
Drag-to-reorder (the data layer supports `sort_order`), camera capture, predictive-back polish, Baseline Profile, WorkManager trash worker (the trash is purged whenever the home opens).

## Known issues and decisions
See `docs/deviations.md`. Notable: the first ten milestones' reviews fixed hangs on hostile WAV chunk sizes, an endless export loop, unsafe import paths and invalid YAML tags. Impeccable reports a newer version (v4.13.16) than installed (4.8.2); it was not updated.

## Commands
```powershell
# one-time: SDK, NDK, emulator image into D:\dev\android-sdk
pwsh scripts\setup-android-sdk.ps1 -Packages 'platform-tools,emulator,platforms/android-37.2,build-tools/36.0.0,ndk/27.3.13750724,system-images/android-36/google_apis_playstore/x86_64'
# native speech libraries (arm64) from the desktop engine checkout, then into core/speech/jniLibs
pwsh scripts\engine\build-android.ps1 -Step all ; pwsh scripts\engine\build-android.ps1 -Step install
# build, test
.\gradlew.bat :app:assembleDebug :core:model:test :core:designsystem:testDebugUnitTest
.\gradlew.bat :core:data:connectedDebugAndroidTest :app:connectedDebugAndroidTest   # emulator running
# release (needs keystore.properties, see app/build.gradle.kts)
.\gradlew.bat :app:assembleRelease
# install and run
adb install -r app\build\outputs\apk\release\app-release.apk
adb shell am start -n app.talkto/.MainActivity
# speech check on a phone, design screenshots
pwsh scripts\run-speech-spike.ps1
pwsh scripts\shoot-gallery.ps1
```
Screenshots: `docs/screenshots/`.
