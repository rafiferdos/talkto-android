package app.talkto.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.talkto.R
import app.talkto.model.Note
import app.talkto.model.NoteKind
import app.talkto.model.ToneColors
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.ListChecks
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mic

private class Kind(val icon: ImageVector, val name: Int, val count: Int, val tag: String, val pick: () -> Unit)

/** Before a word is typed: the ways to narrow down [notes], each with how many there are. Only what some note has is offered. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun SearchStart(notes: List<Note>, vm: HomeViewModel, topPad: Dp) {
    val scheme = MaterialTheme.colorScheme
    val tones = remember(notes) { notes.mapNotNull { it.tone }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second } }
    val colours = remember(notes) { notes.map { it.color }.filter { it != "Default" }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second } }
    val kinds = remember(notes) {
        listOf(
            Kind(Lucide.Mic, R.string.search_voice, notes.count { it.audioPath != null }, "find-voice", vm::toggleVoice),
            Kind(Lucide.ListChecks, R.string.search_lists, notes.count { it.kind == NoteKind.List }, "find-lists", vm::toggleLists),
            Kind(Lucide.Image, R.string.search_images, notes.count { it.images.isNotEmpty() }, "find-images", vm::toggleImages),
        ).filter { it.count > 0 }
    }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(top = topPad + 8.dp, bottom = 24.dp).testTag("search-start")) {
        Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            kinds.forEachIndexed { i, k ->
                SegmentedListItem(
                    onClick = k.pick, shapes = ListItemDefaults.segmentedShapes(i, kinds.size), modifier = Modifier.testTag(k.tag), colors = ListItemDefaults.segmentedColors(containerColor = groupColor()),
                    leadingContent = { Icon(k.icon, null, Modifier.size(22.dp)) }, trailingContent = { Text("${k.count}", style = MaterialTheme.typography.bodyMedium) },
                ) { Text(stringResource(k.name)) }
            }
        }
        @Composable fun group(title: Int, chips: @Composable () -> Unit) {
            Text(stringResource(title), Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) { chips() }
        }
        if (tones.isNotEmpty()) group(R.string.search_tones) {
            for ((t, n) in tones) AssistChip({ vm.setToneFilter(t) }, { Text("$t  $n") }, Modifier.testTag("find-tone-$t"), leadingIcon = { Box(Modifier.size(10.dp).background(ToneColors.rgb(t)?.let { Color(it.r, it.g, it.b) } ?: scheme.outline, CircleShape)) })
        }
        if (colours.isNotEmpty()) group(R.string.search_colours) {
            for ((c, n) in colours) AssistChip({ vm.setColourFilter(c) }, { Text("$c  $n") }, Modifier.testTag("find-colour-$c"), leadingIcon = { Swatch(c, Modifier.size(16.dp)) })
        }
    }
}
