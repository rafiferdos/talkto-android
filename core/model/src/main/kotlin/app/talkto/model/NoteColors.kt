package app.talkto.model

import kotlin.math.pow

/** Keep-style note colours. A note stores the colour NAME; the theme decides which variant is shown. */
object NoteColors {
    const val DEFAULT = "Default"

    val names: List<String> = listOf("Default", "Red", "Orange", "Yellow", "Green", "Teal", "Blue", "DarkBlue", "Purple", "Pink", "Brown", "Gray")

    private val fill: Map<String, Pair<String, String>> = mapOf(
        "Default" to ("#FFFFFF" to "#202124"),
        "Red" to ("#F28B82" to "#5C2B29"),
        "Orange" to ("#FBBC04" to "#614A19"),
        "Yellow" to ("#FFF475" to "#635D19"),
        "Green" to ("#CCFF90" to "#345920"),
        "Teal" to ("#A7FFEB" to "#16504B"),
        "Blue" to ("#CBF0F8" to "#2D555E"),
        "DarkBlue" to ("#AECBFA" to "#1E3A5F"),
        "Purple" to ("#D7AEFB" to "#42275E"),
        "Pink" to ("#FDCFE8" to "#5B2245"),
        "Brown" to ("#E6C9A8" to "#442F19"),
        "Gray" to ("#E8EAED" to "#3C3F43"),
    )

    private const val TEXT_LIGHT = "#202124"
    private const val TEXT_DARK = "#E8EAED"
    private const val SECONDARY_LIGHT = "#34373A"
    private const val SECONDARY_DARK = "#D2D5D9"

    fun isKnown(name: String?): Boolean = name != null && name in fill

    /** The fill for a colour name in the given theme; unknown names fall back to Default. */
    fun hex(name: String?, dark: Boolean): String {
        val (light, night) = fill[name] ?: fill.getValue(DEFAULT)
        return if (dark) night else light
    }

    fun text(dark: Boolean) = if (dark) TEXT_DARK else TEXT_LIGHT
    fun secondary(dark: Boolean) = if (dark) SECONDARY_DARK else SECONDARY_LIGHT

    /** WCAG 2.x contrast ratio between two #RRGGBB colours. */
    fun contrast(a: String, b: String): Double {
        val la = luminance(a); val lb = luminance(b)
        val hi = maxOf(la, lb); val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun luminance(hex: String): Double {
        fun lin(c: Int): Double { val s = c / 255.0; return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
        val r = hex.substring(1, 3).toInt(16); val g = hex.substring(3, 5).toInt(16); val b = hex.substring(5, 7).toInt(16)
        return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
    }
}
