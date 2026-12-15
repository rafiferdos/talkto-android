package app.talkto.tile

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.talkto.LaunchRequest
import app.talkto.MainActivity

/**
 * Quick Settings tile. A microphone foreground service cannot start from the background, so the tile opens the app, which starts
 * recording the moment it is visible (the one start path Android allows).
 */
class VoiceTileService : TileService() {
    override fun onStartListening() { qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() } }

    override fun onClick() {
        val intent = Intent(this, MainActivity::class.java).setAction(LaunchRequest.ACTION_START_VOICE).putExtra(LaunchRequest.EXTRA_TOKEN, LaunchRequest.token(this)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        else @Suppress("DEPRECATION") startActivityAndCollapse(intent)
    }
}
