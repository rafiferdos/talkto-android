package app.talkto

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.design.TalktoTheme
import app.talkto.model.FileStore
import app.talkto.nav.AppNav
import app.talkto.ui.LocalFileStore
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var files: FileStore
    @Inject lateinit var settings: SettingsRepository
    private var request by mutableStateOf<LaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) request = LaunchRequest.from(this, intent)
        setContent {
            val theme by settings.theme.collectAsStateWithLifecycle()
            val orb by settings.orb.collectAsStateWithLifecycle()
            val orbStyle by settings.orbStyle.collectAsStateWithLifecycle()
            val orbPalette by settings.palette.collectAsStateWithLifecycle()
            val toneTheme by settings.toneTheme.collectAsStateWithLifecycle()
            TalktoTheme(theme) {
                CompositionLocalProvider(LocalFileStore provides files, app.talkto.design.LocalOrbPrefs provides orb, app.talkto.design.LocalOrbStyle provides orbStyle, app.talkto.design.LocalOrbPalette provides app.talkto.model.OrbLook.paletteOf(orbPalette), app.talkto.design.LocalToneTheme provides toneTheme) { AppNav(request) { request = null } }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.foreground.value = true
        app.talkto.bubble.BubbleService.ensure(this, settings)   // the app is on screen, so the bubble's foreground service may start
    }

    override fun onStop() { AppVisibility.foreground.value = false; super.onStop() }

    /** The tile, a share or a notification tap arrives here (the activity is single-task). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        request = LaunchRequest.from(this, intent)
    }
}
