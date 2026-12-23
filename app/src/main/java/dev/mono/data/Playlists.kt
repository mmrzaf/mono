package dev.mono.data

import androidx.room.withTransaction
import dev.mono.Message
import dev.mono.Notice
import dev.mono.Notices
import dev.mono.R
import dev.mono.core.Playlist
import dev.mono.core.Queue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The one place that reads and changes playlists. Every edit says what it did. */
class Playlists(
    private val db: Catalog,
    private val scope: CoroutineScope,
    private val notices: Notices,
) {
    private val dao = db.library()

    /** Every playlist, or `null` until the first read. */
    val all: StateFlow<List<Playlist>?> =
        combine(dao.playlists(), dao.playlistItems()) { playlists, items ->
                val byPlaylist = items.groupBy({ it.playlistId }, { it.songId })
                playlists.map {
                    Playlist(it.playlistId.toString(), it.name, byPlaylist[it.playlistId].orEmpty())
                }
            }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.WhileSubscribed(LINGER_MS), null)

    fun create(name: String, songIds: List<Long>) {
        scope.launch {
            val title = name.trim()
            val count =
                db.withTransaction {
                    val row = PlaylistRow(name = title, created = System.currentTimeMillis())
                    val id = dao.addPlaylist(row)
                    val items = items(id, existing(songIds))
                    dao.addPlaylistItems(items)
                    items.size
                }
            notices.post(Message.plural(R.plurals.playlist_saved, count, count, title))
        }
    }

    fun rename(id: Long, name: String) {
        scope.launch { dao.renamePlaylist(id, name.trim()) }
    }

    fun delete(id: Long) {
        scope.launch { dao.deletePlaylist(id) }
    }

    /** Appends the songs the playlist does not hold yet and reports how many that was. */
    fun add(playlist: Playlist, songIds: List<Long>) {
        scope.launch {
            val (before, after) = edit(playlist.id.toLong()) { it + songIds } ?: return@launch
            val count = after.size - before.size
            notices.post(
                if (count == 0) Message.of(R.string.playlist_unchanged, playlist.name)
                else Message.plural(R.plurals.playlist_added, count, count, playlist.name)
            )
        }
    }

    /** Takes songs out of a playlist and offers to put them back where they were. */
    fun remove(id: Long, songIds: Set<Long>) {
        scope.launch {
            val (before, after) =
                edit(id) { songs -> songs.filterNot { it in songIds } } ?: return@launch
            val count = before.size - after.size
            notices.post(
                Notice(
                    Message.plural(R.plurals.playlist_removed, count, count),
                    Message.of(R.string.undo),
                ) {
                    scope.launch { edit(id) { Queue.putBack(it, before, songIds) } }
                }
            )
        }
    }

    /** Moves [songIds] one step among the entries the listener sees, given as [shown]. */
    fun move(id: Long, shown: Set<Long>, songIds: Set<Long>, delta: Int) {
        scope.launch { edit(id) { Queue.moveShown(it, shown, songIds, delta) } }
    }

    /** Gathers [songIds] right before [anchor], or at the end when it is null. */
    fun place(id: Long, songIds: Set<Long>, anchor: Long?) {
        scope.launch { edit(id) { Queue.place(it, songIds, anchor) } }
    }

    private data class Edit(val before: List<Long>, val after: List<Long>)

    /**
     * Rewrites a playlist from its current content in one transaction. Returns null when the
     * playlist is gone.
     */
    private suspend fun edit(id: Long, change: (List<Long>) -> List<Long>): Edit? =
        db.withTransaction {
            if (!dao.hasPlaylist(id)) return@withTransaction null
            val before = dao.playlistSongs(id)
            val after = existing(change(before))
            if (after != before) {
                dao.clearPlaylist(id)
                dao.addPlaylistItems(items(id, after))
            }
            Edit(before, after)
        }

    /** Drops duplicates and songs deleted since the caller read them. */
    private suspend fun existing(songIds: List<Long>): List<Long> {
        val known = dao.songIds().toHashSet()
        return songIds.distinct().filter { it in known }
    }

    private fun items(id: Long, songIds: List<Long>) =
        songIds.mapIndexed { ordinal, song -> PlaylistItemRow(id, song, ordinal) }
}
