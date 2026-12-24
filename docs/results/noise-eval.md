# Laughs, coughs and other noise (2026-12-24)

**The defect.** `Segmenter` only knows how loud a sound is, so every laugh, cough and sneeze went to the speech model, and a speech model always answers with words. **The fix** is `VoiceGate`: while you speak, every quarter of a second is judged once by a sound recogniser (CED-tiny, 527 kinds of sound, 6 MB, in the app) and a voice detector (Silero v6). Sound in which nobody speaks never reaches a model; a loud noise inside a sentence is lowered to the level of the room.

Everything below is for one clip per sound; "written" means at least one letter came out.

## Noise that became words

300 close-up recordings of 50 people (VocalSound: cough, laughter, sigh, sneeze, sniff, throat clearing; 299 used, one "sigh" is somebody talking). The gate's scores are cross-validated: a clip is judged by weights that never saw that person.

| Model | Before (1.1.3) | Now |
|---|---:|---:|
| whisper-tiny-en (before: also as "[coughing]", which is now removed) | 299 of 299 | 16 (5 %) |
| sense-voice | 145 | 18 (6 %) |
| parakeet-v2 | 46 | 12 (4 %) |

The desktop app's rule (Silero alone) let 42 of 50 laughs, 34 of 50 throat clearings, 28 of 50 sneezes and 22 of 50 coughs pass.

## Speech that is still heard

"Sure" is a score of -0.5; the column says how many clips reach it. Below it the model is asked and three different words are believed, which brings the whispers to 29 of 30.

| Speech | Sure |
|---|---:|
| Read English, very quiet English (FLEURS, mostly under 1 % peak), Bangla | 100 % |
| Whispered sentences of people the weights never heard (Expresso, 30) | 93 % with cross-validated weights, 90 % with the shipped ones |
| Laughing while talking (Expresso, 30) | 100 % / 97 % |
| One word on its own: computer voices / cut from read speech | 96 % / 98 % |
| Very slow speech, a second between the words: normal voice / Bangla / laughing | 98 to 100 % / 98 % / 87 to 90 % |
| The same, each word whispered | 84 to 86 % (function words cut from a sentence, under 0.3 s: 60 %) |

A meeting is judged more loosely (sure from -2): far voices are kept in 97 % of long stretches and 81 % of single words, and more noise passes (cough 20 %, laughter 42 % before the three-word rule).

## Noise inside a sentence

A laugh, cough, sneeze or throat clearing put between two halves of a read sentence (48); wrong or invented words / lost words, and what lowering does to whispers (30, unseen people).

| Model | Noise inside: before | Now | Whispers: before | Now |
|---|---:|---:|---:|---:|
| whisper-tiny-en | 6.2 / 3.6 % | 2.2 / 2.6 % | 15.4 / 3.1 % | 18.0 / 3.1 % |
| sense-voice | 2.4 / 0.0 % | 1.4 / 0.2 % | 12.3 / 2.2 % | 14.5 / 2.2 % |
| parakeet-v2 | 0.7 / 0.8 % | 1.0 / 0.7 % | 7.9 / 2.6 % | 8.3 / 2.6 % |

Pieces from the score -2 on are left alone. A stricter limit (-0.5) cost whispers more (sense-voice 15.8 %), a looser one (-3) left whisper-tiny at 4.1 % with noise inside. Cutting the noise out, or silence instead of the room's sound, was worse in every model.

## On the phone (Vivo X200, debug build)

- 480 clips through the app: the same verdict as on the PC for every one (the scores differ by 0.02 in the middle, 1.7 at most, far from the limit).
- 1221 s of sound judged in 27.8 s: 23 ms for a second of speech, about 6 ms for each quarter of a second. Emulator: 25 ms.
- Parakeet v2, 10 clips each: all 10 whispered sentences written word for word as without the gate.
- A 50 s recording through the whole recording path (sentence, laugh, whisper, cough, whisper, laugh, sneeze, laughing sentence, throat clearing), looking at the screen 25 times a second: no word for any laugh, cough or sneeze. The first run showed "Okay, thank you." for the throat clearing for a moment; since then a live look asks for a point more from the newest half second and shows nothing unsure. That took the noises that flash from 3.2 % to 0 of 284 and costs 0.06 s until the first word; in the second run nothing flashed.

## Known limits

- A short sneeze with a voice in it ("a-choo") can still be a word; about one noise in twenty is.
- A single short word can be lost, most of all when it is whispered alone. The recording is kept in History, and "Try another model" and "Hear again" ask the model whatever the gate thinks.
- Somebody else talking is speech. The gate knows voices from noise, not whose voice it is.
- Not measured: the Redmi K50i (battery empty), and real coughs into a real microphone (the clips were played from files into the recording path).

## Data and scripts

`scripts/voice-gate/` holds the scripts as they were run (paths of this PC): `get`, `getex`, `ami` fetch and cut the clips, `sets`, `slow`, `slowbn`, `data2` build the teaching set, `fit` and `final` write `voice-weights.bin`, `parity`, `zone`, `flash`, `m3a`, `m3b` make the tables above. Clips: VocalSound (CC BY-SA 4.0), AMI, LibriSpeech, FLEURS (CC BY 4.0), Expresso (CC BY-NC 4.0, only to measure, never to fit). No sound is in the repository. On a phone: push WAVs into a folder in the app's external files and run `am start -n app.talkto.debug/app.talkto.gallery.EngineBenchActivity --es noise <folder> [--es model <id>]`; `RealModelTest.a_recording_with_noises_is_written_without_them` plays a `live.wav` into a recording.
