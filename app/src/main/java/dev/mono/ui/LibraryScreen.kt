package dev.mono.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mono.R
import dev.mono.core.Grouping
import dev.mono.core.Page
import dev.mono.core.Playlist
import dev.mono.core.Sort
import dev.mono.core.SortOrder
import dev.mono.core.landmark
import dev.mono.data.ScanState
import dev.mono.data.Settings
import dev.mono.playback.PlayerClient

private sealed interface Dialog {
    class AddTo(val ids: List<Long>) : Dialog

    class Rename(val id: Long, val name: String) : Dialog

    class DeletePlaylist(val id: Long, val name: String) : Dialog

    data object DeleteFiles : Dialog
}

@Composable
fun LibraryScreen(
    model: LibraryViewModel,
    now: NowPlaying,
    player: PlayerClient,
    settings: Settings,
    snackbar: SnackbarHostState,
    onOpenPlayer: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val page by model.page.collectAsStateWithLifecycle()
    val picking by model.picking.collectAsStateWithLifecycle()
    val search by model.search.collectAsStateWithLifecycle()
    val scan by model.scan.collectAsStateWithLifecycle()
    val roots by model.roots.collectAsStateWithLifecycle(emptyList())
    val hasSongs by model.hasSongs.collectAsStateWithLifecycle()
    val playlists by model.playlists.collectAsStateWithLifecycle()
    val canGoBack by model.canGoBack.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    val chooseFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let(model::addFolder)
        }
    BackHandler(canGoBack) { model.back() }

    val current = page
    // A group that disappeared, such as a deleted playlist, sends the listener back to the list.
    LaunchedEffect(current) {
        if (current != null && current.query.opened != null && current.opened == null) model.back()
    }
    fun scanOrChoose() = if (roots.isEmpty()) chooseFolder.launch(null) else model.scanFolders()

    Column(Modifier.fillMaxSize()) {
        if (picking.active) SelectionBar(model, current, picking) { dialog = it }
        if (search.active) SearchBar(model, search)
        else if (current != null)
            BrowseBar(
                model = model,
                page = current,
                picking = picking.active,
                scanning = scan is ScanState.Running,
                onRename = { id, name -> dialog = Dialog.Rename(id, name) },
                onDelete = { id, name -> dialog = Dialog.DeletePlaylist(id, name) },
                onScan = ::scanOrChoose,
                onSettings = onOpenSettings,
            )
        (scan as? ScanState.Running)?.let { ScanProgress(it.found, model::cancelScan) }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                current == null || hasSongs == null -> Unit
                hasSongs == false && !search.active ->
                    Welcome(
                        hasRoots = roots.isNotEmpty(),
                        scanning = scan is ScanState.Running,
                        onChoose = { chooseFolder.launch(null) },
                        onScan = model::scanFolders,
                    )
                else -> LibraryList(model, current, picking, settings, now)
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        if (picking.active) SelectionActions(model, picking.selection.size)
        now.song?.let { MiniPlayer(now, it, player, onOpenPlayer) }
    }

    when (val shown = dialog) {
        is Dialog.AddTo ->
            AddToPlaylist(
                shown.ids,
                playlists.orEmpty(),
                nameTaken = { model.nameTaken(it, null) },
                onCreate = {
                    model.createPlaylist(it, shown.ids)
                    dialog = null
                },
                onAdd = {
                    model.addToPlaylist(it, shown.ids)
                    dialog = null
                },
                onDismiss = { dialog = null },
            )
        is Dialog.Rename ->
            NameDialog(
                shown.name,
                { model.nameTaken(it, shown.id) },
                {
                    model.renamePlaylist(shown.id, it)
                    dialog = null
                },
                { dialog = null },
            )
        is Dialog.DeletePlaylist ->
            ConfirmDialog(
                stringResource(R.string.delete_playlist_confirm, shown.name),
                stringResource(R.string.delete),
                {
                    model.deletePlaylist(shown.id)
                    dialog = null
                },
                { dialog = null },
            )
        Dialog.DeleteFiles -> {
            val count = picking.selection.size
            ConfirmDialog(
                plural(R.plurals.delete_confirm, count, count),
                stringResource(R.string.delete),
                {
                    model.deleteSelected()
                    dialog = null
                },
                { dialog = null },
            )
        }
        null -> Unit
    }
}

