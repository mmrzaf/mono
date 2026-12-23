package dev.mono.core

import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * What the row at [index] says about where it is in the list: a letter in an alphabetical order, a
 * month in a date order, and so on. Null when the order has nothing short to say.
 */
fun Page.landmark(index: Int, zone: ZoneId = ZoneId.systemDefault()): String? {
    if (grouped) {
        val group = groups.getOrNull(index) ?: return null
        return if (order.sort == Sort.Count) group.songs.size.toString() else letter(group.name)
    }
    val song = songs.getOrNull(index) ?: return null
    return when (order.sort) {
        Sort.Title -> letter(song.title)
        Sort.Artist -> letter(song.artist)
        Sort.Filename -> letter(song.file)
        Sort.Duration -> clock(song.duration)
        Sort.MostPlayed -> song.plays.toString()
        Sort.RecentlyAdded -> MONTH.format(Instant.ofEpochMilli(song.added).atZone(zone))
        Sort.Track,
        Sort.Saved,
        Sort.Alphabetical,
        Sort.Count -> null
    }
}

private val MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

/** The first letter without its accent, or # for a name that starts with anything else. */
private fun letter(name: String): String {
    val first = Normalizer.normalize(name.trim(), Normalizer.Form.NFD).firstOrNull()
    return if (first?.isLetter() == true) first.uppercase() else "#"
}
