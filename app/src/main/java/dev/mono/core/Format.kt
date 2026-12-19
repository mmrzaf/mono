package dev.mono.core

import java.util.Locale

/** Formats a duration as m:ss, or h:mm:ss from one hour up. */
fun clock(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val hours = total / 3600
    val minutes = total % 3600 / 60
    val seconds = total % 60
    return if (hours > 0) String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    else String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
}

/** A document id from the storage provider, split into its volume and the path inside it. */
data class Place(val volume: String, val path: String)

fun place(documentId: String): Place {
    val colon = documentId.indexOf(':')
    return if (colon < 0) Place("", documentId)
    else Place(documentId.substring(0, colon), documentId.substring(colon + 1).trim('/'))
}

/** Joins a folder path and a child name. */
fun child(path: String, name: String) = if (path.isEmpty()) name else "$path/$name"
