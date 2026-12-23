package dev.mono.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseTest {
    private val songs =
        listOf(
            song(1, "B", "River", "Dawn", folder = "Test", track = 2, duration = 55_000),
            song(2, "A", "River", "Dawn", folder = "Test", track = 1, duration = 76_000),
            song(3, "نور", "Night", "Other", folder = "Else", track = 1, duration = 60_000),
        )

    private fun ids(page: Page) = page.songs.map { it.id }

    private fun run(
        query: Query,
        order: SortOrder = SortOrder.first(query.scope),
        library: List<Song> = songs,
        playlists: List<Playlist> = emptyList(),
    ) = browse(library, playlists, query, order)

    @Test
    fun songsStartWithTheNewestAddition() {
        assertEquals(listOf(3L, 2L, 1L), ids(run(Query(Grouping.Songs))))
    }

    @Test
    fun aPageCarriesTheOrderItsRowsAreIn() {
        val order = SortOrder(Sort.Title, descending = true)
        for (query in
            listOf(
                Query(Grouping.Songs),
                Query(Grouping.Artist),
                Query(Grouping.Artist, opened = "River"),
            )) assertEquals(order, run(query, order).order)
    }

    @Test
    fun searchStaysInsideTheOpenedGroupUnlessGlobal() {
        val inRiver = Query(Grouping.Artist, opened = "River", term = "نور")
        assertTrue(run(inRiver).songs.isEmpty())
        assertEquals(listOf(3L), ids(run(inRiver.copy(global = true))))
    }

    @Test
    fun searchMatchesTitleArtistAndFilenameWithoutCase() {
        assertEquals(listOf(2L), ids(run(Query(Grouping.Songs, term = "a.MP3"))))
        assertEquals(listOf(3L), ids(run(Query(Grouping.Songs, term = "NIGHT"))))
    }

    @Test
    fun searchIgnoresPersianAndArabicLetterVariants() {
        val library = listOf(song(1, "كتاب"), song(2, "Other"))
        assertEquals(listOf(1L), ids(run(Query(Grouping.Songs, term = "کتاب"), library = library)))
    }

    @Test
    fun searchIgnoresAccents() {
        val library = listOf(song(1, "Café del Mar"))
        assertEquals(listOf(1L), ids(run(Query(Grouping.Songs, term = "cafe"), library = library)))
    }

    @Test
    fun groupSearchKeepsAWholeGroupWhenItsNameMatches() {
        val page = run(Query(Grouping.Artist, term = "river"))
        assertEquals(listOf("River"), page.groups.map { it.name })
        assertEquals(2, page.groups.single().songs.size)
    }

    @Test
    fun groupSearchNarrowsToMatchingSongs() {
        val page = run(Query(Grouping.Artist, term = "نور"))
        assertEquals(listOf("Night"), page.groups.map { it.name })
    }

    @Test
    fun groupsSortAlphabeticallyAndByCount() {
        val query = Query(Grouping.Artist)
        assertEquals(listOf("Night", "River"), run(query).groups.map { it.name })
        val byCount = run(query, SortOrder(Sort.Count, descending = true))
        assertEquals(listOf("River", "Night"), byCount.groups.map { it.name })
    }

    @Test
    fun numbersInNamesSortByCounting() {
        val names = listOf("Disc 10", "Disc 2", "Disc 007", "Disc 1")
        val library = names.mapIndexed { i, name -> song(i + 1L, title = name, artist = name) }
        val expected = listOf("Disc 1", "Disc 2", "Disc 007", "Disc 10")
        val titles = run(Query(Grouping.Songs), SortOrder(Sort.Title, false), library).songs
        assertEquals(expected, titles.map { it.title })
        assertEquals(
            expected,
            run(Query(Grouping.Artist), library = library).groups.map { it.name },
        )
    }

    @Test
    fun unnamedGroupsSortLast() {
        val library = songs + song(4, "X", artist = "")
        assertEquals("", run(Query(Grouping.Artist), library = library).groups.last().name)
    }

    @Test
    fun albumKeepsTrackOrderByDefault() {
        val page = run(Query(Grouping.Album, opened = "Dawn\u0000River"))
        assertEquals(listOf(2L, 1L), ids(page))
    }

    @Test
    fun sameAlbumNameByDifferentArtistsStaysApart() {
        val library =
            listOf(
                song(1, artist = "One", album = "Hits"),
                song(2, artist = "Two", album = "Hits"),
                song(3, artist = "One", album = "Hits"),
            )
        val groups = run(Query(Grouping.Album), library = library).groups
        assertEquals(setOf("Hits · One", "Hits · Two"), groups.map { it.name }.toSet())
    }

    @Test
    fun albumArtistWinsOverTrackArtist() {
        val library =
            listOf(
                song(1, artist = "Guest", album = "Hits", albumArtist = "Host"),
                song(2, artist = "Host", album = "Hits"),
            )
        assertEquals(1, run(Query(Grouping.Album), library = library).groups.size)
    }

    @Test
    fun playlistKeepsSavedOrderAndDropsMissingSongs() {
        val mix = Playlist("m", "Night", listOf(3, 2, 9, 1))
        val page = run(Query(Grouping.Playlist, opened = "m"), playlists = listOf(mix))
        assertEquals(listOf(3L, 2L, 1L), ids(page))
        val reversed =
            run(
                Query(Grouping.Playlist, opened = "m"),
                SortOrder(Sort.Saved, descending = true),
                playlists = listOf(mix),
            )
        assertEquals(listOf(1L, 2L, 3L), ids(reversed))
    }

    @Test
    fun emptyPlaylistsStayVisible() {
        val page =
            run(Query(Grouping.Playlist), playlists = listOf(Playlist("m", "Empty", emptyList())))
        assertEquals(listOf("Empty"), page.groups.map { it.name })
        assertTrue(page.songs.isEmpty())
    }

    @Test
    fun tiesBreakByIdBothWays() {
        val library = listOf(song(1, plays = 3), song(2, plays = 3), song(3, plays = 9))
        val asc = run(Query(Grouping.Songs), SortOrder(Sort.MostPlayed, false), library)
        val desc = run(Query(Grouping.Songs), SortOrder(Sort.MostPlayed, true), library)
        assertEquals(listOf(1L, 2L, 3L), ids(asc))
        assertEquals(listOf(3L, 1L, 2L), ids(desc))
    }

    @Test
    fun anOpenedMissingGroupIsEmpty() {
        val page = run(Query(Grouping.Artist, opened = "Gone"))
        assertTrue(page.opened == null && page.songs.isEmpty())
    }
}
