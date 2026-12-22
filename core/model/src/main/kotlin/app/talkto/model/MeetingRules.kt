package app.talkto.model

/** When a meeting is worked on. */
enum class MeetingWhen { QuickThenBetter, WhenFree, Charging, Manual }

/** Why work on a meeting is waiting, for the screen to say so. */
enum class MeetingWait { Recording, Call, Memory, Hot, Battery, Charger, TooBig, Asked }

/** Says whether the phone has room for heavy work right now. Asked before every step and between the parts of a long one. */
object MeetingGate {
    data class Phone(val freeMb: Int, val totalMb: Int, val charging: Boolean, val batteryPct: Int, val hot: Boolean, val recording: Boolean, val inCall: Boolean)

    const val LOW_BATTERY = 20

    /** What Android and the usual apps take on a phone at rest, measured on the K50i (2.7 to 3.5 GB available of 7.7). */
    private const val AT_REST_MB = 4_700

    /** Whether this can ever run beside the user's other apps; if not, waiting for memory would never end. */
    fun fits(needMb: Int, keepMb: Int, totalMb: Int) = needMb + keepMb <= minOf(totalMb - AT_REST_MB, totalMb / 2)

    /** Kept free when the user has not chosen: on an 8 GB phone more would leave no room for any summary model. */
    fun defaultKeepMb(totalMb: Int) = if (totalMb < 10_000) 512 else 1024

    /** Null when work may run. [needMb] is what the model takes; [keepMb] stays free for the user's other apps. [urgent] is the user's own "Run now": only what would break is respected. */
    fun waitFor(p: Phone, needMb: Int, keepMb: Int, onlyCharging: Boolean = false, urgent: Boolean = false): MeetingWait? = when {
        p.recording -> MeetingWait.Recording
        p.inCall && !urgent -> MeetingWait.Call
        !fits(needMb, keepMb, p.totalMb) && !urgent -> MeetingWait.TooBig
        p.freeMb < needMb + (if (urgent) keepMb / 4 else keepMb) -> MeetingWait.Memory
        p.hot -> MeetingWait.Hot
        urgent -> null
        onlyCharging && !p.charging -> MeetingWait.Charger
        !p.charging && p.batteryPct < LOW_BATTERY -> MeetingWait.Battery
        else -> null
    }
}

/**
 * Notices a call from what Android tells every app: the audio mode and whether another app records with the "call" microphone setting.
 * It is fed every change and asked again after [CONFIRM_MS]; one call gives one [Found], however long it lasts and whatever the answer was.
 */
class MeetingDetector(private val phoneCalls: () -> Boolean) {
    enum class Mode { Normal, Ringing, PhoneCall, AppCall }
    enum class Event { Found, Over }

    private var since: Long? = null
    private var told = false
    private var quietSince: Long? = null

    val inCall: Boolean get() = since != null

    fun update(nowMs: Long, mode: Mode, callMic: Boolean): Event? {
        val talking = mode == Mode.AppCall || (mode == Mode.PhoneCall && phoneCalls()) || (mode == Mode.Normal && callMic)
        if (talking) {
            quietSince = null
            val start = since ?: nowMs.also { since = it }
            if (!told && nowMs - start >= CONFIRM_MS) { told = true; return Event.Found }
            return null
        }
        if (since == null) return null
        val quiet = quietSince ?: nowMs.also { quietSince = it }
        // apps drop the call mode for a moment when they change to the speaker or a headset
        if (nowMs - quiet < OVER_MS) return null
        since = null; quietSince = null
        return if (told) { told = false; Event.Over } else null
    }

    companion object { const val CONFIRM_MS = 4_000L; const val OVER_MS = 4_000L }
}

/** A calendar entry that looks like a meeting with other people. */
data class CalendarMeeting(val id: Long, val title: String, val startMs: Long, val endMs: Long, val allDay: Boolean, val others: Int, val text: String) {
    fun isMeeting(): Boolean = !allDay && (others > 0 || LINK.containsMatchIn(text))
    /** From a minute before the start until ten minutes into it: later the user has clearly decided. */
    fun isStarting(nowMs: Long): Boolean = nowMs in startMs - 60_000..minOf(startMs + 600_000, endMs)

    private companion object { val LINK = Regex("""(meet\.google\.com|zoom\.us/|zoomgov\.com/|teams\.(microsoft|live)\.com|webex\.com|discord\.(gg|com)/|whatsapp\.com/call|jit\.si/|whereby\.com/|chime\.aws)""", RegexOption.IGNORE_CASE) }
}
