package app.talkto.tile

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.talkto.LaunchRequest
import app.talkto.MainActivity
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Quick Settings tile. A microphone foreground service cannot start from the background, so the tile opens the app, which starts
 * recording the moment it is visible (the one start path Android allows).
 */
@AndroidEntryPoint
class VoiceTileService : TileService() {
    @Inject lateinit var controller: VoiceController
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watch: Job? = null

    private val recording get() = controller.state.value is VoiceState.Recording

    /** Lit while a recording runs; a tap then stops it. */
    override fun onStartListening() {
        watch?.cancel()
        watch = scope.launch {
            controller.state.map { it is VoiceState.Recording }.distinctUntilChanged().collect { on ->
                qsTile?.apply { state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; updateTile() }
            }
        }
    }

    override fun onStopListening() { watch?.cancel() }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    override fun onClick() {
        if (recording) { controller.stop(); return }
        val intent = Intent(this, MainActivity::class.java).setAction(LaunchRequest.ACTION_START_VOICE).putExtra(LaunchRequest.EXTRA_TOKEN, LaunchRequest.token(this)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        else @Suppress("DEPRECATION") startActivityAndCollapse(intent)
    }
}
