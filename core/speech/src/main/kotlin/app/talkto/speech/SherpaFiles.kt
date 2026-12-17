package app.talkto.speech

/**
 * Which file of a pack plays which part, per family. Pure, so a test can check every pack against its family without downloading anything:
 * a wrong file name would otherwise only show when someone loads that model.
 */
object SherpaFiles {
    fun of(family: SherpaFamily, names: Collection<String>): Map<String, String> {
        fun one(role: String, match: (String) -> Boolean): Pair<String, String> =
            role to (names.filter { match(it.substringAfterLast('/')) }.singleOrNull() ?: throw IllegalStateException("$family needs exactly one '$role' file, got $names"))
        fun net(role: String, part: String = role) = one(role) { part in it && (it.endsWith(".onnx") || it.endsWith(".ort")) }
        val tokens = { one("tokens") { it.endsWith("tokens.txt") } }
        return when (family) {
            SherpaFamily.Whisper, SherpaFamily.NemoTransducer, SherpaFamily.Transducer, SherpaFamily.StreamingZipformer, SherpaFamily.StreamingNemoTransducer ->
                mapOf(net("encoder"), net("decoder"), tokens()) + if (family == SherpaFamily.Whisper) emptyMap() else mapOf(net("joiner"))
            SherpaFamily.Canary -> mapOf(net("encoder"), net("decoder"), tokens())
            SherpaFamily.MoonshineV1 -> mapOf(
                one("preprocessor") { it.startsWith("preprocess") }, one("encoder") { it.startsWith("encode.") },
                one("uncached") { it.startsWith("uncached_decode") }, one("cached") { it.startsWith("cached_decode") }, tokens(),
            )
            SherpaFamily.MoonshineV2 -> mapOf(net("encoder"), net("merged", "decoder_model_merged"), tokens())
            SherpaFamily.Qwen3 -> mapOf(net("frontend", "conv_frontend"), net("encoder"), net("decoder"), one("vocab") { it == "vocab.json" })
            SherpaFamily.FunAsrNano -> mapOf(net("adaptor", "encoder_adaptor"), net("llm"), net("embedding"), one("vocab") { it == "vocab.json" })
            SherpaFamily.SenseVoice, SherpaFamily.Dolphin, SherpaFamily.Omnilingual, SherpaFamily.NemoCtc, SherpaFamily.StreamingNemoCtc,
            SherpaFamily.Paraformer, SherpaFamily.ZipformerCtc, SherpaFamily.WenetCtc, SherpaFamily.MedAsr, SherpaFamily.FireRedCtc ->
                mapOf(net("model"), tokens())
        }
    }

    val streaming = setOf(SherpaFamily.StreamingZipformer, SherpaFamily.StreamingNemoCtc, SherpaFamily.StreamingNemoTransducer)
}
