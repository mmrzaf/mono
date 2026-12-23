package dev.mono.playback

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the screens need to know about playback. [queue] holds song ids in play order. */
data class PlayerState(
    val connected: Boolean = false,
    val queue: List<Long> = emptyList(),
    val activeId: Long? = null,
    val playing: Boolean = false,
    val repeatOne: Boolean = false,
)

/**
 * The UI's only handle on playback. It talks to the playback service through a MediaController, the
 * same way Bluetooth and the lock screen do, so every route shares one behavior. Commands sent
 * before the connection is ready are kept in order and delivered once it is.
 */
class PlayerClient(private val context: Context) {
    private val current = MutableStateFlow(PlayerState())
    private var connecting: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val waiting = ArrayDeque<(MediaController) -> Unit>()

    val state: StateFlow<PlayerState> = current.asStateFlow()

    private val listener =
        object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) =
                refresh(events.contains(Player.EVENT_TIMELINE_CHANGED))
        }

    /** Connects to the service, starting it if needed. Safe to call again. Main thread only. */
    fun connect() {
        if (connecting != null) return
        val token = SessionToken(context, ComponentName(context, Playback::class.java))
        val future =
            MediaController.Builder(context, token).setListener(Disconnection()).buildAsync()
        connecting = future
        future.addListener(
            {
                try {
                    attach(future.get())
                } catch (e: Exception) {
                    Log.w(TAG, "Could not connect to playback", e)
                    connecting = null
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    /** Drops the connection. Playback itself continues in the service. */
    fun release() {
        val future = connecting
        controller?.removeListener(listener)
        connecting = null
        controller = null
        future?.let { MediaController.releaseFuture(it) }
        current.value = PlayerState()
    }

    /** The system can end the service on its own. The next command or screen connects again. */
    private inner class Disconnection : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            if (controller === this@PlayerClient.controller) release()
        }
    }

    private fun attach(attached: MediaController) {
        controller = attached
        attached.addListener(listener)
        refresh(timelineChanged = true)
        while (waiting.isNotEmpty()) waiting.removeFirst()(attached)
    }

    private fun refresh(timelineChanged: Boolean) {
        val player = controller ?: return
        val queue =
            if (timelineChanged || !current.value.connected)
                List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId.toLongOrNull() }
                    .filterNotNull()
            else current.value.queue
        current.value =
            PlayerState(
                connected = true,
                queue = queue,
                activeId = player.currentMediaItem?.mediaId?.toLongOrNull(),
                playing = player.playWhenReady,
                repeatOne = player.repeatMode == Player.REPEAT_MODE_ONE,
            )
    }

    private fun run(action: (MediaController) -> Unit) {
        controller?.let {
            action(it)
            return
        }
        waiting.addLast(action)
        connect()
    }

    private fun send(command: Command) = run {
        val (session, args) = Commands.encode(command)
        it.sendCustomCommand(session, args)
    }

    fun play(ids: List<Long>, start: Long? = null, shuffle: Boolean = false) =
        send(Command.Play(ids, start, shuffle))

    fun shuffleQueue() = send(Command.Reshuffle)

    fun playNext(ids: List<Long>) = send(Command.PlayNext(ids))

    fun move(ids: Set<Long>, delta: Int) = send(Command.Move(ids, delta))

    fun place(ids: Set<Long>, anchor: Long?) = send(Command.Place(ids, anchor))

    fun remove(ids: Set<Long>) = send(Command.Remove(ids))

    fun jump(id: Long) = send(Command.Jump(id))

    fun toggle() = run { if (it.playWhenReady) it.pause() else it.play() }

    fun previous() = run { it.seekToPrevious() }

    fun next() = run { it.seekToNext() }

    fun seek(ms: Long) = run { it.seekTo(ms) }

    fun setRepeatOne(on: Boolean) = run {
        it.repeatMode = if (on) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_ALL
    }

    /**
     * The playhead in milliseconds. The screens poll this only while the seek bar is visible and
     * playing.
     */
    fun position(): Long = controller?.currentPosition?.coerceAtLeast(0) ?: 0

    private companion object {
        const val TAG = "PlayerClient"
    }
}
