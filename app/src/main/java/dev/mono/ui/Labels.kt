package dev.mono.ui

import androidx.annotation.StringRes
import dev.mono.R
import dev.mono.core.Grouping
import dev.mono.core.Sort
import dev.mono.data.Accent
import dev.mono.data.DarkBackground
import dev.mono.data.Density
import dev.mono.data.ThemeMode

@StringRes
fun Grouping.label() =
    when (this) {
        Grouping.Songs -> R.string.group_songs
        Grouping.Artist -> R.string.group_artist
        Grouping.Album -> R.string.group_album
        Grouping.Folder -> R.string.group_folder
        Grouping.Playlist -> R.string.group_playlist
    }

@StringRes
fun Sort.label() =
    when (this) {
        Sort.Alphabetical -> R.string.sort_alphabetical
        Sort.Count -> R.string.sort_count
        Sort.RecentlyAdded -> R.string.sort_recently_added
        Sort.MostPlayed -> R.string.sort_most_played
        Sort.Title -> R.string.sort_title
        Sort.Artist -> R.string.sort_artist
        Sort.Filename -> R.string.sort_filename
        Sort.Duration -> R.string.sort_duration
        Sort.Track -> R.string.sort_track
        Sort.Saved -> R.string.sort_saved
    }

@StringRes
fun ThemeMode.label() =
    when (this) {
        ThemeMode.System -> R.string.theme_system
        ThemeMode.Light -> R.string.theme_light
        ThemeMode.Dark -> R.string.theme_dark
    }

@StringRes
fun DarkBackground.label() =
    when (this) {
        DarkBackground.Charcoal -> R.string.background_charcoal
        DarkBackground.Black -> R.string.background_black
    }

@StringRes
fun Accent.label() =
    when (this) {
        Accent.Lavender -> R.string.accent_lavender
        Accent.System -> R.string.accent_system
        Accent.Mono -> R.string.accent_mono
    }

@StringRes
fun Density.label() =
    when (this) {
        Density.Compact -> R.string.density_compact
        Density.Normal -> R.string.density_normal
        Density.Comfortable -> R.string.density_comfortable
    }
