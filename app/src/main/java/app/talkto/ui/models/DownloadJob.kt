package app.talkto.ui.models

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.talkto.MainActivity
import app.talkto.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Keeps talkto alive while models are downloaded, with a notification that shows how far they are: a user-initiated job from Android 14 on (it may take
 * hours and starts again when the network comes back), a foreground service before that. The downloading itself is [ModelDownloads].
 */
object DownloadKeeper {
    private const val JOB = 7301
    const val NOTIFICATION = 9
    @Volatile var running = false

    fun start(context: Context) {
        if (running) return
        running = true
        running = runCatching {
            if (Build.VERSION.SDK_INT >= 34) schedule(context) else { context.startForegroundService(Intent(context, DownloadService::class.java)); true }
        }.getOrDefault(false)   // not allowed right now: the download runs all the same while talkto is open
    }

    @RequiresApi(34) private fun schedule(context: Context): Boolean = context.getSystemService(JobScheduler::class.java).schedule(
        JobInfo.Builder(JOB, ComponentName(context, DownloadJob::class.java)).setUserInitiated(true)
            .setRequiredNetwork(NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()).build(),
    ) == JobScheduler.RESULT_SUCCESS

    fun note(c: Context, b: ModelDownloads.Batch?): Notification {
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("downloads", c.getString(R.string.download_channel), NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat.Builder(c, "downloads").setSmallIcon(R.drawable.ic_stat_trace).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setContentIntent(PendingIntent.getActivity(c, 900, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setContentTitle(c.getString(R.string.download_title)).setContentText(b?.let { c.getString(R.string.download_of, it.name, it.index, it.count) })
            .setProgress(100, ((b?.at ?: 0f) * 100).toInt(), b == null).build()
    }

    /** Calls [show] for every new percent until nothing is left. */
    suspend fun follow(d: ModelDownloads, show: (ModelDownloads.Batch) -> Unit) {
        d.batch.first { it != null || d.idle }
        d.batch.takeWhile { it != null }.map { it!! }.distinctUntilChanged { a, b -> a.name == b.name && (a.at * 100).toInt() == (b.at * 100).toInt() }.collect { show(it) }
        running = false
    }
}

@RequiresApi(34)
@AndroidEntryPoint
class DownloadJob : JobService() {
    @Inject lateinit var downloads: ModelDownloads
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartJob(params: JobParameters): Boolean {
        DownloadKeeper.running = true
        fun show(b: ModelDownloads.Batch?) = setNotification(params, DownloadKeeper.NOTIFICATION, DownloadKeeper.note(this, b), JOB_END_NOTIFICATION_POLICY_REMOVE)
        show(downloads.batch.value)
        if (downloads.idle) downloads.resume()   // Android ended the app in between, or the network was gone
        scope.launch { DownloadKeeper.follow(downloads, ::show); jobFinished(params, false) }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        scope.cancel(); DownloadKeeper.running = false
        if (params.stopReason == JobParameters.STOP_REASON_USER) { downloads.cancelAll(); return false }
        downloads.pause(); return true
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}

/** Before Android 14, which has no user-initiated jobs. */
@AndroidEntryPoint
class DownloadService : Service() {
    @Inject lateinit var downloads: ModelDownloads
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(this, DownloadKeeper.NOTIFICATION, DownloadKeeper.note(this, downloads.batch.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        DownloadKeeper.running = true
        if (downloads.idle) downloads.resume()
        scope.launch {
            DownloadKeeper.follow(downloads) { getSystemService(NotificationManager::class.java).notify(DownloadKeeper.NOTIFICATION, DownloadKeeper.note(this@DownloadService, it)) }
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
        }
        return START_STICKY
    }
    override fun onDestroy() { scope.cancel(); DownloadKeeper.running = false; super.onDestroy() }
}

/** Whether the phone is on a network the user may pay for by the megabyte. */
fun onMobileData(context: Context): Boolean = context.getSystemService(ConnectivityManager::class.java).let { it.activeNetwork != null && it.isActiveNetworkMetered }
