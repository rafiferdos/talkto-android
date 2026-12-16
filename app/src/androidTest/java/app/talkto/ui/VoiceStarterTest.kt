package app.talkto.ui

import android.Manifest
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.ui.voice.VoicePermissions
import app.talkto.ui.voice.VoiceStarter
import app.talkto.ui.voice.rememberVoiceStarter
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 0.7 P1 bug C: with the microphone already allowed and only notifications asked, the dialog's answer has no microphone entry; recording must still start. */
@RunWith(AndroidJUnit4::class)
class VoiceStarterTest {
    @get:Rule val compose = createComposeRule()

    private fun starter(micGranted: Boolean, answer: Map<String, Boolean>, started: MutableList<Long?>, asked: MutableList<List<String>>): VoiceStarter {
        val registry = object : ActivityResultRegistry() {
            @Suppress("UNCHECKED_CAST")
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                asked += (input as Array<String>).toList()
                dispatchResult(requestCode, answer as O)
            }
        }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        lateinit var s: VoiceStarter
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                s = rememberVoiceStarter({ started += it }, granted = { it == Manifest.permission.RECORD_AUDIO && micGranted })
            }
        }
        return s
    }

    @Test fun recording_starts_when_only_the_notification_dialog_was_shown_and_declined() {
        val started = mutableListOf<Long?>(); val asked = mutableListOf<List<String>>()
        val s = starter(true, mapOf(Manifest.permission.POST_NOTIFICATIONS to false), started, asked)
        compose.runOnUiThread { s.append(42) }
        compose.waitForIdle()
        assertEquals(listOf(listOf(Manifest.permission.POST_NOTIFICATIONS)), asked)
        assertEquals(listOf<Long?>(42), started)
    }

    @Test fun recording_does_not_start_when_the_microphone_is_refused() {
        val started = mutableListOf<Long?>(); val asked = mutableListOf<List<String>>()
        val s = starter(false, mapOf(Manifest.permission.RECORD_AUDIO to false, Manifest.permission.POST_NOTIFICATIONS to true), started, asked)
        compose.runOnUiThread { s() }
        compose.waitForIdle()
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS), asked.single())
        assertEquals(0, started.size)
    }

    @Test fun nothing_is_asked_when_everything_is_granted_and_old_android_never_asks_for_notifications() {
        assertEquals(emptyList<String>(), VoicePermissions.missing({ true }, 36))
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO), VoicePermissions.missing({ false }, 31))
    }
}
