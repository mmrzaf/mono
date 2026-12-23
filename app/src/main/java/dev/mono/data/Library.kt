package dev.mono.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import androidx.room.withTransaction
import dev.mono.Message
import dev.mono.Notices
import dev.mono.R
import dev.mono.core.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Root(val id: Long, val uri: String, val access: Access, val scannedAt: Long?)

sealed interface ScanState {
    data object Idle : ScanState

    data class Running(val found: Int) : ScanState
}

/** How long data outlives its last reader, so turning the phone does not read it again. */
const val LINGER_MS = 5_000L

private class DeleteOutcome(val removed: List<Long>, val denied: Int, val failed: Int)

/** The one place that reads and changes the library: songs, folders and scans. */
class Library(
    private val context: Context,
    private val db: Catalog,
    private val scope: CoroutineScope,
    private val notices: Notices,
) {
    private val dao = db.library()
    private val scanner = Scanner(context, db)
    private var scanJob: Job? = null
    private var restarting = false
    private val scanning = MutableStateFlow<ScanState>(ScanState.Idle)

    /**
     * Every known song, available or not. `null` until the first read. Every counted play changes
     * it, so it is only read while a screen shows it and not while music plays in a pocket.
     */
    val songs: StateFlow<List<Song>?> =
        dao.songs()
            .map { rows -> rows.map { it.toSong() } }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.WhileSubscribed(LINGER_MS), null)

    /** The same songs by id, built once for every screen that looks them up. */
    val index: StateFlow<Map<Long, Song>> =
        songs
            .map { list -> list.orEmpty().associateBy { it.id } }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.WhileSubscribed(LINGER_MS), emptyMap())

    val roots: Flow<List<Root>> =
        dao.roots().map { rows ->
            rows.map { Root(it.rootId, it.treeUri, it.access, it.scannedAt) }
        }

    val scan: StateFlow<ScanState> = scanning.asStateFlow()

    /** Scans every granted folder. Does nothing while a scan is already running. */
    fun scan() {
        if (scanning.value != ScanState.Idle) return
        scanning.value = ScanState.Running(0)
        scanJob =
            scope.launch {
                try {
                    val outcome = scanner.run { scanning.value = ScanState.Running(it) }
                    notices.post(report(outcome))
                } catch (e: CancellationException) {
                    if (!restarting) notices.post(Message.of(R.string.scan_cancelled))
                    throw e
                } catch (e: Exception) {
                    notices.post(Message.of(R.string.scan_failed))
                } finally {
                    scanning.value = ScanState.Idle
                }
            }
    }

    fun cancelScan() {
        scanJob?.cancel()
    }

    /** Stops a running scan without telling the listener, for changes that make it out of date. */
    private suspend fun stopScan() {
        restarting = true
        scanJob?.cancelAndJoin()
        restarting = false
    }

    private fun report(outcome: ScanOutcome) =
        when {
            !outcome.committed -> Message.of(R.string.scan_failed)
            outcome.failedRoots > 0 ->
                Message.plural(
                    R.plurals.scan_partial,
                    outcome.failedRoots,
                    outcome.songs,
                    outcome.failedRoots,
                )
            outcome.unreadable > 0 ->
                Message.plural(
                    R.plurals.scan_unreadable,
                    outcome.songs,
                    outcome.songs,
                    outcome.unreadable,
                )
            else -> Message.plural(R.plurals.scan_done, outcome.songs, outcome.songs)
        }

    /**
     * Takes the grant for [uri], remembers it as a folder and scans. Choosing a known folder
     * restores its access.
     */
    fun addRoot(uri: Uri) {
        if (!take(uri)) {
            notices.post(Message.of(R.string.folder_denied))
            return
        }
        scope.launch {
            val id = dao.addRoot(RootRow(treeUri = uri.toString()))
            if (id == -1L)
                dao.root(uri.toString())?.let { dao.setAccess(it.rootId, Access.Granted) }
            stopScan()
            scan()
        }
    }

    /** Forgets a folder at once: its songs vanish unless another folder still holds them. */
    fun removeRoot(root: Root) {
        scope.launch {
            stopScan()
            db.withTransaction {
                dao.deleteRoot(root.id)
                dao.refreshAvailability()
            }
            val uri = root.uri.toUri()
            val resolver = context.contentResolver
            // The listener may have withdrawn the grant already, and releasing nothing throws.
            if (resolver.persistedUriPermissions.any { it.uri == uri })
                resolver.releasePersistableUriPermission(uri, GRANT)
            if (dao.rootList().isNotEmpty()) scan()
        }
    }

    private fun take(uri: Uri): Boolean =
        try {
            context.contentResolver.takePersistableUriPermission(uri, GRANT)
            true
        } catch (e: SecurityException) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                true
            } catch (e: SecurityException) {
                false
            }
        }

    /**
     * Deletes the files for good and calls [onRemoved] with the ones that are gone. Playlists and
     * the saved queue lose them through foreign keys. Runs in the app's scope, because closing the
     * screen halfway must not leave deleted files in the index.
     */
    fun deleteFiles(songs: List<Song>, onRemoved: (Set<Long>) -> Unit) {
        scope.launch {
            val outcome = delete(songs)
            if (outcome.removed.isNotEmpty()) onRemoved(outcome.removed.toSet())
            notices.post(report(outcome))
        }
    }

    private suspend fun delete(songs: List<Song>): DeleteOutcome =
        withContext(Dispatchers.IO) {
            val removed = mutableListOf<Long>()
            var denied = 0
            var failed = 0
            for (song in songs) {
                try {
                    if (DocumentsContract.deleteDocument(context.contentResolver, song.uri.toUri()))
                        removed += song.id
                    else failed++
                } catch (e: SecurityException) {
                    denied++
                } catch (e: Exception) {
                    failed++
                }
            }
            removed.chunked(SQL_VARIABLES).forEach { dao.deleteSongs(it) }
            DeleteOutcome(removed, denied, failed)
        }

    private fun report(outcome: DeleteOutcome): Message {
        val removed = outcome.removed.size
        return when {
            outcome.denied > 0 ->
                Message.plural(R.plurals.delete_denied, outcome.denied, removed, outcome.denied)
            outcome.failed > 0 ->
                Message.plural(R.plurals.delete_failed, outcome.failed, removed, outcome.failed)
            else -> Message.plural(R.plurals.delete_done, removed, removed)
        }
    }

    suspend fun count(id: Long) = dao.count(id)

    /**
     * The rows for [ids], in any order. Used by the player, which does not need the whole library.
     */
    suspend fun rows(ids: Collection<Long>): Map<Long, SongRow> =
        withContext(Dispatchers.IO) {
            ids.chunked(SQL_VARIABLES).flatMap { dao.songs(it) }.associateBy { it.songId }
        }

    private companion object {
        const val GRANT =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        /** SQLite on Android 11 allows 999 variables in a statement. */
        const val SQL_VARIABLES = 900
    }
}
