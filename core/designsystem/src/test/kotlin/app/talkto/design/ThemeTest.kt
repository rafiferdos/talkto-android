package app.talkto.design

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun contrast(a: Color, b: Color): Double {
    val la = a.luminance().toDouble(); val lb = b.luminance().toDouble()
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

class ThemeTest {
    private fun checkReadable(name: String, s: ColorScheme) {
        val pairs = listOf(
            "onSurface/surface" to (s.onSurface to s.surface),
            "onSurfaceVariant/surface" to (s.onSurfaceVariant to s.surface),
            "onBackground/background" to (s.onBackground to s.background),
            "onPrimary/primary" to (s.onPrimary to s.primary),
            "onPrimaryContainer/primaryContainer" to (s.onPrimaryContainer to s.primaryContainer),
            "onSecondaryContainer/secondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
            "onTertiaryContainer/tertiaryContainer" to (s.onTertiaryContainer to s.tertiaryContainer),
            "onError/error" to (s.onError to s.error),
            "onSurface/surfaceContainerHigh" to (s.onSurface to s.surfaceContainerHigh),
            "onSurfaceVariant/surfaceContainer" to (s.onSurfaceVariant to s.surfaceContainer),
        )
        for ((label, p) in pairs) assertTrue("$name $label = ${contrast(p.first, p.second)}", contrast(p.first, p.second) >= 4.5)
    }

    @Test fun every_accent_is_readable_in_light_dark_and_amoled() {
        for (accent in Accent.entries) for (mode in listOf(ThemeMode.Light, ThemeMode.Dark)) for (amoled in listOf(false, true)) {
            if (mode == ThemeMode.Light && amoled) continue
            val s = colorSchemeFor(ThemeSettings(mode, dynamicColor = false, amoled = amoled, accent = accent), systemDark = false, dynamic = null)
            checkReadable("${accent.id}/$mode/amoled=$amoled", s)
        }
    }

    @Test fun amoled_makes_the_dark_base_pure_black_and_leaves_light_alone() {
        for (accent in Accent.entries) {
            val dark = colorSchemeFor(ThemeSettings(ThemeMode.Dark, false, amoled = true, accent = accent), false, null)
            assertEquals(Color.Black, dark.surface); assertEquals(Color.Black, dark.background)
            val plainDark = colorSchemeFor(ThemeSettings(ThemeMode.Dark, false, amoled = false, accent = accent), false, null)
            assertNotEquals(Color.Black, plainDark.surface)
            val light = colorSchemeFor(ThemeSettings(ThemeMode.Light, false, amoled = true, accent = accent), false, null)
            assertNotEquals(Color.Black, light.surface)
        }
    }

    @Test fun amoled_container_steps_rise_above_the_black_base_for_accents_and_wallpaper_alike() {
        val wallpaper = { dark: Boolean -> if (dark) darkColorScheme() else lightColorScheme() }
        val schemes = Accent.entries.map { colorSchemeFor(ThemeSettings(ThemeMode.Dark, false, true, it), false, null) } +
            colorSchemeFor(ThemeSettings(ThemeMode.Dark, true, true), false, wallpaper)
        for (s in schemes) {
            val steps = listOf(s.surfaceContainerLow, s.surfaceContainer, s.surfaceContainerHigh, s.surfaceContainerHighest, s.surfaceBright)
            steps.zipWithNext().forEach { (a, b) -> assertTrue(b.luminance() > a.luminance()) }
            assertTrue(s.surfaceContainerLow.luminance() > s.surface.luminance())
        }
    }

    @Test fun the_accents_really_differ_from_each_other() {
        val primaries = Accent.entries.map { colorSchemeFor(ThemeSettings(ThemeMode.Light, false, false, it), false, null).primary }
        assertEquals(Accent.entries.size, primaries.toSet().size)
    }

    @Test fun mode_system_follows_the_device_and_light_dark_ignore_it() {
        val s = ThemeSettings(dynamicColor = false)
        assertEquals(colorSchemeFor(s.copy(mode = ThemeMode.Dark), false, null).surface, colorSchemeFor(s.copy(mode = ThemeMode.System), true, null).surface)
        assertEquals(colorSchemeFor(s.copy(mode = ThemeMode.Light), true, null).surface, colorSchemeFor(s.copy(mode = ThemeMode.System), false, null).surface)
        assertTrue(isDark(ThemeMode.Dark, false)); assertTrue(!isDark(ThemeMode.Light, true))
    }

    @Test fun dynamic_colour_wins_when_available_and_the_accent_is_the_fallback() {
        val wallpaper = { dark: Boolean -> if (dark) darkColorScheme(primary = Color(0xFFFF00FF)) else lightColorScheme(primary = Color(0xFFFF00FF)) }
        val on = ThemeSettings(ThemeMode.Light, dynamicColor = true)
        assertEquals(Color(0xFFFF00FF), colorSchemeFor(on, false, wallpaper).primary)
        assertEquals(colorSchemeFor(on.copy(dynamicColor = false), false, null).primary, colorSchemeFor(on, false, null).primary)   // below Android 12
        assertEquals(colorSchemeFor(on.copy(dynamicColor = false), false, wallpaper).primary, colorSchemeFor(on.copy(dynamicColor = false), false, null).primary)
    }

    @Test fun amoled_also_applies_to_a_wallpaper_scheme() {
        val wallpaper = { dark: Boolean -> if (dark) darkColorScheme() else lightColorScheme() }
        val s = colorSchemeFor(ThemeSettings(ThemeMode.Dark, dynamicColor = true, amoled = true), false, wallpaper)
        assertEquals(Color.Black, s.surface)
        checkReadable("wallpaper amoled", s)
    }

    @Test fun an_unknown_accent_id_is_aurora() {
        assertEquals(Accent.Aurora, Accent.of("nope")); assertEquals(Accent.Aurora, Accent.of(null)); assertEquals(Accent.Rose, Accent.of("rose"))
    }
}

class NoteColorTokensTest {
    @Test fun the_tokens_match_the_model_hexes_and_unknown_names_are_default() {
        assertEquals(Color(0xFFF28B82), NoteColorTokens.of("Red", false).fill)
        assertEquals(Color(0xFF5C2B29), NoteColorTokens.of("Red", true).fill)
        assertEquals(NoteColorTokens.of("Default", true), NoteColorTokens.of("nope", true))
        assertEquals(Color(0xFFE8EAED), NoteColorTokens.of("Gray", true).text)
    }

    @Test fun text_is_readable_on_every_colour_in_both_variants() {
        for (dark in listOf(false, true)) for (name in app.talkto.model.NoteColors.names) {
            val c = NoteColorTokens.of(name, dark)
            assertTrue("$name dark=$dark text", contrast(c.text, c.fill) >= 4.5)
            assertTrue("$name dark=$dark secondary", contrast(c.secondary, c.fill) >= 4.5)
        }
    }
}
