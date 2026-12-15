package app.talkto.ui.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.LocalIsDark
import app.talkto.design.NoteColorTokens
import app.talkto.model.NoteColors
import app.talkto.model.ToneColors
import androidx.compose.ui.graphics.Color
import app.talkto.model.NoteKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long an undo stays on offer (the desktop's six seconds). */
private const val UNDO_MS = 6_000L

@Composable
fun HomeRoute(
    onOpenNote: (Long) -> Unit,
    onNewNote: (kind: NoteKind, label: String?) -> Unit,
    onEditLabels: () -> Unit,
    onVoice: (() -> Unit)? = null,
    onModels: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    onHistory: (() -> Unit)? = null,
    onWords: (() -> Unit)? = null,
    viewModel: HomeViewModel = hiltViewModel(),
) = HomeScreen(viewModel, onOpenNote, onNewNote, onEditLabels, onVoice, onModels, onSettings, onHistory, onWords)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: HomeViewModel,
    onOpenNote: (Long) -> Unit,
    onNewNote: (kind: NoteKind, label: String?) -> Unit,
    onEditLabels: () -> Unit,
    onVoice: (() -> Unit)? = null,
    onModels: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    onHistory: (() -> Unit)? = null,
    onWords: (() -> Unit)? = null,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val drawer = rememberDrawerState(DrawerValue.Closed)
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmEmptyTrash by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(vm) {
        vm.effects.collect { e ->
            when (e) {
                is HomeEffect.CopyText -> context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("talkto note", e.text))
                is HomeEffect.Snack -> {
                    snackbar.currentSnackbarData?.dismiss()   // a new message replaces the pending undo
                    launch { showSnack(context, snackbar, e) }
                }
            }
        }
    }

    BackHandler(enabled = state.selecting) { vm.clearSelection() }
    BackHandler(enabled = !state.selecting && (state.section != Section.Notes || state.label != null)) { vm.openSection(Section.Notes) }

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !state.selecting,
        drawerContent = {
            ModalDrawerSheet {
                DrawerContent(state, onSelect = { scope.launch { drawer.close() } }, vm = vm, onEditLabels = { scope.launch { drawer.close() }; onEditLabels() }, onModels = onModels?.let { m -> { scope.launch { drawer.close() }; m() } }, onSettings = onSettings?.let { m -> { scope.launch { drawer.close() }; m() } }, onHistory = onHistory?.let { m -> { scope.launch { drawer.close() }; m() } }, onWords = onWords?.let { m -> { scope.launch { drawer.close() }; m() } })
            }
        },
    ) {
        Scaffold(
            topBar = {
                if (state.selecting) SelectionBar(state, vm, onDeleteForever = { confirmDelete = true })
                else HomeSearchBar(state, vm, onMenu = { scope.launch { drawer.open() } })
            },
            snackbarHost = { SnackbarHost(snackbar) },
            floatingActionButton = {
                if (state.section == Section.Notes && !state.selecting) NewNoteFab(onVoice) { kind -> onNewNote(kind, state.label) }
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                if (!state.selecting) {
                    SectionTitle(state)
                    FilterRow(state, vm)
                }
                if (state.section == Section.Trash && !state.isEmpty) TrashBanner(onEmpty = { confirmEmptyTrash = true })
                when {
                    !state.loaded -> Unit
                    state.isEmpty -> EmptyState(state)
                    else -> NotesGrid(state, vm, onOpenNote)
                }
            }
        }
    }

    if (confirmDelete) {
        val n = state.selected.size.coerceAtLeast(1)
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(pluralStringResource(R.plurals.delete_forever_title, n, n)) },
            text = { Text(pluralStringResource(R.plurals.delete_forever_text, n, n)) },
            confirmButton = { TextButton({ confirmDelete = false; vm.deleteSelectedForever() }) { Text(stringResource(R.string.action_delete_forever)) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
    if (confirmEmptyTrash) AlertDialog(
        onDismissRequest = { confirmEmptyTrash = false },
        title = { Text(stringResource(R.string.empty_trash_title)) },
        text = { Text(stringResource(R.string.empty_trash_text)) },
        confirmButton = { TextButton({ confirmEmptyTrash = false; vm.emptyTrash() }) { Text(stringResource(R.string.empty_trash_action)) } },
        dismissButton = { TextButton({ confirmEmptyTrash = false }) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

/** Shows a snackbar; with an undo it stays for [UNDO_MS] and offers the action. Returns when dismissed. */
private suspend fun showSnack(context: Context, host: SnackbarHostState, e: HomeEffect.Snack) {
    val r = context.resources
    val text = when (e.kind) {
        SnackKind.Archived -> r.getQuantityString(R.plurals.snack_archived, e.count, e.count)
        SnackKind.Unarchived -> r.getQuantityString(R.plurals.snack_unarchived, e.count, e.count)
        SnackKind.Trashed -> r.getQuantityString(R.plurals.snack_trashed, e.count, e.count)
        SnackKind.Restored -> r.getQuantityString(R.plurals.snack_restored, e.count, e.count)
        SnackKind.Deleted -> r.getQuantityString(R.plurals.snack_deleted, e.count, e.count)
        SnackKind.Copied -> r.getString(R.string.snack_copied)
        SnackKind.Duplicated -> r.getString(R.string.snack_duplicated)
        SnackKind.TrashEmptied -> r.getString(R.string.snack_trash_emptied)
    }
    kotlinx.coroutines.coroutineScope {
        val timer = launch { delay(UNDO_MS); host.currentSnackbarData?.dismiss() }
        val result = host.showSnackbar(text, actionLabel = e.undo?.let { r.getString(R.string.undo) }, duration = SnackbarDuration.Indefinite)
        timer.cancel()
        if (result == SnackbarResult.ActionPerformed) e.undo?.invoke()
    }
}

// ---- top bars ---------------------------------------------------------------------------------------------------

@Composable
private fun HomeSearchBar(state: HomeUiState, vm: HomeViewModel, onMenu: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onMenu) { Icon(Icons.Filled.Menu, stringResource(R.string.open_drawer)) }
            TextField(
                value = state.search, onValueChange = vm::setSearch, singleLine = true, modifier = Modifier.weight(1f).testTag("search"),
                placeholder = { Text(stringResource(R.string.search_hint)) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            )
            if (state.search.isNotEmpty()) IconButton({ vm.setSearch("") }) { Icon(Icons.Filled.Close, stringResource(R.string.search_clear)) }
            IconButton(vm::toggleListView) {
                Icon(
                    if (state.listView) Icons.Outlined.GridView else Icons.Outlined.ViewAgenda,
                    stringResource(if (state.listView) R.string.view_as_grid else R.string.view_as_list),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(state: HomeUiState, vm: HomeViewModel, onDeleteForever: () -> Unit) {
    val n = state.selected.size
    var colours by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val allPinned = (state.pinned + state.others).filter { it.id in state.selected }.let { sel -> sel.isNotEmpty() && sel.all { it.pinned } }
    TopAppBar(
        title = { Text(pluralStringResource(R.plurals.selected_count, n, n)) },
        navigationIcon = { IconButton(vm::clearSelection) { Icon(Icons.Filled.Close, stringResource(R.string.action_clear_selection)) } },
        actions = {
            if (state.section == Section.Trash) {
                IconButton(vm::restoreSelected) { Icon(Icons.Outlined.RestoreFromTrash, stringResource(R.string.action_restore)) }
                IconButton(onDeleteForever) { Icon(Icons.Outlined.DeleteForever, stringResource(R.string.action_delete_forever)) }
            } else {
                if (state.section == Section.Notes) IconButton(vm::pinSelected) {
                    Icon(if (allPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, stringResource(if (allPinned) R.string.action_unpin else R.string.action_pin))
                }
                Box {
                    IconButton({ colours = true }) { Icon(Icons.Outlined.Palette, stringResource(R.string.action_colour)) }
                    DropdownMenu(colours, { colours = false }) { ColourPicker(selected = null, onPick = { colours = false; vm.colourSelected(it) }) }
                }
                IconButton(vm::archiveSelected) {
                    val unarchive = state.section == Section.Archive
                    Icon(if (unarchive) Icons.Outlined.Unarchive else Icons.Outlined.Archive, stringResource(if (unarchive) R.string.action_unarchive else R.string.action_archive))
                }
                IconButton(vm::trashSelected) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_trash)) }
                Box {
                    IconButton({ more = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.action_more)) }
                    DropdownMenu(more, { more = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.action_select_all)) }, onClick = { more = false; vm.selectAll() })
                        if (n == 1) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.action_duplicate)) }, onClick = { more = false; vm.duplicateSelected() })
                            DropdownMenuItem(text = { Text(stringResource(R.string.action_copy_text)) }, onClick = { more = false; vm.copySelectedText() })
                        }
                    }
                }
            }
        },
    )
}

