package dev.mono

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class OrderTest {
    @Test
    fun insertMovesExistingAndPreservesCurrent() {
        assertEquals(
            listOf(1L, 2L, 4L, 5L, 3L),
            Order.next(listOf(1L, 2L, 3L, 4L), 2L, listOf(4L, 5L, 2L, 5L)),
        )
        assertEquals(listOf(5L, 2L), Order.next(emptyList(), null, listOf(5L, 2L, 5L)))
    }

    @Test
    fun noImmediateReplays() {
        val history = (1L..20).toList()
        repeat(50) {
            val result = Order.shuffle((1L..50).toList(), 5L, history, Random(it))
            assertEquals(5L, result.first())
            assertTrue(result.drop(1).take(8).none { it in history })
        }
    }

    @Test
    fun stress() {
        for (size in listOf(0, 1, 2, 10000, 50000)) {
            val input = (1L..size.toLong()).toList()
            val active = input.lastOrNull()
            val expected = input.toSet()
            repeat(100) {
                val result = Order.shuffle(input, active, input.take(24), Random(it))
                assertEquals(size, result.size)
                assertEquals(expected, result.toSet())
                assertEquals(active, result.firstOrNull())
                if (size > 0) assertEquals(active, Order.centered(result, active)[size / 2])
            }
        }
    }

    @Test
    fun batchMovePreservesInternalOrder() {
        val original = (1L..5).toList()
        val chosen = setOf(2L, 3L)
        val moved = Order.move(original, chosen, 1)
        assertEquals(listOf(1L, 4L, 2L, 3L, 5L), moved)
        assertEquals(original, Order.move(moved, chosen, -1))
    }

    @Test
    fun randomEdits() {
        val rng = Random(10)
        var q = listOf<Long>()
        repeat(5000) {
            val active = q.randomOrNull(rng)
            val chosen = List(8) { rng.nextLong(100) }
            val inserted = Order.next(q, active, chosen)
            assertEquals(q.toSet() + chosen, inserted.toSet())
            assertEquals(inserted.size, inserted.distinct().size)
            q = inserted.filterNot { rng.nextInt(20) == 0 }
        }
    }

    private val songs =
        listOf(
            Song(1, "a", "a", "a.mp3", "Test", "B", "River", "Dawn", 2, 55000, 1, 1, 1),
            Song(2, "b", "b", "b.mp3", "Test", "A", "River", "Dawn", 1, 76000, 1, 1, 2),
            Song(3, "c", "c", "c.mp3", "Else", "نور", "Night", "Other", 1, 60000, 1, 1, 3),
        )

    @Test
    fun searchScopeAndOrder() {
        fun find(term: String, global: Boolean) =
            browse(songs, emptyList(), "Artist", "River", "Title", false, term, global).songs.map {
                it.id
            }
        assertEquals(listOf(2L, 1L), find("", false))
        assertTrue(find("نور", false).isEmpty())
        assertEquals(listOf(3L), find("نور", true))
        assertEquals(listOf(2L), find("B.MP3", false))
    }

    @Test
    fun playlistOrder() {
        val result =
            browse(
                songs,
                listOf(Mix("m", "Night", "3,2,9,1")),
                "Playlist",
                "m",
                "Saved order",
                false,
                "",
                false,
            )
        assertEquals(listOf(3L, 2L, 1L), result.songs.map { it.id })
    }
}
