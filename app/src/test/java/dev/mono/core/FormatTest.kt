package dev.mono.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    @Test
    fun clockShowsMinutesAndSeconds() {
        assertEquals("0:00", clock(0))
        assertEquals("0:09", clock(9_999))
        assertEquals("9:36", clock(576_000))
    }

    @Test
    fun clockShowsHoursFromOneHourUp() {
        assertEquals("59:59", clock(3_599_000))
        assertEquals("1:00:00", clock(3_600_000))
        assertEquals("2:05:07", clock(7_507_000))
    }

    @Test fun clockTreatsNegativeTimeAsZero() = assertEquals("0:00", clock(-5))

    @Test
    fun placeSplitsVolumeAndPath() {
        assertEquals(Place("primary", "Music/Rock"), place("primary:Music/Rock"))
        assertEquals(Place("1234-ABCD", ""), place("1234-ABCD:"))
        assertEquals(Place("primary", "Music"), place("primary:/Music/"))
    }

    @Test fun placeWithoutVolumeKeepsTheWholeId() = assertEquals(Place("", "Music"), place("Music"))

    @Test
    fun childJoinsWithoutALeadingSlash() {
        assertEquals("a.mp3", child("", "a.mp3"))
        assertEquals("Music/a.mp3", child("Music", "a.mp3"))
    }
}
