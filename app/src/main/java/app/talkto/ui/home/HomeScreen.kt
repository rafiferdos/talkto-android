package app.talkto.ui.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.material3.Switch
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import app.talkto.design.SearchField
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.Rows4
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalFocusManager
import app.talkto.design.LocalReducedMotion
import app.talkto.design.Motion
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import app.talkto.design.DayHeader
import app.talkto.design.TalktoOrb
import app.talkto.design.glass
import app.talkto.design.glassSource
import app.talkto.design.rememberGlass
import app.talkto.design.ruleColor
import com.composables.icons.lucide.Archive
import com.composables.icons.lucide.ArchiveRestore
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Cpu
import com.composables.icons.lucide.EllipsisVertical
import com.composables.icons.lucide.History
import com.composables.icons.lucide.ListChecks
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Menu
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.NotebookText
import com.composables.icons.lucide.Palette
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Pin
import com.composables.icons.lucide.PinOff
import com.composables.icons.lucide.Replace
import com.composables.icons.lucide.Rows4
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Tag
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.Undo2
import com.composables.icons.lucide.X
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
    onTasks: (() -> Unit)? = null,
    onMeetings: (() -> Unit)? = null,
    searching: Boolean = false,
    onSearchClosed: () -> Unit = {},
) = HomeScreen(viewModel, onOpenNote, onNewNote, onEditLabels, onVoice, onModels, onSettings, onHistory, onWords, onTasks, onMeetings, searching, onSearchClosed)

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
    onTasks: (() -> Unit)? = null,
    onMeetings: (() -> Unit)? = null,
    /** Opened for its search (from the React Native Home): closing the search leaves the page. */
    searchOnly: Boolean = false,
    onSearchClosed: () -> Unit = {},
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
        gesturesEnabled = !state.selecting && !state.narrowed,
        drawerContent = {
            ModalDrawerSheet(Modifier.width(drawerWidth(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp)).testTag("drawer")) {
                DrawerContent(state, onSelect = { scope.launch { drawer.close() } }, vm = vm, onEditLabels = { scope.launch { drawer.close() }; onEditLabels() }, onModels = onModels?.let { m -> { scope.launch { drawer.close() }; m() } }, onSettings = onSettings?.let { m -> { scope.launch { drawer.close() }; m() } }, onHistory = onHistory?.let { m -> { scope.launch { drawer.close() }; m() } }, onWords = onWords?.let { m -> { scope.launch { drawer.close() }; m() } }, onNewList = { scope.launch { drawer.close() }; onNewNote(NoteKind.List, state.label) })
            }
        },
    ) {
        val glass = rememberGlass()
        val density = LocalDensity.current
        var headerPx by remember { mutableIntStateOf(0) }
        // The search: its words live here, not in the flow (fed back from there they come late and the cursor jumps).
        var open by rememberSaveable { mutableStateOf(searchOnly) }
        var text by rememberSaveable { mutableStateOf(state.search) }
        val searching = open || state.narrowed || text.isNotEmpty()
        val focus = LocalFocusManager.current
        fun endSearch() { open = false; text = ""; vm.endSearch(); focus.clearFocus(); if (searchOnly) onSearchClosed() }
        BackHandler(enabled = searching && !state.selecting) { endSearch() }
        BackHandler(enabled = drawer.targetValue == DrawerValue.Open) { scope.launch { drawer.close() } }   // the last one asked wins: the open menu goes first
        LaunchedEffect(Unit) { if (text != state.search) vm.setSearch(text) }   // Android closed the app in the middle of a search: the words are kept here, not there
        LaunchedEffect(state.chips) { if (state.chips.any) { open = true; focus.clearFocus() } }   // a filter was picked: the notes, not the keyboard
        val statusPx = WindowInsets.statusBars.getTop(density)
        val list = rememberLazyListState()
        // The toolbar folds away when you scroll down to read and comes back the moment you scroll up; never with TalkBack, which scrolls by itself.
        var folded by rememberSaveable { mutableStateOf(false) }
        // Another search, filter or section starts at its top; coming back from a note does not.
        val asked = "${state.section} ${state.label} ${state.search.trim()} ${state.chips}"
        var shown by rememberSaveable { mutableStateOf(asked) }
        LaunchedEffect(asked) { if (asked != shown) { shown = asked; folded = false; list.scrollToItem(0) } }
        // Day labels ("Today", "Yesterday") must follow midnight while the screen stays open.
        val today by androidx.compose.runtime.produceState(LocalDate.now()) { while (true) { delay(60_000); value = LocalDate.now() } }
        val pinned = stringResource(R.string.section_pinned)
        val feed = remember(state.pinned, state.others, pinned, today) { feedOf(state, today, { d -> dayLabel(context, d, today) }, pinned) }
        var dockPx by remember { mutableIntStateOf(0) }
        val showDock = state.section == Section.Notes && !state.selecting && !searching
        val touchTalk = remember { context.getSystemService(android.view.accessibility.AccessibilityManager::class.java) }
        val dockScroll = remember {
            object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                    if (available.y < -6f) { if (list.canScrollForward) folded = !touchTalk.isTouchExplorationEnabled } else if (available.y > 6f) folded = false
                    if (kotlin.math.abs(available.y) > 6f) focus.clearFocus()   // reading what was found: the keyboard goes
                    return androidx.compose.ui.geometry.Offset.Zero
                }
            }
        }
        Surface(Modifier.fillMaxSize().nestedScroll(dockScroll), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) { Box(Modifier.fillMaxSize()) {
            val topPad = with(density) { headerPx.toDp() }
            when {
                !state.loaded -> Unit
                searching && !state.narrowed -> SearchStart(remember(state.pinned, state.others) { state.pinned + state.others }, vm, topPad)
                state.isEmpty -> EmptyState(state, topPad)
                else -> TakeFeed(feed, list, state, vm, onOpenNote, Modifier.glassSource(glass), topPad, bottomPad = with(density) { dockPx.toDp() } + 24.dp)
            }
            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().glass(glass, strength = 0.98f).statusBarsPadding().onSizeChanged { headerPx = it.height + statusPx }) {
                Box(Modifier.fillMaxWidth().heightIn(min = 64.dp), Alignment.Center) {   // the two bars are equally high, so selecting does not move the list
                    if (state.selecting) SelectionBar(state, vm, onDeleteForever = { confirmDelete = true })
                    else HomeSearchBar(state, text, { text = it; vm.setSearch(it) }, searching, { open = true }, ::endSearch, { scope.launch { drawer.open() } })
                }
                if (!searching) SectionTitle(state)
                if (state.section == Section.Trash && !state.isEmpty && !searching) TrashBanner(onEmpty = { confirmEmptyTrash = true })
                AnimatedVisibility(state.narrowed, enter = fadeIn(Motion.fade()) + expandVertically(Motion.adaptive(LocalReducedMotion.current)), exit = fadeOut(Motion.exit()) + shrinkVertically(Motion.exit())) { FilterRow(state, vm) }
            }
            app.talkto.design.GlassEdge(Modifier.align(Alignment.TopCenter).offset { androidx.compose.ui.unit.IntOffset(0, headerPx) })
            if (showDock) {
                val tasks by vm.tasksToday.collectAsStateWithLifecycle()
                HomeBar(onVoice, { onNewNote(NoteKind.Text, state.label) }, { onTasks?.invoke() }, { onMeetings?.invoke() }, tasks, folded, Modifier.align(Alignment.BottomCenter).onSizeChanged { dockPx = it.height })
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).then(if (showDock) Modifier.padding(bottom = with(density) { dockPx.toDp() }) else Modifier.navigationBarsPadding().padding(bottom = 12.dp)))
        } }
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