// ---- drawer, chips, banners -------------------------------------------------------------------------------------

@Composable
private fun DrawerContent(state: HomeUiState, onSelect: () -> Unit, vm: HomeViewModel, onEditLabels: () -> Unit, onModels: (() -> Unit)?, onSettings: (() -> Unit)?, onHistory: (() -> Unit)?, onWords: (() -> Unit)?) {
    Spacer(Modifier.height(24.dp))
    Text("talkto", Modifier.padding(horizontal = 28.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
    NavigationDrawerItem(
        label = { Text(stringResource(R.string.drawer_notes)) }, icon = { Icon(Icons.Outlined.Lightbulb, null) },
        selected = state.section == Section.Notes && state.label == null, onClick = { vm.openSection(Section.Notes); onSelect() },
        modifier = Modifier.padding(horizontal = 12.dp),
    )
    state.labels.forEach { name ->
        NavigationDrawerItem(
            label = { Text(name) }, icon = { Icon(Icons.AutoMirrored.Outlined.Label, null) },
            selected = state.section == Section.Notes && state.label == name, onClick = { vm.openLabel(name); onSelect() },
            modifier = Modifier.padding(horizontal = 12.dp).testTag("drawer-label-$name"),
        )
    }
    NavigationDrawerItem(
        label = { Text(stringResource(R.string.drawer_edit_labels)) }, icon = { Icon(Icons.Outlined.Edit, null) },
        selected = false, onClick = onEditLabels, modifier = Modifier.padding(horizontal = 12.dp),
    )
    NavigationDrawerItem(
        label = { Text(stringResource(R.string.drawer_archive)) }, icon = { Icon(Icons.Outlined.Archive, null) },
        selected = state.section == Section.Archive, onClick = { vm.openSection(Section.Archive); onSelect() }, modifier = Modifier.padding(horizontal = 12.dp),
    )
    NavigationDrawerItem(
        label = { Text(stringResource(R.string.drawer_trash)) }, icon = { Icon(Icons.Outlined.Delete, null) },
        selected = state.section == Section.Trash, onClick = { vm.openSection(Section.Trash); onSelect() }, modifier = Modifier.padding(horizontal = 12.dp),
    )
    if (onHistory != null) NavigationDrawerItem(
        label = { Text(stringResource(R.string.drawer_history)) }, icon = { Icon(Icons.Outlined.History, null) },
        selected = false, onClick = onHistory, modifier = Modifier.padding(horizontal = 12.dp).testTag("drawer-history"),
    )
    if (onWords != null) NavigationDrawerItem(
        label = { Text(stringResource(R.string.drawer_words)) }, icon = { Icon(Icons.Outlined.FindReplace, null) },
        selected = false, onClick = onWords, modifier = Modifier.padding(horizontal = 12.dp).testTag("drawer-words"),
    )
    if (onModels != null) NavigationDrawerItem(
        label = { Text(stringResource(R.string.drawer_models)) }, icon = { Icon(Icons.Outlined.Memory, null) },
        selected = false, onClick = onModels, modifier = Modifier.padding(horizontal = 12.dp).testTag("drawer-models"),
    )
    if (onSettings != null) NavigationDrawerItem(
        label = { Text(stringResource(R.string.drawer_settings)) }, icon = { Icon(Icons.Outlined.Settings, null) },
        selected = false, onClick = onSettings, modifier = Modifier.padding(horizontal = 12.dp).testTag("drawer-settings"),
    )
}

@Composable
private fun SectionTitle(state: HomeUiState) {
    val title = when {
        state.label != null -> state.label
        state.section == Section.Archive -> stringResource(R.string.drawer_archive)
        state.section == Section.Trash -> stringResource(R.string.drawer_trash)
        else -> null
    } ?: return
    Text(title, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun FilterRow(state: HomeUiState, vm: HomeViewModel) {
    var colours by remember { mutableStateOf(false) }
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { FilterChip(state.chips.lists, vm::toggleLists, { Text(stringResource(R.string.filter_lists)) }, Modifier.testTag("chip-lists")) }
        item { FilterChip(state.chips.images, vm::toggleImages, { Text(stringResource(R.string.filter_images)) }, Modifier.testTag("chip-images")) }
        item { FilterChip(state.chips.voice, vm::toggleVoice, { Text(stringResource(R.string.filter_voice)) }, Modifier.testTag("chip-voice")) }
        item { ToneChip(state.chips.tone, vm::setToneFilter) }
        item {
            Box {
                FilterChip(
                    selected = state.chips.color != null, onClick = { colours = true }, label = { Text(stringResource(R.string.filter_colour)) },
                    modifier = Modifier.testTag("chip-colour"),
                    leadingIcon = state.chips.color?.let { c -> { Swatch(c, Modifier.size(14.dp)) } },
                )
                DropdownMenu(colours, { colours = false }) {
                    ColourPicker(selected = state.chips.color, onPick = { picked -> colours = false; vm.setColourFilter(if (picked == state.chips.color) null else picked) })
                }
            }
        }
    }
}

/** The tone chip: pick an emotion or delivery and only voice notes that sounded that way remain. */
@Composable
private fun ToneChip(selected: String?, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected != null, onClick = { open = true }, label = { Text(selected ?: stringResource(R.string.filter_tone)) },
            modifier = Modifier.testTag("chip-tone"),
            leadingIcon = selected?.let { t -> { Box(Modifier.size(10.dp).background(ToneColors.rgb(t)?.let { Color(it.r, it.g, it.b) } ?: MaterialTheme.colorScheme.outline, CircleShape)) } },
        )
        DropdownMenu(open, { open = false }) {
            TONE_CHOICES.forEach { t ->
                DropdownMenuItem(
                    text = { Text(t) },
                    leadingIcon = { Box(Modifier.size(10.dp).background(ToneColors.rgb(t)?.let { Color(it.r, it.g, it.b) } ?: MaterialTheme.colorScheme.outline, CircleShape)) },
                    onClick = { open = false; onPick(if (t == selected) null else t) },
                    modifier = Modifier.testTag("tone-$t"),
                )
            }
        }
    }
}

private val TONE_CHOICES = listOf("Angry", "Annoyed", "Excitement", "Happy", "Laughing", "Surprised", "Sad", "Fearful", "Disgusted", "Whispering", "Shouting", "Rushed", "Slow")

@Composable
private fun TrashBanner(onEmpty: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.trash_banner), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onEmpty) { Text(stringResource(R.string.empty_trash_action)) }
    }
}

