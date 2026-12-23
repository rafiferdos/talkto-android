package app.talkto.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.Lucide

/** What a screen's content needs from [TalktoScreen]: the modifier that lets the bar blur it, and the height of the bar to pad below. */
class ScreenSlot(val source: Modifier, val topPad: Dp)

/**
 * The frame of every secondary screen: ink ground, a glass bar at the top with the back arrow, the title in the display face and any actions,
 * and content that scrolls under the bar. [floating] sits over the content (a button, a dock). [bar], when given, takes the place of the title and the actions (a search).
 */
@Composable
fun TalktoScreen(
    title: String,
    backLabel: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    floating: @Composable BoxScope.() -> Unit = {},
    bar: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable (ScreenSlot) -> Unit,
) {
    val glass = rememberGlass()
    val density = LocalDensity.current
    var barPx by remember { mutableIntStateOf(0) }
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize()) {
            content(ScreenSlot(Modifier.glassSource(glass), with(density) { barPx.toDp() }))
            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().glass(glass, strength = 0.98f).onSizeChanged { barPx = it.height }) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) IconButton(onBack) { Icon(Lucide.ArrowLeft, backLabel) } else Spacer(Modifier.width(16.dp))
                    if (bar != null) bar() else {
                        Text(title, Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        actions()
                    }
                }
            }
            GlassEdge(Modifier.align(Alignment.TopCenter).offset { androidx.compose.ui.unit.IntOffset(0, barPx) })
            floating()
        }
    }
}

/** A titled group of rows on a settings-like screen: the title in the display face, a hairline above, and room to breathe. */
@Composable
fun Group(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(top = 28.dp)) {
        HorizontalDivider(color = ruleColor())
        Text(title, Modifier.padding(top = 18.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        content()
    }
}
