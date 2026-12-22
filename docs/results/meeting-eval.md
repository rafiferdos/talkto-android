# Meeting models (1.0)

Measured on the PC on 2026-12-22 (CPU). Phone numbers are in their own section when they exist. Audio and models are never committed.

## Who speaks when

AMI meetings (CC BY 4.0), one far microphone mix, `scripts/eval-meetings.py`. "Words" is the share of spoken words that end up under the right person when the app cuts the turns.

| System | ES2004a (17.5 min) | TS3003a (25 min) | EN2002a (36 min) | Mean | People found (real) |
|---|---:|---:|---:|---:|---|
| Nemotron 3 Diarization int8, 27.2 s chunks | 91.8 % | 93.9 % | 91.9 % | **92.5 %** | 4 (4), 4 (4), 4 (4) |
| the same, audio made louder first | 85.2 % | 93.7 % | - | 89.5 % | 5 (4), 4 (4) |
| pyannote 3.0 + CAM++ (threshold 0.7) | 65.5 % | - | - | - | 18 (4) |
| pyannote 3.0 + TitaNet small (0.8) | 62.2 % | - | - | - | 14 (4) |
| pyannote 3.0 + WeSpeaker ResNet34 (0.7) | 44.9 % | - | - | - | 30 (4) |

Target was 80 %: met by Nemotron only. The threshold of the pyannote systems was not tuned; their gap is far larger than tuning usually gives. The strict DER (30 to 37 %) is mostly "missed" time: AMI's word times run on into the pause after each word.

## Mixed Bangla and English

`scripts/eval-mixed.py`, 24 Bangla and 24 English FLEURS clips.

| Language told by | 1.5 s | 3 s | 6 s | 12 s |
|---|---:|---:|---:|---:|
| Whisper Tiny | 43 of 48 | 46 of 48 | 48 of 48 | 48 of 48 |
| Whisper Base | 43 of 48 | 48 of 48 | 48 of 48 | 48 of 48 |

Each clip heard by the model of its language: Bangla (IndicConformer) 11.2 % of words and 2.6 % of letters wrong, English (Parakeet v2) 4.8 % of words wrong. The same numbers whether the language was known or told by Whisper Tiny. On the phone (K50i, the whole pipeline, 20 FLEURS clips joined into one conversation that changes language every turn): 20 of 20 turns got the right language, Bangla 18.3 % of words and 3.9 % of letters wrong, English 5.3 % of words wrong; 237 s of sound took 60 s. Not measured: a sentence that mixes both languages inside itself, and Gemma 4's own audio input (not needed after this result). Omnilingual 1B was already worse for Bangla (6.33 % of letters, `bangla-eval.md`) and slower.

## Summary

`scripts/eval-meeting-summary.py` with the app's own prompts, two AMI meetings, human transcripts, temperature 0. "Shared words" is a floor made by counting: at least half of a statement's content words are in the lines it cites or next to them.

| Model | Statements | Cite a real line | Shared words | Time (42.5 min of meeting, PC) |
|---|---:|---:|---:|---:|
| Gemma 4 E2B (2.5 GB) | 59 | 59 | 57 (97 %) | 89 s |
| Gemma 4 E4B (3.5 GB) | 41 | 41 | 37 (90 %) | 176 s |
| Qwen3.5 4B int4 (2.7 GB), earlier prompt, one meeting | 27 | 27 | 24 (89 %) | 178 s for 17.5 min |

Read by hand: facts and numbers are right in both Gemma models. Their weak spot is calling things done in the room ("sit down", "draw in black") an action. A second short question ("which of these are left to do after the meeting?", 2 to 3 s) dropped 11 of 14 (E2B) and 5 of 7 (E4B) actions of TS3003a, 4 of 6 and 5 of 6 of ES2004a, and kept the three planted real tasks each time except once, when E2B dropped the Bangla one. Filtered actions are therefore shown as "possible", never lost. Qwen3.5 found no decision and was the slowest: not used.

## On the phone (Redmi K50i, 8 GB, Android 16), 2026-12-22

`MeetingBenchActivity`, the app's own pipeline on recorded AMI meetings, screen on, USB connected. "Own" is the app's private memory; "free" is the least Android reported as available while the step ran. A K50i at rest had 2.7 to 3.5 GB available.

| Step | 17.5 min (ES2004a) | 60.8 min (EN2002a + TS3003a) | Own | Least free (hour) |
|---|---:|---:|---:|---:|
| Speakers | 34 s | 118 s | 285 MB | 2695 MB |
| Words (Parakeet v2) | 67 s | 225 s | 1234 MB | 1706 MB |
| Summary (Gemma 4 E2B) and packing the sound | 88 s | 242 s | - | 672 MB |
| **Whole meeting** | **3 min 9 s** | **9 min 45 s** | | |

The hour became 930 lines and a 14 MB sound file. The battery's temperature rose from 29.8 to 36.8 °C and Android reported no heat limit. Two meetings with four different people each were joined for the hour. The model can tell eight voices apart, yet it gave the second four people the labels of the first four: 4 speakers instead of 8. In single meetings it found the right number three times out of three. A person who joins late and sounds like somebody else may be labelled wrongly; the page lets you change who said a line.

**Gemma 4 E4B on 8 GB:** it ran to the end once, but only 237 MB stayed available and Android closed other apps. talkto therefore does not use it on this phone ("does not have the memory to run it beside your other apps"); the rule is that the model and the memory you keep free (512 MB unless changed, 1 GB from 10 GB of memory up) must fit in what a phone at rest has available, taken as its memory less 4.7 GB and never more than half. On a 16 GB phone it fits. That was not tested.

**Found by the hour, fixed:** the merged list kept the first 40 statements, so the last 25 minutes were missing from the summary. Every part now gets its turn.
