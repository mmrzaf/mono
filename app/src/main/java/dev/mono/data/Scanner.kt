package dev.mono.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.net.toUri
import androidx.room.withTransaction
import dev.mono.core.child
import dev.mono.core.fold
import dev.mono.core.place
import dev.mono.core.unchanged
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** What a scan achieved. [committed] is false when no folder could be read and nothing changed. */
data class ScanOutcome(
    val songs: Int,
    val unreadable: Int,
    val failedRoots: Int,
    val committed: Boolean,
)

/**
 * Walks the granted folders and brings the index in line with them. A scan stages everything in
 * memory and writes once, in a single transaction, so a cancelled or failed scan leaves the
 * previous index as it was. A song only becomes unavailable when a folder that listed it was read
 * in full and no longer contains it.
 */
class Scanner(private val context: Context, private val db: Catalog) {
    private val dao = db.library()

    private class Candidate(
        val identity: String,
        val uri: Uri,
        val name: String,
        val folder: String,
        val modified: Long,
        val size: Long,
    )

    private class Staged(val root: RootRow, val found: List<Pair<SongRow, String>>)

    suspend fun run(progress: (Int) -> Unit): ScanOutcome =
        withContext(Dispatchers.IO) {
            val roots = dao.rootList()
            if (roots.isEmpty()) return@withContext ScanOutcome(0, 0, 0, committed = false)
            val granted =
                context.contentResolver.persistedUriPermissions
                    .filter { it.isReadPermission }
                    .mapTo(hashSetOf()) { it.uri.toString() }
            val prior = dao.allSongs().associateBy { it.identity }
            val resolved = HashMap<String, SongRow?>()
            val staged = mutableListOf<Staged>()
            val failures = mutableMapOf<RootRow, Access>()
            var unreadable = 0

            for (root in roots) {
                if (root.treeUri !in granted) {
                    failures[root] = Access.Revoked
                    continue
                }
                try {
                    val tree = root.treeUri.toUri()
                    val files = list(tree)
                    val fresh = files.filter { it.identity !in resolved }
                    for (chunk in fresh.chunked(CHUNK)) {
                        val rows = readAll(chunk, prior)
                        chunk.zip(rows).forEach { (file, row) -> resolved[file.identity] = row }
                        unreadable += rows.count { it == null }
                        progress(resolved.values.count { it != null })
                    }
                    val found =
                        files.mapNotNull { f -> resolved[f.identity]?.let { it to f.folder } }
                    staged += Staged(root, found)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SecurityException) {
                    failures[root] = Access.Revoked
                } catch (e: Exception) {
                    failures[root] = Access.Unreadable
                }
            }

            if (staged.isEmpty()) {
                db.withTransaction {
                    failures.forEach { (root, access) -> dao.setAccess(root.rootId, access) }
                }
                return@withContext ScanOutcome(0, 0, failures.size, committed = false)
            }
            commit(staged, failures, resolved.values.filterNotNull())
            ScanOutcome(resolved.values.count { it != null }, unreadable, failures.size, true)
        }

    private suspend fun commit(
        staged: List<Staged>,
        failures: Map<RootRow, Access>,
        rows: List<SongRow>,
    ) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            // Plays can change while a scan runs, so the current counts win over the staged ones.
            val plays = dao.plays().associate { it.songId to it.plays }
            dao.upsertSongs(rows.map { it.copy(plays = plays[it.songId] ?: it.plays) })
            val ids = dao.keys().associate { it.identity to it.songId }
            for (stage in staged) {
                dao.clearRoot(stage.root.rootId)
                dao.addRootSongs(
                    stage.found.mapNotNull { (row, folder) ->
                        ids[row.identity]?.let { RootSongRow(stage.root.rootId, it, folder) }
                    }
                )
                dao.scanned(stage.root.rootId, Access.Granted, now)
            }
            failures.forEach { (root, access) -> dao.setAccess(root.rootId, access) }
            dao.refreshAvailability()
        }
    }

    /**
     * Lists every MP3 under [tree]. Fails if any folder cannot be read, so a scan never guesses.
     */
    private suspend fun list(tree: Uri): List<Candidate> {
        val authority = tree.authority.orEmpty()
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val rootPlace = place(rootId)
        val folders = ArrayDeque<Pair<String, String>>()
        folders.add(rootId to rootPlace.path.ifEmpty { rootPlace.volume })
        val files = mutableListOf<Candidate>()
        val seen = hashSetOf<String>()
        while (folders.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (parent, path) = folders.removeFirst()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            val cursor =
                context.contentResolver.query(children, COLUMNS, null, null, null)
                    ?: throw IOException("Folder unavailable: $path")
            cursor.use {
                if (it.extras.getBoolean(DocumentsContract.EXTRA_LOADING))
                    throw IOException("Folder still loading: $path")
                while (it.moveToNext()) {
                    val document = it.getString(0) ?: continue
                    val name = it.getString(1) ?: continue
                    val mime = it.getString(2)
                    if (!seen.add(document)) continue
                    when {
                        mime == Document.MIME_TYPE_DIR -> folders.add(document to child(path, name))
                        name.endsWith(".mp3", ignoreCase = true) || mime == "audio/mpeg" ->
                            files +=
                                Candidate(
                                    identity = "$authority/$document",
                                    uri =
                                        DocumentsContract.buildDocumentUriUsingTree(tree, document),
                                    name = name,
                                    folder = path,
                                    modified = it.getLong(3),
                                    size = it.getLong(4),
                                )
                    }
                }
            }
        }
        return files
    }

    private suspend fun readAll(
        files: List<Candidate>,
        prior: Map<String, SongRow>,
    ): List<SongRow?> = coroutineScope {
        val gate = Semaphore(READERS)
        files
            .map { file -> async { gate.withPermit { read(file, prior[file.identity]) } } }
            .awaitAll()
    }

    /**
     * Returns the song's row, reusing the old tags when the file has not changed, or null if
     * unreadable.
     */
    private fun read(file: Candidate, prior: SongRow?): SongRow? {
        if (
            prior != null &&
                unchanged(
                    prior.file,
                    prior.modified,
                    prior.size,
                    file.name,
                    file.modified,
                    file.size,
                )
        )
            return prior.copy(uri = file.uri.toString())
        return try {
            MediaMetadataRetriever().use { m ->
                m.setDataSource(context, file.uri)

                fun tag(key: Int) = m.extractMetadata(key)?.trim().orEmpty()

                fun number(key: Int) = tag(key).substringBefore('/').toIntOrNull() ?: 0
                val duration = tag(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull() ?: 0
                if (duration <= 0) return null
                val title =
                    tag(MediaMetadataRetriever.METADATA_KEY_TITLE).ifBlank {
                        file.name.substringBeforeLast('.')
                    }
                val artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                SongRow(
                    songId = prior?.songId ?: 0,
                    identity = file.identity,
                    uri = file.uri.toString(),
                    file = file.name,
                    title = title,
                    artist = artist,
                    album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                    albumArtist = tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                    track =
                        number(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER) * DISC +
                            number(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER),
                    duration = duration,
                    added = prior?.added ?: System.currentTimeMillis(),
                    size = file.size,
                    modified = file.modified,
                    plays = prior?.plays ?: 0,
                    needle = fold("$title $artist ${file.name}"),
                )
            }
        } catch (e: SecurityException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private companion object {
        val COLUMNS =
            arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE,
                Document.COLUMN_LAST_MODIFIED,
                Document.COLUMN_SIZE,
            )
        const val READERS = 4
        const val CHUNK = 256
        const val DISC = 1000
    }
}
