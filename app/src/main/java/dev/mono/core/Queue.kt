package dev.mono.core

import kotlin.random.Random

/** Pure order calculations for the circular queue. The player supplies the current id. */
object Queue {
    /** How many entries after the start count as "the first few" when recent songs are deferred. */
    private const val HEAD = 8

    /**
     * Moves or inserts [chosen] right after [current], keeping their order. The current song is
     * ignored and duplicates collapse to the first occurrence.
     */
    fun insertNext(ids: List<Long>, current: Long?, chosen: List<Long>): List<Long> {
        val batch = chosen.toCollection(linkedSetOf()).apply { remove(current) }
        val remaining = ids.filterNot { it in batch }.toMutableList()
        remaining.addAll(remaining.indexOf(current) + 1, batch)
        return remaining
    }

    fun remove(ids: List<Long>, chosen: Set<Long>): List<Long> = ids.filterNot { it in chosen }

    /** Moves each chosen entry one step per unit of [delta], keeping the chosen block's order. */
    fun move(ids: List<Long>, chosen: Set<Long>, delta: Int): List<Long> {
        val result = ids.toMutableList()
        for (i in if (delta < 0) result.indices else result.indices.reversed()) {
            val to = i + delta
            if (to in result.indices && result[i] in chosen && result[to] !in chosen)
                java.util.Collections.swap(result, i, to)
        }
        return result
    }

    /**
     * Gathers [chosen], in the order they have now, right before [anchor], or at the end when
     * [anchor] is null. A chosen anchor stands for the gap it is next to. Nothing moves when the
     * anchor is gone.
     */
    fun place(ids: List<Long>, chosen: Set<Long>, anchor: Long?): List<Long> {
        val at = if (anchor == null) ids.size else ids.indexOf(anchor)
        if (at < 0) return ids
        val (before, after) = ids.subList(0, at) to ids.subList(at, ids.size)
        return before.filterNot { it in chosen } +
            ids.filter { it in chosen } +
            after.filterNot { it in chosen }
    }

    /**
     * Like [move], but steps over entries outside [shown]. A playlist keeps entries the listener
     * cannot see, such as missing files, and a move past one of those would look like nothing
     * happened.
     */
    fun moveShown(ids: List<Long>, shown: Set<Long>, chosen: Set<Long>, delta: Int): List<Long> {
        val moved = move(ids.filter { it in shown }, chosen, delta).iterator()
        return ids.map { if (it in shown) moved.next() else it }
    }

    /**
     * Puts the entries of [removed] that are gone from [ids] back after the neighbour they followed
     * in [before], leaving every later change to [ids] alone.
     */
    fun putBack(ids: List<Long>, before: List<Long>, removed: Set<Long>): List<Long> {
        val present = ids.toSet()
        val followers = HashMap<Long?, MutableList<Long>>()
        var neighbour: Long? = null
        for (id in before) {
            if (id in present) neighbour = id
            else if (id in removed) followers.getOrPut(neighbour) { mutableListOf() } += id
        }
        return followers[null].orEmpty() + ids.flatMap { listOf(it) + followers[it].orEmpty() }
    }

    /** The position [delta] steps from [index], wrapping at both ends. */
    fun step(index: Int, size: Int, delta: Int): Int = Math.floorMod(index + delta, size)

    /** The first entry after [index] that survives removing [removed], going round the circle. */
    fun successor(ids: List<Long>, removed: Set<Long>, index: Int): Long? {
        for (offset in 1..ids.size) {
            val candidate = ids[step(index, ids.size, offset)]
            if (candidate !in removed) return candidate
        }
        return null
    }

    /** A fresh random order of [ids] with songs from [recent] kept out of the first few places. */
    fun shuffled(ids: List<Long>, recent: Collection<Long>, rng: Random = Random.Default) =
        spread(ids.distinct(), recent, rng)

    /**
     * Rearranges every entry except [current], which keeps its place in the queue. Recent songs
     * avoid the first few entries that will play after it.
     */
    fun reshuffled(
        ids: List<Long>,
        current: Long?,
        recent: Collection<Long>,
        rng: Random = Random.Default,
    ): List<Long> {
        val at = ids.indexOf(current)
        if (at < 0) return shuffled(ids, recent, rng)
        val others = spread(ids.filterNot { it == current }, recent, rng)
        val result = arrayOfNulls<Long>(ids.size)
        result[at] = current
        others.forEachIndexed { i, id -> result[(at + 1 + i) % ids.size] = id }
        return result.map { checkNotNull(it) }
    }

    private fun spread(ids: List<Long>, recent: Collection<Long>, rng: Random): List<Long> {
        val (late, fresh) = ids.partition { it in recent }
        val result = fresh.shuffled(rng).toMutableList()
        val margin = minOf(result.size, HEAD)
        late.shuffled(rng).forEach { result.add(rng.nextInt(margin, result.size + 1), it) }
        return result
    }
}
