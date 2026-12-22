package app.talkto.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.core.content.ContextCompat
import app.talkto.R
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.UnavailableLocalCleanup
import app.talkto.data.DictationRepository
import app.talkto.data.TaskRepository
import app.talkto.design.AppTheme
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeMode
import app.talkto.design.ThemeSettings
import app.talkto.speech.DemoSource
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.tasks.ReminderScheduler
import app.talkto.tasks.TaskCapture
import app.talkto.tasks.TaskExtractor
import app.talkto.ui.settings.SettingsRepository
import app.talkto.ui.settings.SettingsScreen
import app.talkto.ui.settings.SettingsViewModel
import app.talkto.voice.VoiceController
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.hypot

/** P11 evidence: Settings > Appearance in every theme in light and dark, and the Trace icon on circle and squircle masks, themed, and as a notification icon. */
@RunWith(AndroidJUnit4::class)
class ThemeShotsTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    private val settings = SettingsRepository(fx.context)
    private val before = settings.theme.value

    @After fun tearDown() { settings.update(before); fx.close() }

    private fun dir() = fx.context.getExternalFilesDir(null)!!.also { it.mkdirs() }
    private fun shot(name: String) {
        File(dir(), "p11-$name.png").outputStream().use { InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun every_theme_in_light_and_dark() {
        val store = ModelStore(fx.context); val tasks = TaskRepository(fx.db); val dict = DictationRepository(fx.db); val scheduler = ReminderScheduler(fx.context, tasks)
        val controller = VoiceController(fx.context, fx.repo, dict, fx.files, FakeSpeechEngine(script = listOf("x"), pauseMs = 20), store, settings, CleanupService(settings, store, UnavailableLocalCleanup))
            .also { it.sourceFactory = { DemoSource(speechMs = 1200, pauseMs = 1000) } }
        val meeting = app.talkto.ui.meeting.MeetingFixture(fx)
        val vm = SettingsViewModel(settings, CleanupService(settings, store, UnavailableLocalCleanup), store, fx.repo, dict,
            TaskCapture(controller, TaskExtractor(CleanupService(settings, store, UnavailableLocalCleanup)), tasks, scheduler, dict, settings), scheduler, meeting.repo, meeting.work, meeting.models, meeting.downloads)
        settings.update(ThemeSettings(ThemeMode.Dark, dynamicColor = false))
        compose.setContent {
            val t by settings.theme.collectAsState()
            TalktoTheme(t) { CompositionLocalProvider(LocalReducedMotion provides true) { SettingsScreen(onBack = {}, vm = vm) } }
        }
        compose.onNodeWithTag("settings-cat-appearance").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("theme-grid")).fetchSemanticsNodes().isNotEmpty() }
        for (mode in listOf(ThemeMode.Dark, ThemeMode.Light)) for (t in AppTheme.entries) {
            settings.update(ThemeSettings(mode, dynamicColor = false, accent = t.accent, theme = t))
            compose.waitForIdle(); Thread.sleep(500)
            shot("theme-${t.id}-${mode.name.lowercase()}")
        }
    }

    /** Draws a 108-unit layer at 4 px per unit into a 432 px bitmap. */
    private fun layer(res: Int): Bitmap = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888).also { b ->
        ContextCompat.getDrawable(fx.context, res)!!.mutate().apply { setBounds(0, 0, 432, 432) }.draw(Canvas(b))
    }

    @Test fun the_trace_mark_stays_inside_the_66dp_safe_zone() {
        for (res in listOf(R.drawable.ic_launcher_foreground, R.drawable.ic_launcher_monochrome)) {
            val b = layer(res); var far = 0.0; var opaque = 0
            for (y in 0 until 432) for (x in 0 until 432) if (AColor.alpha(b.getPixel(x, y)) > 8) { opaque++; far = maxOf(far, hypot(x + 0.5 - 216.0, y + 0.5 - 216.0)) }
            assertTrue("layer $res is empty", opaque > 2_000)
            assertTrue("layer $res reaches ${far / 4} dp from the centre; the safe zone is 33 dp", far <= 33 * 4)
            assertTrue("layer $res is lost in the middle (${far / 4} dp)", far >= 28 * 4)
        }
    }

    @Test fun the_notification_icon_is_one_white_shape_with_nothing_faint() {
        val d = ContextCompat.getDrawable(fx.context, R.drawable.ic_stat_trace)!!.mutate().apply { setBounds(0, 0, 192, 192) }   // 24 dp at 8 px per dp
        val b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888); d.draw(Canvas(b))
        var solid = 0; var maxX = 0; var minX = 192; var maxY = 0; var minY = 192
        for (y in 0 until 192) for (x in 0 until 192) { val p = b.getPixel(x, y); if (AColor.alpha(p) > 200) { solid++; if (AColor.red(p) < 250) error("not white at $x,$y"); minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y) } }
        assertTrue("icon is nearly empty: $solid", solid > 1_500)
        assertTrue("icon touches the edge: x $minX..$maxX y $minY..$maxY", minX >= 4 && maxX <= 188 && minY >= 4 && maxY <= 188)
    }

    @Test fun save_the_icon_masks() {
        val bg = ContextCompat.getColor(fx.context, R.color.ic_launcher_background)
        fun icon(shape: Path?, themed: Boolean, fill: Int): Bitmap {
            val out = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888); val c = Canvas(out)
            c.save(); c.translate(6f, 6f); c.clipPath(shape!!)
            // the launcher shows the middle 72 of 108 dp: 4 px per dp, so crop 144 px from each side
            c.translate(-72f, -72f)
            if (themed) {
                c.drawColor(fill)
                val m = layer(R.drawable.ic_launcher_monochrome); val p = Paint().apply { colorFilter = PorterDuffColorFilter(AColor.parseColor("#0B3D2E"), PorterDuff.Mode.SRC_IN) }
                c.drawBitmap(m, 0f, 0f, p)
            } else { c.drawColor(bg); c.drawBitmap(layer(R.drawable.ic_launcher_foreground), 0f, 0f, null) }
            c.restore(); return out
        }
        val circle = Path().apply { addCircle(144f, 144f, 144f, Path.Direction.CW) }
        val squircle = Path().apply {   // |x|^4 + |y|^4 = 1
            for (i in 0..360) { val a = Math.toRadians(i.toDouble()); val cx = Math.cos(a); val sy = Math.sin(a)
                val x = 144 + 144 * Math.signum(cx) * Math.sqrt(Math.abs(cx)); val y = 144 + 144 * Math.signum(sy) * Math.sqrt(Math.abs(sy))
                if (i == 0) moveTo(x.toFloat(), y.toFloat()) else lineTo(x.toFloat(), y.toFloat()) }
            close()
        }
        val sheet = Bitmap.createBitmap(300 * 4 + 5 * 24, 300 + 48, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); c.drawColor(AColor.parseColor("#2A2D36"))
        var x = 24f
        for (b in listOf(icon(circle, false, 0), icon(squircle, false, 0), icon(circle, true, AColor.parseColor("#BDF2DC")), icon(squircle, true, AColor.parseColor("#BDF2DC")))) { c.drawBitmap(b, x, 24f, null); x += 324f }
        File(dir(), "p11-icon-masks.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val small = Bitmap.createBitmap(240, 120, Bitmap.Config.ARGB_8888); val sc = Canvas(small); sc.drawColor(AColor.parseColor("#2A2D36"))
        ContextCompat.getDrawable(fx.context, R.drawable.ic_stat_trace)!!.mutate().apply { setBounds(24, 24, 24 + 72, 24 + 72); draw(sc) }
        ContextCompat.getDrawable(fx.context, R.drawable.ic_stat_trace)!!.mutate().apply { setBounds(144, 36, 144 + 48, 36 + 48); draw(sc) }
        File(dir(), "p11-notification-icon.png").outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(File(dir(), "p11-icon-masks.png").length() > 1000)
    }
}