/**
 * Material's search app bar: the menu and the search pill. Touching the pill turns the bar into the search: the menu steps aside, the pill takes its room and its magnifier
 * becomes the way back.
 */
@Composable
private fun HomeSearchBar(state: HomeUiState, text: String, onText: (String) -> Unit, searching: Boolean, onOpen: () -> Unit, onClose: () -> Unit, onMenu: () -> Unit) {
    val motion = MaterialTheme.motionScheme; val reduced = LocalReducedMotion.current
    val side by animateDpAsState(if (searching) 12.dp else 4.dp, if (reduced) snap() else motion.fastSpatialSpec(), label = "search-side")
    val found = state.pinned.size + state.others.size
    Row(Modifier.fillMaxWidth().padding(start = side.coerceAtLeast(0.dp), end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(
            !searching, enter = fadeIn(motion.fastEffectsSpec()) + if (reduced) fadeIn() else expandHorizontally(motion.fastSpatialSpec()),
            exit = fadeOut(motion.fastEffectsSpec()) + if (reduced) fadeOut() else shrinkHorizontally(motion.fastSpatialSpec()),
        ) { IconButton(onMenu) { Icon(Lucide.Menu, stringResource(R.string.open_drawer)) } }
        SearchField(
            text, onText,
            if (state.label != null) stringResource(R.string.search_hint_in, state.label) else stringResource(when (state.section) { Section.Notes -> R.string.search_hint; Section.Archive -> R.string.search_hint_archive; Section.Trash -> R.string.search_hint_trash }),
            stringResource(R.string.search_clear), "search", Modifier.weight(1f).padding(horizontal = 4.dp),
            found = if (state.narrowed) found to pluralStringResource(R.plurals.search_found, found, found) else null, onFocus = onOpen,
            leading = if (searching) ({ IconButton(onClose, Modifier.testTag("search-close")) { Icon(Lucide.ArrowLeft, stringResource(R.string.search_close)) } }) else null,
        )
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
        title = { Text(pluralStringResource(R.plurals.selected_count, n, n), style = MaterialTheme.typography.titleMedium, maxLines = 1, softWrap = false) },
        navigationIcon = { IconButton(vm::clearSelection) { Icon(Lucide.X, stringResource(R.string.action_clear_selection)) } },
        actions = {
            if (state.section == Section.Trash) {
                IconButton(vm::restoreSelected) { Icon(Lucide.Undo2, stringResource(R.string.action_restore)) }
                IconButton(onDeleteForever) { Icon(Lucide.Trash2, stringResource(R.string.action_delete_forever)) }
            } else {
                if (state.section == Section.Notes) IconButton(vm::pinSelected) {
                    Icon(if (allPinned) Lucide.PinOff else Lucide.Pin, stringResource(if (allPinned) R.string.action_unpin else R.string.action_pin))
                }
                Box {
                    IconButton({ colours = true }) { Icon(Lucide.Palette, stringResource(R.string.action_colour)) }
                    DropdownMenu(colours, { colours = false }) { ColourPicker(selected = null, onPick = { colours = false; vm.colourSelected(it) }) }
                }
                IconButton(vm::archiveSelected) {
                    val unarchive = state.section == Section.Archive
                    Icon(if (unarchive) Lucide.ArchiveRestore else Lucide.Archive, stringResource(if (unarchive) R.string.action_unarchive else R.string.action_archive))
                }
                IconButton(vm::trashSelected) { Icon(Lucide.Trash2, stringResource(R.string.action_trash)) }
                Box {
                    IconButton({ more = true }) { Icon(Lucide.EllipsisVertical, stringResource(R.string.action_more)) }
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
        expandedHeight = 64.dp,
        colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),   // the glass bar shows through
    )
}

// ---- drawer, chips, banners -------------------------------------------------------------------------------------

@Composable
private fun DrawerContent(state: HomeUiState, onSelect: () -> Unit, vm: HomeViewModel, onEditLabels: () -> Unit, onModels: (() -> Unit)?, onSettings: (() -> Unit)?, onHistory: (() -> Unit)?, onWords: (() -> Unit)?, onNewList: () -> Unit) {
    Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
        Row(Modifier.padding(start = 10.dp, top = 28.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(44.dp)) { TalktoOrb({ 0f }, Modifier.fillMaxSize(), animate = false) }
            Text("talkto", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
        }
        DrawerCaption(stringResource(R.string.drawer_caption_notes))
        DrawerItem(Lucide.NotebookText, stringResource(R.string.drawer_notes), state.section == Section.Notes && state.label == null, "drawer-notes") { vm.openSection(Section.Notes); onSelect() }
        state.labels.forEach { name -> DrawerItem(Lucide.Tag, name, state.section == Section.Notes && state.label == name, "drawer-label-$name") { vm.openLabel(name); onSelect() } }
        DrawerItem(Lucide.Pencil, stringResource(R.string.drawer_edit_labels), false, "drawer-edit-labels", onClick = onEditLabels)
        DrawerItem(Lucide.ListChecks, stringResource(R.string.new_checklist), false, "new-list", onClick = onNewList)
        DrawerItem(Lucide.Rows4, stringResource(R.string.view_as_list), false, "home-view", on = state.listView, onClick = vm::toggleListView)
        DrawerCaption(stringResource(R.string.drawer_caption_voice))
        if (onHistory != null) DrawerItem(Lucide.History, stringResource(R.string.drawer_history), false, "drawer-history", onClick = onHistory)
        if (onWords != null) DrawerItem(Lucide.Replace, stringResource(R.string.drawer_words), false, "drawer-words", onClick = onWords)
        if (onModels != null) DrawerItem(Lucide.Cpu, stringResource(R.string.drawer_models), false, "drawer-models", onClick = onModels)
        DrawerCaption(stringResource(R.string.drawer_caption_keep))
        DrawerItem(Lucide.Archive, stringResource(R.string.drawer_archive), state.section == Section.Archive, "drawer-archive") { vm.openSection(Section.Archive); onSelect() }
        DrawerItem(Lucide.Trash2, stringResource(R.string.drawer_trash), state.section == Section.Trash, "drawer-trash") { vm.openSection(Section.Trash); onSelect() }
        Spacer(Modifier.weight(1f, fill = false).height(18.dp))
        HorizontalDivider(color = ruleColor(), modifier = Modifier.padding(vertical = 8.dp))
        if (onSettings != null) DrawerItem(Lucide.Settings, stringResource(R.string.drawer_settings), false, "drawer-settings", onClick = onSettings)
        Spacer(Modifier.height(20.dp))
    }
}

/** The drawer leaves a good part of the notes in sight: 288 dp, and never more than three quarters of the screen. */
private fun drawerWidth(screenDp: Int) = minOf(288f, screenDp * 0.75f).dp

@Composable
private fun DrawerCaption(text: String) {
    Text(text, Modifier.padding(start = 12.dp, top = 18.dp, bottom = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A drawer row: the active one has a tinted pill and an accent bar that grows in; press feedback is a slight squeeze. With [on] it is a switch. */
@Composable
private fun DrawerItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, tag: String, on: Boolean? = null, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val fill by androidx.compose.animation.animateColorAsState(if (selected) scheme.primary.copy(alpha = 0.14f) else Color.Transparent, androidx.compose.animation.core.tween(200), label = "drawer-fill")
    val bar by androidx.compose.animation.core.animateDpAsState(if (selected) 4.dp else 0.dp, androidx.compose.animation.core.spring(0.7f, 600f), label = "drawer-bar")
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val squeeze by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.97f else 1f, androidx.compose.animation.core.spring(0.8f, 800f), label = "drawer-press")
    Row(
        Modifier.fillMaxWidth().padding(vertical = 1.dp).graphicsLayer { scaleX = squeeze; scaleY = squeeze }.clip(RoundedCornerShape(16.dp)).background(fill)
            .then(if (on == null) Modifier.clickable(source, null, onClick = onClick) else Modifier.toggleable(on, source, null, role = Role.Switch) { onClick() }).padding(end = 16.dp).heightIn(min = 52.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(bar).height(24.dp).clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)).background(scheme.primary))
        Icon(icon, null, Modifier.padding(start = 12.dp - bar.coerceAtMost(4.dp) + 4.dp).size(22.dp), tint = if (selected) scheme.primary else scheme.onSurfaceVariant)
        Text(label, Modifier.weight(1f).padding(start = 16.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) scheme.onSurface else scheme.onSurface.copy(alpha = 0.86f))
        if (on != null) Switch(on, null)
    }
}

@Composable
private fun SectionTitle(state: HomeUiState) {
    val title = when {
        state.label != null -> state.label
        state.section == Section.Archive -> stringResource(R.string.drawer_archive)
        state.section == Section.Trash -> stringResource(R.string.drawer_trash)
        else -> null
    } ?: return
    Text(title, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
}

@Composable
private fun FilterRow(state: HomeUiState, vm: HomeViewModel) {
    var colours by remember { mutableStateOf(false) }
    LazyRow(Modifier.testTag("filter-row"), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { KindChip(state.chips.lists, vm::toggleLists, R.string.filter_lists, "chip-lists") }
        item { KindChip(state.chips.images, vm::toggleImages, R.string.filter_images, "chip-images") }
        item { KindChip(state.chips.voice, vm::toggleVoice, R.string.filter_voice, "chip-voice") }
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

/** A filter that is on or off; on, it wears a check. */
@Composable
private fun KindChip(on: Boolean, onClick: () -> Unit, name: Int, tag: String) =
    FilterChip(on, onClick, { Text(stringResource(name)) }, Modifier.testTag(tag), leadingIcon = if (on) ({ Icon(Lucide.Check, null, Modifier.size(16.dp)) }) else null)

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
                if (name == selected) Icon(Lucide.Check, null, Modifier.size(18.dp))
            }
        }
    }
}

// ---- the feed ---------------------------------------------------------------------------------------------------

private sealed interface FeedItem {
    data class Head(val key: String, val text: String, val count: Int) : FeedItem
    /** [at] is its place among the notes under the same head. */
    data class Row(val note: app.talkto.model.Note, val at: Int, val head: Int) : FeedItem
}

/** Pinned takes first, then the rest grouped by the day they were last written; neighbours only, so a manual order is never reshuffled. */
private fun feedOf(state: HomeUiState, today: LocalDate, label: (LocalDate) -> String, pinnedLabel: String): List<FeedItem> {
    val out = ArrayList<FeedItem>()
    if (state.pinned.isNotEmpty()) {
        out += FeedItem.Head("h-pinned", pinnedLabel, state.pinned.size)
        state.pinned.forEachIndexed { i, n -> out += FeedItem.Row(n, i, 0) }
    }
    var day: LocalDate? = null
    var at = -1
    for (n in state.others) {
        val d = n.updatedAt.atZone(ZoneId.systemDefault()).toLocalDate()
        if (d != day) { day = d; out += FeedItem.Head("h-$d-${out.size}", label(d), 0); at = out.lastIndex }
        (out[at] as FeedItem.Head).let { out += FeedItem.Row(n, it.count, at); out[at] = it.copy(count = it.count + 1) }
    }
    return out
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TakeFeed(items: List<FeedItem>, list: androidx.compose.foundation.lazy.LazyListState, state: HomeUiState, vm: HomeViewModel, onOpenNote: (Long) -> Unit, modifier: Modifier, topPad: androidx.compose.ui.unit.Dp, bottomPad: androidx.compose.ui.unit.Dp) {
    LazyColumn(modifier.fillMaxSize().testTag("notes-grid"), list, contentPadding = PaddingValues(top = topPad, bottom = bottomPad)) {
        items.forEach { item ->
            when (item) {
                is FeedItem.Head -> stickyHeader(key = item.key) {
                    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f))) { DayHeader(item.text, item.count) }
                }
                is FeedItem.Row -> item(key = item.note.id) {
                    NoteCard(
                        note = item.note, selected = item.note.id in state.selected, compact = state.listView,
                        onClick = { if (state.selecting) vm.toggleSelect(item.note.id) else onOpenNote(item.note.id) },
                        onLongClick = { vm.toggleSelect(item.note.id) },
                        modifier = Modifier.animateItem().testTag("note-${item.note.id}"),
                        at = item.at, of = (items[item.head] as FeedItem.Head).count, query = state.search,
                    )
                }
            }
        }
    }
}

