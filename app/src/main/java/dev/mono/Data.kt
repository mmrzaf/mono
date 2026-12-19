package dev.mono

import android.app.Application
import android.content.Context
import android.media.MediaMetadataRetriever
import android.provider.DocumentsContract as Docs
import android.provider.DocumentsContract.Document as Doc
import androidx.core.net.toUri
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

val Context.settings by preferencesDataStore(name = "preferences")

fun Preferences.value(key: String, fallback: String = "") =
    this[stringPreferencesKey(key)] ?: fallback

fun Iterable<Long>.pack() = joinToString(",")

fun String.ids() = split(',').mapNotNull { it.toLongOrNull() }

@Entity(indices = [Index(value = ["identity"], unique = true)])
data class Song(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val identity: String,
    val uri: String,
    val file: String,
    val folder: String,
    val title: String,
    val artist: String,
    val album: String,
    val track: Int,
    val duration: Long,
    val modified: Long,
    val size: Long,
    val added: Long,
    val plays: Int = 0,
    val available: Boolean = true,
)

@Entity
data class Mix(
    @PrimaryKey val uid: String = UUID.randomUUID().toString(),
    val name: String,
    val entries: String,
)

@Entity
data class Snapshot(
    @PrimaryKey val slot: Int = 1,
    val queue: String,
    val active: Long?,
    val loop: Boolean,
    val position: Long,
)

@Dao
interface Library {
    @Query("SELECT * FROM Song WHERE available = 1") fun visible(): Flow<List<Song>>

    @Query("SELECT * FROM Song") suspend fun all(): List<Song>

    @Query("SELECT * FROM Mix ORDER BY name COLLATE NOCASE") fun mixes(): Flow<List<Mix>>

    @Upsert suspend fun save(mix: Mix)

    @Delete suspend fun remove(mix: Mix)

    @Query("SELECT * FROM Snapshot WHERE slot=1") suspend fun snapshot(): Snapshot?

    @Upsert suspend fun save(snapshot: Snapshot)

    @Query("UPDATE Song SET plays=plays+1 WHERE id=:id") suspend fun count(id: Long)

    @Query("UPDATE Song SET available=0") suspend fun hide()

    @Query("UPDATE Song SET available=0 WHERE id=:id") suspend fun hide(id: Long)

    @Upsert suspend fun put(songs: List<Song>)
}

@Database(entities = [Song::class, Mix::class, Snapshot::class], version = 1)
abstract class Catalog : RoomDatabase() {
    abstract fun library(): Library
}

class Mono : Application() {
    val db by lazy { Room.databaseBuilder(this, Catalog::class.java, "mono.db").build() }
    val dao
        get() = db.library()

    val tasks = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val status = MutableStateFlow<String?>(null)
    val notice = MutableSharedFlow<String>(extraBufferCapacity = 10)

    fun pref(key: String, value: String) {
        tasks.launch { settings.edit { it[stringPreferencesKey(key)] = value } }
    }
}
