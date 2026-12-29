package app.talkto.rn

import android.app.Application
import app.talkto.BuildConfig
import app.talkto.design.R
import com.facebook.react.PackageList
import com.facebook.react.ReactHost
import com.facebook.react.ReactNativeApplicationEntryPoint.loadReactNative
import com.facebook.react.ReactPackage
import com.facebook.react.common.assets.ReactFontManager
import expo.modules.ApplicationLifecycleDispatcher
import expo.modules.ExpoModulesPackage
import expo.modules.ExpoReactHostFactory
import expo.modules.adapters.react.ModuleRegistryAdapter
import expo.modules.adapters.react.ReactModuleRegistryProvider
import expo.modules.kotlin.ExpoModulesHelper
import expo.modules.kotlin.ModulesProvider
import expo.modules.kotlin.modules.Module

/** React Native, loaded with the first window. The keyboard, the floating orb, the tile and the services run in this process too and never pay for it. */
object ReactRuntime {
    @Volatile var loaded = false
        private set

    fun ensure(application: Application) {
        if (loaded) return
        loaded = true
        loadReactNative(application)
        // the font files of core:designsystem, so none is shipped twice
        ReactFontManager.getInstance().run {
            addCustomFont(application, "Bricolage", R.font.bricolage_grotesque)
            addCustomFont(application, "Flex", R.font.roboto_flex)
            addCustomFont(application, "Mono", R.font.jetbrains_mono)
        }
        ApplicationLifecycleDispatcher.onApplicationCreate(application)
    }

    fun host(application: Application): ReactHost {
        ensure(application)
        val packages: List<ReactPackage> = PackageList(application).packages.map { if (it is ExpoModulesPackage) TalktoModulesPackage() else it }
        // without this a debug build looks five seconds for a development server at every start
        return ExpoReactHostFactory.getDefaultReactHost(application, packages, useDevSupport = BuildConfig.METRO)
    }
}

/** Expo's own modules plus the ones of this app. They live in :app, next to the controllers they talk to, so they are listed by hand. */
private object AppModules : ModulesProvider {
    private val linked = checkNotNull(ExpoModulesHelper.modulesProvider) { "Expo's module list was not generated" }
    private val ours = listOf(ShellModule::class.java, VoiceModule::class.java, HomeModule::class.java, EditorModule::class.java, PlayerModule::class.java, RefineModule::class.java, LabelsModule::class.java, TasksModule::class.java, SettingsModule::class.java, ModelsModule::class.java)
    override fun getModulesMap(): Map<Class<out Module>, String?> = linked.getModulesMap() + ours.associateWith { null }
    override fun getServices() = linked.getServices()
}

private class TalktoModulesPackage : ReactPackage by ModuleRegistryAdapter(ReactModuleRegistryProvider(ExpoModulesPackage.packageList, null), AppModules)
