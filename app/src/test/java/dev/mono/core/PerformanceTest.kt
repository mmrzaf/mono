package dev.mono.core

import kotlin.random.Random
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The product limits for a library of ten thousand songs. Each measurement is the best of several
 * runs after a warm-up, so a noisy machine does not fail a correct implementation.
 */
class PerformanceTest {
    private val songs =
        List(10_000) {
            song(
                it.toLong(),
                title = "Track ${it * 7 % 10_000}",
                artist = "Artist ${it % 400}",
                album = "Album ${it % 900}",
                folder = "Music/Folder ${it % 60}",
            )
        }
    private val ids = songs.map { it.id }

    private fun bestMillis(block: () -> Unit): Double {
        repeat(WARM_UP) { block() }
        return (1..RUNS).minOf {
            val start = System.nanoTime()
            block()
            (System.nanoTime() - start) / 1e6
        }
    }

    private fun assertUnder(limit: Long, name: String, block: () -> Unit) {
        val took = bestMillis(block)
        assertTrue("$name took $took ms, the limit is $limit ms", took < limit)
    }

    @Test
    fun shufflingTenThousandIdsTakesUnderFiftyMilliseconds() =
        assertUnder(50, "shuffle") { Queue.shuffled(ids, ids.take(24), Random(1)) }

    @Test
    fun reshufflingTheQueueTakesUnderFiftyMilliseconds() =
        assertUnder(50, "reshuffle") { Queue.reshuffled(ids, ids[5_000], ids.take(24), Random(1)) }

    @Test
    fun queueEditsOnTenThousandIdsTakeUnderFiftyMilliseconds() {
        val chosen = ids.filter { it % 50L == 0L }.toSet()
        assertUnder(50, "insert next") { Queue.insertNext(ids, ids[100], chosen.toList()) }
        assertUnder(50, "move") { Queue.move(ids, chosen, 1) }
        assertUnder(50, "remove") { Queue.remove(ids, chosen) }
        assertUnder(50, "put back") { Queue.putBack(Queue.remove(ids, chosen), ids, chosen) }
    }

    @Test
    fun searchingTheWholeLibraryTakesUnderOneHundredMilliseconds() {
        val order = SortOrder.first(Scope.Songs)
        for (term in listOf("track 42", "artist 1", "zzz", "")) {
            val query = Query(Grouping.Songs, term = term)
            assertUnder(100, "search \"$term\"") { browse(songs, emptyList(), query, order) }
        }
    }

    @Test
    fun sortingTheWholeLibraryByNameTakesUnderTwoHundredMilliseconds() {
        val query = Query(Grouping.Songs)
        assertUnder(200, "sort by title") {
            browse(songs, emptyList(), query, SortOrder(Sort.Title, false))
        }
    }

    @Test
    fun searchingGroupedViewsTakesUnderOneHundredMilliseconds() {
        for (grouping in listOf(Grouping.Artist, Grouping.Album, Grouping.Folder)) {
            val query = Query(grouping, term = "track 4")
            val order = SortOrder.first(Scope.Groups)
            assertUnder(100, "search in $grouping") { browse(songs, emptyList(), query, order) }
        }
    }

    @Test
    fun foldingEveryTitleTakesUnderOneHundredMilliseconds() =
        assertUnder(100, "fold") { songs.forEach { fold("${it.title} ${it.artist} ${it.file}") } }

    private companion object {
        const val WARM_UP = 3
        const val RUNS = 7
    }
}
