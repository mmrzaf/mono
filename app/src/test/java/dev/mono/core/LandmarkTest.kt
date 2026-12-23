package dev.mono.core

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LandmarkTest {
    private fun first(song: Song, sort: Sort) =
        browse(listOf(song), emptyList(), Query(Grouping.Songs), SortOrder(sort, false))
            .landmark(0, ZoneOffset.UTC)

    @Test
    fun namesShowTheirFirstLetter() {
        assertEquals("R", first(song(1, title = "roads"), Sort.Title))
        assertEquals("O", first(song(1, title = "Ölmez Ağaç"), Sort.Title))
        assertEquals("ن", first(song(1, title = "نور"), Sort.Title))
    }

    @Test
    fun numbersAndMissingNamesShareOnePlace() {
        assertEquals("#", first(song(1, title = "99 Luftballons"), Sort.Title))
        assertEquals("#", first(song(1, artist = ""), Sort.Artist))
    }

    @Test
    fun otherOrdersShowTheirOwnValue() {
        val song = song(1, duration = 76_000, plays = 12, added = 1_797_984_000_000)
        assertEquals("1:16", first(song, Sort.Duration))
        assertEquals("12", first(song, Sort.MostPlayed))
        assertEquals("Dec 2026", first(song, Sort.RecentlyAdded))
    }

    @Test
    fun groupsShowTheirLetterOrTheirSize() {
        val songs = listOf(song(1, artist = "Air"), song(2, artist = "Air"))
        val query = Query(Grouping.Artist)
        val byName = browse(songs, emptyList(), query, SortOrder(Sort.Alphabetical, false))
        val byCount = browse(songs, emptyList(), query, SortOrder(Sort.Count, true))
        assertEquals("A", byName.landmark(0))
        assertEquals("2", byCount.landmark(0))
    }

    @Test
    fun aRowPastTheEndHasNone() {
        assertNull(
            browse(emptyList(), emptyList(), Query(Grouping.Songs), SortOrder.first(Scope.Songs))
                .landmark(0)
        )
    }
}
