# `talkto-export-v1.json`

One self-contained JSON file with everything in the database. It exists so a later sync (or a move to another phone) needs no schema change; the shape is pinned by `InterchangeTest` (JVM) and `BackupRepositoryTest` (Room, on a device).

```jsonc
{
  "format": "talkto-export-v1",      // refused if different
  "exportedUtc": "2026-12-12T11:30:00Z",
  "app": "talkto-android 0.1.0",
  "notes": [{
    "uid": "…",                      // stable key across devices; integer ids are local and not exported
    "title": "", "body": "", "kind": "text|list", "color": "Default|Red|…|Gray",
    "pinned": false, "archived": false, "trashedUtc": null,
    "createdUtc": "…", "updatedUtc": "…",              // ISO-8601 UTC, sub-second digits kept
    "sourceDictationId": 7,                            // an id of a dictation inside this same file, or null
    "audioPath": "audio/notes/x.wav", "enrichText": "[Calm]…[/Calm]", "tone": "Calm",
    "sortOrder": 0, "rev": 1,                          // Android-only; the desktop may ignore them
    "items": [{ "text": "milk", "checked": false }],   // order = position
    "labels": ["home"], "images": ["images/2026/12/….jpg"]   // relative paths, order = position
  }],
  "dictations": [{ "id": 7, "createdUtc": "…", "durationMs": 12500, "rawText": "", "text": "", "tags": ["Calm"],
                   "model": "kitten-asr-small-enhanced", "audioPath": null, "latencyMs": 900, "status": "ok", "error": null }],
  "words": [{ "find": "kitten asr", "replace": "Kitten-ASR" }]
}
```

Rules
- Unknown keys are ignored, so a newer app's file still opens. A different `format` value is an error.
- File paths are **relative**; the files themselves are not inside the JSON (a sync moves them separately).
- Importing never changes or deletes what is already in the database: a note whose `uid` exists is skipped, a dictation with the same time and raw text is reused, a word whose `find` exists (case-insensitive) is skipped. Dictation ids are remapped, and each note's `sourceDictationId` follows the mapping.
- The database tables keep the desktop's names and columns (`notes`, `note_items`, `labels`, `note_labels`, `note_images`, `dictations`, `words`); timestamps in the database are the desktop's text form (`2026-12-12T11:30:00.0000000Z`, 7 digits), which sorts as text.
