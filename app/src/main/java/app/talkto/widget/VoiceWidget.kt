package app.talkto.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.res.ColorStateList
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import app.talkto.design.Accent
import app.talkto.design.AppTheme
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
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = render(context, manager, ids)

    companion object {
        /** Redraws every placed widget (called when the theme changes in Settings). */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            render(context, manager, manager.getAppWidgetIds(ComponentName(context, VoiceWidget::class.java)))
        }

        /** The panel is always the dark ink of the chosen theme (it sits on a wallpaper), with that theme's accent on the microphone. */
        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            val intent = Intent(context, MainActivity::class.java).setAction(LaunchRequest.ACTION_START_VOICE)
                .putExtra(LaunchRequest.EXTRA_TOKEN, LaunchRequest.token(context)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val tap = PendingIntent.getActivity(context, 4, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val theme = context.getSharedPreferences("settings", Context.MODE_PRIVATE).let { p -> AppTheme.of(p.getString("app_theme", null)) to Accent.of(p.getString("accent", null)) }
            val ink = theme.first.ramp(true)
            for (id in ids) manager.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_voice).apply {
                setOnClickPendingIntent(R.id.widget_root, tap)
                setTextColor(R.id.widget_label, ink.n9.toArgb())
                setInt(R.id.widget_mic, "setColorFilter", theme.second.seed.toArgb())
                if (Build.VERSION.SDK_INT >= 31) setColorStateList(R.id.widget_root, "setBackgroundTintList", ColorStateList.valueOf(ink.n3.toArgb()))
            })
        }
    }
}
