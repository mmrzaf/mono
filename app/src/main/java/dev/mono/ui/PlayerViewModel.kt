package dev.mono.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.mono.Message
import dev.mono.Notices
import dev.mono.R
import dev.mono.core.Playlist
import dev.mono.core.Song
import dev.mono.data.Library
import dev.mono.playback.PlayerClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The queue and the active song with their details, ready to show. */
data class NowPlaying(
    val song: Song? = null,
    val queue: List<Song> = emptyList(),
    val playing: Boolean = false,
    val repeatOne: Boolean = false,
)

class PlayerViewModel(
    val player: PlayerClient,
    private val library: Library,
    private val notices: Notices,
) : ViewModel() {
    val now: StateFlow<NowPlaying> =
        combine(player.state, library.index) { state, index ->
                NowPlaying(
                    index[state.activeId],
                    state.queue.mapNotNull(index::get),
                    state.playing,
                    state.repeatOne,
                )
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, NowPlaying())

    val playlists: StateFlow<List<Playlist>> =
        library.playlists.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun createPlaylist(name: String, ids: List<Long>) {
        viewModelScope.launch {
            library.createPlaylist(name, ids)
            val count = ids.distinct().size
            notices.post(Message.plural(R.plurals.playlist_saved, count, count, name.trim()))
        }
    }

    fun addToPlaylist(playlist: Playlist, ids: List<Long>) {
        viewModelScope.launch {
            library.editPlaylist(playlist.id.toLong()) { it + ids }
            notices.post(
                Message.plural(R.plurals.playlist_added, ids.size, ids.size, playlist.name)
            )
        }
    }
}
