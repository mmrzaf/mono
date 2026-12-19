package dev.mono

import android.app.PendingIntent
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.SystemClock
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlin.math.min
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

data class Now(
    val songs: List<Song> = emptyList(),
    val active: Long? = null,
    val playing: Boolean = false,
    val loop: Boolean = false,
    val ready: Boolean = false,
) {
    val song = songs.firstOrNull { it.id == active }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Playback : MediaSessionService(), Player.Listener {
    inner class Local : Binder() {
        val service
            get() = this@Playback
    }

    private val app
        get() = application as Mono

    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val state = MutableStateFlow(Now())
    val progress = MutableStateFlow(0L)
    private var queue = listOf<Song>()
    private var ready = false
    private var batch = false
    private val recent = ArrayDeque<Long>()
    private val failed = mutableSetOf<Long>()
    private var heard = 0L
    private var counted = false
    private var revision = 0L
    private var job: Job? = null
    private var shuffleJob: Job? = null
    private var packed = ""
    private var lastSaved = 0L
    private val writes = Channel<Snapshot>(Channel.CONFLATED)

    override fun onBind(intent: Intent?): IBinder? =
        if (intent?.action == "dev.mono.LOCAL") Local() else super.onBind(intent)

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onCreate() {
        super.onCreate()
        player =
            ExoPlayer.Builder(this)
                .setAudioAttributes(AudioAttributes.DEFAULT, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .setMaxSeekToPreviousPositionMs(0)
                .build()
        player.repeatMode = Player.REPEAT_MODE_ALL
        player.addListener(this)
        val activity =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val transport =
            object : ForwardingPlayer(player) {
                override fun seekToPrevious() = seekToPreviousMediaItem()

                override fun seekToNext() = seekToNextMediaItem()

                override fun setRepeatMode(mode: Int) =
                    super.setRepeatMode(
                        if (mode == Player.REPEAT_MODE_ONE) mode else Player.REPEAT_MODE_ALL
                    )

                override fun setShuffleModeEnabled(enabled: Boolean) {
                    if (enabled) shuffle()
                }
            }
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_notification)
            }
        )
        session = MediaSession.Builder(this, transport).setSessionActivity(activity).build()
        addSession(session)
        val storage = app
        val snapshots = writes
        storage.tasks.launch {
            for (record in snapshots) {
                try {
                    storage.dao.save(record)
                } catch (_: android.database.sqlite.SQLiteException) {
                    storage.notice.tryEmit("Queue could not be saved")
                }
            }
        }
        scope.launch {
            val saved = app.dao.snapshot()
            if (saved != null) {
                val songs = app.dao.all().associateBy { it.id }
                val ordered = saved.queue.ids().mapNotNull { songs[it] }
                player.repeatMode =
                    if (saved.loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_ALL
                if (ordered.isNotEmpty()) replace(ordered, saved.active, false, saved.position)
            }
            ready = true
            publish()
        }
    }

    private fun item(song: Song) =
        MediaItem.Builder()
            .setUri(song.uri)
            .setMediaId(song.id.toString())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.artist)
                    .setAlbumTitle(song.album)
                    .build()
            )
            .build()

    private fun current() = player.currentMediaItem?.mediaId?.toLongOrNull()

    private fun ids() = queue.map { it.id }

    private fun publish() {
        if (batch || !ready) return
        val id = current()
        if (state.value.active != id) {
            heard = 0
            counted = false
            id?.let {
                recent.remove(it)
                recent.addLast(it)
            }
            while (recent.size > 24) recent.removeFirst()
        }
        state.value =
            Now(queue, id, player.isPlaying, player.repeatMode == Player.REPEAT_MODE_ONE, true)
        progress.value = player.currentPosition.coerceAtLeast(0)
        writes.trySend(
            Snapshot(
                queue = packed,
                active = id,
                loop = state.value.loop,
                position = progress.value,
            )
        )
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (player.playbackState == Player.STATE_READY && player.playerError == null) failed.clear()
        publish()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT || queue.size == 1) {
            heard = 0
            counted = false
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        job?.cancel()
        if (!isPlaying) return
        job =
            scope.launch {
                var last = SystemClock.elapsedRealtime()
                while (isActive) {
                    delay(500)
                    val now = SystemClock.elapsedRealtime()
                    heard += (now - last).coerceAtMost(1000)
                    last = now
                    progress.value = player.currentPosition.coerceAtLeast(0)
                    if (now - lastSaved >= 30000) {
                        publish()
                        lastSaved = now
                    }
                    val song = state.value.song ?: continue
                    if (!counted && heard >= min(30000L, song.duration / 2)) {
                        counted = true
                        app.tasks.launch { app.dao.count(song.id) }
                    }
                }
            }
    }

    override fun onPlayerError(error: PlaybackException) {
        val bad = current() ?: return
        failed.add(bad)
        val expected = revision
        scope.launch {
            yield()
            if (current() != bad || expected != revision) return@launch
            val index = player.currentMediaItemIndex
            val next =
                (1..queue.size)
                    .map { (index + it) % queue.size }
                    .firstOrNull { queue[it].id !in failed }
            if (next == null) {
                player.pause()
                app.notice.emit("No playable songs. Check your folders and rescan.")
            } else {
                player.seekToDefaultPosition(next)
                player.prepare()
                player.play()
            }
        }
    }

    private fun replace(songs: List<Song>, id: Long?, play: Boolean, position: Long = 0) {
        revision++
        batch = true
        failed.clear()
        queue = songs.distinctBy { it.id }
        packed = ids().pack()
        val at = queue.indexOfFirst { it.id == id }.coerceAtLeast(0)
        if (queue.isEmpty()) {
            player.stop()
            player.clearMediaItems()
        } else {
            player.setMediaItems(queue.map(::item), at, position)
            if (play) {
                player.prepare()
                player.play()
            } else player.pause()
        }
        batch = false
        publish()
    }

    // Leave the active MediaItem in the timeline while replacing its neighbors.
    private fun reorder(songs: List<Song>) {
        val active = current()
        val at = songs.indexOfFirst { it.id == active }
        if (at < 0) {
            val old = player.currentMediaItemIndex.coerceAtLeast(0)
            val keep = songs.mapTo(hashSetOf()) { it.id }
            val successor = (queue.drop(old) + queue.take(old)).firstOrNull { it.id in keep }
            replace(songs, successor?.id, player.playWhenReady)
            return
        }
        revision++
        batch = true
        val index = player.currentMediaItemIndex
        player.removeMediaItems(index + 1, player.mediaItemCount)
        player.removeMediaItems(0, index)
        player.addMediaItems(0, songs.take(at).map(::item))
        player.addMediaItems(songs.drop(at + 1).map(::item))
        queue = songs
        packed = ids().pack()
        batch = false
        publish()
    }

    fun start(songs: List<Song>, id: Long? = null, random: Boolean = false) {
        if (songs.isEmpty() || !ready) return
        if (!random) replace(songs, id, true) else shuffled(songs, false)
    }

    fun shuffle() = shuffled(queue, true)

    private fun shuffled(songs: List<Song>, preserve: Boolean) {
        if (songs.isEmpty()) return
        val expected = ++revision
        val anchor = if (preserve) current() else null
        val history = recent.toList().takeLast(min(24, songs.size / 4))
        shuffleJob?.cancel()
        shuffleJob =
            scope.launch {
                val order =
                    withContext(Dispatchers.Default) {
                        val map = songs.associateBy { it.id }
                        Order.shuffle(map.keys.toList(), anchor, history).map(map::getValue)
                    }
                if (expected != revision || preserve && current() != anchor) return@launch
                if (preserve) reorder(order) else replace(order, null, true)
            }
    }

    fun insert(songs: List<Song>) {
        if (songs.isEmpty()) return
        val byId = (queue + songs).associateBy { it.id }
        reorder(Order.next(ids(), current(), songs.map { it.id }).map(byId::getValue))
    }

    fun remove(chosen: Set<Long>) = reorder(queue.filterNot { it.id in chosen })

    fun move(chosen: Set<Long>, delta: Int) {
        val map = queue.associateBy { it.id }
        reorder(Order.move(ids(), chosen, delta).map(map::getValue))
    }

    fun jump(id: Long) {
        val i = queue.indexOfFirst { it.id == id }
        if (i < 0) return
        revision++
        player.seekToDefaultPosition(i)
        resume()
    }

    fun step(delta: Int) {
        if (queue.isEmpty()) return
        revision++
        player.seekToDefaultPosition(
            (player.currentMediaItemIndex + delta + queue.size) % queue.size
        )
    }

    fun seek(ms: Long) = player.seekTo(ms)

    private fun resume() {
        failed.clear()
        player.prepare()
        player.play()
    }

    fun toggle() {
        if (player.playWhenReady) player.pause() else resume()
    }

    fun loop() {
        player.repeatMode = if (state.value.loop) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_ONE
    }

    override fun onDestroy() {
        publish()
        writes.close()
        scope.cancel()
        player.removeListener(this)
        session.release()
        player.release()
        super.onDestroy()
    }
}
