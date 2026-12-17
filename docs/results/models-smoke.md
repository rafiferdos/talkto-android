# Smoke run of the 48 models added in 0.8 P3 (2026-12-17)

This shows that each model loads and returns text. It is not an accuracy measure: it is one clip per model.

- **PC**: sherpa-onnx 2.0.4 Python wheel on this PC, the same files (revision and SHA-256) the app downloads. English: the first FLEURS `en_us` test clip. Own language: the first FLEURS test clip of that language. A model for another language is expected to fail on the English clip.
- **Emulator**: `talkto_api36` (x86_64), the app's own engine (`EngineBenchActivity`), one model of each new family, smallest first where the family has several. Warm time for the 10 s clip, then what the GPU self-check stored.

| Model | Family | English clip WER / CER % | Own language CER % | Emulator: warm, GPU check |
|---|---|---:|---:|---|
| moonshine-tiny-en-v1 | MoonshineV1 | 16 / 17 |  | 151 ms, slower |
| moonshine-base-en-v1 | MoonshineV1 | 5 / 1 |  |  |
| moonshine-tiny-en | MoonshineV2 | 21 / 18 |  | 154 ms, ok (NNAPI kept) |
| moonshine-tiny-ja | MoonshineV2 | 100 / 110 | ja: 11 |  |
| moonshine-tiny-ko | MoonshineV2 | 100 / 86 | ko: 39 |  |
| moonshine-base-en | MoonshineV2 | 5 / 1 |  |  |
| moonshine-base-es | MoonshineV2 | 100 / 100 | es: 1 |  |
| moonshine-base-zh | MoonshineV2 | 11 / 4 | zh: 96 |  |
| moonshine-base-ja | MoonshineV2 | 353 / 116 | ja: 4 |  |
| moonshine-base-ar | MoonshineV2 | 111 / 86 | ar: 3 |  |
| moonshine-base-uk | MoonshineV2 | 111 / 107 | uk: 0 |  |
| moonshine-base-vi | MoonshineV2 | 132 / 91 | vi: 0 |  |
| whisper-tiny-en | Whisper | 5 / 1 |  |  |
| whisper-base | Whisper | 5 / 1 |  |  |
| whisper-base-en | Whisper | 5 / 1 |  |  |
| whisper-small-en | Whisper | 5 / 1 |  |  |
| whisper-medium-en | Whisper | 26 / 6 |  |  |
| distil-small-en | Whisper | 5 / 1 |  |  |
| distil-medium-en | Whisper | 5 / 1 |  |  |
| distil-large-v35 | Whisper | 5 / 1 |  |  |
| zipformer-en-20m | StreamingZipformer | 37 / 31 |  |  |
| zipformer-zh-14m | StreamingZipformer | 100 / 100 | zh: 0 |  |
| zipformer-ru-small | StreamingZipformer | 100 / 90 | ru: 0 |  |
| zipformer-multi8 | StreamingZipformer | 84 / 71 |  |  |
| zipformer-en-kroko | StreamingZipformer | 16 / 17 |  |  |
| zipformer-small-en | Transducer | 21 / 18 |  | 211 ms, slower |
| zipformer-en-punct | Transducer | 32 / 22 |  |  |
| zipformer-vi-30m | Transducer | 100 / 93 | vi: 0 |  |
| xasr-zh-en | Transducer | 21 / 18 |  |  |
| conformer-en-small | NemoCtc | 16 / 17 |  |  |
| citrinet-en-512 | NemoCtc | 21 / 18 |  | 773 ms, slower |
| parakeet-ja | NemoCtc | 100 / 100 | ja: 4 |  |
| fastconformer-en-live | StreamingNemoCtc | 21 / 18 |  | 1428 ms, slower |
| parakeet-v2 | NemoTransducer | 5 / 1 |  |  |
| parakeet-unified-en | NemoTransducer | 5 / 1 |  |  |
| gigaam-ru-en | NemoTransducer | 5 / 1 | ru: 0 |  |
| nemotron-live | StreamingNemoTransducer | 21 / 18 |  | 1692 ms, slower |
| canary-180m | Canary | 21 / 18 |  | 1351 ms, slower |
| sense-voice-2025 | SenseVoice | 32 / 16 |  |  |
| sense-voice-nano | SenseVoice | 21 / 18 |  |  |
| funasr-nano | FunAsrNano | 5 / 1 | zh: 0 | 2180 ms, slower |
| medasr | MedAsr | 5 / 1 |  | 195 ms, slower |
| dolphin-base | Dolphin | 100 / 100 | zh: 0 |  |
| paraformer-en | Paraformer | 21 / 18 |  | 221 ms, slower |
| paraformer-trilingual | Paraformer | 21 / 18 |  |  |
| zipformer-zh-ctc | ZipformerCtc | 116 / 82 | zh: 0 | 142 ms, slower |
| wenet-yue | WenetCtc | 42 / 11 | yue: 36 | 273 ms, slower |
| fire-red-asr2 | FireRedCtc | 32 / 20 |  | 1898 ms, words differ |

Notes:
- `moonshine-base-zh` puts a space between every Chinese character (96 % CER on the PC script, which counts spaces; the words are all right). The app now removes those spaces (`HanText`).
- `wenet-yue` writes simplified characters where FLEURS has traditional ones: its Cantonese CER is mostly that.
- Japanese WER is meaningless (no spaces between words): read the CER.
- `zipformer-zh-ctc` returns `<unk>` on English and reads its own language fully.
- Dropped: `cohere-nano`. sherpa-onnx 2.0.4 fails to run it (`Got invalid dimensions for input: in_n_layer_self_k_cache ... Got: 0 Expected: 128`) and returns nothing.
- Kitten does not run on the emulator (arm64 only).

## NNAPI on the emulator

The path is real: sherpa-onnx logs `Use nnapi`, and Android compiles the graph on `nnapi-reference` (the emulator has no accelerator, so speed here says nothing about a phone). `libonnxruntime.so` exports `OrtSessionOptionsAppendExecutionProvider_Nnapi` for both x86_64 and arm64-v8a. The self-check kept NNAPI for `moonshine-tiny-en`, refused it as slower for the other families, and refused it for `fire-red-asr2` because the words differed from the CPU's.

## The models that shipped before P3

P3 rewired every family's sherpa configuration, so one model of each older family was run again in the app on the emulator (`EngineBenchActivity`, benchmark clips): `indic-bn` CER 5.0 %, `fastconformer-bn` CER 2.3 %, `bangla-vosk` CER 5.4 %, `whisper-tiny` WER 5.6 %, `sense-voice` WER 2.8 %, `dolphin-small` CER 7.2 % (kept on NNAPI), `parakeet-v3` WER 0 %, `omnilingual-300m` WER 5.0 % / CER 9.5 %, `qwen3-asr` WER 0 %. All loaded and matched their words. Not run: the larger Whispers and `omnilingual-1b` (same families), Kitten (arm64 only). SenseVoice's tone tag was not exercised: the clips are neutral.
