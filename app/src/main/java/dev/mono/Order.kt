package dev.mono

import kotlin.random.Random

/** Pure order operations. The player supplies the current ID independently. */
object Order {
    fun next(ids: List<Long>, current: Long?, chosen: List<Long>): List<Long> {
        val batch = chosen.toCollection(linkedSetOf()).apply { remove(current) }
        val remaining = ids.filterNot { it in batch }.toMutableList()
        remaining.addAll(remaining.indexOf(current) + 1, batch)
        return remaining
    }

    fun shuffle(
        ids: List<Long>,
        current: Long?,
        recent: Collection<Long>,
        rng: Random = Random.Default,
    ): List<Long> {
        val (late, fresh) = ids.distinct().filterNot { it == current }.partition { it in recent }
        val result = fresh.shuffled(rng).toMutableList()
        val margin = minOf(result.size, 8)
        late.shuffled(rng).forEach { result.add(rng.nextInt(margin, result.size + 1), it) }
        if (current != null && current in ids) result.add(0, current)
        return result
    }

    fun centered(ids: List<Long>, current: Long?): List<Long> {
        val pos = ids.indexOf(current)
        if (pos < 0) return ids
        val start = (pos + ids.size - ids.size / 2) % ids.size
        return ids.drop(start) + ids.take(start)
    }

    fun move(ids: List<Long>, chosen: Set<Long>, delta: Int): List<Long> {
        val result = ids.toMutableList()
        for (i in if (delta < 0) result.indices else result.indices.reversed()) {
            val to = i + delta
            if (to in result.indices && result[i] in chosen && result[to] !in chosen)
                java.util.Collections.swap(result, i, to)
        }
        return result
    }
}