/** A round colour swatch for a stored note colour, with a hairline so the white default shows. */
@Composable
internal fun Swatch(name: String, modifier: Modifier = Modifier) {
    Box(modifier.background(NoteColorTokens.of(name, LocalIsDark.current).fill, CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColourPicker(selected: String?, onPick: (String) -> Unit) {
    FlowRow(Modifier.padding(12.dp).width(224.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NoteColors.names.forEach { name ->
            Box(
                Modifier.size(40.dp).clickable { onPick(name) }.semantics { contentDescription = name }.testTag("colour-$name"),
                contentAlignment = Alignment.Center,
            ) {
                Swatch(name, Modifier.size(if (name == selected) 36.dp else 32.dp))
                if (name == selected) Icon(Icons.Filled.Check, null, Modifier.size(18.dp))
            }
        }
    }
}

// ---- the grid ---------------------------------------------------------------------------------------------------

@Composable
private fun NotesGrid(state: HomeUiState, vm: HomeViewModel, onOpenNote: (Long) -> Unit) {
    LazyVerticalStaggeredGrid(
        columns = if (state.listView) StaggeredGridCells.Fixed(1) else StaggeredGridCells.Adaptive(160.dp),
        modifier = Modifier.fillMaxSize().testTag("notes-grid"),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
        verticalItemSpacing = 12.dp, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.pinned.isNotEmpty()) {
            item(key = "h-pinned", span = StaggeredGridItemSpan.FullLine) { Header(stringResource(R.string.section_pinned)) }
            items(state.pinned, key = { it.id }) { Card(it, state, vm, onOpenNote) }
            item(key = "h-others", span = StaggeredGridItemSpan.FullLine) { Header(stringResource(R.string.section_others)) }
        }
        items(state.others, key = { it.id }) { Card(it, state, vm, onOpenNote) }
    }
}

@Composable
private fun Header(text: String) = Text(text, Modifier.padding(start = 4.dp, top = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridItemScope.Card(
    note: app.talkto.model.Note, state: HomeUiState, vm: HomeViewModel, onOpenNote: (Long) -> Unit,
) = NoteCard(
    note = note, selected = note.id in state.selected,
    onClick = { if (state.selecting) vm.toggleSelect(note.id) else onOpenNote(note.id) },
    onLongClick = { vm.toggleSelect(note.id) },
    modifier = Modifier.animateItem().testTag("note-${note.id}"),
)

@Composable
private fun EmptyState(state: HomeUiState) {
    val (title, hint) = when {
        state.narrowed -> stringResource(R.string.empty_search) to stringResource(R.string.empty_search_hint)
        state.label != null -> stringResource(R.string.empty_label, state.label) to null
        state.section == Section.Archive -> stringResource(R.string.empty_archive) to null
        state.section == Section.Trash -> stringResource(R.string.empty_trash) to stringResource(R.string.empty_trash_hint)
        else -> stringResource(R.string.empty_notes) to null
    }
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(
            when { state.narrowed -> Icons.Filled.Search; state.section == Section.Archive -> Icons.Outlined.Archive; state.section == Section.Trash -> Icons.Outlined.Delete; else -> Icons.Outlined.Lightbulb },
            null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (hint != null) Text(hint, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---- new note ---------------------------------------------------------------------------------------------------

@Composable
private fun NewNoteFab(onVoice: (() -> Unit)?, onNew: (NoteKind) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AnimatedVisibility(open, enter = fadeIn() + scaleIn(initialScale = 0.92f), exit = fadeOut() + scaleOut(targetScale = 0.92f)) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (onVoice != null) ExtendedFloatingActionButton(
                    onClick = { open = false; onVoice() }, icon = { Icon(Icons.Outlined.Mic, null) },
                    text = { Text(stringResource(R.string.new_voice)) }, modifier = Modifier.testTag("new-voice"),
                )
                ExtendedFloatingActionButton(
                    onClick = { open = false; onNew(NoteKind.List) }, icon = { Icon(Icons.Outlined.Checklist, null) },
                    text = { Text(stringResource(R.string.new_note_list)) }, modifier = Modifier.testTag("new-list"),
                )
                ExtendedFloatingActionButton(
                    onClick = { open = false; onNew(NoteKind.Text) }, icon = { Icon(Icons.AutoMirrored.Outlined.Notes, null) },
                    text = { Text(stringResource(R.string.new_note_text)) }, modifier = Modifier.testTag("new-text"),
                )
            }
        }
        FloatingActionButton(onClick = { open = !open }, modifier = Modifier.testTag("new-note")) {
            Icon(if (open) Icons.Filled.Close else Icons.Filled.Add, stringResource(if (open) R.string.close_menu else R.string.new_note))
        }
    }
}
