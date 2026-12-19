package dev.mono

import android.app.Application
import android.content.Context
import android.media.MediaMetadataRetriever
import android.util.Log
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

    fun scan(roots: List<String>, minimum: Long) {
        if (status.value != null || roots.isEmpty()) return
        status.value = "Reading folders…"
        tasks.launch(Dispatchers.IO) {
            try {
                val old = dao.all().associateBy { it.identity }
                val result = mutableListOf<Song>()
                val seen = hashSetOf<String>()
                var unreadable = 0
                val resolver = contentResolver
                for (raw in roots) {
                    val root = raw.toUri()
                    val folders = ArrayDeque<Pair<String, String>>()
                    val rootId = Docs.getTreeDocumentId(root)
                    folders.add(rootId to rootId.substringAfterLast(':').ifBlank { "Music" })
                    while (folders.isNotEmpty()) {
                        ensureActive()
                        val (parent, path) = folders.removeFirst()
                        val children = Docs.buildChildDocumentsUriUsingTree(root, parent)
                        val columns =
                            arrayOf(
                                Doc.COLUMN_DOCUMENT_ID,
                                Doc.COLUMN_DISPLAY_NAME,
                                Doc.COLUMN_MIME_TYPE,
                                Doc.COLUMN_LAST_MODIFIED,
                                Doc.COLUMN_SIZE,
                            )
                        checkNotNull(resolver.query(children, columns, null, null, null)).use {
                            cursor ->
                            check(!cursor.extras.getBoolean(Docs.EXTRA_LOADING))
                            while (cursor.moveToNext()) {
                                ensureActive()
                                val doc = cursor.getString(0) ?: continue
                                val key = "${root.authority}/$doc"
                                if (!seen.add(key)) continue
                                val name = cursor.getString(1) ?: continue
                                if (cursor.getString(2) == Doc.MIME_TYPE_DIR) {
                                    folders.add(doc to "$path/$name")
                                    continue
                                }
                                if (
                                    !name.endsWith(".mp3", true) &&
                                        cursor.getString(2) != "audio/mpeg"
                                )
                                    continue
                                val uri = Docs.buildDocumentUriUsingTree(root, doc)
                                val prior = old[key]
                                val stamp = cursor.getLong(3)
                                val size = cursor.getLong(4)
                                val song =
                                    if (
                                        prior != null &&
                                            stamp != 0L &&
                                            stamp == prior.modified &&
                                            size == prior.size &&
                                            prior.file == name
                                    )
                                        prior.copy(
                                            uri = uri.toString(),
                                            available = true,
                                            folder = path,
                                        )
                                    else
                                        try {
                                            MediaMetadataRetriever().use { m ->
                                                m.setDataSource(this@Mono, uri)
                                                fun tag(n: Int) =
                                                    m.extractMetadata(n)?.trim().orEmpty()
                                                val duration =
                                                    tag(
                                                            MediaMetadataRetriever
                                                                .METADATA_KEY_DURATION
                                                        )
                                                        .toLongOrNull() ?: 0L
                                                Song(
                                                    prior?.id ?: 0,
                                                    key,
                                                    uri.toString(),
                                                    name,
                                                    path,
                                                    tag(MediaMetadataRetriever.METADATA_KEY_TITLE)
                                                        .ifBlank { name.substringBeforeLast('.') },
                                                    tag(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                                                        .ifBlank { "Unknown artist" },
                                                    tag(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                                                        .ifBlank { "Unknown album" },
                                                    tag(
                                                            MediaMetadataRetriever
                                                                .METADATA_KEY_CD_TRACK_NUMBER
                                                        )
                                                        .substringBefore('/')
                                                        .toIntOrNull() ?: 0,
                                                    duration,
                                                    stamp,
                                                    size,
                                                    prior?.added ?: System.currentTimeMillis(),
                                                )
                                            }
                                        } catch (e: SecurityException) {
                                            throw e
                                        } catch (e: Exception) {
                                            unreadable++
                                            continue
                                        }
                                if (song.duration >= minimum && song.duration > 0) result.add(song)
                                if (result.size % 25 == 0)
                                    status.value = "Scanning · ${result.size} songs"
                            }
                        }
                    }
                }
                db.withTransaction {
                    val counts = dao.all().associate { it.id to it.plays }
                    dao.hide()
                    dao.put(result.map { it.copy(plays = counts[it.id] ?: 0) })
                }
                notice.emit(
                    "${result.size} ${if (result.size == 1) "song" else "songs"} indexed" +
                        if (unreadable > 0) " · $unreadable unreadable" else ""
                )
            } catch (e: Exception) {
                Log.w("Mono", "Scan failed", e)
                notice.emit("Scan failed. Check folder access. Previous index kept.")
            } finally {
                status.value = null
            }
        }
    }
}
