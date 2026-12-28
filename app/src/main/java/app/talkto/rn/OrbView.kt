package app.talkto.rn

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.talkto.design.TalktoOrb
import app.talkto.model.OrbMode
import expo.modules.kotlin.AppContext

/** [TalktoOrb] inside a React Native page. It reads the microphone itself, inside its draw block. */
class OrbView(context: Context, appContext: AppContext) : ComposePart(context, appContext) {
    var mode by mutableStateOf(OrbMode.Idle)
    var tone by mutableStateOf<String?>(null)

    init {
        val voice = deps().voice()
        show { Dressed { TalktoOrb({ voice.micLevel() }, Modifier.fillMaxSize(), mode, tone) } }
    }
}
