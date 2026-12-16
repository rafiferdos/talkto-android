package app.talkto.bubble

import app.talkto.model.LiveTranscript

/**
 * Live type: types each phrase that [LiveTranscript] settles into [target], the field the recording started in, and never anything else
 * (no Send). If focus leaves that field, typing stops and the phrases from then on are handed to [onMoved] as one text to copy.
 */
class LiveTyper(
    private val target: FieldRef,
    private val type: (String, FieldRef) -> InsertResult = KeyboardWatch::typePhrase,
    private val onMoved: (rest: String, first: Boolean) -> Unit,
) {
    private var seen = 0
    private val phrases = ArrayList<String>()
    private val rest = ArrayList<String>()
    var moved = false; private set

    /** Types the phrases settled since the last call. The partial text is never typed. */
    fun onLive(t: LiveTranscript) {
        while (seen < t.segments.size) {
            val text = t.segments[seen++].text
            phrases += text
            if (!moved && type(text, target) == InsertResult.Inserted) continue
            val first = !moved
            moved = true; rest += text
            onMoved(rest.joinToString(" "), first)
        }
    }

    /**
     * The recording is done: types what is left, and returns the text to copy when the saved words are not the ones typed (a phrase failed and
     * the whole clip was heard again), or null. The saved text is never typed a second time.
     */
    fun finish(live: LiveTranscript, said: String): String? {
        onLive(live)
        return said.takeIf { !moved && it.isNotBlank() && it != phrases.joinToString(" ") }
    }
}
