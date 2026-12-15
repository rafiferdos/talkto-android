package app.talkto.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.talkto.LaunchRequest
import app.talkto.MainActivity
import app.talkto.R

/**
 * A 2x1 home-screen button. A microphone service cannot start from the background, so the tap opens talkto (which starts
 * recording and shows the live page), exactly like the Quick Settings tile.
 */
class VoiceWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val intent = Intent(context, MainActivity::class.java).setAction(LaunchRequest.ACTION_START_VOICE)
            .putExtra(LaunchRequest.EXTRA_TOKEN, LaunchRequest.token(context)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val tap = PendingIntent.getActivity(context, 4, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        for (id in ids) manager.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_voice).apply { setOnClickPendingIntent(R.id.widget_root, tap) })
    }
}
