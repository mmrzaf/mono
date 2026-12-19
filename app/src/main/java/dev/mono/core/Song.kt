package dev.mono.core

/**
 * A playable file as the library presents it. Blank [artist], [album] and [albumArtist] mean the
 * tag is missing; the interface decides how to word that.
 */
data class Song(
    val id: Long,
    val uri: String,
    val file: String,
    /** Path of the containing folder, starting at the granted root. */
    val folder: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    /** Position in the album, disc number first, so multi-disc albums sort correctly. */
    val track: Int,
    val duration: Long,
    val added: Long,
    val plays: Int,
    val available: Boolean,
    /** Folded title, artist and file name, built once by the scanner so search stays cheap. */
    val needle: String,
)
