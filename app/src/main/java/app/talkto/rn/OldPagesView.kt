package app.talkto.rn

import androidx.compose.runtime.remember
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import android.content.Context
import app.talkto.voice.VoiceController
import app.talkto.speech.SpeechEngine
import app.talkto.design.ThemeMode
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.design.LocalOrbPalette
import app.talkto.design.LocalOrbPrefs
import app.talkto.design.LocalOrbStyle
import app.talkto.design.LocalToneTheme
import app.talkto.design.TalktoTheme
import app.talkto.model.FileStore
import app.talkto.model.OrbLook
import app.talkto.nav.AppNav
import app.talkto.ui.LocalFileStore
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.EventDispatcher

@EntryPoint @InstallIn(SingletonComponent::class)
interface ComposeDeps { fun settings(): SettingsRepository; fun files(): FileStore; fun voice(): VoiceController; fun engine(): SpeechEngine }

internal fun ComposePart.deps() = EntryPointAccessors.fromApplication(context.applicationContext, ComposeDeps::class.java)

/** The theme, fonts and settings the Compose pages had around them, for a Compose view that stands alone in a React Native page. */
@Composable
internal fun ComposePart.Dressed(dark: Boolean = false, content: @Composable () -> Unit) {
    val deps = remember { deps() }; val s = deps.settings()
    val theme by s.theme.collectAsStateWithLifecycle(); val orb by s.orb.collectAsStateWithLifecycle(); val style by s.orbStyle.collectAsStateWithLifecycle()
    val palette by s.palette.collectAsStateWithLifecycle(); val tones by s.toneTheme.collectAsStateWithLifecycle()
    TalktoTheme(if (dark) theme.copy(mode = ThemeMode.Dark) else theme) {
        CompositionLocalProvider(LocalFileStore provides deps.files(), LocalOrbPrefs provides orb, LocalOrbStyle provides style, LocalOrbPalette provides OrbLook.paletteOf(palette), LocalToneTheme provides tones, content = content)
    }
}

/** The pages that are not in React Native yet: the old navigation, started on [route], inside one React Native page. Goes away in phase 3. */
@OptIn(ExperimentalComposeUiApi::class)
class OldPagesView(context: Context, appContext: AppContext) : ComposePart(context, appContext) {
    var route by mutableStateOf<String?>(null)
    /** False while another React Native page is over this one: its Back handlers must sleep, or they take that page's Back. */
    var front by mutableStateOf(true)
    /** The old navigation is at its first page and Back was asked for. */
    val onLeave by EventDispatcher()
    /** A page was wanted that lives in React Native now. */
    val onElsewhere by EventDispatcher()

    init {
        show {
            Dressed {
                // Under another page only the Back handlers sleep, its lifecycle stays. Nothing is provided while it is on top: a provided owner would reach into its sheets,
                // which are windows of their own and must hear their own Back.
                val asleep = rememberNavigationEventDispatcherOwner(enabled = false, parent = checkNotNull(LocalNavigationEventDispatcherOwner.current))
                CompositionLocalProvider(*if (front) emptyArray() else arrayOf(LocalNavigationEventDispatcherOwner provides asleep)) {
                    route?.let { r -> key(r) { Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) { AppNav(start = r, onExit = { onLeave(emptyMap<String, Any>()) }, elsewhere = { to -> Ported.has(to).also { if (it) onElsewhere(mapOf("route" to to)) } }) } } }
                }
            }
        }
    }
}

/** Routes of the old navigation that are React Native pages now. One name is added here when a page is ported. */
object Ported {
    private val names = setOf("home", "live")
    /** Home's search is still the old page. */
    fun has(route: String) = route != "home?search=1" && route.substringBefore('?').substringBefore('/') in names
}
