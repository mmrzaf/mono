package dev.mono.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class SongWithFolder(@Embedded val song: SongRow, val folder: String?)

data class SongPlays(val songId: Long, val plays: Int)

data class SongKey(val songId: Long, val identity: String)

@Dao
interface LibraryDao {
    @Query(
        "SELECT s.*, (SELECT r.folder FROM root_songs r WHERE r.songId = s.songId " +
            "ORDER BY r.rootId LIMIT 1) AS folder FROM songs s"
    )
    fun songs(): Flow<List<SongWithFolder>>

    @Query("SELECT * FROM songs") suspend fun allSongs(): List<SongRow>

    @Query("SELECT * FROM songs WHERE songId IN (:ids)")
    suspend fun songs(ids: List<Long>): List<SongRow>

    @Query("SELECT songId, plays FROM songs") suspend fun plays(): List<SongPlays>

    @Query("SELECT songId FROM songs") suspend fun songIds(): List<Long>

    @Query("SELECT songId, identity FROM songs") suspend fun keys(): List<SongKey>

    @Upsert suspend fun upsertSongs(rows: List<SongRow>)

    @Query("UPDATE songs SET plays = plays + 1 WHERE songId = :id") suspend fun count(id: Long)

    @Query("DELETE FROM songs WHERE songId IN (:ids)") suspend fun deleteSongs(ids: List<Long>)

    /** A song is available exactly when some root still lists it. */
    @Query(
        "UPDATE songs SET available = EXISTS(SELECT 1 FROM root_songs WHERE " +
            "root_songs.songId = songs.songId)"
    )
    suspend fun refreshAvailability()

    @Query("SELECT * FROM roots ORDER BY rootId") fun roots(): Flow<List<RootRow>>

    @Query("SELECT * FROM roots ORDER BY rootId") suspend fun rootList(): List<RootRow>

    @Query("SELECT * FROM roots WHERE treeUri = :uri") suspend fun root(uri: String): RootRow?

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addRoot(row: RootRow): Long

    @Query("UPDATE roots SET access = :access WHERE rootId = :id")
    suspend fun setAccess(id: Long, access: Access)

    @Query("UPDATE roots SET access = :access, scannedAt = :at WHERE rootId = :id")
    suspend fun scanned(id: Long, access: Access, at: Long)

    @Query("DELETE FROM roots WHERE rootId = :id") suspend fun deleteRoot(id: Long)

    @Query("DELETE FROM root_songs WHERE rootId = :id") suspend fun clearRoot(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addRootSongs(rows: List<RootSongRow>)

    @Query("SELECT EXISTS(SELECT 1 FROM playlists WHERE playlistId = :id)")
    suspend fun hasPlaylist(id: Long): Boolean

    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE, playlistId")
    fun playlists(): Flow<List<PlaylistRow>>

    @Query("SELECT * FROM playlist_items ORDER BY playlistId, ordinal")
    fun playlistItems(): Flow<List<PlaylistItemRow>>

    @Query("SELECT songId FROM playlist_items WHERE playlistId = :id ORDER BY ordinal")
    suspend fun playlistSongs(id: Long): List<Long>

    @Insert suspend fun addPlaylist(row: PlaylistRow): Long

    @Query("UPDATE playlists SET name = :name WHERE playlistId = :id")
    suspend fun renamePlaylist(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE playlistId = :id") suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM playlist_items WHERE playlistId = :id") suspend fun clearPlaylist(id: Long)

    @Insert suspend fun addPlaylistItems(rows: List<PlaylistItemRow>)
}

@Dao
interface PlaybackDao {
    @Query("SELECT songId FROM queue_items ORDER BY ordinal") suspend fun queue(): List<Long>

    @Query("SELECT EXISTS(SELECT 1 FROM queue_items)") suspend fun hasQueue(): Boolean

    @Query("DELETE FROM queue_items") suspend fun clearQueue()

    @Insert suspend fun addQueue(rows: List<QueueItemRow>)

    @Query("SELECT * FROM playback_state WHERE slot = 1") suspend fun state(): PlaybackStateRow?

    @Upsert suspend fun saveState(row: PlaybackStateRow)
}
