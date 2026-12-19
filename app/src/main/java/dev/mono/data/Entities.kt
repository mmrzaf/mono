package dev.mono.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Whether the app may still read a granted folder. */
enum class Access {
    Granted,
    /** The grant was withdrawn, so the listener has to choose the folder again. */
    Revoked,
    /** The folder is granted but could not be read, for example because the storage is gone. */
    Unreadable,
}

@Entity(tableName = "roots", indices = [Index(value = ["treeUri"], unique = true)])
data class RootRow(
    @PrimaryKey(autoGenerate = true) val rootId: Long = 0,
    val treeUri: String,
    val access: Access = Access.Granted,
    val scannedAt: Long? = null,
)

@Entity(tableName = "songs", indices = [Index(value = ["identity"], unique = true)])
data class SongRow(
    @PrimaryKey(autoGenerate = true) val songId: Long = 0,
    /** Provider authority and document id. It survives rescans and identifies the file. */
    val identity: String,
    /** Where to open the file now. A move or rename may change it. */
    val uri: String,
    val file: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val track: Int,
    val duration: Long,
    val added: Long,
    val size: Long,
    val modified: Long,
    val available: Boolean = true,
    val plays: Int = 0,
    val needle: String,
)

/** Records that a root contains a song, and in which folder. Overlapping roots share one song. */
@Entity(
    tableName = "root_songs",
    primaryKeys = ["rootId", "songId"],
    foreignKeys =
        [
            ForeignKey(
                entity = RootRow::class,
                parentColumns = ["rootId"],
                childColumns = ["rootId"],
                onDelete = ForeignKey.CASCADE,
            ),
            ForeignKey(
                entity = SongRow::class,
                parentColumns = ["songId"],
                childColumns = ["songId"],
                onDelete = ForeignKey.CASCADE,
            ),
        ],
    indices = [Index("songId")],
)
data class RootSongRow(val rootId: Long, val songId: Long, val folder: String)

@Entity(tableName = "playlists")
data class PlaylistRow(
    @PrimaryKey(autoGenerate = true) val playlistId: Long = 0,
    val name: String,
    val created: Long,
)

@Entity(
    tableName = "playlist_items",
    primaryKeys = ["playlistId", "songId"],
    foreignKeys =
        [
            ForeignKey(
                entity = PlaylistRow::class,
                parentColumns = ["playlistId"],
                childColumns = ["playlistId"],
                onDelete = ForeignKey.CASCADE,
            ),
            ForeignKey(
                entity = SongRow::class,
                parentColumns = ["songId"],
                childColumns = ["songId"],
                onDelete = ForeignKey.CASCADE,
            ),
        ],
    indices = [Index(value = ["playlistId", "ordinal"], unique = true), Index("songId")],
)
data class PlaylistItemRow(val playlistId: Long, val songId: Long, val ordinal: Int)

@Entity(
    tableName = "queue_items",
    foreignKeys =
        [
            ForeignKey(
                entity = SongRow::class,
                parentColumns = ["songId"],
                childColumns = ["songId"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
    indices = [Index(value = ["songId"], unique = true)],
)
data class QueueItemRow(@PrimaryKey val ordinal: Int, val songId: Long)

/**
 * The single row that says where playback stood. [revision] is the queue revision it was saved
 * with.
 */
@Entity(tableName = "playback_state")
data class PlaybackStateRow(
    @PrimaryKey val slot: Int = 1,
    val revision: Long,
    val currentSongId: Long?,
    val repeatOne: Boolean,
    val position: Long?,
)
