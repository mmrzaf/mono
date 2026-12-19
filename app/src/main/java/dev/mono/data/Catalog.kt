package dev.mono.data

import androidx.room.Database
import androidx.room.RoomDatabase
import dev.mono.core.Song

@Database(
    entities =
        [
            RootRow::class,
            SongRow::class,
            RootSongRow::class,
            PlaylistRow::class,
            PlaylistItemRow::class,
            QueueItemRow::class,
            PlaybackStateRow::class,
        ],
    version = 1,
)
abstract class Catalog : RoomDatabase() {
    abstract fun library(): LibraryDao

    abstract fun playback(): PlaybackDao
}

fun SongWithFolder.toSong() =
    Song(
        id = song.songId,
        uri = song.uri,
        file = song.file,
        folder = folder.orEmpty(),
        title = song.title,
        artist = song.artist,
        album = song.album,
        albumArtist = song.albumArtist,
        track = song.track,
        duration = song.duration,
        added = song.added,
        plays = song.plays,
        available = song.available,
        needle = song.needle,
    )
