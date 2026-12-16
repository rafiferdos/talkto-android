# How a recording becomes a note (0.7, written in P1)

Find things by symbol name. Re-walked against the code in P12 (0.7.0); the table at the end maps every path to the test that covers it.

## 1. Start

| Step | Symbol | What it does |
|---|---|---|
| Mic pressed in the app | `rememberVoiceStarter` (VoiceHost.kt) | Asks for `RECORD_AUDIO` (and notifications on 13+); after the answer it checks `RECORD_AUDIO` with `checkSelfPermission`, not the result map (bug C), then `VoiceViewModel.start` |
| Foreground service | `VoiceController.requestStart(appendTo, origin)` | `cannotStart()`: `store.active(language)` is `""` -> `Failed(Language)`, not installed -> `NoModel`. Sets `appendTo` and `origin`, starts `RecordingService` |
| Bubble | `VoiceController.startHere` | Same checks, records in `BubbleService`'s own process |
| Recording begins | `beginRecording` | Pins the model **and the language** (`model`, `language`; bug F), new `Segmenter`, `Recorder` + ticker (state every 50 ms, a partial look every 0.8 s) |

## 2. While recording

- `onChunk` (recorder thread) feeds `Segmenter`; each closed sentence goes to the worker as `Event.Final`.
- `handle(Final)` -> `commit`: `engine.transcribe(pcm, modelNow(), langNow())`, word list, `LiveSegment` appended to `live`. Any exception sets `liveFailed` (the whole clip is heard again at the end).
- `handle(Partial)`: previews the open sentence, never saved.
- `pause()` closes the open sentence; `resume()` continues. `pendingCount` (StateFlow) is the number of closed sentences not yet heard (plus a repair, below); every write to `live` goes through `_live.update`, because the worker, the partial look and the user's edit all write it.
- **Edit while paused (0.7 P5).** `beginEdit()` is allowed only when paused with `pendingCount == 0`; if a sentence failed while speaking (`liveFailed`) it hears the audio after the current head once more and replaces those sentences, so the text the user is about to make final has all its words (if that fails the edit is refused and the failed sentence stays for the end). `editHead(text)` stores `LiveTranscript.head = EditedHead(text, enrich, coversSegments, sampleEnd)`: `enrich` is `ToneAnchor.anchor(noteEnrich(), text)` written back with `AnnotatedTranscript.serialize` (so `enrich_text` stays one string), `coversSegments` is how many sentences it replaces, `sampleEnd` the recorder's byte size at that moment. The live page calls it on every keystroke, so a stop or a close from anywhere keeps the edit. A second edit starts from `head.enrich` plus the sentences spoken since. `LiveTranscript.plus` keeps the head; `noteText()`/`noteEnrich()` are `head` + the sentences after `coversSegments`.
- `discard()` keeps nothing.

## 3. Stop and save

1. `stop()` reads `appendTo` and `origin` once into locals (bug J), then in a coroutine: `r.stop()` -> `Transcribing`.
2. **The WAV is written here** (`files.dictationAudioPath()`) when the clip passes `precheck` (bug D).
3. `Finish` event drains the worker. `finishLive(pcm, audio, target, from)`: with a head -> `finishEdited` (below); all sentences fine -> `persist(...)` with the live text; else `process(...)` hears the whole clip.
   - `finishEdited`: the head is final. The words after it are the live sentences after `coversSegments`, or, when one failed, one hearing of `pcm[head.sampleEnd..]` (never the audio before the head). If that hearing fails too, the head is saved with the recording and `Done.cleanupNote` says the later words were not heard (nothing in the app shows that text yet: only the bubble reads `cleanupNote`, and a head only comes from the live page). Head blank and nothing after it -> `Failed(Empty)`. `persist` gets the head separately: AI cleanup only sees the words after it (and is not called when there are none), `text = head.then(cleanedTail)` (the head exactly as typed), `enrich` = head enrich + the tail's, the note tone from `ToneAnchor` over that. The history row keeps `rawText` = what the engine heard.
4. An exception becomes `Failed(Engine or Language, audioPath, noteId)`. `VoiceHost` offers "Try another model" -> `VoiceController.retryWith(audioPath, model, noteId)` which reuses `process` with the same file.
5. `appendTo = null`, then the result is published (so nothing can start in between, and the editor stays read-only until the note is saved).

