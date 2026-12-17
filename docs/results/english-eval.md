# English accuracy and "missing my words" (0.8 P3, 2026-12-17)

FLEURS `en_us` test, the first 40 clips (CC-BY-4.0, audio not committed), sherpa-onnx 2.0.4 on this PC, the same model files as the app. Text is normalised on both sides (lower case, no punctuation). Every cell is **WER % / deleted words %**. Kitten cannot run on this PC, so it is not here.

- **Whole clip**: the clip heard in one piece with the app's `Gain`.
- **As the app hears it**: cut at `Segmenter`'s points (written by `EvalCutsTest`), each piece with `Gain`; a clip with no piece is heard whole, as the app does. Partial results and word lists are not simulated.

| Model | Whole clip | As the app, before the fix | As the app, after |
|---|---:|---:|---:|
| parakeet-v2 | 4.7 / 0.4 | 25.0 / 18.6 | 7.5 / 2.0 |
| whisper-turbo | 5.1 / 0.5 | 25.6 / 18.8 | 7.8 / 2.3 |
| parakeet-unified-en | 5.4 / 0.7 | 24.6 / 19.1 | 7.1 / 2.3 |
| parakeet-v3 | 5.6 / 0.5 | 29.3 / 23.0 | 7.8 / 2.3 |
| sense-voice | 6.4 / 0.6 | 26.4 / 19.7 | 9.3 / 2.5 |
| whisper-small-en | 6.5 / 0.7 | 26.6 / 19.1 | 9.2 / 2.5 |
| whisper-small | 7.5 / 0.7 | 27.2 / 18.9 | 10.2 / 2.3 |
| canary-180m | 7.6 / 0.4 | 27.5 / 18.6 | 9.0 / 2.1 |
| nemotron-live | 9.7 / 0.8 | 30.5 / 21.8 | 12.4 / 3.2 |
| moonshine-base-en | 10.0 / 1.2 | 34.1 / 15.9 | 13.1 / 2.3 |
| moonshine-tiny-en | 12.7 / 1.8 | 34.9 / 15.8 | 18.7 / 2.9 |
| whisper-tiny-en | 12.8 / 2.5 | 34.8 / 21.4 | 15.6 / 4.6 |
| zipformer-en-kroko | 13.7 / 4.8 | 36.2 / 27.3 | 18.2 / 8.9 |

## The defect

`Segmenter` never set its speech threshold below 0.002 RMS. 26 of these 40 clips are recorded very low (peak under 5 % of full scale, 21 under 1 %). On them it kept nothing in 11 clips and only part of the rest, so words went missing that every model reads when given the whole clip. `MIN_THRESHOLD` is now 0.0005 (the threshold still starts at 0.0018 and follows the room's noise). Mean share of audio kept went from 54 % to 88 %; clips with nothing kept from 11 to 1. A JVM test (`a murmur far below the old floor...`) holds it.

By recording level, before → after (as the app hears it):

| Model | Peak ≥ 5 % (14 clips) whole → app | Peak 1 to 5 % (5 clips) whole → app | Peak < 1 % (21 clips) app before → after |
|---|---:|---:|---:|
| parakeet-v2 | 5.7 / 0.7 → 7.1 / 0.7 | 5.8 / 0.0 → 9.7 / 0.0 | 38.6 / 32.9 → 7.2 / 3.2 |
| whisper-turbo | 5.3 / 0.7 → 7.1 / 0.7 | 3.9 / 0.0 → 4.9 / 1.0 | 39.5 / 33.5 → 8.9 / 3.6 |
| parakeet-unified-en | 5.3 / 0.7 → 6.0 / 0.7 | 4.9 / 1.0 → 6.8 / 1.0 | 39.1 / 34.0 → 7.9 / 3.6 |
| parakeet-v3 | 6.7 / 0.7 → 7.4 / 0.7 | 5.8 / 0.0 → 6.8 / 1.0 | 42.7 / 37.6 → 8.3 / 3.6 |
| sense-voice | 7.4 / 1.1 → 9.2 / 1.1 | 8.7 / 1.0 → 8.7 / 1.0 | 39.7 / 34.2 → 9.6 / 3.6 |
| whisper-small-en | 7.1 / 0.7 → 8.8 / 0.7 | 7.8 / 1.0 → 7.8 / 1.0 | 39.3 / 34.0 → 9.8 / 3.8 |
| whisper-small | 8.8 / 0.7 → 10.6 / 0.7 | 7.8 / 1.9 → 7.8 / 1.0 | 40.1 / 33.3 → 10.4 / 3.6 |
| canary-180m | 7.4 / 0.4 → 8.8 / 0.7 | 10.7 / 1.0 → 9.7 / 0.0 | 39.9 / 32.9 → 8.9 / 3.4 |
| nemotron-live | 10.6 / 0.7 → 11.3 / 1.1 | 11.7 / 1.0 → 11.7 / 1.0 | 44.4 / 37.2 → 13.2 / 4.9 |
| moonshine-base-en | 11.3 / 1.4 → 13.4 / 1.4 | 4.9 / 1.0 → 4.9 / 1.0 | 47.6 / 27.6 → 14.6 / 3.2 |
| moonshine-tiny-en | 14.8 / 2.8 → 14.1 / 1.1 | 10.7 / 1.0 → 14.6 / 1.0 | 46.1 / 27.8 → 22.3 / 4.5 |
| whisper-tiny-en | 14.5 / 1.1 → 17.7 / 1.8 | 7.8 / 1.0 → 7.8 / 1.0 | 48.6 / 37.4 → 16.1 / 7.0 |
| zipformer-en-kroko | 12.7 / 1.1 → 14.8 / 3.5 | 10.7 / 1.0 → 13.6 / 1.9 | 50.7 / 44.2 → 21.2 / 13.6 |

What is left: on near-silent clips the pieces still lose a few points more than the whole clip. At a normal level chunking costs about 1 to 3 points of WER and almost no words.

**Not known:** how loud speech really is on the X200. The new floor lets quieter sounds open a sentence in a silent room; a piece with a peak under 0.003 is still skipped. Both need the phone.

## Whisper `max_tokens_per_second`: 6 against 15

whisper-tiny-en, small-en, small and turbo gave identical WER and deletions at both on these clips, so the app keeps sherpa's default (6).

Reproduce: `pwsh scripts\eval-bangla.ps1 -Work <dir> -Lang en -Clips 40 -Models '<ids>'`; cut points with `TALKTO_CUTS_DIR=<dir>/data/clips-en` and `.\gradlew.bat :core:model:test --rerun`, then `-Chunks <dir>/data/clips-en-cut.json -Tag cut`.
