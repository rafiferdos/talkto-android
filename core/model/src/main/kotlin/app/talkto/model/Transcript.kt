package app.talkto.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

enum class ToneKind { Text, Pause, Event }

/** One piece of an annotated transcript. Text pieces carry the emotion/delivery spans they sit in and an emphasis level 0 to 3. */
data class ToneToken(
    val kind: ToneKind,
    val text: String,
    val emotion: String? = null,
    val delivery: String? = null,
    val emphasis: Int = 0,
)

/** Kitten's annotated transcript ("[Sad][Whispering]I'm (sorry)[/Whispering][/Sad] [Pause_medium] [Accent='american-english']") as renderable tokens. */
class AnnotatedTranscript private constructor(
    val tokens: List<ToneToken>,
    val accent: String?,
    /** The tone that best describes the clip (an emotion first, then a delivery), or null when nothing stands out. */
    val dominantTone: String?,
) {
    /** True when the text carries any emotion, delivery, emphasis, pause or sound at all. */
    val hasAnnotations: Boolean = tokens.any { it.kind != ToneKind.Text || it.emotion != null || it.delivery != null || it.emphasis > 0 }

    /** The words only, as they were spoken (no tags). */
    fun plainText(): String = tokens.filter { it.kind == ToneKind.Text }.joinToString("") { it.text }.trim()

    companion object {
        val EMOTIONS = setOf("Angry", "Annoyed", "Disgusted", "Excitement", "Fearful", "Happy", "Sad", "Surprised")
        val DELIVERIES = setOf("Calm", "Laughing", "Rushed", "Shouting", "Slow", "Whispering")
        val EVENTS = setOf("Sigh", "Breath", "Chuckle", "Gasp", "Inhale", "Pant", "Laugh", "Exhale", "Hmm", "Clear_throat")

        private val piece = Regex("""\[(/?)([A-Za-z_]+)(?:='([^']*)')?\]|(\({1,3})([^()\[\]\s]+)(\){1,3})|[^\[(]+|[\[(]""")

        fun parse(enriched: String?, rules: ToneRules = ToneRules.current): AnnotatedTranscript {
            val tokens = mutableListOf<ToneToken>()
            var accent: String? = null
            val emotions = ArrayDeque<String>()
            val deliveries = ArrayDeque<String>()

            for (m in piece.findAll(enriched ?: "")) {
                val g = m.groups
                if (g[2] != null) {
                    val closing = g[1]!!.value == "/"
                    val name = g[2]!!.value
                    when {
                        name == "Accent" -> if (!closing) accent = g[3]?.value ?: ""
                        name in EMOTIONS -> toggle(emotions, name, closing)
                        name in DELIVERIES -> toggle(deliveries, name, closing)
                        name.startsWith("Pause") -> if (!closing) tokens += ToneToken(ToneKind.Pause, if (name.endsWith("long")) "long" else "medium")
                        name in EVENTS -> if (!closing) tokens += ToneToken(ToneKind.Event, name)
                        else -> tokens += ToneToken(ToneKind.Text, m.value, emotions.lastOrNull(), deliveries.lastOrNull()) // not ours: keep it visible
                    }
                    continue
                }
                val level = if (g[4] != null) minOf(g[4]!!.value.length, g[6]!!.value.length, 3) else 0
                val text = g[5]?.value ?: m.value
                val emo = emotions.lastOrNull(); val del = deliveries.lastOrNull()
                tokens += ToneToken(ToneKind.Text, text, emo, del, level)
            }
            // Only the stretches the rules believe count: the rest are plain words.
            val kept = rules.apply(tokens)
            val weight = LinkedHashMap<String, Int>()
            var total = 0
            for (t in kept) {
                if (t.kind != ToneKind.Text) continue
                val words = t.text.split(Regex("\\s+")).count { it.isNotEmpty() }
                total += words
                if (words > 0) {
                    t.emotion?.let { weight[it] = (weight[it] ?: 0) + words }
                    t.delivery?.let { weight[it] = (weight[it] ?: 0) + words }
                }
            }
            return AnnotatedTranscript(kept, accent, dominant(weight, total, rules.minShare))
        }

        /**
         * [text] as an annotated transcript with [spans] wrapped in their tone tags, the inverse of [ToneAnchor.anchor] for one string.
         * Square brackets in the words are dropped (a typed "[Sad]" would read as a tag); everything else is kept.
         */
        fun serialize(spans: List<ToneSpan>, text: String): String {
            fun clean(s: String) = s.replace("[", "").replace("]", "")
            val sb = StringBuilder()
            var at = 0
            for (s in spans) {
                val start = s.start.coerceIn(at, text.length); val end = s.end.coerceIn(start, text.length)
                if (end == start || (s.tone !in EMOTIONS && s.tone !in DELIVERIES)) continue
                sb.append(clean(text.substring(at, start))).append('[').append(s.tone).append(']').append(clean(text.substring(start, end))).append("[/").append(s.tone).append(']')
                at = end
            }
            return sb.append(clean(text.substring(at))).toString()
        }

        private fun toggle(stack: ArrayDeque<String>, name: String, closing: Boolean) {
            if (!closing) { stack.addLast(name); return }
            if (stack.isNotEmpty() && stack.last() == name) stack.removeLast()
        }

        // A single word tagged "Calm" is noise, not a mood: it needs two words. Other tones count from one.
        private fun dominant(weight: Map<String, Int>, total: Int, minShare: Float): String? {
            var best: String? = null
            var bestScore = 0
            for ((tone, words) in weight) {
                if (tone == "Calm" && words < 2) continue
                if (total > 0 && words < minShare * total) continue   // a tone that covers a sliver of the words is not the mood
                val score = words * if (tone in EMOTIONS) 3 else 1   // an emotion outranks a delivery of the same length
                if (score > bestScore) { best = tone; bestScore = score }
            }
            return best
        }
    }
}