@Composable
private fun BrowseBar(
    model: LibraryViewModel,
    page: Page,
    picking: Boolean,
    scanning: Boolean,
    onRename: (Long, String) -> Unit,
    onDelete: (Long, String) -> Unit,
    onScan: () -> Unit,
    onSettings: () -> Unit,
) {
    val scope = page.query.scope
    val opened = page.query.opened
    val playlist =
        if (page.query.grouping == Grouping.Playlist && opened != null) page.opened else null
    val sortButton: @Composable (Modifier) -> Unit = { modifier ->
        SortButton(page.order, scope.sorts, modifier) { model.setSort(scope, it) }
    }
    Row(
        // A text button brings part of the margin with it.
        Modifier.fillMaxWidth()
            .padding(start = if (opened != null) ICON_EDGE else 8.dp, end = ICON_EDGE),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (opened != null) {
            IconAction(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) {
                model.back()
            }
            BidiText(
                page.opened?.name?.ifBlank { stringResource(R.string.unknown) }.orEmpty(),
                Modifier.weight(1f),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
            )
            sortButton(Modifier.widthIn(max = 160.dp))
        } else {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                ValueButton(
                    description = stringResource(R.string.group_by),
                    value = stringResource(page.query.grouping.label()),
                    options = Grouping.entries,
                    selected = page.query.grouping,
                    optionLabel = { stringResource(it.label()) },
                ) {
                    model.setGrouping(it)
                }
                sortButton(Modifier.padding(start = 8.dp).weight(1f, fill = false))
            }
        }
        IconAction(Icons.Rounded.Search, stringResource(R.string.search)) { model.openSearch() }
        if (!picking) {
            IconAction(
                Icons.Rounded.Shuffle,
                stringResource(R.string.shuffle_collection),
                enabled = page.songs.isNotEmpty(),
            ) {
                model.shuffle(page)
            }
            val select = stringResource(R.string.select)
            val rescan = stringResource(R.string.rescan)
            val settings = stringResource(R.string.settings)
            val rename = stringResource(R.string.rename_playlist)
            val deleteList = stringResource(R.string.delete_playlist)
            OverflowMenu(
                buildList {
                    add(MenuEntry(select) { model.startPicking() })
                    if (!scanning) add(MenuEntry(rescan, onClick = onScan))
                    add(MenuEntry(settings, onClick = onSettings))
                    if (playlist != null) {
                        add(MenuEntry(rename) { onRename(playlist.key.toLong(), playlist.name) })
                        add(
                            MenuEntry(deleteList, destructive = true) {
                                onDelete(playlist.key.toLong(), playlist.name)
                            }
                        )
                    }
                }
            )
        }
    }
}

private sealed interface SortChoice {
    data class By(val sort: Sort) : SortChoice

    data object Reverse : SortChoice
}

@Composable
private fun SortButton(
    order: SortOrder,
    sorts: List<Sort>,
    modifier: Modifier,
    onPick: (SortOrder) -> Unit,
) {
    val arrow = if (order.descending) "↓" else "↑"
    ValueButton(
        description = stringResource(R.string.sort_by),
        value = "${stringResource(order.sort.label())} $arrow",
        options = sorts.map { SortChoice.By(it) } + SortChoice.Reverse,
        selected = SortChoice.By(order.sort),
        optionLabel = {
            when (it) {
                is SortChoice.By -> stringResource(it.sort.label())
                SortChoice.Reverse ->
                    stringResource(
                        if (order.descending) R.string.sort_ascending else R.string.sort_descending
                    )
            }
        },
        modifier = modifier,
    ) {
        onPick(
            when (it) {
                is SortChoice.By -> SortOrder.of(it.sort)
                SortChoice.Reverse -> order.copy(descending = !order.descending)
            }
        )
    }
}

