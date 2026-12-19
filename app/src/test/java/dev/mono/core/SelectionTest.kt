package dev.mono.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionTest {
    private fun songs(range: LongRange) = range.map { song(it) }

    @Test
    fun countsUniqueSongsAcrossViews() {
        val bonobo = songs(1L..20)
        val portishead = songs(21L..35)
        val floyd = songs(36L..38)
        var selection = Selection().toggle(bonobo).toggle(portishead)
        assertEquals(35, selection.size)
        selection = selection.toggle(floyd.take(3)).toggle(bonobo.take(0))
        assertEquals(38, selection.size)
    }

    @Test
    fun overlappingPicksKeepTheFirstPlace() {
        val a = songs(1L..3)
        val selection = Selection().toggle(a).add(listOf(song(9), song(2)))
        assertEquals(listOf(1L, 2L, 3L, 9L), selection.ids.toList())
    }

    @Test
    fun togglingAFullGroupRemovesItAndPartialAddsTheRest() {
        val group = songs(1L..4)
        val partial = Selection().toggle(group.take(2))
        assertEquals(2, partial.countIn(group))
        val full = partial.toggle(group)
        assertEquals(4, full.size)
        assertEquals(0, full.toggle(group).size)
    }

    @Test
    fun groupPicksKeepDisplayedOrder() {
        val first = listOf(song(5), song(3))
        val second = listOf(song(4), song(1))
        assertEquals(listOf(5L, 3L, 4L, 1L), Selection().toggle(first).toggle(second).ids.toList())
    }

    @Test
    fun containsReportsMembership() {
        val selection = Selection().toggle(listOf(song(1)))
        assertTrue(1L in selection)
        assertFalse(2L in selection)
    }
}
