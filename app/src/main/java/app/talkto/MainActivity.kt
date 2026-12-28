package app.talkto

import android.content.Intent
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
import app.talkto.rn.ReactRuntime
import app.talkto.ui.settings.SettingsRepository
import com.facebook.react.ReactActivity
import com.facebook.react.ReactActivityDelegate
import com.facebook.react.defaults.DefaultReactActivityDelegate
import dagger.hilt.android.AndroidEntryPoint
import expo.modules.ReactActivityDelegateWrapper
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ReactActivity() {
    @Inject lateinit var settings: SettingsRepository

    override fun getMainComponentName() = "main"

    override fun createReactActivityDelegate(): ReactActivityDelegate =
        ReactActivityDelegateWrapper(this, true, object : DefaultReactActivityDelegate(this, mainComponentName, true) {})

    override fun onCreate(savedInstanceState: Bundle?) {
        ReactRuntime.ensure(application)   // the keyboard, the orb and the services never pay for React Native: it loads with the first window
        enableEdgeToEdge()
        super.onCreate(null)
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

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent) }
}
