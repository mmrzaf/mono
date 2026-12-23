package dev.mono.core

/**
 * The songs picked across every view, in the order they were picked. Group picks append the group's
 * songs in displayed order, and a song picked twice keeps its first place.
 */
data class Selection(val ids: Set<Long> = emptySet()) {
    val size
        get() = ids.size

    operator fun contains(id: Long) = id in ids

    fun countIn(group: List<Song>) = if (ids.isEmpty()) 0 else group.count { it.id in ids }

    /** Adds [songs] unless all of them are already selected, in which case it removes them. */
    fun toggle(songs: List<Song>): Selection {
        val picked = songs.map { it.id }
        return if (ids.containsAll(picked)) Selection(ids - picked.toSet())
        else Selection(LinkedHashSet(ids).apply { addAll(picked) })
    }

    fun add(songs: List<Song>) = Selection(LinkedHashSet(ids).apply { addAll(songs.map { it.id }) })
}
