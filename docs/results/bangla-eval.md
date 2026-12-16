# Bangla accuracy (0.7 P10)

Measured on the PC with `scripts/eval-bangla.ps1` (run 2026-12-16). Nothing here was measured on a phone.

## Method

- **Data:** FLEURS `bn_in` test split (`google/fleurs`, CC-BY-4.0): the first 150 clips of the split's audio archive that have a transcript, 33.3 minutes of read speech. The first 40 of those 150 (9.0 minutes) were used for Whisper small, medium, turbo and large-v3 (the last three decode slower than real time) and for the `meetsync-indic` candidate. The *Clips* column says which. Audio is downloaded into a scratch folder and never committed.
- **Engine:** the Python `sherpa-onnx` 2.0.4 wheel, the version the app ships, CPU, 4 threads, greedy search. Every model file is the pinned revision and SHA-256 from `SherpaPacks.kt` and is hash-checked on download. Whisper gets `language=bn`, as in the app.
- **Text:** both sides go through Unicode NFC, Bangla digits to ASCII, no punctuation or symbols, no zero-width marks, single spaces. CER and WER are `jiwer` over the whole set (errors summed over clips, not an average of per-clip rates).
- **RTF** is decode time divided by audio time (model load excluded); x real time is 1 / RTF. This PC was busy with other work during the runs, so treat speeds as rough and only compare them with each other.
- **Streaming Vosk** is fed the whole clip plus half a second of silence, like `SherpaSpeechEngine.decodeOnline`.

## Results

| # | Model | Clips | CER % | WER % | RTF | x real time | Empty | Download MiB |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| 1 | `indic-bn` | 150 | 4.05 | 15.77 | 0.034 | 29.7 | 0 | 189 |
| 2 | `fastconformer-bn` | 150 | 4.82 | 18.77 | 0.018 | 55.8 | 0 | 132 |
| 3 | `omnilingual-1b` | 150 | 6.33 | 26.24 | 0.271 | 3.7 | 0 | 985 |
| 4 | `bangla-vosk` | 150 | 7.29 | 21.94 | 0.024 | 41.0 | 0 | 90 |
| 5 | `omnilingual-300m` | 150 | 9.05 | 34.97 | 0.111 | 9.0 | 0 | 349 |
| 6 | `dolphin-small` | 150 | 12.78 | 35.11 | 0.037 | 26.8 | 0 | 239 |
| 7 | `whisper-turbo@tps30` | 40 | 46.32 | 88.55 | 0.966 | 1.0 | 0 | 989 |
| 8 | `whisper-large-v3` | 40 | 74.45 | 89.82 | 3.053 | 0.3 | 0 | 1693 |
| 9 | `whisper-turbo` | 40 | 76.30 | 93.38 | 0.438 | 2.3 | 0 | 989 |
| 10 | `meetsync-indic` | 40 | 89.33 | 107.38 | 0.029 | 35.1 | 0 | 188 |
| 11 | `whisper-medium` | 40 | 95.65 | 100.00 | 1.563 | 0.6 | 0 | 902 |
| 12 | `whisper-small` | 40 | 97.13 | 103.31 | 0.541 | 1.8 | 0 | 358 |
| 13 | `whisper-tiny` | 150 | 117.06 | 150.02 | 0.060 | 16.7 | 4 | 99 |

Whisper rows use sherpa's default per-stream limit of 6 tokens per second, as the app does, except the `@tps30` row, which raises it to 30 (see below). `meetsync-indic` is a candidate that is not in the app.

## What this changed

