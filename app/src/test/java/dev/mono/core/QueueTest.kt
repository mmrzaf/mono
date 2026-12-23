package dev.mono.core

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueTest {
    @Test
    fun playNextMatchesTheWorkedExample() {
        assertEquals(
            listOf(1L, 2L, 4L, 5L, 3L),
            Queue.insertNext(listOf(1, 2, 3, 4), 2, listOf(4, 5)),
        )
    }

    @Test
    fun playNextIgnoresTheCurrentSongAndDuplicates() {
        assertEquals(
            listOf(1L, 2L, 4L, 5L, 3L),
            Queue.insertNext(listOf(1, 2, 3, 4), 2, listOf(4, 5, 2, 5)),
        )
    }

    @Test
    fun playNextWithoutAQueueBuildsOne() {
        assertEquals(listOf(5L, 2L), Queue.insertNext(emptyList(), null, listOf(5, 2, 5)))
    }

    @Test
    fun movingABlockKeepsItsInternalOrder() {
        val original = (1L..5).toList()
        val moved = Queue.move(original, setOf(2, 3), 1)
        assertEquals(listOf(1L, 4L, 2L, 3L, 5L), moved)
        assertEquals(original, Queue.move(moved, setOf(2, 3), -1))
    }

    @Test
    fun movingAtTheEdgeDoesNothing() {
        val original = listOf(1L, 2L, 3L)
        assertEquals(original, Queue.move(original, setOf(1), -1))
        assertEquals(original, Queue.move(original, setOf(3), 1))
    }

    @Test
    fun placingGathersTheChosenEntriesAtTheGap() {
        val ids = (1L..6).toList()
        assertEquals(listOf(1L, 5L, 2L, 3L, 4L, 6L), Queue.place(ids, setOf(5), 2))
        assertEquals(listOf(1L, 3L, 2L, 6L, 4L, 5L), Queue.place(ids, setOf(6, 2), 4))
        assertEquals(listOf(1L, 3L, 4L, 5L, 6L, 2L), Queue.place(ids, setOf(2), null))
    }

    @Test
    fun placingOnAChosenEntryUsesTheGapBesideIt() {
        val ids = (1L..6).toList()
        assertEquals(listOf(1L, 3L, 2L, 5L, 4L, 6L), Queue.place(ids, setOf(2, 5), 4))
        assertEquals(listOf(1L, 3L, 4L, 2L, 5L, 6L), Queue.place(ids, setOf(2, 5), 5))
        assertEquals(ids, Queue.place(ids, setOf(3), 3))
    }

    @Test
    fun placingBeforeAMissingEntryDoesNothing() {
        val ids = (1L..3).toList()
        assertEquals(ids, Queue.place(ids, setOf(1), 9))
    }

    @Test
    fun aMoveStepsOverEntriesTheListenerCannotSee() {
        // 9 is a missing file between 1 and 2, so moving 2 up must still pass 1.
        val ids = listOf(1L, 9L, 2L, 3L)
        val shown = setOf(1L, 2L, 3L)
        assertEquals(listOf(2L, 9L, 1L, 3L), Queue.moveShown(ids, shown, setOf(2), -1))
        assertEquals(listOf(1L, 9L, 3L, 2L), Queue.moveShown(ids, shown, setOf(2), 1))
        assertEquals(ids, Queue.moveShown(ids, shown, setOf(1), -1))
    }

    @Test
    fun puttingBackRestoresTheOriginalOrder() {
        val before = (1L..6).toList()
        for (removed in
            listOf(setOf(1L), setOf(6L), setOf(2L, 3L), setOf(1L, 4L, 6L), before.toSet())) {
            val after = Queue.remove(before, removed)
            assertEquals(before, Queue.putBack(after, before, removed))
        }
    }

    @Test
    fun puttingBackKeepsLaterEdits() {
        val before = listOf(1L, 2L, 3L, 4L)
        // After 2 was removed, 4 moved to the front, 3 was deleted and 7 was added.
        assertEquals(listOf(4L, 1L, 2L, 7L), Queue.putBack(listOf(4, 1, 7), before, setOf(2)))
        assertEquals(listOf(1L, 2L), Queue.putBack(listOf(1, 2), before, setOf(2)))
    }

    @Test
    fun stepWrapsAtBothEnds() {
        assertEquals(0, Queue.step(2, 3, 1))
        assertEquals(2, Queue.step(0, 3, -1))
        assertEquals(0, Queue.step(0, 1, 1))
        assertEquals(0, Queue.step(0, 1, -1))
    }

    @Test
    fun successorSkipsRemovedEntriesAndWraps() {
        val ids = listOf(1L, 2L, 3L, 4L)
        assertEquals(3L, Queue.successor(ids, setOf(2), 0))
        assertEquals(3L, Queue.successor(ids, setOf(1, 2), 0))
        assertEquals(1L, Queue.successor(ids, setOf(4), 3))
        assertNull(Queue.successor(ids, setOf(1, 2, 3, 4), 1))
        assertNull(Queue.successor(emptyList(), emptySet(), 0))
    }

    @Test
    fun reshuffleKeepsTheCurrentSongInPlace() {
        val ids = (1L..20).toList()
        repeat(50) {
            val result = Queue.reshuffled(ids, 7, emptyList(), Random(it))
            assertEquals(ids.toSet(), result.toSet())
            assertEquals(ids.size, result.size)
            assertEquals(7L, result[ids.indexOf(7)])
        }
    }

    @Test
    fun reshuffleKeepsRecentSongsOutOfTheFirstFewEntries() {
        val ids = (1L..50).toList()
        val recent = (1L..20).toList()
        repeat(50) {
            val result = Queue.reshuffled(ids, 30, recent, Random(it))
            val after = (1..8).map { step -> result[(29 + step) % 50] }
            assertTrue(after.none { id -> id in recent })
        }
    }

    @Test
    fun shuffledStartKeepsMembershipAndDefersRecent() {
        val ids = (1L..40).toList()
        val recent = (1L..10).toList()
        repeat(50) {
            val result = Queue.shuffled(ids, recent, Random(it))
            assertEquals(ids.toSet(), result.toSet())
            assertTrue(result.take(8).none { id -> id in recent })
        }
    }

    @Test
    fun shuffledStartDropsDuplicates() {
        assertEquals(setOf(1L, 2L), Queue.shuffled(listOf(1, 2, 2, 1), emptyList()).toSet())
        assertEquals(2, Queue.shuffled(listOf(1, 2, 2, 1), emptyList()).size)
    }

    @Test
    fun shuffleKeepsEveryIdAtScale() {
        for (size in listOf(0, 1, 2, 10_000, 50_000)) {
            val ids = (1L..size.toLong()).toList()
            val current = ids.lastOrNull()
            repeat(20) {
                val result = Queue.reshuffled(ids, current, ids.take(24), Random(it))
                assertEquals(size, result.size)
                assertEquals(ids.toSet(), result.toSet())
                if (current != null) assertEquals(current, result[size - 1])
            }
        }
    }

    @Test
    fun randomEditsKeepIdsUniqueAndValid() {
        val rng = Random(10)
        var queue = listOf<Long>()
        repeat(5000) {
            val current = queue.randomOrNull(rng)
            val chosen = List(8) { rng.nextLong(100) }
            queue = Queue.insertNext(queue, current, chosen)
            assertEquals(queue.size, queue.distinct().size)
            assertTrue(chosen.all { it in queue })
            if (queue.size > 3)
                queue = Queue.move(queue, setOf(queue[1], queue[2]), rng.nextInt(-1, 2))
            queue = Queue.remove(queue, queue.filter { rng.nextInt(20) == 0 }.toSet())
            assertEquals(queue.size, queue.distinct().size)
        }
    }

    @Test
    fun aFullRotationVisitsEveryEntryOnce() {
        val ids = (1L..6).toList()
        var at = 2
        val seen = mutableListOf<Long>()
        repeat(ids.size) {
            seen += ids[at]
            at = Queue.step(at, ids.size, 1)
        }
        assertEquals(ids.toSet(), seen.toSet())
        assertEquals(2, at)
    }
}