open class EngineException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The chosen model cannot hear the language that was asked for (Kitten has no Bangla). Nothing was sent to the engine. */
class UnsupportedLanguageException(val modelId: String, val language: String) : EngineException("$modelId cannot hear $language")

data class TranscriptionResult(
    val text: String,
    val enrichText: String,
    val accent: String?,
    val tags: List<String>,
    val durationSeconds: Double,
)

/** Turns the engine's JSON into text plus Kitten's tone/emphasis annotations. */
object TranscriptionParser {
    private val bracketTag = Regex("""\[(/?)([A-Za-z_]+)(?:='([^']*)')?\]""")
    // One word in 1-3 pairs of parentheses, the same rule AnnotatedTranscript renders. The desktop also tagged multi-word
    // parentheses ("(the other number)") as emphasis while its own transcript view showed them as plain text; they are plain text here.
    private val emphasis = Regex("""\({1,3}([^()\[\]\s]+)\){1,3}""")

    /**
     * Reads both shapes the engine produces: the HTTP server's (`segments[].enrich_text`) and the in-process JNI one
     * (`fields[0].enrich_text`, `segments` empty). The JNI reply has no duration, so the caller passes [audioSeconds].
     */
    fun parse(json: String, audioSeconds: Double = 0.0): TranscriptionResult {
        val root = try {
            Json.parseToJsonElement(json)
        } catch (e: IllegalArgumentException) {
            throw EngineException("The speech engine returned an unreadable response.", e)
        }
        val obj = root as? JsonObject ?: throw EngineException("The speech engine returned an unexpected response.")

        when (val err = obj["error"]) {
            is JsonObject -> {
                val head = listOfNotNull(err.str("code"), err.str("message")).filter { it.isNotEmpty() }.joinToString(": ")
                val hint = err.str("hint")
                throw EngineException(head.ifEmpty { "The speech engine reported an error." } + if (!hint.isNullOrEmpty()) " ($hint)" else "")
            }
            is JsonPrimitive -> if (err.isString && err.content.isNotEmpty()) throw EngineException(err.content)
            else -> Unit
        }

        val parts = (obj.array("segments") + obj.array("fields")).filterIsInstance<JsonObject>()
        val partTexts = parts.mapNotNull { it.str("text")?.takeIf(String::isNotEmpty) }
        val enriched = parts.mapNotNull { it.str("enrich_text")?.takeIf(String::isNotEmpty) }

        val text = obj.str("text") ?: partTexts.joinToString(" ")
        val enrich = if (enriched.isNotEmpty()) enriched.joinToString(" ") else text

        val tags = mutableListOf<String>()
        var accent: String? = null
        for (m in bracketTag.findAll(enrich)) {
            if (m.groupValues[1] == "/") continue
            val name = m.groupValues[2]
            if (name == "Accent") { accent = m.groupValues[3]; continue }
            if (name.startsWith("Pause")) continue
            if (name !in tags) tags += name
        }
        for (m in emphasis.findAll(bracketTag.replace(enrich, ""))) {
            val tag = "emphasis:" + m.groupValues[1].trim()
            if (tag !in tags) tags += tag
        }
        if (accent == null) accent = parts.firstNotNullOfOrNull { it.str("accent")?.takeIf(String::isNotEmpty) }

        val duration = obj["duration"].number()
            ?: (obj["effective"] as? JsonObject)?.get("audio_duration_s").number()
            ?: audioSeconds
        return TranscriptionResult(text, enrich, accent, tags, duration)
    }

    private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.array(name: String): List<JsonElement> = (this[name] as? JsonArray) ?: emptyList()
    private fun JsonElement?.number(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
}