`persist`:
- Optional AI cleanup (`CleanupService.clean`), failure keeps the spoken words and sets `cleanupNote`.
- Inserts the dictation (`DictationRecord`: raw, text, tags, model, audio, `enrich_text`, origin).
- Not `Origin.App`/`BubbleNote` and no target note: history only, `Done(noteId = 0, dictationId)`.
- Target note exists (`appendedTo`): text note -> `body` + `"\n"` + words **and** `body_html` + `<p>words</p>` (`RichHtml.appendPlain`, bug A); list -> new item; `enrich_text` joined with `"\n"`; `tone` re-computed. The note's recording grows: `Wav.concat(old, new)` written to a new `audio/notes/...wav`, the old file removed when nothing refers to it (bug E). `model` = this recording's model if the note had none or this one senses tone; `language` kept or set.
- New note: title (heuristic, then AI title later), `body`, `enrich_text`, `tone`, `audio_path`, `source_dictation_id`, **`model`, `language`**.

## 4. Fields, who writes them

| Field | Written by | Read by |
|---|---|---|
| `body` | `persist`, `appendedTo`, `EditorViewModel.save`, Refine apply | search, export, cleanup, `RichHtml` fallback |
| `body_html` | `EditorViewModel.save` (rich editor), `appendedTo` | `rememberBodyState` (loads it first, else `RichHtml.ofPlain(body)`) |
| `enrich_text` | `persist` (with an edited head: the head's re-serialized tags + the tail's), `appendedTo`, Refine apply | tone views (`ToneRuns`), `AnnotatedTranscript` |
| `tone` | `persist`, `appendedTo` | Home filter, `ToneSpine` |
| `audio_path` | `persist`, `appendedTo` | `VoiceNotePanel`, Hear again |
| `source_dictation_id` | `persist`, `saveAsNote` | history |
| `model`, `language` (0.7) | `persist` | the tone lens (P3): tones are shown only if the model senses them |

Rule: never write `body` and `body_html` apart.

## 5. The editor

- `EditorViewModel` loads the note once, then follows `NoteRepository.observe(id)`:
  - `recording = voice.appendingTo == id` and the controller is Recording/Transcribing -> read-only, "Recording into this note…" strip (`editor-recording`), mic disabled.
  - When the stored `rev` differs from the loaded one and nothing is unsaved (`dirty` false, no save running) the editor reloads (`bodyRev + 1`) (bug B).
  - `save()` does nothing unless `dirty`: leaving or pausing an unchanged note never writes the old text back.
- `rememberBodyState` reloads the rich editor only when `bodyRev` changes.
- Refine: `RefineSheet` -> `Refiner.hearAgain / tidy / title`; apply goes through `applyRefinement` (sets `body`, clears `body_html`, bumps `bodyRev`).

## 5b. The live page and the bubble

`LiveScreen` (full-screen page shown while the app is in front):
- Reads `controller.state` and `controller.live` through `LiveViewModel`. `sensesTone` asks the controller for its pinned model (`activeModel()`), not what Auto would pick now (bug G).
- `Done` -> `onOpenNote(noteId, appended)` then `acknowledge()` (the note opens in the editor). `Failed`, `NoModel`, `Idle` -> `onClose()`: the message and any retry action are drawn by `VoiceHost` on the screen behind, so "Try another model" and the Models shortcut live there, not on the live page.
- Pause/resume/stop/discard call the controller directly.
- Paused: the pencil (`live-edit`) shows, disabled with a ring (`live-pending`) while `pendingCount > 0`. Edit mode: `live-edit-field` (a `BasicTextField(TextFieldState)`) with the tones painted from `LiveTranscript.tones()`; `live-edit-done` and the orb (`live-resume`) both commit; Resume also resumes. Leaving paused (stop, discard) closes edit mode, the text is already in the controller.

`BubbleService` (overlay, records in its own process with `startHere`, origin `Bubble` or `BubbleNote`):
- `Recording` / `Transcribing` drive the orb phases.
- `Done` while talkto is not in front: copies `controller.lastText` (the text as stored, after cleanup) to the clipboard; with Settings > "type into the field" on and no note made (`noteId == 0`) also `KeyboardWatch.insert(said)` into the focused field (never a password field); shows the result chip, auto-dismissed after `RESULT_MS`. A bubble dictation is a history row only (`noteId == 0`); `BubbleNote` also makes a note. The overlay Undo calls `controller.undo(done)` (note to the trash, or the dictation and its audio deleted).
- `Failed` / `NoModel`: a result chip with the message (`Failure.Engine` and `Failure.Language` have their own texts); there is no retry in the bubble, the recording is kept in History.
- `Done` while talkto is in front is ignored (the live page or `VoiceHost` shows it).

