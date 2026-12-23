package dev.mono.playback

import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.test.utils.robolectric.ShadowMediaCodecConfig
import dev.mono.PlaybackRule
import dev.mono.app
import dev.mono.brokenSound
import dev.mono.missingSound
import dev.mono.resource
import dev.mono.rest
import dev.mono.seed
import dev.mono.songRow
import dev.mono.sound
import dev.mono.step
import dev.mono.waitFor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The real service, seen the way the lock screen and the app see it. */
@RunWith(RobolectricTestRunner::class)
class PlaybackTest {
    @get:Rule val codecs = ShadowMediaCodecConfig.forAllSupportedMimeTypes()
    @get:Rule val playback = PlaybackRule()

    private val client
        get() = app.container.player

    private val state
        get() = client.state.value

    private val controller
        get() = playback.controller

    private fun seekTo(ms: Long) {
        client.seek(ms)
        waitFor("the seek to $ms") { controller.currentPosition in ms - 1_000..ms + 1_000 }
    }

    @Test
    fun aRestoredQueueIsPausedAndCanSeek() {
        seed((1L..3).map { songRow(it) }, queue = listOf(1, 2, 3), current = 2)
        playback.start()
        waitFor("the queue") { state.queue.size == 3 }
        waitFor("the song") { controller.playbackState == Player.STATE_READY }
        assertEquals(2L, state.activeId)
        assertFalse(state.playing)
        seekTo(60_000)
    }

    @Test
    fun aMissingFileNeverStartsPlaybackByItself() {
        seed(
            listOf(songRow(1, uri = missingSound()), songRow(2)),
            queue = listOf(1, 2),
            current = 1,
        )
        playback.start()
        waitFor("the queue") { state.queue.size == 2 }
        rest()
        assertFalse(state.playing)
        assertEquals(1L, state.activeId)

        client.toggle()
        waitFor("the next song that can play") { state.activeId == 2L && controller.isPlaying }
    }

    @Test
    fun anEmptiedQueueIsNotPlaying() {
        seed((1L..3).map { songRow(it) })
        playback.start()
        client.play(listOf(1))
        waitFor("playback") { state.playing }
        client.remove(setOf(1))
        waitFor("the empty queue") { state.queue.isEmpty() }
        assertFalse(state.playing)

        client.playNext(listOf(2, 3))
        waitFor("the new queue") { controller.playbackState == Player.STATE_READY }
        assertEquals(listOf(2L, 3L), state.queue)
        assertFalse(state.playing)
        seekTo(20_000)
    }

    @Test
    fun theLockScreenShowsTheCoverInTheFile() {
        val cover = resource("cover.png")
        seed(listOf(songRow(1, uri = sound("cover.mp3")), songRow(2)))
        playback.start()
        client.play(listOf(1, 2))
        waitFor("the cover") { cover.contentEquals(playback.shown.artworkData) }

        client.next()
        waitFor("a stand-in for a song without a cover") {
            val shown = playback.shown.artworkData
            state.activeId == 2L && shown != null && !cover.contentEquals(shown)
        }
    }

    @Test
    fun aPlayCountsOnceAfterThirtySeconds() {
        seed(listOf(songRow(1)))
        playback.start()
        client.play(listOf(1))
        waitFor("playback") { controller.isPlaying }
        fun plays() = runBlocking { app.container.library.rows(listOf(1)) }.getValue(1).plays
        assertEquals(0, plays())

        val start = SystemClock.elapsedRealtime()
        waitFor("the count", { step(200) }) { plays() > 0 }
        val heard = SystemClock.elapsedRealtime() - start
        assertTrue("counted after $heard ms", heard in 29_000..35_000)
        repeat(100) { step(200) }
        assertEquals(1, plays())
    }

    @Test
    fun theAppFindsPlaybackAgainAfterTheSystemEndsIt() {
        seed((1L..3).map { songRow(it) })
        playback.start()
        client.play(listOf(1, 2, 3), 2)
        waitFor("playback") { state.playing && state.activeId == 2L }

        playback.end()
        waitFor("the lost connection") { !state.connected }
        playback.launch()
        client.toggle()
        waitFor("the queue") { state.queue == listOf(1L, 2L, 3L) }
        assertEquals(2L, state.activeId)
    }

    @Test
    fun aQueueOfBrokenFilesStops() {
        seed((1L..4).map { songRow(it, uri = brokenSound()) })
        playback.start()
        client.setRepeatOne(true)
        client.play(listOf(1, 2, 3, 4))
        waitFor("the queue") { state.queue.size == 4 }
        waitFor("playback to give up") { !state.playing }
        rest()
        assertFalse(state.playing)
    }

    @Test
    fun editingTheQueueKeepsTheMusicGoing() {
        seed((1L..5).map { songRow(it) })
        playback.start()
        client.play(listOf(1, 2, 3, 4), 2)
        waitFor("playback") { state.activeId == 2L && controller.isPlaying }

        client.playNext(listOf(4, 5))
        waitFor("the added songs") { state.queue == listOf(1L, 2L, 4L, 5L, 3L) }
        client.place(setOf(1), null)
        waitFor("the moved song") { state.queue == listOf(2L, 4L, 5L, 3L, 1L) }
        assertEquals(2L, state.activeId)

        client.remove(setOf(2))
        waitFor("the successor") { state.activeId == 4L }
        client.shuffleQueue()
        rest()
        assertEquals(setOf(1L, 3L, 4L, 5L), state.queue.toSet())
        assertEquals(4L, state.activeId)
        assertTrue(state.playing)
    }
}
