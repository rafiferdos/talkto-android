package app.talkto.rn

import android.content.Context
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

/** The pages that are not in React Native yet: the old navigation, started on [route], inside one React Native page. Goes away in phase 3. */
@OptIn(ExperimentalComposeUiApi::class)
class OldPagesView(context: Context, appContext: AppContext) : ComposePart(context, appContext) {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun settings(): SettingsRepository; fun files(): FileStore }

    var route by mutableStateOf<String?>(null)
    /** The old navigation is at its first page and Back was asked for. */
    val onLeave by EventDispatcher()
    /** A page was wanted that lives in React Native now. */
    val onElsewhere by EventDispatcher()

    init {
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
        val s = deps.settings()
        show {
            val theme by s.theme.collectAsStateWithLifecycle(); val orb by s.orb.collectAsStateWithLifecycle(); val style by s.orbStyle.collectAsStateWithLifecycle()
            val palette by s.palette.collectAsStateWithLifecycle(); val tones by s.toneTheme.collectAsStateWithLifecycle()
            TalktoTheme(theme) {
                CompositionLocalProvider(LocalFileStore provides deps.files(), LocalOrbPrefs provides orb, LocalOrbStyle provides style, LocalOrbPalette provides OrbLook.paletteOf(palette), LocalToneTheme provides tones) {
                    route?.let { r -> key(r) { Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) { AppNav(start = r, onExit = { onLeave(emptyMap<String, Any>()) }, elsewhere = { to -> Ported.has(to).also { if (it) onElsewhere(mapOf("route" to to)) } }) } } }
                }
            }
        }
    }
}

/** Routes of the old navigation that are React Native pages now. One name is added here when a page is ported. */
object Ported {
    private val names = setOf("home")
    fun has(route: String) = route.substringBefore('?').substringBefore('/') in names
}