## 6. Keyboard (IME)

`TalktoImeService.startRecording` pins the model (`pinned`). `stopAndType` hands the recording to `KeyboardDictation.run` (bug H): it uses the pinned model, saves the WAV before the engine hears it (not for password or no-history fields), keeps a `failed` history row when the engine fails, maps `UnsupportedLanguageException` to the language message and any other failure to the engine message (not the microphone). The service then only types the answer.

## 6b. The Tasks page (0.7 P8)

| Step | Symbol | What it does |
|---|---|---|
| Mic on the page | `TasksRoute` -> `rememberVoiceStarter` -> `TasksViewModel.start` -> `requestStart(origin = Origin.Tasks)` | Same permission and start path as a note. `VoiceController.originFlow` says the recording is the page's: `AppNav` does not open the live page, `VoiceHost` hides its card (on the Tasks page) and its "saved" message |
| Saved | `persist` with `from = Tasks` | No AI cleanup, no note: a `tasks` history row and `Done(0, tone, dictationId, origin = Tasks)` |
| Tasks made | `TaskCapture` (singleton collector of `controller.state`) | Once per `dictationId`: reads the dictation text, `acknowledge()`, `TaskExtractor.extract` (model, else plain reader), `TaskCapture.save` per draft (upsert + `ReminderScheduler.schedule`), `status = Added(ids, reminder)` |
| Shown | `TasksScreen` | Collects `status`: strip "Added N tasks" with Undo (`TaskCapture.undo` deletes and cancels each alarm), row highlight, and the permission sheet when `reminder` and a permission is missing |
| Typed | `TasksViewModel.addTyped` -> `TaskCapture.add(plain = true)` | Plain reader only |
| Make tasks | Refine sheet row / editor menu -> `AppNav` `MakeTasksViewModel.make` | Model path on the note's text, then the Tasks page |
| Notification tap | `ReminderReceiver` content intent -> `LaunchRequest.OpenTask` | Tasks page with that task's sheet |

## 7. Known bugs

