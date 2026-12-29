package app.talkto

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import app.talkto.design.colorSchemeFor
import app.talkto.design.isDark
import app.talkto.rn.Launches
import app.talkto.rn.ReactRuntime
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import app.talkto.ui.settings.SettingsRepository
import com.facebook.react.ReactActivity
import com.facebook.react.ReactActivityDelegate
import com.facebook.react.defaults.DefaultReactActivityDelegate
import dagger.hilt.android.AndroidEntryPoint
import expo.modules.ReactActivityDelegateWrapper
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ReactActivity() {
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var voice: VoiceController
    @Inject lateinit var notes: app.talkto.data.NoteRepository
    private var startWhenSeen = false

    override fun getMainComponentName() = "main"

    override fun createReactActivityDelegate(): ReactActivityDelegate =
        ReactActivityDelegateWrapper(this, true, object : DefaultReactActivityDelegate(this, mainComponentName, true) {})

    override fun onCreate(savedInstanceState: Bundle?) {
        ReactRuntime.ensure(application)   // the keyboard, the orb and the services never pay for React Native: it loads with the first window
        enableEdgeToEdge()
        super.onCreate(null)
        // the database opens while React Native loads, not after it: the list is on screen sooner
        lifecycleScope.launch { notes.observe(app.talkto.model.NoteFilter()).first() }
        if (savedInstanceState == null) take(intent)   // a restart by Android must not record again
        // the parts outside React Native follow the theme: the bars' icons and what shows behind the pages
        lifecycleScope.launch {
            settings.theme.collect { t ->
                val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
                val dark = isDark(t.mode, night)
                WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
                val wall: ((Boolean) -> androidx.compose.material3.ColorScheme)? = if (Build.VERSION.SDK_INT >= 31) ({ d -> if (d) dynamicDarkColorScheme(this@MainActivity) else dynamicLightColorScheme(this@MainActivity) }) else null
                window.setBackgroundDrawable(colorSchemeFor(t, night, wall).background.toArgb().toDrawable())
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.foreground.value = true
        app.talkto.bubble.BubbleService.ensure(this, settings)
    }

    override fun onStop() { AppVisibility.foreground.value = false; super.onStop() }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); take(intent) }

    /** The tile, a share, a notification. A recording begins here, in Kotlin, the moment the window may use the microphone; JavaScript only shows it. */
    private fun take(intent: Intent?) {
        // opened from Recents, Android hands the old intent over again: a tile tap must not switch the microphone on a second time
        if (intent != null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        when (val r = LaunchRequest.from(this, intent)) {
            null -> Unit
            LaunchRequest.StartVoice -> startWhenSeen = true
            else -> Launches.waiting.value = r
        }
    }

    override fun onResume() {
        super.onResume()
        if (!startWhenSeen) return
        startWhenSeen = false
        when {
            voice.state.value is VoiceState.Recording || voice.state.value is VoiceState.Transcribing -> Launches.waiting.value = LaunchRequest.ShowLive
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> voice.requestStart()
            else -> Launches.waiting.value = LaunchRequest.StartVoice   // JavaScript asks for the microphone, then starts
        }
    }
}
