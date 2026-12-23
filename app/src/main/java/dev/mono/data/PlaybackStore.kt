package dev.mono.data

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What playback looked like when it was last saved. */
class SavedPlayback(
    val queue: List<Long>,
    val current: Long?,
    val repeatOne: Boolean,
    val position: Long,
)

/**
 * What the player persists. [queue] is shared between snapshots and only written when [revision]
 * changes.
 */
class PlaybackSnapshot(
    val revision: Long,
    val queue: List<Long>,
    val current: Long?,
    val repeatOne: Boolean,
    val position: Long,
)

class PlaybackStore(private val db: Catalog) {
    private val dao = db.playback()

    suspend fun restore(): SavedPlayback? =
        withContext(Dispatchers.IO) {
            val state = dao.state() ?: return@withContext null
            SavedPlayback(dao.queue(), state.currentSongId, state.repeatOne, state.position ?: 0)
        }

    suspend fun hasQueue(): Boolean = dao.hasQueue()

    /** Writes the state row, and the queue rows too when [writeQueue], in one transaction. */
    suspend fun save(snapshot: PlaybackSnapshot, writeQueue: Boolean) {
        db.withTransaction {
            if (writeQueue) {
                dao.clearQueue()
                dao.addQueue(snapshot.queue.mapIndexed { ordinal, id -> QueueItemRow(ordinal, id) })
            }
            dao.saveState(
                PlaybackStateRow(
                    revision = snapshot.revision,
                    currentSongId = snapshot.current,
                    repeatOne = snapshot.repeatOne,
                    position = snapshot.position,
                )
            )
        }
    }
}
