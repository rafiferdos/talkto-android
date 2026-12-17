package app.talkto.model

/** Some models (Moonshine Chinese) put a space between every Chinese character; Chinese is written without them. */
object HanText {
    private const val HAN = """[\p{script=Han}　-〿＀-／：-＠]"""
    private val gap = Regex("(?<=$HAN) +(?=$HAN)")
    fun join(text: String): String = gap.replace(text, "")
}
