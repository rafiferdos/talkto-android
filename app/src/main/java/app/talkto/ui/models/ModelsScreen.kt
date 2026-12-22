package app.talkto.ui.models

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoMono
import app.talkto.design.TalktoScreen
import app.talkto.design.ruleColor
import app.talkto.model.Meter
import app.talkto.model.ModelCatalog
import app.talkto.model.ModelInfo
import app.talkto.model.ModelLanguage
import app.talkto.model.ModelSection
import com.composables.icons.lucide.Laptop
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.X

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(onBack: () -> Unit, vm: ModelsViewModel = hiltViewModel()) {
    val page by vm.page.collectAsStateWithLifecycle()
    val language by vm.language.collectAsStateWithLifecycle()
    val cleanupRows by vm.cleanupRows.collectAsStateWithLifecycle()
    val meetingRows by vm.meetingRows.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf<ModelInfo?>(null) }
    var details by remember { mutableStateOf<String?>(null) }
    TalktoScreen(stringResource(R.string.models_title), stringResource(R.string.navigate_back), onBack) { slot ->
        LazyColumn(slot.source.fillMaxSize().testTag("models-list"), contentPadding = PaddingValues(top = slot.topPad + 8.dp, bottom = 32.dp)) {
            item { Tabs(tab, vm) }
            if (tab == 0) {
                item { LanguageSwitch(language, vm) }
                item { SearchBox(vm) }
                item { InUse(page.inUse, page.switchTo, vm, page.auto) }
                item { MeasureRow(vm) }
                if (page.sections.isEmpty()) item { Text(stringResource(R.string.models_no_match), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                for ((section, rows) in page.sections) {
                    item(key = "head-${section.key}") { SectionHead(section, rows.size) }
                    items(rows, key = { "${section.key}-${it.info.id}" }) { r -> ModelCard(r, vm, onDetails = { details = r.info.id }) }
                }
            } else if (tab == 2) {
                item { Text(stringResource(R.string.meeting_models_intro), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(meetingRows, key = { "meeting-${it.job}" }) { r -> MeetingModelCard(r, { vm.download(r.packId) }, { vm.cancel(r.packId) }, { vm.remove(r.packId) }) }
            } else {
                item { Text(stringResource(R.string.cleanup_intro), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                item { Text(stringResource(R.string.cleanup_engine_note), Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                items(cleanupRows, key = { it.model.id }) { r -> CleanupCard(r, vm) }
            }
        }
    }
    details?.let { id ->
        val row = page.sections.flatMap { it.second }.firstOrNull { it.info.id == id }
        if (row == null) details = null
        else DetailsSheet(row, onDelete = { removing = row.info; details = null }, onDismiss = { details = null })
    }
    removing?.let { m ->
        AlertDialog(
            onDismissRequest = { removing = null }, title = { Text(stringResource(R.string.models_remove_q, m.name)) }, text = { Text(stringResource(R.string.models_remove_text)) },
            confirmButton = { TextButton({ vm.remove(m.id); removing = null }, Modifier.testTag("model-delete-confirm")) { Text(stringResource(R.string.models_remove, m.name)) } },
            dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
}

@Composable
private fun Tabs(tab: Int, vm: ModelsViewModel) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("models-kind")) {
        listOf(R.string.models_tab_speech, R.string.models_tab_cleanup, R.string.meetings_title).forEachIndexed { i, label ->
            SegmentedButton(tab == i, { vm.tab.value = i }, SegmentedButtonDefaults.itemShape(i, 3), modifier = Modifier.testTag("models-tab-$i")) { Text(stringResource(label), maxLines = 1) }
        }
    }
}

@Composable
private fun LanguageSwitch(selected: ModelLanguage, vm: ModelsViewModel) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ModelLanguage.entries.forEach { l ->
            FilterChip(selected == l, { vm.language.value = l }, { Text(l.label) }, Modifier.testTag("models-language-${l.key}"))
        }
    }
}

@Composable
private fun SearchBox(vm: ModelsViewModel) {
    // the field owns its text: fed back from the flow it lags a frame, and the cursor stays where it was
    var query by rememberSaveable { mutableStateOf(vm.query.value) }
    OutlinedTextField(
        query, { query = it; vm.query.value = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).testTag("models-search"),
        placeholder = { Text(stringResource(R.string.models_search)) }, singleLine = true,
        trailingIcon = { if (query.isNotEmpty()) IconButton({ query = ""; vm.query.value = "" }) { Icon(Lucide.X, stringResource(R.string.models_search_clear)) } },
    )
}

private val monoLabel = TextStyle(fontFamily = TalktoMono, fontSize = 11.sp, fontWeight = FontWeight.Medium)

/** The model that hears the next recording: a ruled block, not a card. */
@Composable
private fun InUse(row: ModelRow?, others: List<ModelRow>, vm: ModelsViewModel, auto: AutoBanner? = null) {
    val scheme = MaterialTheme.colorScheme
    HorizontalDivider(Modifier.padding(top = 12.dp), color = ruleColor())
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp).testTag("models-inuse"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.models_inuse_label), style = monoLabel, color = scheme.onSurfaceVariant)
        if (auto != null) {
            // Auto decides while it is on: say so, and offer the way back to the user's own pick
            val profile = stringResource(if (auto.profile == "speed") R.string.models_auto_speed else R.string.models_auto_quality)
            Column(Modifier.testTag("models-auto-banner"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (auto.choosing != null) stringResource(R.string.models_auto_choosing, profile, auto.choosing) else stringResource(R.string.models_auto_none, profile), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                TextButton({ vm.useOwnChoice() }, Modifier.testTag("models-auto-own")) { Text(stringResource(R.string.models_auto_own)) }
            }
        }
        if (row == null) {
            Text(stringResource(if (others.isEmpty()) R.string.models_inuse_none else R.string.models_inuse_unchosen), Modifier.testTag("models-inuse-none"), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        } else {
            Text(row.info.name, Modifier.testTag("models-inuse-name"), style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp), fontWeight = FontWeight.ExtraBold)
            Text(languagesOf(row.info), style = monoLabel, color = scheme.onSurfaceVariant)
            Meters(row, "inuse-")
            row.score?.let { Text(it, Modifier.testTag("inuse-score"), style = monoLabel, color = scheme.onSurface) }
            var menu by remember { mutableStateOf(false) }
            if (others.isNotEmpty()) Box {
                OutlinedButton({ menu = true }, Modifier.testTag("models-inuse-switch")) { Text(stringResource(R.string.models_switch)) }
                DropdownMenu(menu, { menu = false }) {
                    others.forEach { o -> DropdownMenuItem({ Text(o.info.name) }, { vm.use(o.info.id); menu = false }, Modifier.testTag("models-switch-${o.info.id}")) }
                }
            }
        }
    }
    HorizontalDivider(color = ruleColor())
}

private fun languagesOf(m: ModelInfo): String = buildList {
    if (m.english) add("English")
    if (m.bangla) add("বাংলা")
    val n = m.languageCount
    if (n != null && n > 2) add("$n languages")
}.joinToString(" · ")

@Composable
private fun SectionHead(section: ModelSection, count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(top = 18.dp).padding(horizontal = 20.dp, vertical = 8.dp).heightIn(min = 40.dp).testTag("models-section-${section.key}"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(when (section) { ModelSection.Best -> R.string.models_section_best; ModelSection.Tone -> R.string.models_section_tone; ModelSection.Tiny -> R.string.models_section_tiny; ModelSection.Small -> R.string.models_section_small; ModelSection.More -> R.string.models_section_more }), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text("$count", fontFamily = TalktoMono, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Three neutral bars: accuracy, speed, size. An unmeasured one keeps an empty track and says so. [prefix] separates the hero's tags from the card's. */
@Composable
private fun Meters(r: ModelRow, prefix: String = "") {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MeterBar(stringResource(R.string.meter_acc), r.accuracy, "${prefix}meter-acc-${r.info.id}")
        MeterBar(stringResource(R.string.meter_spd), r.speed, "${prefix}meter-spd-${r.info.id}")
        MeterBar(stringResource(R.string.meter_size), r.size, "${prefix}meter-size-${r.info.id}")
    }
}

@Composable
private fun MeterBar(label: String, meter: Meter, tag: String) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "$label ${meter.text}" }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.width(38.dp), style = monoLabel, color = scheme.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(scheme.surfaceContainerHighest)) {
                meter.fill?.let { Box(Modifier.fillMaxWidth(it).height(4.dp).background(scheme.onSurface)) }
            }
            Text(meter.text, Modifier.testTag(tag), style = monoLabel, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ModelCard(r: ModelRow, vm: ModelsViewModel, onDetails: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("model-card-${r.info.id}")) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.fillMaxWidth().clickable(onClick = onDetails).testTag("model-open-${r.info.id}"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.info.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), fontWeight = FontWeight.ExtraBold)
                    Text(stringResource(if (r.info.tones) R.string.models_tone_yes else R.string.models_tone_no), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
                Text(r.info.blurb, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Meters(r)
            if (!r.info.phoneTested && r.score == null) Row(Modifier.testTag("phone-status-${r.info.id}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Lucide.Laptop, null, Modifier.size(14.dp), tint = scheme.onSurfaceVariant)
                Text(stringResource(R.string.models_phone_untested), style = monoLabel, color = scheme.onSurfaceVariant)
            }
            r.score?.let { Text(it, Modifier.testTag("score-${r.info.id}"), style = monoLabel, color = scheme.onSurface) }
            if (r.installed) {
                val busy by vm.measuringId.collectAsStateWithLifecycle()
                TextButton({ vm.benchmark(r.info.id) }, Modifier.testTag("benchmark-${r.info.id}"), enabled = busy == null) {
                    Text(stringResource(if (busy == r.info.id) R.string.models_benchmarking else R.string.models_benchmark))
                }
            }
            when {
                !r.supported -> Text(stringResource(R.string.models_unavailable), color = scheme.onSurfaceVariant)
                r.progress != null -> DownloadBar(r, vm)
                r.installed -> if (r.inUse) Text(stringResource(R.string.models_in_use), Modifier.padding(top = 4.dp).testTag("model-inuse-${r.info.id}"), color = scheme.onSurface, fontWeight = FontWeight.SemiBold)
                    else Button({ vm.use(r.info.id) }, Modifier.testTag("use-${r.info.id}")) { Text(stringResource(R.string.models_use)) }
                else -> {
                    if (r.partial) Text(stringResource(R.string.models_paused), style = MaterialTheme.typography.bodySmall)
                    r.error?.let { Text(stringResource(R.string.models_failed, it), color = scheme.error, style = MaterialTheme.typography.bodySmall) }
                    val label = stringResource(R.string.models_download, sizeText(r.info.downloadMb))
                    // Only the model this phone would pick gets the filled button; the others are quieter.
                    if (r.info.id == vm.recommendedId) Button({ vm.download(r.info.id) }, Modifier.testTag("download-${r.info.id}")) { Text(label) }
                    else FilledTonalButton({ vm.download(r.info.id) }, Modifier.testTag("download-${r.info.id}")) { Text(label) }
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 20.dp), color = ruleColor())
    }
}

/** The download as a 3dp line under the row, the percentage in mono and a cancel X. */
@Composable
private fun DownloadBar(r: ModelRow, vm: ModelsViewModel) {
    val p = r.progress ?: return
    val shown by animateFloatAsState(p.coerceAtLeast(0f), tween(if (LocalReducedMotion.current) 0 else 250, easing = LinearEasing), label = "download")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val bar = Modifier.weight(1f).height(3.dp).testTag("download-progress-${r.info.id}")
        if (p >= 0) LinearProgressIndicator(progress = { shown }, bar, drawStopIndicator = {}) else LinearProgressIndicator(bar)
        Text(if (p >= 0) "%d %%".format((p * 100).toInt()) else "…", Modifier.testTag("download-percent-${r.info.id}"), style = monoLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton({ vm.cancel(r.info.id) }, Modifier.testTag("download-cancel-${r.info.id}")) { Icon(Lucide.X, stringResource(R.string.models_cancel)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DetailsSheet(r: ModelRow, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val m = r.info
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), modifier = Modifier.testTag("model-details-${m.id}")) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(m.name, style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp), fontWeight = FontWeight.ExtraBold)
            Text(m.blurb, style = MaterialTheme.typography.bodyMedium)
            DetailLine(R.string.models_d_licence, m.license, "details-licence")
            DetailLine(R.string.models_d_revision, r.revision ?: "—", "details-revision", mono = true)
            DetailLine(R.string.models_d_size, r.size.text, "details-size")
            DetailLine(R.string.models_d_languages, m.languages, "details-languages")
            DetailLine(R.string.models_d_tone, stringResource(if (m.tones) R.string.models_tone_yes else R.string.models_tone_no), "details-tone")
            DetailLine(R.string.models_d_english, m.wer?.let { "%.1f %% WER · %s".format(it, m.pcRtfx?.let { x -> "%.1fx real time (PC)".format(x) } ?: "speed not measured") } ?: if (m.english) "not measured" else "not for English", "details-english")
            DetailLine(R.string.models_d_bangla, if (m.bangla) m.bnCer?.let { "%.1f %% CER · %.1f %% WER".format(it, m.bnWer ?: Double.NaN) } ?: "not measured" else "not for Bangla", "details-bangla")
            if (!m.phoneTested) Text(stringResource(R.string.models_phone_untested), style = monoLabel, color = scheme.onSurfaceVariant)
            if (r.installed) OutlinedButton(onDelete, Modifier.testTag("model-delete-${m.id}")) { Text(stringResource(R.string.models_remove, m.name)) }
        }
    }
}

@Composable
private fun DetailLine(label: Int, value: String, tag: String, mono: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(label), Modifier.width(96.dp), style = monoLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f).testTag(tag), style = if (mono) monoLabel.copy(fontSize = 12.sp) else MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CleanupCard(r: CleanupRow, vm: ModelsViewModel) {
    val m = r.model
    Column(Modifier.fillMaxWidth().testTag("cleanup-model-${m.id}")) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                if (r.auto) Text(stringResource(R.string.cleanup_auto_pick), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(m.does, style = MaterialTheme.typography.bodyMedium)
            Text(m.license + " · " + sizeText(m.downloadMb) + " · " + stringResource(R.string.cleanup_needs, "%.1f GB".format(m.needMb / 1024.0)) + (m.moe?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                r.progress != null -> {
                    if (r.progress >= 0) LinearProgressIndicator(progress = { r.progress }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                    OutlinedButton({ vm.cancelCleanup(m) }) { Text(stringResource(R.string.models_cancel)) }
                }
                r.installed -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (r.chosen) Text(stringResource(R.string.cleanup_in_use), Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.primary)
                    else Button({ vm.useCleanup(m) }) { Text(stringResource(R.string.cleanup_use)) }
                    TextButton({ vm.removeCleanup(m) }) { Text(stringResource(R.string.models_remove, m.name)) }
                }
                else -> {
                    r.error?.let { Text(stringResource(R.string.models_failed, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Button({ vm.downloadCleanup(m) }, Modifier.testTag("download-cleanup-${m.id}")) { Text(stringResource(R.string.models_download, sizeText(m.downloadMb))) }
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 20.dp), color = ruleColor())
    }
}

/** A model of the Notetaker: first what it does, then its name and size. */
@Composable
private fun MeetingModelCard(r: MeetingModelRow, onDownload: () -> Unit, onCancel: () -> Unit, onRemove: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("meeting-model-${r.packId}")) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(r.job), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(r.name + " · " + sizeText(r.mb), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            if (r.tooBig) Text(stringResource(R.string.meeting_model_too_big), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            when {
                r.progress != null -> { if (r.progress >= 0) LinearProgressIndicator({ r.progress }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth()); OutlinedButton(onCancel) { Text(stringResource(R.string.models_cancel)) } }
                r.installed -> Row(verticalAlignment = Alignment.CenterVertically) { Text(stringResource(R.string.meeting_model_ready), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = scheme.primary); TextButton(onRemove) { Text(stringResource(R.string.models_remove, r.name)) } }
                else -> { r.error?.let { Text(stringResource(R.string.models_failed, it), color = scheme.error, style = MaterialTheme.typography.bodySmall) }; OutlinedButton(onDownload, Modifier.testTag("download-meeting-${r.packId}")) { Text(stringResource(R.string.models_download, sizeText(r.mb))) } }
            }
        }
        HorizontalDivider(Modifier.padding(start = 20.dp), color = ruleColor())
    }
}

@Composable
private fun MeasureRow(vm: ModelsViewModel) {
    val measuringId by vm.measuringId.collectAsStateWithLifecycle()
    val at by vm.measuringProgress.collectAsStateWithLifecycle()
    if (!vm.hasInstalled()) return
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton({ vm.measureAll() }, enabled = measuringId == null, modifier = Modifier.testTag("models-measure")) {
            Text(if (measuringId == null) stringResource(R.string.models_measure) else stringResource(R.string.models_measuring, remember(measuringId) { ModelCatalog.find(measuringId)?.name ?: "" }) + " (${at.first}/${at.second})")
        }
        Text(stringResource(R.string.models_measure_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun sizeText(mib: Int) = if (mib >= 1024) "%.2f GB".format(mib / 1024.0) else "$mib MB"