- The old ranking was a judgment from two synthetic sentences: it put Dolphin first and IndicConformer last. Measured, **IndicConformer is the most accurate** (4.05 % CER, 15.77 % WER) and **Dolphin is the least accurate of the Bangla models** (12.78 % CER). The note that IndicConformer "dropped the first word of short clips" did not show up: no clip came back empty. `banglaRank` and its editorial comment are deleted; order, Auto, Quality and "Best for you" use the measured CER (`ModelInfo.bnCer`).
- **FastConformer Bangla** (`Sporer/sherpa-onnx-nemo-fastconformer-ctc-bn-int8`, a CC-BY-4.0 int8 export of `SayedShaun/stt_bn_fastconformer_ctc_large`) was added: CER 4.82 %, within a point of IndicConformer, 30 % smaller (132 vs 189 MiB) and about twice as fast; it beats Omnilingual 300M, Dolphin and Omnilingual 1B on accuracy while being smaller than all three. Its own model card reports 14.3 % WER / 3.6 % CER on a different 92-utterance FLEURS subset with its own normalisation; this run gives 18.77 % / 4.82 % on the first 150 clips with the normalisation above, so the two are not comparable, only the ranking is.
- **No Whisper model is usable for Bangla with the app's Whisper settings** (CER 74 % to 117 %). They are not flagged `bangla`, so the Bangla page does not offer them. Whisper large-v3 and turbo, which the plan asked to try with `language=bn`, are measured above.
- Whisper in sherpa-onnx 2.0.4 stops at `max_tokens_per_second=6` and `max_context_tokens=224` and logs "the decode stopped at the token limit". Bangla script needs many tokens per second of speech, so this truncates long clips, and the app runs Whisper at that default. Raising `max_tokens_per_second` to 30 was measured on two models: **whisper-turbo** (40 clips) goes from CER 76.30 % / WER 93.38 % to 46.32 % / 88.55 % (RTF 0.44 to 0.97), so the limit does cost it accuracy, but it is still far from usable; **whisper-small** (first 20 clips) gets worse, CER 96.8 % at the default, 102.2 % at 30 tokens per second, 139.3 % with the context also raised to 440 (repetitions). A rerun of **large-v3** at 30 tokens per second was stopped unfinished after 50 minutes (13 clips had already hit the 224-token context cap), so whether the limit helps large-v3 is **untested**; its row is the app's setting only. The `bangla = false` decision does not depend on it: the best Bangla model measures 4.05 % CER in 189 MiB.
- Whisper in other languages is affected by the same 6 tokens per second in the app (not changed here: no other language was measured, and the Bangla models are not Whisper).
- **First words.** The old note said IndicConformer "dropped the first word of short clips". On the 150 FLEURS clips no model lost a first word (11 clips are under 8 s, also none), and IndicConformer has the first word right most often (first word right: IndicConformer 85 %, FastConformer 82 %, Bangla Vosk 75 %, Omnilingual 1B 71 %, Dolphin 68 %, Omnilingual 300M 63 %, one lost first word, from the 300M). But in the app's own engine, on the 5.4 s synthetic `bn-a` fixture, IndicConformer's output lacks the leading "আমি" that FastConformer's output has, and spells আগামীকাল as আগামকাল (see "Through the app's own engine"; no reference text for that fixture is stored, so this is a difference between two outputs, not a scored error). One synthetic clip neither confirms nor rules out the old note, so it is a phone-checklist item.

## Through the app's own engine

Both Bangla models the changes touched were run through `EngineBenchActivity` (the app's `ModelStore` download with the pinned URLs and SHA-256, then `SherpaSpeechEngine`), on the x86_64 emulator, because the X200 was not connected: `fastconformer-bn` downloaded and verified its two files, loaded the new root-level `model.int8.onnx` branch, and transcribed the `bn-a` fixture (5.4 s) into a complete Bangla sentence in 1046 ms cold, 89 to 105 ms warm; `indic-bn` (the `bn/model.int8.onnx` branch) loaded and transcribed it, without the first word, in 676 ms cold, 176 to 191 ms warm. These times are the emulator's host CPU, not a phone's, and prove only that the engine wiring works. Running them with Kitten and the cleanup model in one process on the X200 is still open (`docs/phone-checklist.md`, P10), so `phoneTested` stays false.

## Candidates examined

| Candidate | Result |
|---|---|
| `Sporer/sherpa-onnx-nemo-fastconformer-ctc-bn-int8` | ready sherpa-onnx export, CC-BY-4.0, 138 MB; measured; **added** |
| `bangla-vosk` (`csukuangfj2/...streaming-zipformer-bn-vosk-2026-02-09`) | already in the app at that exact revision, so there is no newer one |
| `NiranjanYadavIN/indicconformer-sherpa-onnx` | already `indic-bn`; not added twice |
| `meetsync/indic-conformer-onnx-sherpa` (MIT, 188 MiB int8) | one multi-Indic model (8 languages, a shared 5,633-token vocabulary, converted from AI4Bharat's Hindi hybrid) with no way to pick Bangla; run as a plain NeMo CTC model it scores **89 % CER**, so it is not a Bangla pack. Measured (40 clips), not added (the `bangla-candidates.json` entry stays as the example of the mechanism) |
| Whisper Bangla fine-tunes (`tanvir-voice2json/whisper-small-bn-onnx`, `anuragshas/whisper-small-bn`, `bengaliAI/tugstugi_bengaliai-asr_whisper-medium`, ...) | Hugging Face Optimum / Transformers / CTranslate2 formats, not the sherpa-onnx layout. Using one means exporting it and hosting the export (publishing under the user's account); **not done**, nothing was uploaded. If wanted, the cheapest to try is a small fine-tune, since Whisper-small and medium base models score 96 to 97 % CER here |
| Moonshine for Bangla | the Moonshine packs on Hugging Face cover ar, de, ja, ko, mk, uk, vi, zh and English; none for Bangla. Skipped |
| `whisper-turbo`, `whisper-large-v3` with `language=bn` | already in the catalogue; measured; not flagged `bangla` |

## Limits

- FLEURS is read speech recorded for the benchmark, not a phone microphone in a room, and the 150 clips are about 33 minutes: differences under about half a point of CER are within what another sample could change. No confidence intervals were computed.
- The Whisper rows use 40 clips, so they are not paired with the 150-clip rows (same first 40, fewer of them).
- The Sporer export's upstream training data may include FLEURS train (its model card says so); the test split was used here.
- Speeds are for this PC's CPU. The real time per model on the Vivo X200 is unmeasured and queued in `docs/phone-checklist.md` (P10).
