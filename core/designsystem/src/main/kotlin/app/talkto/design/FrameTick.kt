package app.talkto.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos

/**
 * Calls [onFrame] with the seconds since the previous frame, once per display frame, and returns a counter to read in a draw block so it redraws.
 * [gapMs] skips display frames until that much time has passed: a slow, soft picture at 60 a second looks the same on a 120 Hz screen and costs half.
 * With reduced motion, or when [freeze] is set, it draws two frames (so the picture is settled) and then stops: a frozen picture costs nothing.
 */
@Composable
internal fun frameTick(freeze: Boolean = false, gapMs: Int = 0, onFrame: (Double) -> Unit): MutableLongState {
    val tick = remember { mutableLongStateOf(0L) }
    val callback = rememberUpdatedState(onFrame)
    val still = LocalReducedMotion.current || freeze
    LaunchedEffect(still) {
        var last = 0L
        var frames = 0
        while (true) {
            withFrameNanos { now ->
                if (last != 0L && now - last < gapMs * 1_000_000L) return@withFrameNanos
                val dt = if (last == 0L) 0.0 else ((now - last) / 1e9).coerceAtMost(0.1)
                last = now
                callback.value(dt)
                tick.longValue = now
            }
            if (still && ++frames >= 2) break
        }
    }
    return tick
}
