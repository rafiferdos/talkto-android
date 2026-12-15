package app.talkto

import kotlinx.coroutines.flow.MutableStateFlow

/** Whether talkto's own window is on screen. The floating bubble hides then: the app has its own record button. */
object AppVisibility {
    val foreground = MutableStateFlow(false)
}
