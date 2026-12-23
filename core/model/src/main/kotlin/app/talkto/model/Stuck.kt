package app.talkto.model

/** What a speech model writes for noise. Only a dot or a dash is nothing. A speech model that hears only noise can get stuck and write the same words over and over ("no, no, no, ..." for seconds). Eight times or more in a row becomes three; digits are left alone, they can be a real number. */
object Stuck {
    private val loop = Regex("""(?<!\S)(?=\S*\p{L})(\S(?:.{0,40}?\S)?\s+)\1{7,}""")
    fun cut(text: String): String = if (text.none { it.isLetterOrDigit() }) "" else loop.replace(text) { it.groupValues[1].repeat(3) }.trim()
}
