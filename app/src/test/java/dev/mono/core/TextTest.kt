package dev.mono.core

import org.junit.Assert.assertEquals
import org.junit.Test

class TextTest {
    @Test
    fun foldRemovesCaseAccentsAndJoiners() {
        assertEquals("cafe del mar", fold("Café Del MAR"))
        assertEquals("میخواهم", fold("می‌خواهم"))
    }

    @Test
    fun foldUnifiesPersianAndArabicLetters() {
        assertEquals(fold("کتاب"), fold("كتاب"))
        assertEquals(fold("علی"), fold("علي"))
    }

    @Test
    fun foldUnifiesDigits() {
        assertEquals("2026", fold("٢٠٢٦"))
        assertEquals("2026", fold("۲۰۲۶"))
    }

    @Test
    fun foldDropsArabicVowelMarks() {
        assertEquals(fold("محمد"), fold("مُحَمَّد"))
    }

    @Test
    fun clockSwitchesToHoursAtOneHour() {
        assertEquals("0:00", clock(-5))
        assertEquals("0:09", clock(9_999))
        assertEquals("59:59", clock(3_599_000))
        assertEquals("1:00:00", clock(3_600_000))
        assertEquals("2:03:04", clock(7_384_000))
    }

    @Test
    fun placeSplitsVolumeAndPath() {
        assertEquals(Place("primary", "Music/Rock"), place("primary:Music/Rock"))
        assertEquals(Place("1234-ABCD", ""), place("1234-ABCD:"))
        assertEquals(Place("", "/storage/x"), place("/storage/x"))
        assertEquals("Music/Rock", child("Music", "Rock"))
        assertEquals("Rock", child("", "Rock"))
    }

    @Test
    fun unchangedNeedsEverythingToMatch() {
        assertEquals(true, unchanged("a.mp3", 5, 10, "a.mp3", 5, 10))
        assertEquals(false, unchanged("a.mp3", 5, 10, "b.mp3", 5, 10))
        assertEquals(false, unchanged("a.mp3", 5, 10, "a.mp3", 6, 10))
        assertEquals(false, unchanged("a.mp3", 5, 10, "a.mp3", 5, 11))
        assertEquals(false, unchanged("a.mp3", 0, 10, "a.mp3", 0, 10))
    }
}
