package dev.mono.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptionsTest {
    @Test
    fun everyScopeStartsWithItsDefaultSort() {
        assertEquals(SortOrder(Sort.RecentlyAdded, true), SortOrder.first(Scope.Songs))
        assertEquals(SortOrder(Sort.Alphabetical, false), SortOrder.first(Scope.Groups))
        assertEquals(Sort.Track, SortOrder.first(Scope.Album).sort)
        assertEquals(Sort.Saved, SortOrder.first(Scope.Playlist).sort)
    }

    @Test
    fun countsAndDatesStartDescending() {
        assertTrue(SortOrder.of(Sort.MostPlayed).descending)
        assertTrue(SortOrder.of(Sort.RecentlyAdded).descending)
        assertFalse(SortOrder.of(Sort.Title).descending)
    }

    @Test
    fun anArtistsSongsCannotBeSortedByArtist() {
        assertFalse(Sort.Artist in Scope.Artist.sorts)
        assertTrue(Sort.Artist in Scope.Songs.sorts)
    }

    @Test
    fun groupingMapsToItsScope() {
        assertEquals(Scope.Songs, Grouping.Songs.scope)
        assertEquals(Scope.Album, Grouping.Album.scope)
        assertEquals(Scope.Groups, Query(Grouping.Album).scope)
        assertEquals(Scope.Album, Query(Grouping.Album, opened = "x").scope)
        assertEquals(Scope.Songs, Query(Grouping.Album, opened = "x", global = true).scope)
    }
}