| Bug | What | Fix (commit) | Test |
|---|---|---|---|
| A | appended words hidden, then lost (`body_html` stale) | `RichHtml`, `appendedTo` writes both (a726144) | `LivePipelineTest.words_dictated_into_a_formatted_note_show_in_its_html_too`, `P1Tests` |
| B | stale editor overwrote the appended note | `observe`, read-only while recording, save only when dirty (a726144) | `EditorTest` (3 new) |
| C | mic did nothing when notifications were denied | permission check after the dialog by `granted(RECORD_AUDIO)`, injectable (a726144, 2a6156d) `VoiceStarterTest` (fake result registry) |
| D | audio lost when the engine failed | WAV written in `stop()`, `Failed(audioPath, dictationId)`, a `failed` history row, `retryWith` replaces that row (a726144, 2a6156d) | `LivePipelineTest.when_the_engine_fails_...` |
| E | appended audio dropped | `Wav.concat`, new file per append (a726144) | `LivePipelineTest.the_new_clip_is_added_...`, `P1Tests` |
| F | language changed mid-recording | pinned in `beginRecording` (a726144) | `LivePipelineTest.the_language_is_fixed_...` |
| G | live page read the wrong model for tone | `VoiceController.activeModel()` (a726144, ac6c145) | `LivePipelineTest.the_live_page_judges_tone_by_the_model_the_recording_started_with` |
| H | IME picked the model twice, wrong error, no audio | pinned model, error mapping, WAV saved, failed clip kept in history; moved into `KeyboardDictation` (a726144, 2a6156d) `KeyboardDictationTest` (the keyboard's logic is `KeyboardDictation`, the service only types its answer) |
| I | Bangla sent to Kitten as English | `UnsupportedLanguageException`, `ModelStore.active` never returns a model that cannot speak the language ("" if none) (a726144, ac6c145) | `RoutingEngineTest`, `ModelStoreTest` |
| J | a fast restart lost its target | locals in `stop()`, `appendTo` cleared before the result is published (a726144) | `LivePipelineTest.the_target_note_is_cleared_...` |
| L (P5) | a sentence spoken after a live edit removed the edit (`LiveTranscript.plus` rebuilt the object) | `plus` is `copy` (0.7 P5) | `LiveEditTest` (core:model) |
| M (P5) | stopping right after an edit re-heard the clip and threw the edit away; a failed sentence after the edit re-heard the whole clip over it | `finishEdited`, hearing only `pcm[sampleEnd..]` (0.7 P5) | `LivePipelineTest.stopping_right_after_an_edit...`, `...a_failed_sentence_after_the_edit...` |
| N (P5) | a sentence that failed before the edit was missing from the text the user made final | `beginEdit` hears it again first | `LivePipelineTest.a_sentence_that_failed_before_the_edit...` |
| K | two engines stayed loaded | `RoutingSpeechEngine.route` unloads the other (a726144) | `RoutingEngineTest` |

Also fixed in the follow-up (ac6c145): dictation rows exported by `Interchange` lost `enrichText` and `origin`; `ModelStore.active()` returning `""` made the Settings language warning disappear and `Refiner.suggestedModel` return `""`; "Try another model" listed models that cannot hear the language, and `Failure.Language` had no Models action.

Also fixed in the follow-up: `EditorViewModel.save` could store a new note twice when a keystroke cancelled a save that had already inserted (now `NonCancellable`).

Nothing is left open from the mapping:
- The gap between "saved" and "shown" in the editor is closed: `EditorViewModel` stays locked (`recording`) from the start of a recording into the note until the stored note (new `rev`) is loaded, or the recording ended without saving. `EditorTest.the_editor_stays_locked_until_the_recorded_words_are_shown` records every state and fails (3 of 3) when the lock is released early.
- After an engine failure the recording is a `failed` history row, so the bubble and the keyboard need no retry button of their own: History > Refine > Hear again reaches it.
- A list note gets the dictated sentence as a new item; lists have no tone display by design (the tone lens in P3 is for text notes), so there is no tone to show for the item.

## 8. Reminders after P12

- A reminder rings from `ReminderReceiver` (`ACTION_FIRE`). A repeating task's next time is worked out on the ring (`Repeats.next`), saved, and its alarm is set. One alarm exists per task, so a snooze **replaces** it: for a repeating task the snooze only borrows the alarm (the saved time stays the next occurrence), and when the snoozed ring fires and finds the saved time still ahead it puts the next occurrence's alarm back instead of moving the series again.
- `ReminderScheduler.rescheduleAll(allDayMinute)` (boot, update, clock or zone change, exact-alarm change): a repeating task whose reminder time has passed (the phone was off) moves to its next time first; any other past reminder is dropped.
- The all-day alert time is `SettingsRepository.allDayMinute`; changing it runs `TaskCapture.retimeAllDay()` on `TaskCapture`'s own scope.

## 9. Every path and the test that covers it (P12)

| Path | Test |
|---|---|
| New voice note | `VoicePipelineTest.a_recording_becomes_a_voice_note_with_audio_text_and_tone`, `LivePipelineTest.sentences_appear_while_recording_and_one_note_is_saved` |
| Append to a typed note | `LivePipelineTest.continuing_a_text_note_by_voice_adds_the_words_on_a_new_line` (a list: `continuing_a_list_by_voice_adds_an_item`) |
| Append to a formatted note | `LivePipelineTest.words_dictated_into_a_formatted_note_show_in_its_html_too` |
| Edit while paused | `LiveEditTest` (7, the page), `LivePipelineTest.an_edited_head_is_final_...` and 8 more (the controller) |
| Lens on/off edits | `EditorToneLensTest.typing_with_the_lens_on_is_the_same_text_with_the_lens_off`, `editing_the_words_moves_the_mood_with_them` |
| Refine with tone kept | `FlowAuditTest.refine_keeps_the_tone_and_formatting_is_reset_in_both_columns_and_undo_restores_both` (new in P12), `RefineSheetTest` (the sheet) |
| Change model | `EditorToneLensTest.hearing_again_with_another_model_replaces_the_text_and_undo_puts_it_back`, `the_model_sheet_lists_...` |
| Tasks with and without reminders | `TasksScreenTest.speaking_makes_two_tasks_and_only_the_one_that_asked_for_a_reminder_has_a_bell`, `ReminderAlarmTest`, `FlowAuditTest` (repeating: missed and snoozed) |
| Live type | `LiveTypeTest` (3), `LiveTypeSpacingTest`, `SegmenterTuningTest` |
| IME | `KeyboardDictationTest` (5) |
| Bubble dictate | `LivePipelineTest.a_dictation_from_the_bubble_goes_to_the_history_only_and_can_become_a_note_or_be_undone` |
| Backup round-trip with tasks | `BackupRepositoryTest.tasks_and_a_notes_model_and_language_survive_an_export_and_import_once` (core:data) |
