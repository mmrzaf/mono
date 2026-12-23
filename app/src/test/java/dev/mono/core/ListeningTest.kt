package dev.mono.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningTest {
    @Test
    fun countsAfterThirtySecondsOfALongSong() {
        val listening = Listening()
        repeat(29) { assertFalse(listening.listen(1_000, 300_000)) }
        assertFalse(listening.counted)
        assertTrue(listening.listen(1_000, 300_000))
        assertTrue(listening.counted)
        assertFalse(listening.listen(1_000, 300_000))
    }

    @Test
    fun countsAtHalfOfAShortSong() {
        val listening = Listening()
        repeat(9) { assertFalse(listening.listen(1_000, 20_000)) }
        assertTrue(listening.listen(1_000, 20_000))
    }

    @Test
    fun aStalledClockEarnsOnlyOneTick() {
        val listening = Listening()
        assertFalse(listening.listen(60_000, 300_000))
    }

    @Test
    fun resetAllowsTheNextPlayToCount() {
        val listening = Listening()
        repeat(30) { listening.listen(1_000, 300_000) }
        listening.reset()
        repeat(29) { assertFalse(listening.listen(1_000, 300_000)) }
        assertTrue(listening.listen(1_000, 300_000))
    }

    @Test
    fun unknownDurationNeverCounts() {
        val listening = Listening()
        repeat(100) { assertFalse(listening.listen(1_000, 0)) }
    }
}
