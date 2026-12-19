package dev.mono.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.mono.Message
import dev.mono.Notices
import dev.mono.R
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

    fun saveQueueAs(name: String) {
        val ids = now.value.queue.map { it.id }
        viewModelScope.launch {
            library.createPlaylist(name, ids)
            notices.post(Message.plural(R.plurals.playlist_saved, ids.size, ids.size, name.trim()))
        }
    }
}
