package app.talkto.refine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.talkto.R
import app.talkto.model.RefineStyle
import app.talkto.model.RefineStyles
import com.composables.icons.lucide.EllipsisVertical
import com.composables.icons.lucide.GripVertical
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus

private val RowHeight = 56.dp

/**
 * The user's Refine presets as ruled rows: a handle to drag (long press) or the Move up and Move down actions, the emoji and name, and a menu
 * to edit or delete; "New style" opens an inline editor. A tap runs the style when [onRun] is set (the Refine sheet) and edits it otherwise (Settings).
 * Every change goes to [onChange], which stores it.
 */
@Composable
fun RefineStyleList(styles: List<RefineStyle>, onChange: (List<RefineStyle>) -> Unit, onRun: ((RefineStyle) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    var editing by remember { mutableStateOf<String?>(null) }   // a style id, or NEW
    val list by rememberUpdatedState(styles)
    val change by rememberUpdatedState(onChange)
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { RowHeight.toPx() }
    val up = stringResource(R.string.refine_style_move_up)
    val down = stringResource(R.string.refine_style_move_down)

    Column(modifier) {
        styles.forEachIndexed { index, s ->
            key(s.id) {
                HorizontalDivider(color = scheme.outlineVariant)
                if (editing == s.id) StyleEditor(s, { saved -> change(RefineStyles.upsert(list, saved)); editing = null }, { editing = null })
                else {
                    var menu by remember { mutableStateOf(false) }
                    Row(
                        Modifier.fillMaxWidth().height(RowHeight).zIndex(if (dragId == s.id) 1f else 0f).graphicsLayer { translationY = if (dragId == s.id) dragY else 0f }
                            .alpha(if (enabled) 1f else 0.38f)
                            .clickable(enabled = enabled, role = Role.Button) { if (onRun != null) onRun(s) else editing = s.id }
                            .semantics { customActions = listOf(
                                CustomAccessibilityAction(up) { val i = list.indexOfFirst { it.id == s.id }; change(RefineStyles.move(list, i, i - 1)); i > 0 },
                                CustomAccessibilityAction(down) { val i = list.indexOfFirst { it.id == s.id }; change(RefineStyles.move(list, i, i + 1)); i < list.size - 1 },
                            ) }
                            .testTag("refine-style-${s.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Lucide.GripVertical, stringResource(R.string.refine_style_drag),
                            Modifier.width(40.dp).height(RowHeight).padding(10.dp).pointerInput(s.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { dragId = s.id; dragY = 0f },
                                    onDrag = { c, delta ->
                                        c.consume(); dragY += delta.y
                                        // One step per row passed, so a quick flick over several rows lands in the right place.
                                        var i = list.indexOfFirst { it.id == s.id }
                                        var cur = list
                                        while (dragY > rowPx / 2 && i < cur.size - 1) { cur = RefineStyles.move(cur, i, i + 1); i++; dragY -= rowPx }
                                        while (dragY < -rowPx / 2 && i > 0) { cur = RefineStyles.move(cur, i, i - 1); i--; dragY += rowPx }
                                        if (cur !== list) change(cur)
                                    },
                                    onDragEnd = { dragId = null; dragY = 0f }, onDragCancel = { dragId = null; dragY = 0f },
                                )
                            }.testTag("refine-style-handle-${s.id}"),
                            tint = scheme.onSurfaceVariant,
                        )
                        Text(s.emoji, Modifier.width(36.dp), style = MaterialTheme.typography.titleLarge)
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.prompt, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box {
                            IconButton({ menu = true }, Modifier.size(48.dp).testTag("refine-style-menu-${s.id}")) { Icon(Lucide.EllipsisVertical, stringResource(R.string.refine_style_more), tint = scheme.onSurfaceVariant) }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text(stringResource(R.string.refine_style_edit)) }, { menu = false; editing = s.id }, Modifier.testTag("refine-style-edit-${s.id}"))
                                DropdownMenuItem({ Text(stringResource(R.string.refine_style_delete)) }, { menu = false; change(RefineStyles.delete(list, s.id)) }, Modifier.testTag("refine-style-delete-${s.id}"))
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = scheme.outlineVariant)
        if (editing == NEW) StyleEditor(null, { saved -> change(RefineStyles.upsert(list, saved)); editing = null }, { editing = null })
        else if (styles.size < RefineStyles.MAX) Row(
            Modifier.fillMaxWidth().height(RowHeight).alpha(if (enabled) 1f else 0.38f).clickable(enabled = enabled, role = Role.Button) { editing = NEW }.testTag("refine-style-add"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Lucide.Plus, null, Modifier.width(40.dp).padding(horizontal = 10.dp), tint = scheme.onSurfaceVariant)
            Text(stringResource(R.string.refine_style_add), style = MaterialTheme.typography.titleMedium)
        }
        HorizontalDivider(color = scheme.outlineVariant)
    }
}

private const val NEW = "new"

/** Name, emoji and instruction of one style. Save needs a name and an instruction. */
@Composable
private fun StyleEditor(initial: RefineStyle?, onSave: (RefineStyle) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var emoji by remember { mutableStateOf(initial?.emoji ?: RefineStyles.DEFAULT_EMOJI) }
    var prompt by remember { mutableStateOf(initial?.prompt.orEmpty()) }
    val made = RefineStyles.make(initial?.id ?: RefineStyles.newId(), name, emoji, prompt)
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(emoji, { emoji = it.take(8) }, Modifier.width(84.dp).testTag("refine-style-emoji"), singleLine = true, label = { Text(stringResource(R.string.refine_style_emoji)) })
            OutlinedTextField(name, { name = it.take(24) }, Modifier.weight(1f).testTag("refine-style-name"), singleLine = true, label = { Text(stringResource(R.string.refine_style_name)) })
        }
        OutlinedTextField(prompt, { prompt = it.take(600) }, Modifier.fillMaxWidth().testTag("refine-style-prompt"), minLines = 2, maxLines = 5, label = { Text(stringResource(R.string.refine_style_prompt)) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ made?.let(onSave) }, Modifier.testTag("refine-style-save"), enabled = made != null) { Text(stringResource(R.string.refine_style_save)) }
            TextButton(onCancel, Modifier.testTag("refine-style-cancel")) { Text(stringResource(R.string.refine_style_cancel)) }
        }
    }
}
