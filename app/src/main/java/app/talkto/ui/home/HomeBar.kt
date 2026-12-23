package app.talkto.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.talkto.R
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoOrb
import com.composables.icons.lucide.ListTodo
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.NotebookPen
import com.composables.icons.lucide.Plus

private val ORB = 72.dp
private val GAP = 10.dp

/**
 * The bottom of Home: Material's floating toolbar with the Notetaker, the tasks and a typed note, and the orb beside it as the one big button. [folded] (while you scroll
 * down to read) puts the toolbar away into the orb, which always stays: speaking is never more than one tap away.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomeBar(onVoice: (() -> Unit)?, onNew: () -> Unit, onTasks: () -> Unit, onMeetings: () -> Unit, today: Int, folded: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme; val motion = MaterialTheme.motionScheme; val reduced = LocalReducedMotion.current
    // Behind the open toolbar the notes are gone before they reach it; folded, the orb floats alone over notes you can read to the bottom.
    val fade = remember(scheme.background) { Brush.verticalGradient(0f to scheme.background.copy(alpha = 0f), 0.28f to scheme.background, 1f to scheme.background) }
    val ground = animateFloatAsState(if (folded && onVoice != null) 0f else 1f, motion.defaultEffectsSpec(), label = "ground")
    // The bar keeps its height, so its small words grow with the text size only as far as they fit there.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) { BoxWithConstraints(
        // One picture, kept on the graphics chip: while the list scrolls behind it, the orb's shader and the shadow are not drawn again.
        modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).fillMaxWidth().drawBehind { drawRect(fade, alpha = ground.value.coerceIn(0f, 1f)) }
            .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 36.dp, bottom = 12.dp),
    ) {
        val each = ((maxWidth - (if (onVoice != null) ORB + GAP else 0.dp) - 17.dp) / 3).coerceAtMost(104.dp)
        // One size for the three names, small enough for the longest: with large text on a small phone "Notetaker" decides.
        val names = listOf(R.string.meetings_title, R.string.tasks_title, R.string.new_note_text).map { stringResource(it) }
        val style = MaterialTheme.typography.labelMedium; val measurer = rememberTextMeasurer(); val room = with(LocalDensity.current) { (each - 8.dp).toPx() }
        val label = remember(names, style, room, measurer) { style.copy(fontSize = style.fontSize * (room / names.maxOf { measurer.measure(it, style).size.width }).coerceAtMost(1f)) }
        Row(Modifier.align(Alignment.CenterEnd).height(ORB), verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(
                !folded || onVoice == null,
                enter = fadeIn(motion.fastEffectsSpec()) + if (reduced) fadeIn() else expandHorizontally(motion.defaultSpatialSpec(), Alignment.End),
                exit = fadeOut(motion.fastEffectsSpec()) + if (reduced) fadeOut() else shrinkHorizontally(motion.defaultSpatialSpec(), Alignment.End),
            ) {
                HorizontalFloatingToolbar(
                    expanded = true, modifier = Modifier.padding(end = if (onVoice != null) GAP else 0.dp).height(68.dp).testTag("home-toolbar"),
                    colors = FloatingToolbarDefaults.standardFloatingToolbarColors(toolbarContainerColor = scheme.surfaceContainerHigh, toolbarContentColor = scheme.onSurface),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    BarItem(Lucide.NotebookPen, names[0], names[0], "open-meetings", each, label, onMeetings)
                    BarItem(Lucide.ListTodo, names[1], if (today == 0) stringResource(R.string.tasks_open) else pluralStringResource(R.plurals.tasks_open_today, today, today), "open-tasks", each, label, onTasks, today)
                    BarItem(Lucide.Plus, names[2], stringResource(R.string.new_note), "new-text", each, label, onNew)
                }
            }
            if (onVoice != null) {
                val source = remember { MutableInteractionSource() }; val pressed by source.collectIsPressedAsState()
                val squeeze by animateFloatAsState(if (pressed && !reduced) 0.9f else 1f, motion.fastSpatialSpec(), label = "orb-press")
                Box(
                    Modifier.size(ORB).graphicsLayer { scaleX = squeeze; scaleY = squeeze }.clip(CircleShape).testTag("new-voice")
                        .clickable(source, null, onClickLabel = stringResource(R.string.new_voice), role = Role.Button, onClick = onVoice).semantics { contentDescription = "Voice note" },
                ) { TalktoOrb({ 0f }, Modifier.fillMaxSize(), animate = false) }
            }
        }
    } }
}

/** An icon with its name under it: nobody has to guess what a button does. [count] is today's number, shown as a badge. */
@Composable
private fun BarItem(icon: ImageVector, name: String, spoken: String, tag: String, wide: Dp, label: TextStyle, onClick: () -> Unit, count: Int = 0) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.width(wide).height(56.dp).clip(CircleShape).testTag(tag).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = spoken },
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        BadgedBox({ if (count > 0) Badge(Modifier.clearAndSetSemantics { }, scheme.inverseSurface, scheme.inverseOnSurface) { Text(if (count > 99) "99+" else "$count") } }) { Icon(icon, null, Modifier.size(22.dp)) }
        Text(name, Modifier.padding(top = 4.dp).clearAndSetSemantics { }, style = label, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
    }
}