@Composable
private fun SearchBar(model: LibraryViewModel, search: Search) {
    // The field owns its text: a round trip through the view model could drop fast keystrokes.
    var term by remember { mutableStateOf(search.term) }
    val focus = remember { FocusRequester() }
    // Coming back from the player to a search in progress should not raise the keyboard again.
    LaunchedEffect(Unit) { if (term.isEmpty()) focus.requestFocus() }
    Row(
        Modifier.fillMaxWidth().padding(start = ICON_EDGE, end = KEYLINE),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(Icons.Rounded.Close, stringResource(R.string.close_search)) { model.back() }
        TextField(
            term,
            {
                term = it
                model.setTerm(it)
            },
            Modifier.weight(1f).focusRequester(focus),
            placeholder = { Text(stringResource(R.string.search_music)) },
            singleLine = true,
        )
    }
    Row(
        Modifier.fillMaxWidth()
            .toggleable(search.global, role = Role.Checkbox, onValueChange = model::setGlobal)
            .heightIn(min = 48.dp)
            .padding(horizontal = KEYLINE),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(search.global, onCheckedChange = null)
        Text(stringResource(R.string.search_all_music))
    }
}

@Composable
private fun SelectionBar(
    model: LibraryViewModel,
    page: Page?,
    picking: Picking,
    show: (Dialog) -> Unit,
) {
    val context = LocalContext.current
    val ids = picking.selection.ids.toList()
    val playlist = page?.query?.takeIf { it.grouping == Grouping.Playlist && !it.global }?.opened
    val reorderable = page?.takeIf { it.reorderable() }
    val selectAll = stringResource(R.string.select_all)
    val shareLabel = stringResource(R.string.share)
    val removeLabel = stringResource(R.string.remove_from_playlist)
    val up = stringResource(R.string.move_up)
    val down = stringResource(R.string.move_down)
    val clear = stringResource(R.string.clear_selection)
    val delete = stringResource(R.string.delete_files)
    Row(Modifier.padding(horizontal = ICON_EDGE), verticalAlignment = Alignment.CenterVertically) {
        IconAction(Icons.Rounded.Close, clear) { model.clearSelection() }
        Text(
            plural(R.plurals.selected_count, ids.size, ids.size),
            Modifier.weight(1f),
            fontWeight = FontWeight.Bold,
        )
        AddToPlaylistButton(enabled = ids.isNotEmpty()) { show(Dialog.AddTo(ids)) }
        OverflowMenu(
            buildList {
                add(MenuEntry(selectAll) { model.selectAll(page?.songs.orEmpty()) })
                if (ids.isNotEmpty()) {
                    add(MenuEntry(shareLabel) { share(context, model.selectedSongs()) })
                    if (playlist != null)
                        add(
                            MenuEntry(removeLabel) {
                                model.removeFromPlaylist(playlist, ids.toSet())
                            }
                        )
                    if (reorderable != null) {
                        add(MenuEntry(up) { model.movePlaylistItems(reorderable, ids.toSet(), -1) })
                        add(
                            MenuEntry(down) { model.movePlaylistItems(reorderable, ids.toSet(), 1) }
                        )
                    }
                    add(MenuEntry(delete, destructive = true) { show(Dialog.DeleteFiles) })
                }
            }
        )
    }
}

@Composable
private fun SelectionActions(model: LibraryViewModel, count: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton({ model.playSelection(false) }, enabled = count > 0) {
            Text(stringResource(R.string.play))
        }
        TextButton({ model.playSelection(true) }, enabled = count > 1) {
            Text(stringResource(R.string.shuffle))
        }
        TextButton(model::playSelectionNext, enabled = count > 0) {
            Text(stringResource(R.string.play_next))
        }
    }
}

@Composable
private fun ScanProgress(found: Int, onCancel: () -> Unit) {
    LinearProgressIndicator(Modifier.fillMaxWidth())
    Row(
        Modifier.fillMaxWidth().padding(start = KEYLINE, end = ICON_EDGE),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(plural(R.plurals.scanning, found, found), Modifier.weight(1f), fontSize = 13.sp)
        TextButton(onCancel) { Text(stringResource(R.string.cancel)) }
    }
}

