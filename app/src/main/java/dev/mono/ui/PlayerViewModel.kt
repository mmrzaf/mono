package dev.mono.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.mono.core.Playlist
import dev.mono.core.Song
import dev.mono.data.LINGER_MS
import dev.mono.data.Library
import dev.mono.data.Playlists
import dev.mono.playback.PlayerClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The queue and the active song with their details, ready to show. */
data class NowPlaying(
    val song: Song? = null,
    val queue: List<Song> = emptyList(),
    val playing: Boolean = false,
    val repeatOne: Boolean = false,
)

class PlayerViewModel(player: PlayerClient, library: Library, private val lists: Playlists) :
    ViewModel() {
    // A queue can hold the whole library, so its songs are looked up only when it changes and not
    // on every pause.
    private val queue =
        combine(player.state.map { it.queue }.distinctUntilChanged(), library.index) { ids, index ->
            ids.mapNotNull(index::get)
        }

    val now: StateFlow<NowPlaying> =
        combine(player.state, library.index, queue) { state, index, queue ->
                NowPlaying(index[state.activeId], queue, state.playing, state.repeatOne)
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(LINGER_MS), NowPlaying())

    val playlists = lists.all

    fun createPlaylist(name: String, ids: List<Long>) = lists.create(name, ids)

    fun addToPlaylist(playlist: Playlist, ids: List<Long>) = lists.add(playlist, ids)
}
