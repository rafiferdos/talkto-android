# How a recording becomes a note (0.7, written in P1)

Find things by symbol name. Kept current until P12.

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
- `pause()` closes the open sentence; `resume()` continues.
- `discard()` keeps nothing.

## 3. Stop and save

1. `stop()` reads `appendTo` and `origin` once into locals (bug J), then in a coroutine: `r.stop()` -> `Transcribing`.
2. **The WAV is written here** (`files.dictationAudioPath()`) when the clip passes `precheck` (bug D).
3. `Finish` event drains the worker. `finishLive(pcm, audio, target, from)`: all sentences fine -> `persist(...)` with the live text; else `process(...)` hears the whole clip.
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
| `enrich_text` | `persist`, `appendedTo`, Refine apply | tone views (`ToneRuns`), `AnnotatedTranscript` |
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

## 6. Keyboard (IME)

`TalktoImeService.startRecording` pins the model (`pinned`); `stopAndType` uses it for the check and the transcription (bug H), maps `UnsupportedLanguageException` to the language message and any other failure to the engine message (not the microphone), and saves the WAV with the dictation (not for password or no-history fields).

## 7. Known bugs

| Bug | What | Fix | Test |
|---|---|---|---|
| A | appended words hidden, then lost (`body_html` stale) | `RichHtml`, `appendedTo` writes both | `LivePipelineTest.words_dictated_into_a_formatted_note_show_in_its_html_too`, `P1Tests` |
| B | stale editor overwrote the appended note | `observe`, read-only while recording, save only when dirty | `EditorTest` (3 new) |
| C | mic did nothing when notifications were denied | permission check by `checkSelfPermission` | none (Compose permission launcher, reviewed by reading) |
| D | audio lost when the engine failed | WAV written in `stop()`, `Failed(audioPath)`, `retryWith` | `LivePipelineTest.when_the_engine_fails_...` |
| E | appended audio dropped | `Wav.concat`, new file per append | `LivePipelineTest.the_new_clip_is_added_...`, `P1Tests` |
| F | language changed mid-recording | pinned in `beginRecording` | `LivePipelineTest.the_language_is_fixed_...` |
| G | live page read the wrong model for tone | `VoiceController.activeModel()` | none (one line; the pinned model is covered by F's pinning) |
| H | IME picked the model twice, wrong error, no audio | pinned model, error mapping, WAV saved | none (service; needs the phone, see phone-checklist) |
| I | Bangla sent to Kitten as English | `UnsupportedLanguageException`, `ModelStore.active` never returns a model that cannot speak the language ("" if none) | `RoutingEngineTest`, `ModelStoreTest` |
| J | a fast restart lost its target | locals in `stop()`, `appendTo` cleared before the result is published | `LivePipelineTest.the_target_note_is_cleared_...` |
| K | two engines stayed loaded | `RoutingSpeechEngine.route` unloads the other | `RoutingEngineTest` |

Not fixed here (found while mapping, for later phases):
- Dictation rows exported by `Interchange` lose `enrichText` and `origin` (the DTO never had them).
- A failed append retried with another model goes to the target note again only if the failure carried it (`Failed.noteId`); the history row is created by `persist`, as for any dictation.
- List notes appended by voice add the cleaned sentence as an item; tone for the item is not shown.
