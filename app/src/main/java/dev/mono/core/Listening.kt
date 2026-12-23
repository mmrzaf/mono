package dev.mono.core

/**
 * Decides when a play counts: after thirty seconds or half the song, whichever is shorter, of time
 * actually listened. Seeking earns nothing, and a stalled clock cannot add more than one tick.
 */
class Listening {
    private var heard = 0L

    /** Whether this play has counted, so there is nothing left to measure. */
    var counted = false
        private set

    fun reset() {
        heard = 0
        counted = false
    }

    /** Adds [elapsed] milliseconds of playback and returns true the first time the play counts. */
    fun listen(elapsed: Long, duration: Long): Boolean {
        heard += elapsed.coerceIn(0, TICK)
        if (counted || duration <= 0 || heard < minOf(THRESHOLD, duration / 2)) return false
        counted = true
        return true
    }

    private companion object {
        const val THRESHOLD = 30_000L
        const val TICK = 1_000L
    }
}
