package app.talkto.rn

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.talkto.design.LocalOrbStyle
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoOrb
import app.talkto.model.FakeVoice
import app.talkto.model.OrbMode
import expo.modules.kotlin.AppContext

/** [TalktoOrb] inside a React Native page. It reads the microphone itself, inside its draw block. */
class OrbView(context: Context, appContext: AppContext) : ComposePart(context, appContext) {
    var mode by mutableStateOf(OrbMode.Idle)
    var tone by mutableStateOf<String?>(null)
    /** An orb look to show in place of the chosen one (the gallery in Settings); it then follows a pretend voice, or nothing when [still]. */
    var look by mutableStateOf<String?>(null)
    var still by mutableStateOf(false)

    init {
        val voice = deps().voice()
        show {
            Dressed {
                val id = look
                if (id == null) TalktoOrb({ voice.micLevel() }, Modifier.fillMaxSize(), mode, tone)
                else {
                    val rest = still || LocalReducedMotion.current
                    val level by produceState(0.3f, rest) {
                        if (rest) return@produceState
                        var t = 0.0; var last = 0L
                        while (true) { withFrameNanos { now -> if (last != 0L) t += (now - last) / 1e9; last = now }; value = FakeVoice.level(t) }
                    }
                    CompositionLocalProvider(LocalOrbStyle provides id, LocalReducedMotion provides rest) { TalktoOrb({ level }, Modifier.fillMaxSize()) }
                }
            }
        }
    }
}
