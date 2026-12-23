package dev.mono.playback

import android.app.PendingIntent
import android.content.Intent
import android.database.sqlite.SQLiteException
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ContentDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.AdtsExtractor
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import dev.mono.Message
import dev.mono.Mono
import dev.mono.R
import dev.mono.core.Listening
import dev.mono.core.Queue
import dev.mono.data.PlaybackSnapshot
import dev.mono.data.SongRow
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the player and the queue. The ExoPlayer timeline is the live queue; [queue] mirrors it as
 * ids so order edits are plain list calculations. Every queue command arrives through [commands]
 * and runs one at a time on the main thread, so the order the listener issued them in is the order
 * they apply in. Heavy calculations run off-thread and are checked against the live state before
 * they are applied.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class Playback : MediaSessionService() {
    private val container
        get() = (application as Mono).container

    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val commands = Channel<Command>(Channel.UNLIMITED)
    private val snapshots = Channel<PlaybackSnapshot>(Channel.CONFLATED)
    private val restored = CompletableDeferred<Unit>()
    private val listening = Listening()
    private val recent = ArrayDeque<Long>()
    private val failed = mutableSetOf<Long>()
    private var queue = emptyList<Long>()
    private var revision = 0L
    private var ticker: Job? = null
    private var lastActive: Long? = null

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onCreate() {
        super.onCreate()
        player =
            audioPlayer()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    true,
                )
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build()
        // The queue is circular: repeat-all wraps at both ends and repeat-one replays a song.
        player.repeatMode = Player.REPEAT_MODE_ALL
        player.addListener(PlayerEvents())
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_notification)
            }
        )
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, dev.mono.ui.MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        session =
            MediaSession.Builder(this, Transport(player))
                .setSessionActivity(open)
                .setCallback(Controllers())
                .build()
        addSession(session)
        container.scope.launch { writeSnapshots() }
        scope.launch {
            restore()
            for (command in commands) handle(command)
        }
    }

    override fun onDestroy() {
        persist()
        snapshots.close()
        commands.close()
        scope.cancel()
        session.release()
        player.release()
        super.onDestroy()
    }

    /**
     * A player for the files Mono indexes. Naming the parts leaves the video, subtitle and network
     * code out of the app. MP4 and ADTS are here for songs that only call themselves MP3.
     */
    private fun audioPlayer(): ExoPlayer.Builder {
        val renderers = RenderersFactory { handler, _, listener, _, _ ->
            arrayOf(MediaCodecAudioRenderer(this, MediaCodecSelector.DEFAULT, handler, listener))
        }
        val extractors = ExtractorsFactory {
            arrayOf(
                Mp3Extractor(),
                Mp4Extractor(SubtitleParser.Factory.UNSUPPORTED),
                AdtsExtractor(),
            )
        }
        val files = DataSource.Factory { ContentDataSource(this) }
        return ExoPlayer.Builder(this, renderers, ProgressiveMediaSource.Factory(files, extractors))
    }

    /** Previous and Next wrap round the circle and never restart the song first. */
    private inner class Transport(player: Player) : ForwardingPlayer(player) {
        override fun play() {
            if (playbackState == Player.STATE_IDLE && mediaItemCount > 0) prepare()
            super.play()
        }

        override fun seekToNext() = step(1)

        override fun seekToNextMediaItem() = step(1)

        override fun seekToPrevious() = step(-1)

        override fun seekToPreviousMediaItem() = step(-1)

        override fun setRepeatMode(repeatMode: Int) =
            super.setRepeatMode(
                if (repeatMode == Player.REPEAT_MODE_ONE) repeatMode else Player.REPEAT_MODE_ALL
            )

        override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) = Unit

        // Some launchers colour the media card from its artwork and fall back to a pale tint under
        // white text when there is none, so a song without art still gets a dark cover.
        override fun getMediaMetadata(): MediaMetadata {
            val metadata = super.getMediaMetadata()
            if (metadata.artworkData != null) return metadata
            return metadata
                .buildUpon()
                .setArtworkData(placeholder, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                .build()
        }
    }

    private val placeholder: ByteArray by lazy {
        val size = 256
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF1C1B1F.toInt())
        ContextCompat.getDrawable(this, R.drawable.ic_notification)?.let {
            val inset = size / 4
            it.setTint(0xFF8A8A8E.toInt())
            it.setBounds(inset, inset, size - inset, size - inset)
            it.draw(canvas)
        }
        ByteArrayOutputStream()
            .also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            .toByteArray()
    }

    private fun step(delta: Int) {
        // Previous never restarts the song, so a lone song has nowhere to go back to.
        if (player.mediaItemCount == 0 || (delta < 0 && player.mediaItemCount == 1)) return
        failed.clear()
        player.seekToDefaultPosition(
            Queue.step(player.currentMediaItemIndex, player.mediaItemCount, delta)
        )
    }

    private inner class Controllers : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            // Only this service edits the queue, and shuffle is a command rather than a mode.
            val player =
                MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                    .removeAll(
                        Player.COMMAND_CHANGE_MEDIA_ITEMS,
                        Player.COMMAND_SET_MEDIA_ITEM,
                        Player.COMMAND_SET_SHUFFLE_MODE,
                    )
                    .build()
            val sessionCommands =
                MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .apply { Commands.all.forEach(::add) }
                    .build()
            return MediaSession.ConnectionResult.accept(sessionCommands, player)
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: android.os.Bundle,
        ): ListenableFuture<SessionResult> {
            val command = Commands.decode(customCommand.customAction, args)
            val code =
                if (command != null && commands.trySend(command).isSuccess)
                    SessionResult.RESULT_SUCCESS
                else SessionError.ERROR_NOT_SUPPORTED
            return Futures.immediateFuture(SessionResult(code))
        }

        /**
         * A headset button after the process died: wait for the saved queue, then offer it back.
         */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaItemsWithStartPosition>()
            scope.launch {
                restored.await()
                if (player.mediaItemCount == 0)
                    result.setException(IllegalStateException("Nothing to resume"))
                else
                    result.set(
                        MediaItemsWithStartPosition(
                            List(player.mediaItemCount) { player.getMediaItemAt(it) },
                            player.currentMediaItemIndex,
                            player.currentPosition,
                        )
                    )
            }
            return result
        }
    }

    private inner class PlayerEvents : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player.playbackState == Player.STATE_READY) failed.clear()
            val active = currentId()
            val moved = active != lastActive
            if (moved) {
                lastActive = active
                listening.reset()
                active?.let {
                    recent.remove(it)
                    recent.addLast(it)
                }
                while (recent.size > RECENT) recent.removeFirst()
            }
            if (moved || events.contains(Player.EVENT_IS_PLAYING_CHANGED)) tick(player.isPlaying)
            persist()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                listening.reset()
                tick(player.isPlaying)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // A paused song that cannot be opened stays where it is: the storage may only be away
            // for now. Pressing play tries it again and skips from there.
            if (!player.playWhenReady) return
            val bad = currentId() ?: return
            failed += bad
            val index = player.currentMediaItemIndex
            // At most one full rotation, even with repeat-one on, then stop and say so.
            val next =
                (1..queue.size)
                    .asSequence()
                    .map { Queue.step(index, queue.size, it) }
                    .firstOrNull { queue[it] !in failed }
            if (next == null) {
                player.pause()
                container.notices.post(Message.of(R.string.nothing_playable))
            } else {
                player.seekToDefaultPosition(next)
                player.prepare()
            }
        }
    }

    private fun currentId() = player.currentMediaItem?.mediaId?.toLongOrNull()

    private fun history(size: Int) = recent.toList().takeLast(minOf(RECENT, size / 4))

    private fun item(row: SongRow) =
        MediaItem.Builder()
            .setUri(row.uri)
            .setMediaId(row.songId.toString())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(row.title)
                    .setArtist(row.artist.ifBlank { null })
                    .setAlbumTitle(row.album.ifBlank { null })
                    .build()
            )
            .build()

    private fun timelineItems(): Map<Long, MediaItem> =
        (0 until player.mediaItemCount).associate {
            val item = player.getMediaItemAt(it)
            item.mediaId.toLong() to item
        }

    private suspend fun restore() {
        val saved = container.playbackStore.restore()
        if (saved != null) {
            player.repeatMode =
                if (saved.repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_ALL
            val rows = container.library.rows(saved.queue)
            val order = saved.queue.filter { it in rows }
            if (order.isNotEmpty()) {
                val position = if (saved.current in rows) saved.position else 0
                replace(order, rows.mapValues { item(it.value) }, saved.current, false, position)
            }
        }
        restored.complete(Unit)
        persist()
    }

    private suspend fun handle(command: Command) {
        when (command) {
            is Command.Play -> play(command)
            Command.Reshuffle -> reshuffle()
            is Command.PlayNext ->
                reorder(command.ids) { ids, current -> Queue.insertNext(ids, current, command.ids) }
            is Command.Move -> reorder { ids, _ -> Queue.move(ids, command.ids, command.delta) }
            is Command.Place -> reorder { ids, _ -> Queue.place(ids, command.ids, command.anchor) }
            is Command.Remove -> reorder { ids, _ -> Queue.remove(ids, command.ids) }
            is Command.Jump -> jump(command.id)
        }
    }

    private suspend fun play(command: Command.Play) {
        val rows = container.library.rows(command.ids)
        val ids = command.ids.distinct().filter { it in rows }
        if (ids.isEmpty()) return
        val items = rows.mapValues { item(it.value) }
        if (command.shuffle) {
            val history = history(ids.size)
            val order = withContext(Dispatchers.Default) { Queue.shuffled(ids, history) }
            replace(order, items, order.first(), true)
        } else replace(ids, items, command.start, true)
    }

    private fun jump(id: Long) {
        val index = queue.indexOf(id)
        if (index < 0) return
        failed.clear()
        player.seekToDefaultPosition(index)
        player.prepare()
        player.play()
    }

    /**
     * Rearranges the other entries once. The calculation is dropped and redone if playback moved
     * meanwhile.
     */
    private suspend fun reshuffle() {
        repeat(ATTEMPTS) {
            val ids = queue
            if (ids.size < 2) return
            val anchor = currentId()
            val history = history(ids.size)
            val order = withContext(Dispatchers.Default) { Queue.reshuffled(ids, anchor, history) }
            // Only commands change the queue, and they run one at a time, so playback moving on is
            // the one thing that can make the result stale.
            if (anchor == currentId()) {
                apply(order, timelineItems(), null)
                return
            }
        }
        apply(Queue.reshuffled(queue, currentId(), history(queue.size)), timelineItems(), null)
    }

    /**
     * Computes a new order from the live queue. [extra] are ids that may not be in the queue yet.
     */
    private suspend fun reorder(
        extra: Collection<Long> = emptyList(),
        build: (ids: List<Long>, current: Long?) -> List<Long>,
    ) {
        val known = timelineItems()
        val fetched =
            extra
                .filter { it !in known }
                .let { missing ->
                    if (missing.isEmpty()) emptyMap()
                    else container.library.rows(missing).mapValues { item(it.value) }
                }
        val items = known + fetched
        val ids = queue
        val current = currentId()
        val order = build(ids, current).filter { it in items }
        val dropped = ids.toSet() - order.toSet()
        val successor =
            if (current != null && current in dropped)
                Queue.successor(ids, dropped, player.currentMediaItemIndex)
            else null
        apply(order, items, successor)
    }

    /**
     * Makes the timeline match [order] without reopening the playing file: everything around it is
     * replaced. If it is gone, [successor] takes over and play or pause is preserved.
     */
    private fun apply(order: List<Long>, items: Map<Long, MediaItem>, successor: Long?) {
        val current = currentId()
        val at = order.indexOf(current)
        if (current == null || at < 0) {
            replace(order, items, successor ?: order.firstOrNull(), player.playWhenReady)
            return
        }
        val index = player.currentMediaItemIndex
        player.removeMediaItems(index + 1, player.mediaItemCount)
        player.removeMediaItems(0, index)
        player.addMediaItems(0, order.subList(0, at).map(items::getValue))
        player.addMediaItems(order.subList(at + 1, order.size).map(items::getValue))
        queue = order
        revision++
        persist()
    }

    private fun replace(
        order: List<Long>,
        items: Map<Long, MediaItem>,
        startId: Long?,
        play: Boolean,
        position: Long = 0,
    ) {
        failed.clear()
        queue = order
        revision++
        // An empty queue is never playing, or the next song added to it would start on its own.
        player.playWhenReady = play && order.isNotEmpty()
        if (order.isEmpty()) {
            player.stop()
            player.clearMediaItems()
        } else {
            player.setMediaItems(
                order.map(items::getValue),
                order.indexOf(startId).coerceAtLeast(0),
                position,
            )
            // Even a paused queue is prepared: an idle player has a placeholder timeline that
            // cannot seek.
            player.prepare()
        }
        persist()
    }

    /**
     * Counts a play after enough listened time, and saves the position now and then. Once the play
     * has counted it only wakes to save, because this runs with the screen off for hours.
     */
    private fun tick(playing: Boolean) {
        ticker?.cancel()
        if (!playing) return
        ticker =
            scope.launch {
                var last = SystemClock.elapsedRealtime()
                var saved = last
                while (isActive) {
                    delay(if (listening.counted) SAVE_EVERY else TICK)
                    val now = SystemClock.elapsedRealtime()
                    val id = currentId()
                    if (
                        id != null && listening.listen(now - last, player.duration.coerceAtLeast(0))
                    )
                        container.scope.launch { container.library.count(id) }
                    last = now
                    if (now - saved >= SAVE_EVERY) {
                        persist()
                        saved = now
                    }
                }
            }
    }

    /**
     * Nothing is saved before the saved state has been restored, or an empty queue would overwrite
     * it.
     */
    private fun persist() {
        if (!restored.isCompleted) return
        snapshots.trySend(
            PlaybackSnapshot(
                revision,
                queue,
                currentId(),
                player.repeatMode == Player.REPEAT_MODE_ONE,
                player.currentPosition.coerceAtLeast(0),
            )
        )
    }

    /**
     * Persists snapshots in revision order. The queue rows are only rewritten when the queue
     * changed.
     */
    private suspend fun writeSnapshots() {
        var written = -1L
        for (snapshot in snapshots) {
            try {
                container.playbackStore.save(snapshot, writeQueue = snapshot.revision != written)
                written = snapshot.revision
            } catch (e: SQLiteException) {
                Log.w(TAG, "Could not save playback", e)
                container.notices.post(Message.of(R.string.queue_not_saved))
            }
        }
    }

    private companion object {
        const val TAG = "Playback"
        const val RECENT = 24
        const val ATTEMPTS = 3
        const val TICK = 1_000L
        const val SAVE_EVERY = 30_000L
    }
}
