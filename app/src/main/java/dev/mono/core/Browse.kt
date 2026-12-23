package dev.mono.core

import java.text.CollationKey
import java.text.Collator

data class Playlist(val id: String, val name: String, val songIds: List<Long>)

data class Group(val key: String, val name: String, val songs: List<Song>)

/** What the listener asked to see. [opened] is the key of the group being browsed, if any. */
data class Query(
    val grouping: Grouping,
    val opened: String? = null,
    val term: String = "",
    val global: Boolean = false,
) {
    val scope: Scope
        get() =
            when {
                global || grouping == Grouping.Songs -> Scope.Songs
                opened == null -> Scope.Groups
                else -> grouping.scope
            }
}

/**
 * The answer to a [Query]. A grouped page lists [groups] and [songs] holds their songs in the
 * displayed order; any other page only has [songs]. [opened] is the group being browsed.
 */
data class Page(
    val query: Query,
    /** The order the rows are in, so the screen never pairs new controls with old rows. */
    val order: SortOrder,
    val opened: Group?,
    val groups: List<Group>,
    val songs: List<Song>,
) {
    val grouped
        get() = query.scope == Scope.Groups
}

private val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }

private val NUMBER = Regex("[0-9]+")
private const val DIGITS = 12

/**
 * What a name sorts by: the listener's alphabet, with numbers in counting order so that 2 comes
 * before 10. Sorting ten thousand names compares each many times, so the work is done once here.
 */
private fun sortKey(name: String): CollationKey =
    collator.getCollationKey(name.replace(NUMBER) { it.value.trimStart('0').padStart(DIGITS, '0') })

/** [songs] must already be limited to the ones the listener may see. */
fun browse(songs: List<Song>, playlists: List<Playlist>, query: Query, order: SortOrder): Page {
    val needle = fold(query.term.trim())

    fun Song.matches() = needle.isEmpty() || needle in this.needle

    if (query.scope == Scope.Songs)
        return Page(query, order, null, emptyList(), ordered(songs.filter { it.matches() }, order))
    val groups = groupsOf(songs, playlists, query.grouping)
    val key = query.opened
    if (key != null) {
        val group = groups.find { it.key == key }
        val shown = group?.songs.orEmpty().filter { it.matches() }
        return Page(query, order, group, emptyList(), ordered(shown, order))
    }
    val shown =
        if (needle.isEmpty()) groups
        else
            groups.mapNotNull { g ->
                val items = if (needle in fold(g.name)) g.songs else g.songs.filter { it.matches() }
                if (items.isEmpty()) null else g.copy(songs = items)
            }
    val sorted = orderedGroups(shown, order)
    return Page(query, order, null, sorted, sorted.flatMap { it.songs }.distinctBy { it.id })
}

private fun groupsOf(songs: List<Song>, playlists: List<Playlist>, grouping: Grouping) =
    when (grouping) {
        Grouping.Songs -> emptyList()
        Grouping.Artist -> songs.groupBy { it.artist }.map { Group(it.key, it.key, it.value) }
        Grouping.Folder -> songs.groupBy { it.folder }.map { Group(it.key, it.key, it.value) }
        Grouping.Album -> albums(songs)
        Grouping.Playlist -> {
            val byId = songs.associateBy { it.id }
            playlists.map { p -> Group(p.id, p.name, p.songIds.mapNotNull(byId::get)) }
        }
    }

/** Albums are told apart by artist too, so two "Greatest Hits" never merge. */
private fun albums(songs: List<Song>): List<Group> {
    fun Song.owner() = albumArtist.ifBlank { artist }

    val byAlbum = songs.groupBy { if (it.album.isBlank()) "" else "${it.album}\u0000${it.owner()}" }
    val sharedTitles = byAlbum.values.groupingBy { it.first().album }.eachCount()
    return byAlbum.map { (key, list) ->
        val first = list.first()
        val shared = first.album.isNotBlank() && sharedTitles.getValue(first.album) > 1
        val name =
            if (shared && first.owner().isNotBlank()) "${first.album} · ${first.owner()}"
            else first.album
        Group(key, name, list)
    }
}

/** Groups by name or by size. Unnamed groups count as the last name. */
private fun orderedGroups(groups: List<Group>, order: SortOrder): List<Group> {
    val keys = groups.associate { it.key to sortKey(it.name) }
    val byName = compareBy<Group> { it.name.isBlank() }.thenBy { keys.getValue(it.key) }
    val base =
        if (order.sort == Sort.Count) compareBy<Group> { it.songs.size }.then(byName) else byName
    return groups.sortedWith(if (order.descending) base.reversed() else base)
}

private fun ordered(songs: List<Song>, order: SortOrder): List<Song> {
    if (order.sort == Sort.Saved) return if (order.descending) songs.reversed() else songs

    fun by(name: (Song) -> String): Comparator<Song> {
        val keys = songs.associate { it.id to sortKey(name(it)) }
        return compareBy { keys.getValue(it.id) }
    }
    val base =
        when (order.sort) {
            Sort.MostPlayed -> compareBy<Song> { it.plays }
            Sort.Title -> by { it.title }
            Sort.Artist -> by { it.artist }
            Sort.Filename -> by { it.file }
            Sort.Duration -> compareBy { it.duration }
            Sort.Track -> compareBy { it.track }
            else -> compareBy { it.added }
        }
    return songs.sortedWith((if (order.descending) base.reversed() else base).thenBy { it.id })
}