@Composable
private fun Welcome(
    hasRoots: Boolean,
    scanning: Boolean,
    onChoose: () -> Unit,
    onScan: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(
                when {
                    scanning -> R.string.reading_folders
                    hasRoots -> R.string.no_songs_found
                    else -> R.string.welcome_title
                }
            ),
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            textAlign = TextAlign.Center,
        )
        if (scanning) return
        Text(
            stringResource(if (hasRoots) R.string.no_songs_body else R.string.welcome_body),
            Modifier.padding(top = 12.dp, bottom = 20.dp),
            textAlign = TextAlign.Center,
        )
        if (hasRoots) {
            Button(onScan) { Text(stringResource(R.string.scan)) }
            TextButton(onChoose) { Text(stringResource(R.string.choose_another_folder)) }
        } else Button(onChoose) { Text(stringResource(R.string.choose_folders)) }
    }
}

private const val SONG = "s:"

private fun songOf(key: Any) =
    (key as? String)?.takeIf { it.startsWith(SONG) }?.removePrefix(SONG)?.toLongOrNull()

@Composable
private fun BoxScope.LibraryList(
    model: LibraryViewModel,
    page: Page,
    picking: Picking,
    settings: Settings,
    now: NowPlaying,
) {
    val empty = if (page.grouped) page.groups.isEmpty() else page.songs.isEmpty()
    if (empty) {
        val message =
            when {
                page.query.term.isNotEmpty() || page.query.global -> R.string.no_matches
                page.query.grouping == Grouping.Playlist && page.query.opened == null ->
                    R.string.no_playlists
                page.query.opened != null -> R.string.empty_group
                else -> R.string.songs_all_short
            }
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(stringResource(message), textAlign = TextAlign.Center)
        }
        return
    }
    val height = settings.density.rowDp
    key(page.listKey()) {
        val start = remember { model.spot(page) }
        val list = rememberLazyListState(start.index, start.offset)
        val latest by rememberUpdatedState(page)
        fun leave() =
            model.leave(latest, Spot(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset))
        DisposableEffect(Unit) { onDispose { leave() } }
        // The system may end a stopped app without another word.
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { leave() }
        var term by remember { mutableStateOf(page.query.term) }
        LaunchedEffect(page.query.term) {
            if (term != page.query.term) list.scrollToItem(0)
            term = page.query.term
        }
        val reorder =
            rememberReorder(list, { songOf(it.key) }) { held, anchor ->
                model.dropPlaylistItem(latest, held, anchor)
            }
        val movable = picking.active && page.reorderable()
        LazyColumn(Modifier.fillMaxSize(), state = list) {
            if (page.grouped)
                items(page.groups, key = { "g:${it.key}" }) { group ->
                    GroupRow(
                        group,
                        height,
                        picking.active,
                        picking.selection.countIn(group.songs),
                        onOpen = { model.open(group.key) },
                        onToggle = { model.toggle(group.songs) },
                    )
                }
            else
                items(page.songs, key = { SONG + it.id }) { song ->
                    SongRow(
                        song,
                        height,
                        current = song.id == now.song?.id,
                        picking = picking.active,
                        selected = song.id in picking.selection,
                        onClick = {
                            if (picking.active) model.toggle(listOf(song))
                            else model.play(page, song)
                        },
                        onLongClick = { model.toggle(listOf(song)) },
                        modifier = if (movable) draggable(reorder, song.id) else Modifier,
                        handle = if (movable) ({ DragHandle(reorder, song.id) }) else null,
                    )
                }
        }
        HeldRow(reorder) { id ->
            page.songs.find { it.id == id }?.let { HeldSong(it, height, id in picking.selection) }
        }
        // Its handle would lie over the drag handles.
        if (!movable) FastScroller(list, Modifier.align(Alignment.TopEnd)) { latest.landmark(it) }
    }
}
