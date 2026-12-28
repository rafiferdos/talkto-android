package app.talkto

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import app.talkto.rn.ReactRuntime
import app.talkto.ui.settings.SettingsRepository
import com.facebook.react.ReactActivity
import com.facebook.react.ReactActivityDelegate
import com.facebook.react.defaults.DefaultReactActivityDelegate
import dagger.hilt.android.AndroidEntryPoint
import expo.modules.ReactActivityDelegateWrapper
import javax.inject.Inject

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
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.foreground.value = true
        app.talkto.bubble.BubbleService.ensure(this, settings)
    }

    override fun onStop() { AppVisibility.foreground.value = false; super.onStop() }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent) }
}
