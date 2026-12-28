package app.talkto.rn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.annotation.MainThread
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.MutableCreationExtras
import expo.modules.kotlin.modules.Module

/** The view models the Compose screens used, made by Hilt for a React Native screen and kept until [close]. */
internal class Vms(private val module: Module) {
    private val stores = HashMap<String, ViewModelStore>()
    @MainThread fun <T : ViewModel> open(key: String, type: Class<T>, args: Bundle = Bundle()): T {
        val activity = module.appContext.currentActivity as ComponentActivity
        val extras = MutableCreationExtras(activity.defaultViewModelCreationExtras).apply { set(DEFAULT_ARGS_KEY, args) }
        // a new name every time: Android remembers a view model's arguments by its name, so a reused name would open the previous note
        return ViewModelProvider(stores.getOrPut(key) { ViewModelStore() }, activity.defaultViewModelProviderFactory, extras)["$key#${serial++}", type]
    }
    @MainThread fun close(key: String) { stores.remove(key)?.clear() }
    @MainThread fun clear() { stores.values.forEach { it.clear() }; stores.clear() }
    private companion object { var serial = 0 }
}
