package app.talkto

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.FileStore
import app.talkto.nav.AppNav
import app.talkto.ui.LocalFileStore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var files: FileStore

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            // ThemeSettings come from Settings > Appearance in M10; the defaults are system mode with dynamic colour.
            TalktoTheme(ThemeSettings()) {
                CompositionLocalProvider(LocalFileStore provides files) { AppNav() }
            }
        }
    }
}
