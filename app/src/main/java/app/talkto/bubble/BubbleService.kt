package app.talkto.bubble

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.talkto.AppVisibility
import app.talkto.LaunchRequest
import app.talkto.MainActivity
import app.talkto.R
import app.talkto.design.StrandsOrb
import app.talkto.design.TalktoTheme
import app.talkto.model.BubbleMath
import app.talkto.model.OrbLook
import app.talkto.model.OrbMode
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.hypot

/**
 * The floating Strands bubble: a small draggable orb over every other app. It listens to nothing itself; it only shows what the
 * recording is doing and, when tapped, opens talkto's live page (a microphone service cannot be created from the background,
 * so the visible activity starts the recording). Drag it to the edge to park it, drag it onto the cross to put it away.
 */
@AndroidEntryPoint
class BubbleService : Service(), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    @Inject lateinit var controller: VoiceController
    @Inject lateinit var settings: SettingsRepository

    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    private val vmStore = ViewModelStore()
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = vmStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var wm: WindowManager
    private var bubble: ComposeView? = null
    private var target: ComposeView? = null
    private lateinit var params: WindowManager.LayoutParams
    private var sizePx = 0
    private var targetActive by mutableStateOf(false)
    private var dragging by mutableStateOf(false)
    private var snapAnim: ValueAnimator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        saved.performAttach(); saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { settings.bubbleOn = false; stopSelf(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.bubble_notification_title), NotificationManager.IMPORTANCE_MIN))
        // A restart after the system killed the process may happen in the background, where Android can refuse a foreground service: then the bubble simply stays off until the app is opened.
        try { startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) } catch (e: Exception) { stopSelf(); return START_NOT_STICKY }
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (bubble == null) addBubble()
        return START_STICKY
    }

    private fun notification(): Notification {
        val hide = PendingIntent.getService(this, 3, Intent(this, BubbleService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher).setContentTitle(getString(R.string.bubble_notification_title)).setContentText(getString(R.string.bubble_notification_text))
            .setOngoing(true).addAction(0, getString(R.string.bubble_hide), hide).build()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val screenW get() = resources.displayMetrics.widthPixels
    private val screenH get() = resources.displayMetrics.heightPixels
    private val margin get() = dp(8)

    private fun overlayParams(w: Int, h: Int, touchable: Boolean) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun host(content: @Composable () -> Unit) = ComposeView(this).apply {
        setViewTreeLifecycleOwner(this@BubbleService); setViewTreeSavedStateRegistryOwner(this@BubbleService); setViewTreeViewModelStoreOwner(this@BubbleService)
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent { TalktoTheme(settings.theme.value) { content() } }
    }

    private fun addBubble() {
        sizePx = dp(OrbLook.sizeDip(settings.bubbleSize))
        params = overlayParams(sizePx, sizePx, touchable = true)
        params.x = if (settings.bubbleX >= 0) settings.bubbleX else screenW - sizePx - margin
        params.y = if (settings.bubbleY >= 0) settings.bubbleY else screenH * 35 / 100
        val view = host { BubbleOrb() }
        view.setOnTouchListener(touch())
        wm.addView(view, params)
        bubble = view
        registry.currentState = Lifecycle.State.RESUMED
        scope.launch { AppVisibility.foreground.collect { inApp -> view.visibility = if (inApp) View.GONE else View.VISIBLE } }
    }

    @Composable
    private fun BubbleOrb() {
        val state by controller.state.collectAsStateWithLifecycle()
        val live by controller.live.collectAsStateWithLifecycle()
        val rec = state as? VoiceState.Recording
        val busy = rec != null || state is VoiceState.Transcribing
        StrandsOrb(
            level = rec?.level ?: 0f,
            modifier = Modifier.fillMaxSize(),
            mode = when { state is VoiceState.Transcribing -> OrbMode.Thinking; rec != null && !rec.paused -> OrbMode.Listening; else -> OrbMode.Idle },
            tone = live.segments.lastOrNull()?.tone,
            palette = OrbLook.paletteOf(settings.orbPalette),
            pulse = live.segments.size,
            animate = busy || dragging,   // a parked bubble is a still picture: it costs no battery over other apps
        )
    }

    @Composable
    private fun DismissTarget() {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.scale(if (targetActive) 1.25f else 1f).background(if (targetActive) Color(0xFFE5484D) else Color.Black.copy(alpha = 0.55f), CircleShape).fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Close, null, tint = Color.White) }
        }
    }

    private val targetSize get() = dp(64)
    private val targetX get() = screenW / 2
    private val targetY get() = screenH - dp(96)

    private fun showTarget() {
        if (target != null) return
        val p = overlayParams(targetSize, targetSize, touchable = false).apply { x = targetX - targetSize / 2; y = targetY - targetSize / 2 }
        target = host { DismissTarget() }.also { wm.addView(it, p) }
    }

    private fun hideTarget() { target?.let { runCatching { wm.removeView(it) } }; target = null; targetActive = false }

    private fun touch() = object : View.OnTouchListener {
        private var downX = 0f; private var downY = 0f; private var startX = 0; private var startY = 0
        private var moved = false
        private val slop = ViewConfiguration.get(this@BubbleService).scaledTouchSlop
        private val longPress = Runnable { if (!moved) { bubble?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); openApp(Intent(this@BubbleService, MainActivity::class.java)); longPressed = true } }
        private var longPressed = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnim?.cancel()
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; moved = false; longPressed = false
                    v.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!moved && hypot(dx, dy) > slop) { moved = true; dragging = true; v.removeCallbacks(longPress); showTarget() }
                    if (moved) {
                        params.x = (startX + dx).toInt().coerceIn(0, screenW - sizePx)
                        params.y = (startY + dy).toInt().coerceIn(0, screenH - sizePx)
                        wm.updateViewLayout(v, params)
                        targetActive = BubbleMath.overTarget(params.x, params.y, sizePx, targetX, targetY, targetSize / 2)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.removeCallbacks(longPress)
                    val over = targetActive
                    hideTarget(); dragging = false
                    when {
                        moved && over && e.actionMasked == MotionEvent.ACTION_UP -> { settings.bubbleOn = false; stopSelf() }
                        moved -> snap()
                        e.actionMasked == MotionEvent.ACTION_UP && !longPressed -> {
                            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            openApp(Intent(this@BubbleService, MainActivity::class.java).setAction(LaunchRequest.ACTION_START_VOICE).putExtra(LaunchRequest.EXTRA_TOKEN, LaunchRequest.token(this@BubbleService)))
                        }
                    }
                }
            }
            return true
        }
    }

    /** The bubble is a visible overlay window, which is what lets the service bring the app forward from another app. */
    private fun openApp(intent: Intent) {
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
    }

    private fun snap() {
        val view = bubble ?: return
        val toX = BubbleMath.snapX(params.x, sizePx, screenW, margin)
        val toY = BubbleMath.clampY(params.y, sizePx, screenH, top = dp(48), bottom = dp(96))
        val fromX = params.x; val fromY = params.y
        snapAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 240; interpolator = DecelerateInterpolator(2f)
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                params.x = (fromX + (toX - fromX) * f).toInt(); params.y = (fromY + (toY - fromY) * f).toInt()
                runCatching { wm.updateViewLayout(view, params) }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { settings.bubbleX = params.x; settings.bubbleY = params.y } })
            start()
        }
    }

    override fun onDestroy() {
        snapAnim?.cancel(); hideTarget()
        bubble?.let { runCatching { wm.removeView(it) } }; bubble = null
        registry.currentState = Lifecycle.State.DESTROYED
        scope.cancel(); vmStore.clear()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "app.talkto.STOP_BUBBLE"
        private const val CHANNEL = "bubble"
        private const val NOTIFICATION_ID = 3

        /** Starts the bubble if the user has it on and has allowed drawing over other apps. Call only while talkto is on screen. */
        fun ensure(context: Context, settings: SettingsRepository) {
            if (settings.bubbleOn && Settings.canDrawOverlays(context)) start(context)
        }

        fun start(context: Context) { ContextCompat.startForegroundService(context, Intent(context, BubbleService::class.java)) }
        fun stop(context: Context) { context.stopService(Intent(context, BubbleService::class.java)) }
    }
}
