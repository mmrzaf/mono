package dev.mono.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.mono.core.Grouping
import dev.mono.core.Page
import dev.mono.core.Playlist
import dev.mono.core.Query
import dev.mono.core.Scope
import dev.mono.core.Selection
import dev.mono.core.Song
import dev.mono.core.Sort
import dev.mono.core.SortOrder
import dev.mono.core.browse
import dev.mono.data.Accent
import dev.mono.data.DarkBackground
import dev.mono.data.Density
import dev.mono.data.LINGER_MS
import dev.mono.data.Library
import dev.mono.data.Playlists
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class Search(val active: Boolean = false, val term: String = "", val global: Boolean = false)

/** Selection mode. [selection] outlives navigation, search and grouping changes until cleared. */
data class Picking(val active: Boolean = false, val selection: Selection = Selection())

/**
 * Browsing, search, selection and playlist edits. Browsing and selecting never touch playback; only
 * the explicit play commands do.
 */
class LibraryViewModel(
    private val library: Library,
    private val lists: Playlists,
    private val store: SettingsStore,
    private val player: PlayerClient,
) : ViewModel() {
    val settings: StateFlow<Settings?> =
        store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val opened = MutableStateFlow<String?>(null)
    private val searching = MutableStateFlow(Search())
    private val picked = MutableStateFlow(Picking())
    private var anchorRestored = false
    private val scrolled = HashMap<ListKey, Spot>()

    val search: StateFlow<Search> = searching.asStateFlow()
    val picking: StateFlow<Picking> = picked.asStateFlow()
    val roots = library.roots
    val scan = library.scan

    val playlists = lists.all

    /** Whether the library holds any song at all, before filters. `null` until it has been read. */
    val hasSongs: StateFlow<Boolean?> =
        library.songs
            .map { songs -> songs?.any { it.available } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(LINGER_MS), null)

    val page: StateFlow<Page?> =
        combine(
                library.songs.filterNotNull(),
                lists.all.filterNotNull(),
                // Where the listener left the list does not change what is in it.
                settings.filterNotNull().map { it.copy(anchor = null) }.distinctUntilChanged(),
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
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(LINGER_MS), null)

    /** Whether Back has something to undo in the library. */
    val canGoBack: StateFlow<Boolean> =
        combine(searching, opened, picked) { search, opened, picking ->
                search.active || opened != null || picking.active
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(LINGER_MS), false)

    fun back() {
        when {
            searching.value.active -> closeSearch()
            opened.value != null -> opened.value = null
            picked.value.active -> clearSelection()
        }
    }

    fun setGrouping(grouping: Grouping) {
        opened.value = null
        closeSearch()
        store.setGrouping(grouping)
    }

    fun open(key: String) {
        opened.value = key
    }

    fun setSort(scope: Scope, order: SortOrder) = store.setSort(scope, order)

    fun openSearch() {
        searching.value = Search(active = true)
    }

    fun setTerm(term: String) {
        // The rows of the last search mean nothing in the next one.
        scrolled.keys.removeAll { it.searching }
        searching.value = searching.value.copy(term = term)
    }

    fun setGlobal(global: Boolean) {
        searching.value = searching.value.copy(global = global)
    }

    fun closeSearch() {
        searching.value = Search()
    }

    /** Where [page] should open: where it was left, or for the first list, where the app was. */
    fun spot(page: Page): Spot {
        scrolled[page.listKey()]?.let {
            return it
        }
        val anchor = settings.value?.anchor
        if (anchorRestored || anchor == null || !page.isResting()) return Spot()
        anchorRestored = true
        return Spot(page.itemKeys().indexOf(anchor).coerceAtLeast(0))
    }

    fun leave(page: Page, spot: Spot) {
        scrolled[page.listKey()] = spot
        anchorRestored = true
        if (page.isResting()) store.setAnchor(page.itemKeys().getOrNull(spot.index))
    }

    /** The list the library opens to: the saved grouping at its top level, not searching. */
    private fun Page.isResting() = query.opened == null && query.term.isEmpty() && !query.global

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

    fun selectedSongs(): List<Song> =
        picked.value.selection.ids.mapNotNull(library.index.value::get)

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

    fun nameTaken(name: String, except: Long?) =
        playlists.value.orEmpty().any {
            it.id.toLong() != except && it.name.equals(name.trim(), ignoreCase = true)
        }

    fun createPlaylist(name: String, ids: List<Long>) {
        lists.create(name, ids)
        clearSelection()
    }

    fun renamePlaylist(id: Long, name: String) = lists.rename(id, name)

    fun deletePlaylist(id: Long) {
        opened.value = null
        lists.delete(id)
    }

    fun addToPlaylist(playlist: Playlist, ids: List<Long>) {
        lists.add(playlist, ids)
        clearSelection()
    }

    fun removeFromPlaylist(playlistId: String, ids: Set<Long>) {
        lists.remove(playlistId.toLong(), ids)
        clearSelection()
    }

    fun movePlaylistItems(page: Page, ids: Set<Long>, delta: Int) {
        val playlist = page.opened ?: return
        val shown = page.songs.mapTo(hashSetOf()) { it.id }
        lists.move(playlist.key.toLong(), shown, ids, delta)
    }

    /** Drops [held] above [anchor], with the rest of the selection when it is part of that. */
    fun dropPlaylistItem(page: Page, held: Long, anchor: Long?) {
        val playlist = page.opened ?: return
        val chosen = picked.value.selection.ids
        lists.place(playlist.key.toLong(), if (held in chosen) chosen else setOf(held), anchor)
    }

    fun deleteSelected() {
        val songs = selectedSongs()
        clearSelection()
        library.deleteFiles(songs, player::remove)
    }

    fun scanFolders() = library.scan()

    fun cancelScan() = library.cancelScan()

    fun addFolder(uri: Uri) = library.addRoot(uri)

    fun removeFolder(root: Root) = library.removeRoot(root)

    fun setTheme(value: ThemeMode) = store.setTheme(value)

    fun setDarkBackground(value: DarkBackground) = store.setDarkBackground(value)

    fun setAccent(value: Accent) = store.setAccent(value)

    fun setDensity(value: Density) = store.setDensity(value)

    fun setMinimumSeconds(value: Int) = store.setMinimumSeconds(value)
}

/** A place in a list: its first visible row, and how far that row is scrolled off the top. */
data class Spot(val index: Int = 0, val offset: Int = 0)

/** Identifies a list, so each one remembers its own [Spot]. */
data class ListKey(
    val grouping: Grouping,
    val opened: String?,
    val global: Boolean,
    val searching: Boolean,
    val order: SortOrder,
)

fun Page.listKey() =
    ListKey(query.grouping, query.opened, query.global, query.term.isNotEmpty(), order)

/** Stable keys for a page's rows, used for list identity and to remember where the listener was. */
fun Page.itemKeys(): List<String> =
    if (grouped) groups.map { "g:${it.key}" } else songs.map { "s:${it.id}" }

/** Whether the rows are a playlist in its own order, so moving one means something. */
fun Page.reorderable() =
    query.grouping == Grouping.Playlist &&
        opened != null &&
        !query.global &&
        query.term.isEmpty() &&
        order == SortOrder(Sort.Saved, descending = false)
