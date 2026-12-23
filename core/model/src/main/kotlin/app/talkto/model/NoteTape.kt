package app.talkto.model

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.ln

/** A note as the strip above the home list sees it. [day] is null for a pinned note: those stand in a group of their own. */
data class TapeNote(val id: Long, val day: LocalDate?, val length: Int, val tone: String?, val color: String?)

/**
 * The strip above the home list: every note is a stroke, in the order of the list, and the longer the note the taller the stroke. Days (and the pinned notes) are
 * kept apart by a gap. Strokes stand [WIDE] dp apart from the left while there is room, then closer; when even [NARROW] is too much, neighbours share one.
 */
class NoteTape private constructor(val notes: List<TapeNote>, /** Where note i stands, in dp from the left. */ val x: FloatArray, val end: Float) {

    /** The note whose stroke is nearest to [at] dp, among those [allowed]; -1 when there is none. */
    fun nearest(at: Float, allowed: (Int) -> Boolean = { true }): Int {
        var best = -1; var off = Float.MAX_VALUE
        for (i in x.indices) if (allowed(i)) { val d = kotlin.math.abs(x[i] - at); if (d < off) { off = d; best = i } }
        return best
    }

    companion object {
        const val WIDE = 7f
        const val NARROW = 3f
        private const val GAP = 1.3f

        fun of(notes: List<TapeNote>, width: Float): NoteTape {
            val at = FloatArray(notes.size)   // in strokes
            for (i in 1 until notes.size) at[i] = at[i - 1] + if (notes[i].day != notes[i - 1].day) 1 + GAP else 1f
            val all = (at.lastOrNull() ?: 0f) + 1
            val step = minOf(WIDE, width / all)
            for (i in at.indices) {
                at[i] = (at[i] + 0.5f) * step
                if (step < NARROW) at[i] = ((at[i] / NARROW).toInt() + 0.5f) * NARROW
            }
            return NoteTape(notes, at, minOf(width, all * step))
        }

        /** The strip's notes from a list as Home shows it. */
        fun notesOf(list: List<Note>, pinnedFirst: Boolean, zone: ZoneId): List<TapeNote> {
            val (pinned, others) = if (pinnedFirst) list.partition { it.pinned } else emptyList<Note>() to list
            fun row(n: Note, day: LocalDate?) = TapeNote(n.id, day, n.title.length + n.body.length + n.items.sumOf { it.text.length }, n.tone, n.color.takeIf { it != "Default" })
            return pinned.map { row(it, null) } + others.map { row(it, it.updatedAt.atZone(zone).toLocalDate()) }
        }

        /** 0 to 1: how tall the stroke of a note of [length] letters is. A page is not a hundred times a word, so it grows with the logarithm. */
        fun height(length: Int): Float = (0.2f + 0.8f * ln(1f + length / 12f) / ln(1f + 1500f / 12f)).coerceIn(0.2f, 1f)
    }
}
