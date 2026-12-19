package dev.mono.core

fun song(
    id: Long,
    title: String = "Song $id",
    artist: String = "Artist",
    album: String = "Album",
    albumArtist: String = "",
    folder: String = "Music",
    file: String = "$title.mp3",
    track: Int = 0,
    duration: Long = 60_000,
    added: Long = id,
    plays: Int = 0,
) =
    Song(
        id,
        "content://song/$id",
        file,
        folder,
        title,
        artist,
        album,
        albumArtist,
        track,
        duration,
        added,
        plays,
        true,
        fold("$title $artist $file"),
    )
