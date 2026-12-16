package app.talkto.speech

/**
 * The speech models that run on sherpa-onnx (ONNX Runtime): Whisper, Parakeet, SenseVoice, Dolphin, Omnilingual, Qwen3-ASR, Cohere, IndicConformer,
 * the Bengali Vosk zipformer and a Bengali FastConformer. Each file is pinned to a Hugging Face revision and a SHA-256 (the hashes come from the repository's own file
 * list, or were computed from the pinned small file), so a model that changes upstream cannot change what runs here. Files download one by
 * one into `models/sherpa/<id>/`, like the Kitten packs; nothing is a tar archive, so nothing has to be unpacked on the phone.
 */
object SherpaPacks {
    private fun sherpa(id: String, repo: String, rev: String, vararg files: Pair<String, String>) =
        Pack(id, "sherpa/$id", files.toMap(), files.associate { (name, _) -> name to "https://huggingface.co/$repo/resolve/$rev/$name" })

    val all: List<Pack> = listOf(
        sherpa("whisper-tiny", "csukuangfj/sherpa-onnx-whisper-tiny", "65176e2deb88badc814a94058666cadccc29b61c",
            "tiny-encoder.int8.onnx" to "d24fb083ae3b1041fc24e97971d60e280c9342201fbb67b0ab428a8b4a51a434",
            "tiny-decoder.int8.onnx" to "d2fece8dd42771f1df975c6c0445770d0c292bf7547c2cae04a6c0cc57540925",
            "tiny-tokens.txt" to "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126"),
        sherpa("whisper-small", "csukuangfj/sherpa-onnx-whisper-small", "8f3c18b358db4d1f2fc1eae49d75cd20989e4309",
            "small-encoder.int8.onnx" to "4cbe7b22fa9026b843b60a68640c747de05bafb1a11b57edc0e66c232d9f33a9",
            "small-decoder.int8.onnx" to "acad50b5c782696e91b55914cc5ab4f756f1532f76e22aa6fc615f39fb69a8ee",
            "small-tokens.txt" to "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126"),
        sherpa("whisper-medium", "csukuangfj/sherpa-onnx-whisper-medium", "8c31d28503847560985df21f90e14f0c736e075e",
            "medium-encoder.int8.onnx" to "1c54582b4d829de0089f6cb63bbbdb3bf7555398bacaf855fbecf1a84dfd193e",
            "medium-decoder.int8.onnx" to "595d00a338a365a7bfa0ca7f296cabc639583bef770ab6130df90f49a6412747",
            "medium-tokens.txt" to "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126"),
        sherpa("whisper-turbo", "csukuangfj/sherpa-onnx-whisper-turbo", "2ca6ff69fc878651b770880507669577ac41c2ff",
            "turbo-encoder.int8.onnx" to "b02dcdf54f348741e93fe732b67d933c8dcb6735655f710640143081db38878b",
            "turbo-decoder.int8.onnx" to "20accd02388482eb3a46bd615631adfdc85e1eb2c7db9ea3f02a40ffe6b81547",
            "turbo-tokens.txt" to "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126"),
        sherpa("whisper-large-v3", "csukuangfj/sherpa-onnx-whisper-large-v3", "2a6507094dd6020d939d78e3f1834a1d06267fca",
            "large-v3-encoder.int8.onnx" to "d531cf17248acc43e8c09b472a0877055e770877857a5332fc1304b36534ec85",
            "large-v3-decoder.int8.onnx" to "ebc6bfd88e162a46cb3edee8a7e727e1dcbc65cabecb19e2573695e4d495e1af",
            "large-v3-tokens.txt" to "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126"),
        sherpa("parakeet-v3", "csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8", "47ae16ffe8296c615b38407145d645adf5f9e8c0",
            "encoder.int8.onnx" to "269c3819b33395c9a85b68afa6378d76cb52ccb2f38cb9e657285c23e0a1ebe8",
            "decoder.int8.onnx" to "0222a86147299d4dee90edf95b6d13827edb42ad8b7c9cf0b2582f030937c0b5",
            "joiner.int8.onnx" to "cbd02f3696e9944970111fb439d9c3fd365a80374565f13f2b9c7007d253fc98",
            "tokens.txt" to "d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d"),
        sherpa("sense-voice", "csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17", "2365baeacb507f821a0c8120fcee3d484dba7a07",
            "model.int8.onnx" to "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51",
            "tokens.txt" to "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc"),
        sherpa("dolphin-small", "csukuangfj/sherpa-onnx-dolphin-small-ctc-multi-lang-int8-2025-04-02", "c8b6689509acfcd744c04e5e169164f9ac4cae32",
            "model.int8.onnx" to "c1afcb9265de0ebd853eb8f570b371f399a6f9b2b9af9a3cb17c2e509171e697",
            "tokens.txt" to "c3788261a51df1899ea4b210b552cd42139204de72c0ad60f6cebb199078872e"),
        sherpa("omnilingual-300m", "csukuangfj/sherpa-onnx-omnilingual-asr-1600-languages-300M-ctc-int8-2025-11-12", "6abf1ece20cd2308bdb7d13cd78ec1c44fa4c094",
            "model.int8.onnx" to "e7c4e54ee4c4c47829cc6667d5d00ed8ea7bef1dcfeef0fce766f77752a2726c",
            "tokens.txt" to "a7a044c52cb29cbe8b0dc1953e92cefd4ca16b0ed968177b6beab21f9a7d0b31"),
        sherpa("omnilingual-1b", "csukuangfj2/sherpa-onnx-omnilingual-asr-1600-languages-1B-ctc-v2-int8-2026-02-05", "5243e02858d1428b8fbeeb5f7f1cc6fccf4d9433",
            "model.int8.onnx" to "8af72da192fc2c8567c328d4f8059bdf47f182a0369077893c295ef39740c637",
            "tokens.txt" to "7d99997ef207ff14c2cfe825f2aa037528ea250113cc3c6392bfe49326884ba6"),
        sherpa("qwen3-asr", "csukuangfj2/sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25", "68818b2313fe77bd06f6a7c5068ff3ef59d02b8a",
            "conv_frontend.onnx" to "d22dc4423e0940e49884e903d2ea2f7e5567c14fc1aed97e4e26d6b8f208ef9e",
            "encoder.int8.onnx" to "60748d3e6744a57c9c91e1b17424a6c2990567e8adceb0783940c03ed98fa9d9",
            "decoder.int8.onnx" to "4f6885be5959ae26af3089d38ee7972c5fafbeeb1cf8d5e76eab6d8b61ca5771",
            "tokenizer/merges.txt" to "8831e4f1a044471340f7c0a83d7bd71306a5b867e95fd870f74d0c5308a904d5",
            "tokenizer/tokenizer_config.json" to "4942d005604266809309cabc9f4e9cb89ce855d59b14681fdc0e1cc62ea26c4c",
            "tokenizer/vocab.json" to "ca10d7e9fb3ed18575dd1e277a2579c16d108e32f27439684afa0e10b1440910"),
        sherpa("bangla-vosk", "csukuangfj2/sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09", "a7c3c1547450a7c546c876be9ca8a6ab54464423",
            "encoder.onnx" to "779f2412d6fa56f76be9fe71349cdf3edd10434ae9b1fc5e49834fb904320516",
            "decoder.onnx" to "fc03e8ca154593b95748198a56de115d4e6048d97c41692f93dfefb05f3693b4",
            "joiner.onnx" to "1df7319f4f9c36d7130cacaf629e1d52e904070e7a14bca9d4f209edeb162da6",
            "tokens.txt" to "6f3a4d64d7da07e7dd7f3fd679e07607be3ec149d1b807726dbb8bbcc80a9fe1"),
        sherpa("indic-bn", "NiranjanYadavIN/indicconformer-sherpa-onnx", "dc0fe4b4f11c4970a76b2935a4191d7da3d128cc",
            "bn/model.int8.onnx" to "e9120a534f69df065314be468bf15579f1b92a4cd8c07ad119b80b69244718a8",
            "tokens.txt" to "ee60967630213f31951817ac8b402b92ec18cce80718a24a49b388e56672dfb2"),
        // 0.7 P10: a NeMo FastConformer CTC for Bangla (SayedShaun/stt_bn_fastconformer_ctc_large, CC-BY-4.0) converted to ONNX int8 by a third party; the commit and both hashes are pinned.
        sherpa("fastconformer-bn", "Sporer/sherpa-onnx-nemo-fastconformer-ctc-bn-int8", "336395654289ad90945ea2273327802aa1c3e0e9",
            "model.int8.onnx" to "f2edfde36279e8bc7a37e11440a88272d09cc7912ed211b93784a75cf05db4cc",
            "tokens.txt" to "b0acf5fa08b62a2874aed9420d2d404190bb52e0568f616deeae12aa736c5ba6"),
    )
}
