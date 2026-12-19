package dev.mono.core

/**
 * Whether a file can keep the tags read last time. Identity alone is not enough: any change reads
 * again.
 */
fun unchanged(
    priorFile: String,
    priorModified: Long,
    priorSize: Long,
    file: String,
    modified: Long,
    size: Long,
) = modified != 0L && file == priorFile && modified == priorModified && size == priorSize
