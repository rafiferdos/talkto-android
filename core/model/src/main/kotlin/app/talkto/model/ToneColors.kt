package app.talkto.model

import kotlin.math.pow

/**
 * The colour of a sentence on the live page, by the tone Kitten heard in it: red for anger, yellow for laughing, and so on.
 * Calm, no tone and anything unknown are plain (null). Chosen to be readable as text on [INK], the page's dark background.
 */
object ToneColors {
    /** The live page's background ink, the colour text is read against. */
    val INK = Rgb(0.043f, 0.051f, 0.071f)

    fun rgb(tone: String?): Rgb? = when (tone) {
        "Angry" -> Rgb(1.00f, 0.27f, 0.27f)
        "Shouting" -> Rgb(1.00f, 0.36f, 0.30f)
        "Annoyed" -> Rgb(1.00f, 0.50f, 0.25f)
        "Laughing" -> Rgb(1.00f, 0.90f, 0.22f)
        "Happy" -> Rgb(0.35f, 0.92f, 0.62f)
        "Excitement" -> Rgb(1.00f, 0.62f, 0.18f)
        "Surprised" -> Rgb(1.00f, 0.55f, 0.85f)
        "Sad" -> Rgb(0.40f, 0.60f, 1.00f)
        "Fearful" -> Rgb(0.65f, 0.52f, 1.00f)
        "Disgusted" -> Rgb(0.62f, 0.78f, 0.25f)
        "Whispering" -> Rgb(0.78f, 0.74f, 1.00f)
        "Rushed" -> Rgb(1.00f, 0.76f, 0.30f)
        "Slow" -> Rgb(0.40f, 0.82f, 1.00f)
        else -> null
    }

    /** WCAG contrast ratio between two colours. */
    fun contrast(a: Rgb, b: Rgb): Double {
        val la = luminance(a); val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun luminance(c: Rgb): Double {
        fun lin(v: Float) = v.toDouble().let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * lin(c.r) + 0.7152 * lin(c.g) + 0.0722 * lin(c.b)
    }
}
