# Third-party notices

- **Roboto Flex** (`core/designsystem/src/main/res/font/roboto_flex.ttf`): SIL Open Font License 1.1, The Roboto Flex Project Authors. Subset to Latin and to the opsz/wght/wdth axes.
- **multimodal.cpp** (engine core, `libmultimodal.so`) and **kasr** (`libkasr.so`): Apache-2.0. Licence texts ship in `core/speech/src/main/assets/multimodal/`.
- **llama.cpp / ggml** (statically inside `libkasr.so`): MIT.
- **KittenML model weights**: downloaded by the user, no licence stated by the authors; shown on the Models page.
- **Bricolage Grotesque** (`bricolage_grotesque.ttf`) and **JetBrains Mono** (`jetbrains_mono.ttf`): SIL Open Font License 1.1, their authors. Subset to Latin, variable axes kept.
- **Haze** 2.2.0 (glass blur, Chris Banes): Apache-2.0. **Lucide icons** (`icons-lucide-cmp` 2.2.1, Composables): ISC for Lucide, MIT for the Compose wrapper.
- **Mirage** 0.1.0 (Metaballs, Mesh, Smoke ring, Pulse, Blob, Sphere and Ripple orb looks; a port of Paper Shaders by AndroidPoet): Apache-2.0. **Kraft** 0.2.0 (the nine "thinking" orb looks: Orbits, Globe, Cube, Wave, Web, Braid, Ribbon, Ring, Morph; burkido): MIT, with the licence texts of its own dependencies in its package. Not used: the HypnoticCanvas shader module (mostly CC BY-NC-SA, not for commercial use).
- **MaterialKolor** 5.0.1: MIT. **AndroidX / Jetpack Compose / Material 3 / Room / Hilt (Dagger) / kotlinx**: Apache-2.0.

- **sherpa-onnx** 2.0.4 (k2-fsa; `libsherpa-onnx-jni.so`, its Kotlin API files, the prebuilt Android libraries): Apache-2.0. **ONNX Runtime** (`libonnxruntime.so`, Microsoft): MIT.
- **LiteRT-LM** 0.20.1 (`litertlm-android`, Google; pulls in LiteRT 2.4.1, Gson and kotlin-reflect): Apache-2.0.
- **compose-rich-editor** 1.3.0 (Mohamed Rejeb): Apache-2.0.

Speech and cleanup models are downloaded by the user from Hugging Face and never ship in the APK; each model's licence is shown on its card. Speech: Whisper (MIT), Parakeet v3 (CC-BY-4.0), Qwen3 ASR (Apache-2.0), SenseVoice (FunAudioLLM model licence), Omnilingual ASR (Apache-2.0, Meta), Dolphin (Apache-2.0, DataoceanAI), IndicConformer (MIT, AI4Bharat), Bangla Vosk (Apache-2.0, Alpha Cephei), FastConformer Bangla (CC-BY-4.0: the model `stt_bn_fastconformer_ctc_large` by SayedShaun, changed only by an ONNX export and int8 quantisation, no retraining, by Sporer, Hugging Face repository `Sporer/sherpa-onnx-nemo-fastconformer-ctc-bn-int8`), Kitten (no licence stated by the authors). Cleanup: Qwen3 and Qwen2.5 (Apache-2.0), Gemma 4 (Apache-2.0), Phi-4 mini (MIT).

The Strands orb is a port of this project's own desktop shader, which is an original design inspired by the "Strands" animation on React Bits; the Gradient Waves background is an original shader inspired by the look of React Bits' "Gradient Waves". No React Bits code is used (React Bits is MIT with the Commons Clause).

