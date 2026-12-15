package app.talkto.bubble

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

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
    fun insert(text: String): Boolean = service?.insert(text) ?: false
}

/**
 * Tells the bubble when a keyboard is open, so it can show only while you type, and types a finished dictation into the focused field.
 * It reads window types (is there an input-method window?) and, only to type, the focused field; it never stores or sends anything.
 */
class KeyboardWatchService : AccessibilityService() {
    override fun onServiceConnected() { KeyboardWatch.service = this; refresh() }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED || event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) refresh()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() { if (KeyboardWatch.service === this) KeyboardWatch.service = null; KeyboardWatch.set(false); super.onDestroy() }

    private fun refresh() { KeyboardWatch.set(windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) }

    internal fun insert(text: String): Boolean {
        val node = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (node.isPassword || !node.isEditable) return false
        // A hint is reported as the text of an empty field.
        val current = if (node.text == null || node.isShowingHintText) "" else node.text.toString()
        val start = (if (node.textSelectionStart >= 0) node.textSelectionStart else current.length).coerceIn(0, current.length)
        val end = (if (node.textSelectionEnd >= 0) node.textSelectionEnd else start).coerceIn(start, current.length)
        val joined = current.substring(0, start) + text + current.substring(end)
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, joined) })
        if (ok) node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start + text.length); putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, start + text.length)
        })
        return ok
    }
}
