package dev.mono.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand

/**
 * Queue changes the UI asks the playback service for. Plain transport uses the standard Player
 * calls.
 */
sealed interface Command {
    /**
     * Replaces the queue with [ids], starting at [start] or, with [shuffle], in a fresh random
     * order.
     */
    class Play(val ids: List<Long>, val start: Long?, val shuffle: Boolean) : Command

    data object Reshuffle : Command

    class PlayNext(val ids: List<Long>) : Command

    class Move(val ids: Set<Long>, val delta: Int) : Command

    /** Gathers [ids] right before [anchor], or at the end when it is null. */
    class Place(val ids: Set<Long>, val anchor: Long?) : Command

    class Remove(val ids: Set<Long>) : Command

    class Jump(val id: Long) : Command
}

/** Encodes [Command]s as custom session commands and decodes them in the service. */
object Commands {
    private const val PLAY = "dev.mono.PLAY"
    private const val RESHUFFLE = "dev.mono.RESHUFFLE"
    private const val PLAY_NEXT = "dev.mono.PLAY_NEXT"
    private const val MOVE = "dev.mono.MOVE"
    private const val PLACE = "dev.mono.PLACE"
    private const val REMOVE = "dev.mono.REMOVE"
    private const val JUMP = "dev.mono.JUMP"
    private const val IDS = "ids"
    private const val START = "start"
    private const val SHUFFLE = "shuffle"
    private const val DELTA = "delta"
    private const val ID = "id"
    private const val ANCHOR = "anchor"

    val all =
        listOf(PLAY, RESHUFFLE, PLAY_NEXT, MOVE, PLACE, REMOVE, JUMP).map {
            SessionCommand(it, Bundle.EMPTY)
        }

    fun encode(command: Command): Pair<SessionCommand, Bundle> =
        when (command) {
            is Command.Play ->
                PLAY to
                    Bundle().apply {
                        putLongArray(IDS, command.ids.toLongArray())
                        command.start?.let { putLong(START, it) }
                        putBoolean(SHUFFLE, command.shuffle)
                    }
            Command.Reshuffle -> RESHUFFLE to Bundle()
            is Command.PlayNext ->
                PLAY_NEXT to Bundle().apply { putLongArray(IDS, command.ids.toLongArray()) }
            is Command.Move ->
                MOVE to
                    Bundle().apply {
                        putLongArray(IDS, command.ids.toLongArray())
                        putInt(DELTA, command.delta)
                    }
            is Command.Place ->
                PLACE to
                    Bundle().apply {
                        putLongArray(IDS, command.ids.toLongArray())
                        command.anchor?.let { putLong(ANCHOR, it) }
                    }
            is Command.Remove ->
                REMOVE to Bundle().apply { putLongArray(IDS, command.ids.toLongArray()) }
            is Command.Jump -> JUMP to Bundle().apply { putLong(ID, command.id) }
        }.let { (action, args) -> SessionCommand(action, Bundle.EMPTY) to args }

    fun decode(action: String, args: Bundle): Command? {
        fun ids() = args.getLongArray(IDS)?.toList().orEmpty()
        return when (action) {
            PLAY ->
                Command.Play(
                    ids(),
                    if (args.containsKey(START)) args.getLong(START) else null,
                    args.getBoolean(SHUFFLE),
                )
            RESHUFFLE -> Command.Reshuffle
            PLAY_NEXT -> Command.PlayNext(ids())
            MOVE -> Command.Move(ids().toSet(), args.getInt(DELTA))
            PLACE ->
                Command.Place(
                    ids().toSet(),
                    if (args.containsKey(ANCHOR)) args.getLong(ANCHOR) else null,
                )
            REMOVE -> Command.Remove(ids().toSet())
            JUMP -> Command.Jump(args.getLong(ID))
            else -> null
        }
    }
}
