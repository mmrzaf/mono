package dev.mono.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.mono.Message
import dev.mono.Notice
import dev.mono.Notices
import dev.mono.R
import dev.mono.core.Grouping
import dev.mono.core.Page
import dev.mono.core.Playlist
import dev.mono.core.Query
import dev.mono.core.Queue
import dev.mono.core.Scope
import dev.mono.core.Selection
import dev.mono.core.Song
import dev.mono.core.SortOrder
import dev.mono.core.browse
import dev.mono.data.Accent
import dev.mono.data.DarkBackground
import dev.mono.data.Density
import dev.mono.data.Library
import dev.mono.data.Root
import dev.mono.data.Settings
import dev.mono.data.SettingsStore
import dev.mono.data.ThemeMode
import dev.mono.playback.PlayerClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class Search(val active: Boolean = false, val term: String = "", val global: Boolean = false)

/** Selection mode. [selection] outlives navigation, search and grouping changes until cleared. */
data class Picking(val active: Boolean = false, val selection: Selection = Selection())

/**
 * Browsing, search, selection and playlist edits. Browsing and selecting never touch playback; only
 * the explicit play commands do.
 */
class LibraryViewModel(
    private val library: Library,
    private val store: SettingsStore,
    private val player: PlayerClient,
    private val notices: Notices,
) : ViewModel() {
    val settings: StateFlow<Settings?> =
        store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val opened = MutableStateFlow<String?>(null)
    private val searching = MutableStateFlow(Search())
    private val picked = MutableStateFlow(Picking())
    private var anchorRestored = false
    private val scrolled = HashMap<String, Int>()

    val search: StateFlow<Search> = searching.asStateFlow()
    val picking: StateFlow<Picking> = picked.asStateFlow()
    val roots = library.roots
    val scan = library.scan

    val playlists: StateFlow<List<Playlist>> =
        library.playlists.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val index: StateFlow<Map<Long, Song>> =
        library.index.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Whether the library holds any song at all, before filters. `null` until it has been read. */
    val hasSongs: StateFlow<Boolean?> =
        library.songs
            .map { songs -> songs?.any { it.available } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val page: StateFlow<Page?> =
        combine(
                library.songs.filterNotNull(),
                library.playlists,
                settings.filterNotNull(),
                opened,
                searching,
            ) { songs, playlists, settings, opened, search ->
                val limit = settings.minimumSeconds * 1000L
                val visible = songs.filter { it.available && it.duration >= limit }
                val query =
                    Query(
                        settings.grouping,
                        opened,
                        if (search.active) search.term else "",
                        search.active && search.global,
                    )
                browse(visible, playlists, query, settings.sortFor(query.scope))
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Whether Back has something to undo in the library. */
    val canGoBack: StateFlow<Boolean> =
        combine(searching, opened, picked) { search, opened, picking ->
                search.active || opened != null || picking.active
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun back() {
        when {
            searching.value.active -> closeSearch()
            opened.value != null -> opened.value = null
            picked.value.active -> clearSelection()
        }
    }

    // Navigation

    fun setGrouping(grouping: Grouping) {
        opened.value = null
        closeSearch()
        viewModelScope.launch { store.setGrouping(grouping) }
    }

    fun open(key: String) {
        opened.value = key
    }

    fun setSort(scope: Scope, order: SortOrder) {
        viewModelScope.launch { store.setSort(scope, order) }
    }

    fun openSearch() {
        searching.value = Search(active = true)
    }

    fun setTerm(term: String) {
        searching.value = searching.value.copy(term = term)
    }

    fun setGlobal(global: Boolean) {
        searching.value = searching.value.copy(global = global)
    }

    fun closeSearch() {
        searching.value = Search()
    }

    // Scroll position: remembered per list for Back, and for the resting list across launches.

    fun scrollIndex(viewKey: String, page: Page): Int {
        scrolled[viewKey]?.let {
            return it
        }
        val anchor = settings.value?.anchor
        if (anchorRestored || anchor == null || !page.isResting()) return 0
        anchorRestored = true
        return page.itemKeys().indexOf(anchor).coerceAtLeast(0)
    }

    fun leave(viewKey: String, page: Page, index: Int) {
        scrolled[viewKey] = index
        anchorRestored = true
        if (page.isResting())
            viewModelScope.launch { store.setAnchor(page.itemKeys().getOrNull(index)) }
    }

    /** The list the library opens to: the saved grouping at its top level, not searching. */
    private fun Page.isResting() = query.opened == null && query.term.isEmpty() && !query.global

    // Selection

    fun startPicking() {
        picked.value = picked.value.copy(active = true)
    }

    fun toggle(songs: List<Song>) {
        val current = picked.value
        picked.value = Picking(true, current.selection.toggle(songs))
    }

    fun selectAll(songs: List<Song>) {
        val current = picked.value
        picked.value = Picking(true, current.selection.add(songs))
    }

    fun clearSelection() {
        picked.value = Picking()
    }

    fun selectedSongs(): List<Song> = picked.value.selection.ids.mapNotNull(index.value::get)

    // Playback. These are the only places browsing reaches the player.

    fun play(page: Page, song: Song) = player.play(page.songs.map { it.id }, song.id)

    fun shuffle(page: Page) = player.play(page.songs.map { it.id }, shuffle = true)

    fun playSelection(shuffle: Boolean) {
        val ids = selectedSongs().map { it.id }
        if (ids.isEmpty()) return
        player.play(ids, shuffle = shuffle)
        clearSelection()
    }

    fun playSelectionNext() {
        val ids = selectedSongs().map { it.id }
        if (ids.isEmpty()) return
        player.playNext(ids)
        clearSelection()
    }

    // Playlists

    fun nameTaken(name: String, except: Long?) =
        playlists.value.any {
            it.id.toLong() != except && it.name.equals(name.trim(), ignoreCase = true)
        }

    fun createPlaylist(name: String, ids: List<Long>) {
        viewModelScope.launch {
            library.createPlaylist(name, ids)
            notices.post(
                Message.plural(
                    R.plurals.playlist_saved,
                    ids.distinct().size,
                    ids.distinct().size,
                    name.trim(),
                )
            )
        }
        clearSelection()
    }

    fun renamePlaylist(id: Long, name: String) {
        viewModelScope.launch { library.renamePlaylist(id, name) }
    }

    fun deletePlaylist(id: Long) {
        opened.value = null
        viewModelScope.launch { library.deletePlaylist(id) }
    }

    fun addToPlaylist(playlist: Playlist, ids: List<Long>) {
        viewModelScope.launch {
            library.editPlaylist(playlist.id.toLong()) { it + ids }
            notices.post(
                Message.plural(R.plurals.playlist_added, ids.size, ids.size, playlist.name)
            )
        }
        clearSelection()
    }

    fun removeFromPlaylist(playlistId: String, ids: Set<Long>) {
        val id = playlistId.toLong()
        viewModelScope.launch {
            val before = library.editPlaylist(id) { songs -> songs.filterNot { it in ids } }
            notices.post(
                Notice(
                    Message.plural(R.plurals.playlist_removed, ids.size, ids.size),
                    Message.of(R.string.undo),
                ) {
                    viewModelScope.launch { library.editPlaylist(id) { before } }
                }
            )
        }
        clearSelection()
    }

    fun movePlaylistItems(playlistId: String, ids: Set<Long>, delta: Int) {
        viewModelScope.launch {
            library.editPlaylist(playlistId.toLong()) { Queue.move(it, ids, delta) }
        }
    }

    // Files and folders

    fun deleteSelected() {
        val songs = selectedSongs()
        clearSelection()
        viewModelScope.launch {
            val outcome = library.deleteFiles(songs)
            if (outcome.removed.isNotEmpty()) player.remove(outcome.removed.toSet())
            notices.post(
                when {
                    outcome.denied > 0 ->
                        Message.plural(
                            R.plurals.delete_denied,
                            outcome.denied,
                            outcome.removed.size,
                            outcome.denied,
                        )
                    outcome.failed > 0 ->
                        Message.plural(
                            R.plurals.delete_failed,
                            outcome.failed,
                            outcome.removed.size,
                            outcome.failed,
                        )
                    else ->
                        Message.plural(
                            R.plurals.delete_done,
                            outcome.removed.size,
                            outcome.removed.size,
                        )
                }
            )
        }
    }

    fun scanFolders() = library.scan()

    fun cancelScan() = library.cancelScan()

    fun addFolder(uri: android.net.Uri) {
        viewModelScope.launch { library.addRoot(uri) }
    }

    fun removeFolder(root: Root) {
        viewModelScope.launch { library.removeRoot(root) }
    }

    // Settings

    fun setTheme(value: ThemeMode) = launch { store.setTheme(value) }

    fun setDarkBackground(value: DarkBackground) = launch { store.setDarkBackground(value) }

    fun setAccent(value: Accent) = launch { store.setAccent(value) }

    fun setDensity(value: Density) = launch { store.setDensity(value) }

    fun setMinimumSeconds(value: Int) = launch { store.setMinimumSeconds(value) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

/** Stable keys for a page's rows, used for list identity and to remember where the listener was. */
fun Page.itemKeys(): List<String> =
    if (grouped) groups.map { "g:${it.key}" } else songs.map { "s:${it.id}" }

/**
 * Identifies a list so each one remembers its own scroll position. The search term is left out on
 * purpose.
 */
fun Page.viewKey(order: SortOrder) =
    "${query.grouping}|${query.opened}|${query.global}|${query.term.isNotEmpty()}|${order.sort}|${order.descending}"
