package app.talkto.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun ratio(a: Color, b: Color): Double {
    val la = a.luminance().toDouble(); val lb = b.luminance().toDouble()
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

/** The theme set of 0.7 P11: six ramps, each measured with the real Material scheme (the "real primary role per theme" P2 left open). */
class ThemeSetTest {
    private val modes = listOf(ThemeMode.Light to false, ThemeMode.Dark to false, ThemeMode.Dark to true)   // mode to amoled

    @Test fun session_is_exactly_the_ramp_the_app_had_before_themes() {
        val dark = colorSchemeFor(ThemeSettings(ThemeMode.Dark, dynamicColor = false), false, null)
        val light = colorSchemeFor(ThemeSettings(ThemeMode.Light, dynamicColor = false), false, null)
        assertEquals(Color(0xFF0C0D12), dark.surface); assertEquals(Color(0xFFE8EBF2), dark.onSurface); assertEquals(Color(0xFF9BA2B4), dark.onSurfaceVariant); assertEquals(Color(0xFF5E6579), dark.outline)
        assertEquals(Color(0xFFF3F5F9), light.surface); assertEquals(Color(0xFF14171E), light.onSurface); assertEquals(Color(0xFF4F566A), light.onSurfaceVariant); assertEquals(Color(0xFF7C8398), light.outline)
        assertEquals(AppTheme.Session, ThemeSettings().theme)
    }

    @Test fun the_grounds_match_the_ones_the_tone_underlay_test_measures() {
        val expected = mapOf(
            AppTheme.Session to listOf(0x0C0D12 to 0xE8EBF2, 0xF3F5F9 to 0x14171E), AppTheme.Harbour to listOf(0x090E11 to 0xE5ECF1, 0xF1F6F8 to 0x11181D),
            AppTheme.Moss to listOf(0x0A0F0B to 0xE7EDE8, 0xF2F6F3 to 0x121914), AppTheme.Plum to listOf(0x0E0C11 to 0xECE9F1, 0xF6F4F8 to 0x19151D),
            AppTheme.Ember to listOf(0x110C09 to 0xF1E9E5, 0xF8F4F1 to 0x1D1511), AppTheme.Rosewood to listOf(0x120B0C to 0xF2E8E9, 0xF9F3F4 to 0x1D1415),
        )
        for ((t, pairs) in expected) {
            assertEquals(t.label, Color(0xFF000000 or pairs[0].first.toLong()), t.dark.n1); assertEquals(Color(0xFF000000 or pairs[0].second.toLong()), t.dark.n9)
            assertEquals(Color(0xFF000000 or pairs[1].first.toLong()), t.light.n1); assertEquals(Color(0xFF000000 or pairs[1].second.toLong()), t.light.n9)
        }
        assertEquals(6, AppTheme.entries.size)
    }

    @Test fun every_theme_with_every_accent_is_readable_in_light_dark_and_amoled() {
        for (t in AppTheme.entries) for (a in Accent.entries) for ((mode, amoled) in modes) {
            val s = colorSchemeFor(ThemeSettings(mode, dynamicColor = false, amoled = amoled, accent = a, theme = t), false, null)
            val name = "${t.id}/${a.id}/$mode/amoled=$amoled"
            assertTrue("$name text ${ratio(s.onSurface, s.surface)}", ratio(s.onSurface, s.surface) >= 15.0)
            assertTrue("$name secondary text ${ratio(s.onSurfaceVariant, s.surface)}", ratio(s.onSurfaceVariant, s.surface) >= 6.0)
            assertTrue("$name secondary text on a container ${ratio(s.onSurfaceVariant, s.surfaceContainerHighest)}", ratio(s.onSurfaceVariant, s.surfaceContainerHighest) >= 4.5)
            assertTrue("$name real primary on surface ${ratio(s.primary, s.surface)}", ratio(s.primary, s.surface) >= 4.5)
            assertTrue("$name onPrimary ${ratio(s.onPrimary, s.primary)}", ratio(s.onPrimary, s.primary) >= 4.5)
            assertTrue("$name outline on surface ${ratio(s.outline, s.surface)}", amoled || ratio(s.outline, s.surface) >= 3.0)
        }
    }

    @Test fun the_default_accents_are_the_ones_the_design_names() {
        assertEquals(listOf(Accent.Aurora, Accent.Ocean, Accent.Forest, Accent.Violet, Accent.Amber, Accent.Rose), AppTheme.entries.map { it.accent })
    }

    @Test fun themes_really_differ_and_an_unknown_id_is_session() {
        for (dark in listOf(true, false)) assertEquals(6, AppTheme.entries.map { it.ramp(dark).n1 }.toSet().size)
        assertEquals(AppTheme.Session, AppTheme.of("nope")); assertEquals(AppTheme.Session, AppTheme.of(null)); assertEquals(AppTheme.Plum, AppTheme.of("plum"))
        val a = colorSchemeFor(ThemeSettings(ThemeMode.Dark, dynamicColor = false, theme = AppTheme.Moss), false, null)
        val b = colorSchemeFor(ThemeSettings(ThemeMode.Dark, dynamicColor = false, theme = AppTheme.Ember), false, null)
        assertNotEquals(a.surface, b.surface)
    }

    @Test fun dynamic_colour_ignores_the_theme() {
        val wallpaper = { dark: Boolean -> if (dark) androidx.compose.material3.darkColorScheme(primary = Color(0xFFFF00FF)) else androidx.compose.material3.lightColorScheme(primary = Color(0xFFFF00FF)) }
        val s = colorSchemeFor(ThemeSettings(ThemeMode.Dark, dynamicColor = true, theme = AppTheme.Plum), false, wallpaper)
        assertEquals(Color(0xFFFF00FF), s.primary)
    }

    @Test fun the_cross_fade_starts_at_the_old_scheme_and_ends_at_the_new_one() {
        val from = colorSchemeFor(ThemeSettings(ThemeMode.Dark, dynamicColor = false, theme = AppTheme.Session), false, null)
        val to = colorSchemeFor(ThemeSettings(ThemeMode.Dark, dynamicColor = false, theme = AppTheme.Rosewood), false, null)
        assertEquals(from.surface, lerpScheme(from, to, 0f).surface); assertEquals(to.surface, lerpScheme(from, to, 1f).surface)
        assertEquals(to.primary, lerpScheme(from, to, 1f).primary)
        val mid = lerpScheme(from, to, 0.5f).surface
        assertTrue(mid != from.surface && mid != to.surface)
    }
}