private val DayFormat = DateTimeFormatter.ofPattern("EEEE, d MMM")
private val DayFormatYear = DateTimeFormatter.ofPattern("d MMM yyyy")

internal fun dayLabel(context: Context, d: LocalDate, today: LocalDate): String = when {
    d == today -> context.getString(R.string.day_today)
    d == today.minusDays(1) -> context.getString(R.string.day_yesterday)
    d.year == today.year -> DayFormat.format(d)
    else -> DayFormatYear.format(d)
}

@Composable
private fun EmptyState(state: HomeUiState, topPad: androidx.compose.ui.unit.Dp) {
    val (title, hint) = when {
        state.narrowed -> stringResource(R.string.empty_search) to stringResource(R.string.empty_search_hint)
        state.label != null -> stringResource(R.string.empty_label, state.label) to null
        state.section == Section.Archive -> stringResource(R.string.empty_archive) to null
        state.section == Section.Trash -> stringResource(R.string.empty_trash) to stringResource(R.string.empty_trash_hint)
        else -> stringResource(R.string.empty_notes) to stringResource(R.string.empty_notes_hint)
    }
    Column(Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, top = topPad), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(
            when { state.narrowed -> Lucide.Search; state.section == Section.Archive -> Lucide.Archive; state.section == Section.Trash -> Lucide.Trash2; else -> Lucide.Mic },
            null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        if (hint != null) Text(hint, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
