package app.talkto.bubble

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import app.talkto.model.LiveTypeSpacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What happened to text sent to the focused field. */
enum class InsertResult { Inserted, NoField, Password, FieldChanged }

/** Which field Live type started in: its window, its view id (when the app names it) and the node's own identity, so a move of focus is noticed. */
data class FieldRef(val windowId: Int, val viewId: String?, val node: Int)

/** What the keyboard watcher knows; read by the bubble. */
object KeyboardWatch {
    private val _open = MutableStateFlow(false)
    /** An on-screen keyboard is showing in some app. */
    val open: StateFlow<Boolean> = _open
    internal fun set(v: Boolean) { _open.value = v }
    @Volatile internal var service: KeyboardWatchService? = null

    /** Whether the user switched the watcher on in Accessibility settings. */
    fun isEnabled(context: Context): Boolean {
        val me = ComponentName(context, KeyboardWatchService::class.java).flattenToString()
        val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        return list.split(':').any { it.equals(me, ignoreCase = true) }
    }

    /** Types [text] into the focused text field of the app in front, at the cursor. False if there is none, or it is a password field. */
    fun insert(text: String): InsertResult = service?.insert(text, null, false) ?: InsertResult.NoField

    /** The app in front, so a call can be named; nothing in its window is read. */
    fun frontApp(): String? = service?.rootInActiveWindow?.packageName?.toString()

    /** The editable, non-password field that has input focus now, or null. */
    fun focusedField(): FieldRef? = service?.focusedRef()

    /** Live type: [phrase] at the cursor, spaced and capitalised for what is already there ([LiveTypeSpacing]); [target] is the field it started in. */
    fun typePhrase(phrase: String, target: FieldRef): InsertResult = service?.insert(phrase, target, true) ?: InsertResult.NoField
}

/**
 * Tells the bubble when a keyboard is open, so it can show only while you type, and types a finished dictation into the focused field.
 * With the service on, Android also lets talkto record a meeting while a call runs, and a call can be named after the app in front.
 * It reads window types (is there an input-method window?) and, only to type, the focused field; it never stores or sends anything.
 */
@dagger.hilt.android.AndroidEntryPoint
class KeyboardWatchService : AccessibilityService() {
    @javax.inject.Inject lateinit var meetings: app.talkto.meeting.MeetingWatch

    override fun onServiceConnected() { KeyboardWatch.service = this; refresh(); meetings.start(this) }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED || event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) refresh()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() { meetings.stop(this); if (KeyboardWatch.service === this) KeyboardWatch.service = null; KeyboardWatch.set(false); super.onDestroy() }

    private fun refresh() { KeyboardWatch.set(windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) }

    private fun AccessibilityNodeInfo.ref() = FieldRef(windowId, viewIdResourceName, hashCode())

    private fun focused(): AccessibilityNodeInfo? = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)

    internal fun focusedRef(): FieldRef? = focused()?.takeIf { it.isEditable && !it.isPassword }?.ref()

    internal fun insert(text: String, target: FieldRef?, spaced: Boolean): InsertResult {
        val node = focused() ?: return InsertResult.NoField
        if (node.isPassword) return InsertResult.Password
        if (!node.isEditable) return InsertResult.NoField
        // shortcut: two fields in one window whose view hash collides count as one; only an app that rebuilds its nodes on every event could trip it
        if (target != null && node.ref() != target) return InsertResult.FieldChanged
        // A hint is reported as the text of an empty field.
        val current = if (node.text == null || node.isShowingHintText) "" else node.text.toString()
        val start = (if (node.textSelectionStart >= 0) node.textSelectionStart else current.length).coerceIn(0, current.length)
        val end = (if (node.textSelectionEnd >= 0) node.textSelectionEnd else start).coerceIn(start, current.length)
        val typed = if (spaced) LiveTypeSpacing.prepare(current.substring(0, start), text) else text
        if (typed.isEmpty()) return InsertResult.Inserted
        val joined = current.substring(0, start) + typed + current.substring(end)
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, joined) })
        if (ok) node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start + typed.length); putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, start + typed.length)
        })
        return if (ok) InsertResult.Inserted else InsertResult.NoField
    }
}
