package dev.mono.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanTest {
    @Test
    fun anUntouchedFileKeepsItsTags() = assertTrue(unchanged("a.mp3", 10, 500, "a.mp3", 10, 500))

    @Test
    fun anyChangeReadsTheFileAgain() {
        assertFalse(unchanged("a.mp3", 10, 500, "b.mp3", 10, 500))
        assertFalse(unchanged("a.mp3", 10, 500, "a.mp3", 11, 500))
        assertFalse(unchanged("a.mp3", 10, 500, "a.mp3", 10, 501))
    }

    @Test
    fun anUnknownModifiedTimeAlwaysReads() =
        assertFalse(unchanged("a.mp3", 0, 500, "a.mp3", 0, 500))
}
