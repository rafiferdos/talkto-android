package app.talkto.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A refine preset the user made: a name, an emoji and the instruction the model follows. */
@Serializable
data class RefineStyle(val id: String, val name: String, val emoji: String, val prompt: String)

/** The user's refine presets, stored as one JSON string. Every function returns a new list. */
object RefineStyles {
    const val MAX = 20
    const val DEFAULT_EMOJI = "✨"
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(stored: String?): List<RefineStyle> =
        runCatching { json.decodeFromString<List<RefineStyle>>(stored ?: "[]") }.getOrDefault(emptyList())
            .filter { it.id.isNotBlank() && it.name.isNotBlank() && it.prompt.isNotBlank() }.distinctBy { it.id }.take(MAX)

    fun encode(list: List<RefineStyle>): String = json.encodeToString(list)

    /** A style from what was typed, or null when the name or the instruction is empty. The emoji is the first one typed, or a default. */
    fun make(id: String, name: String, emoji: String, prompt: String): RefineStyle? {
        if (name.isBlank() || prompt.isBlank()) return null
        return RefineStyle(id, name.trim().take(24), firstSymbol(emoji.trim()).ifEmpty { DEFAULT_EMOJI }, prompt.trim().take(600))
    }

    private val GRAPHEME = Regex("""\X""")
    private fun firstSymbol(s: String): String = GRAPHEME.find(s)?.value.orEmpty()

    fun newId(): String = java.util.UUID.randomUUID().toString().take(8)

    /** Replaces the style with the same id, or adds it at the end (ignored when the list is full). */
    fun upsert(list: List<RefineStyle>, style: RefineStyle): List<RefineStyle> =
        if (list.any { it.id == style.id }) list.map { if (it.id == style.id) style else it } else if (list.size >= MAX) list else list + style

    fun delete(list: List<RefineStyle>, id: String): List<RefineStyle> = list.filter { it.id != id }

    /** Moves the style at [from] to position [to]; out-of-range moves leave the list as it is. */
    fun move(list: List<RefineStyle>, from: Int, to: Int): List<RefineStyle> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        return list.toMutableList().also { it.add(to, it.removeAt(from)) }
    }
}
