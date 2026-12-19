package dev.mono.core

/** How the library is grouped. [Songs] means ungrouped. */
enum class Grouping(val scope: Scope) {
    Songs(Scope.Songs),
    Artist(Scope.Artist),
    Album(Scope.Album),
    Folder(Scope.Folder),
    Playlist(Scope.Playlist),
}

enum class Sort(val descendingFirst: Boolean = false) {
    Alphabetical,
    Count,
    RecentlyAdded(descendingFirst = true),
    MostPlayed(descendingFirst = true),
    Title,
    Artist,
    Filename,
    Duration,
    Track,
    Saved,
}

private val SONG_SORTS =
    listOf(
        Sort.RecentlyAdded,
        Sort.MostPlayed,
        Sort.Title,
        Sort.Artist,
        Sort.Filename,
        Sort.Duration,
    )

/**
 * A list the listener can sort. Each scope remembers its own sort and offers the sorts that mean
 * something there.
 */
enum class Scope(val sorts: List<Sort>) {
    Groups(listOf(Sort.Alphabetical, Sort.Count)),
    Songs(SONG_SORTS),
    Artist(SONG_SORTS - Sort.Artist),
    Album(listOf(Sort.Track) + SONG_SORTS),
    Folder(SONG_SORTS),
    Playlist(listOf(Sort.Saved) + SONG_SORTS),
}

data class SortOrder(val sort: Sort, val descending: Boolean) {
    companion object {
        fun first(scope: Scope) = of(scope.sorts.first())

        fun of(sort: Sort) = SortOrder(sort, sort.descendingFirst)
    }
}
