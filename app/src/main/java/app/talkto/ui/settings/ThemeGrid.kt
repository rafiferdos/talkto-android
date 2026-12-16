package app.talkto.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.design.AppTheme
import app.talkto.design.LocalIsDark
import app.talkto.design.TalktoMono
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Lucide

/** Two columns of theme tiles. [enabled] is false while dynamic colour is on (the wallpaper replaces every theme). */
@Composable
fun ThemeGrid(selected: AppTheme, enabled: Boolean, onPick: (AppTheme) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.testTag("theme-grid").alpha(if (enabled) 1f else 0.4f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AppTheme.entries.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { t -> ThemeTile(t, t == selected, enabled) { onPick(t) } }
            }
        }
    }
}

/**
 * 160 x 120dp: the theme's own ground with a mini take (three tone capsules, a mono time, two lines of text) in its own ramp, drawn in the app's current
 * mode. The accent dot beside the name is the one place a preview shows a colour that is not on screen yet.
 */
@Composable
private fun ThemeTile(theme: AppTheme, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val dark = LocalIsDark.current
    val r = theme.ramp(dark)
    Column(Modifier.width(160.dp)) {
        Box(
            Modifier.width(160.dp).height(120.dp).clip(RoundedCornerShape(12.dp)).background(r.n1)
                .border(if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else BorderStroke(1.dp, r.n6), RoundedCornerShape(12.dp))
                .semantics { this.selected = selected; contentDescription = theme.label; role = Role.RadioButton }
                .testTag("theme-${theme.id}").clickable(enabled = enabled, onClick = onClick),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(Color(0xFF59EB9E), Color(0xFF6699FF), Color(0xFFFF4545)).forEach { Box(Modifier.width(14.dp).height(3.dp).clip(CircleShape).background(it)) }
                }
                Text("12:35", fontFamily = TalktoMono, fontSize = 11.sp, color = r.n8)
                Box(Modifier.fillMaxWidth(0.8f).height(5.dp).clip(CircleShape).background(r.n9))
                Box(Modifier.fillMaxWidth(0.55f).height(5.dp).clip(CircleShape).background(r.n8))
            }
            if (selected) Icon(Lucide.Check, null, Modifier.align(Alignment.TopEnd).padding(8.dp).size(16.dp), tint = r.n9)
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(theme.label, style = MaterialTheme.typography.labelMedium)
            Box(Modifier.size(8.dp).clip(CircleShape).background(theme.accent.seed))
        }
    }
}
