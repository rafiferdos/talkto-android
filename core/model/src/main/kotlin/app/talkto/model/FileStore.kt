package app.talkto.model

import java.io.File
import java.time.Clock
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Where a note's pictures and recordings live: files under one private root, always referred to by a **relative** path
 * (`images/2026/12/20261212-113005-a1b2c3.jpg`) so the same database means the same on another device or after a restore.
 */
class FileStore(
    private val root: File,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val randomHex: () -> String = { UUID.randomUUID().toString().replace("-", "").take(6) },
) {
    private fun now(): ZonedDateTime = ZonedDateTime.now(clock.withZone(zone))

    /** `images/yyyy/MM/yyyyMMdd-HHmmss-{6hex}{ext}`; [ext] is kept only if it is 1 to 5 letters or digits, otherwise `.jpg`. */
    fun imagePath(ext: String): String {
        val n = now()
        val clean = ext.removePrefix(".").takeIf { it.matches(Regex("[A-Za-z0-9]{1,5}")) } ?: "jpg"
        return unused { "images/${n.format(YEAR_MONTH)}/${n.format(STAMP)}-${randomHex()}.$clean" }
    }

    /** `audio/yyyy/MM/yyyyMMdd-HHmmss-fff.wav`: a dictation's recording. */
    fun dictationAudioPath(): String {
        val n = now()
        val base = "audio/${n.format(YEAR_MONTH)}/${n.format(STAMP)}-${n.format(MILLIS)}"
        var k = 0
        return unused { (if (k == 0) base else "$base-$k").also { k++ } + ".wav" }
    }

    /** `audio/notes/{name}-{6hex}.wav`: the copy a voice note keeps, so deleting the history row does not delete the note's audio. */
    fun voiceNoteAudioPath(name: String): String {
        val cleaned = name.filter { it !in "<>:\"/\\|?*" && !it.isISOControl() }.trim().trimStart('.')
        // cut at 40 chars without splitting an emoji's surrogate pair
        val cut = if (cleaned.length > 40 && cleaned[39].isHighSurrogate()) cleaned.take(39) else cleaned.take(40)
        val safe = cut.trim().ifEmpty { "voice note" }
        return unused { "audio/notes/$safe-${randomHex()}.wav" }
    }

    /** Calls [make] until it names a file that does not exist yet (the random part is only 24 bits), so nothing is ever overwritten. */
    private fun unused(make: () -> String): String {
        repeat(50) { make().let { p -> if (!resolve(p).exists()) return p } }
        return make()
    }

    /** The file for a relative path. Absolute paths and anything that climbs out of the root are refused. */
    fun resolve(relative: String): File {
        require(isSafeRelative(relative)) { "not a relative path: $relative" }
        val f = File(root, relative).canonicalFile
        require(f.path.startsWith(root.canonicalPath + File.separator)) { "path leaves the storage folder: $relative" }
        return f
    }

    /** Like [resolve], and makes sure the folder exists so the caller can write straight away. */
    fun file(relative: String): File = resolve(relative).also { it.parentFile?.mkdirs() }

    /** Deletes these files; unknown, missing or out-of-root entries are skipped. Returns how many were removed. */
    fun delete(paths: Collection<String>): Int = paths.count { p ->
        runCatching { resolve(p).takeIf { it.isFile }?.delete() ?: false }.getOrDefault(false)
    }

    companion object {
        /** A path a backup may name for a recording or picture: only the folders talkto keeps them in, so a made-up backup cannot point a note at another file of the app. */
        fun isAttachment(path: String): Boolean = isSafeRelative(path) && (path.startsWith("audio/") || path.startsWith("images/"))

        /** The rule every stored path must meet: relative, forward slashes, no drive letter, no `..` segment. */
        fun isSafeRelative(path: String): Boolean =
            path.isNotEmpty() && !path.startsWith("/") && !path.contains('\\') && !path.contains(':') && path.split('/').none { it == ".." }

        private val YEAR_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM", Locale.ROOT)
        private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)
        private val MILLIS: DateTimeFormatter = DateTimeFormatter.ofPattern("SSS", Locale.ROOT)
    }
}
