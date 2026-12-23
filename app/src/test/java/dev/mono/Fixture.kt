package dev.mono

import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.core.net.toUri
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.mono.core.fold
import dev.mono.data.Catalog
import dev.mono.data.PlaybackStateRow
import dev.mono.data.PlaylistItemRow
import dev.mono.data.PlaylistRow
import dev.mono.data.QueueItemRow
import dev.mono.data.RootRow
import dev.mono.data.RootSongRow
import dev.mono.data.SongRow
import dev.mono.playback.Playback
import java.io.File
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController

val app: Mono
    get() = ApplicationProvider.getApplicationContext()

fun resource(name: String): ByteArray =
    checkNotNull(SongRow::class.java.getResourceAsStream("/$name")) { "No test file $name" }
        .use { it.readBytes() }

/** Ninety seconds of silence, where the player can open it. */
fun sound(name: String = "plain.mp3"): String {
    val file = File(app.cacheDir, name)
    if (!file.exists()) file.writeBytes(resource(name))
    return file.toUri().toString()
}

fun missingSound() = File(app.cacheDir, "missing.mp3").toUri().toString()

fun brokenSound(): String {
    val file = File(app.cacheDir, "broken.mp3")
    file.writeText("not a song")
    return file.toUri().toString()
}

fun songRow(
    id: Long,
    title: String = "Song $id",
    artist: String = "Tester",
    uri: String = sound(),
) =
    SongRow(
        songId = id,
        identity = "test/$id",
        uri = uri,
        file = "$title.mp3",
        title = title,
        artist = artist,
        album = "Album",
        albumArtist = "",
        track = 0,
        duration = 90_000,
        added = id,
        size = 1,
        modified = 1,
        plays = 0,
        needle = fold("$title $artist"),
    )

/** Writes a scanned library before the app opens its database. */
fun seed(
    songs: List<SongRow>,
    playlists: Map<String, List<Long>> = emptyMap(),
    queue: List<Long> = emptyList(),
    current: Long? = null,
) = runBlocking {
    val db = Room.databaseBuilder(app, Catalog::class.java, "mono.db").build()
    val library = db.library()
    library.addRoot(RootRow(treeUri = MUSIC, scannedAt = System.currentTimeMillis()))
    library.upsertSongs(songs)
    library.addRootSongs(songs.map { RootSongRow(1, it.songId, "Music") })
    for ((name, ids) in playlists) {
        val id = library.addPlaylist(PlaylistRow(name = name, created = 1))
        library.addPlaylistItems(ids.mapIndexed { at, song -> PlaylistItemRow(id, song, at) })
    }
    if (queue.isNotEmpty()) {
        db.playback().addQueue(queue.mapIndexed { at, song -> QueueItemRow(at, song) })
        db.playback()
            .saveState(
                PlaybackStateRow(
                    revision = 1,
                    currentSongId = current,
                    repeatOne = false,
                    position = 30_000,
                )
            )
    }
    db.close()
}

private const val MUSIC = "content://com.android.externalstorage.documents/tree/primary%3AMusic"

/** Gives the main thread, the player and the database a moment to work. */
fun step(ms: Long = 20) {
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    Thread.sleep(5)
}

fun rest() = repeat(60) { step() }

/** Waits for [condition], letting a busy machine take its time. */
fun waitFor(what: String, pass: () -> Unit = { step() }, condition: () -> Boolean) {
    val end = System.nanoTime() + 30_000_000_000
    while (!condition()) {
        check(System.nanoTime() < end) { "Timed out waiting for $what" }
        pass()
    }
}

/**
 * Runs the real playback service, which Robolectric does not start by itself. [setUp] fills the
 * library and starts it.
 */
class PlaybackRule(private val setUp: PlaybackRule.() -> Unit = {}) : ExternalResource() {
    private var service: ServiceController<Playback>? = null

    /** What the lock screen shows. */
    val shown: MediaMetadata
        get() = checkNotNull(service).get().sessions.single().player.mediaMetadata

    /** What another app that controls playback sees. */
    lateinit var controller: MediaController
        private set

    override fun before() {
        setUp()
    }

    private val name
        get() = ComponentName(app, Playback::class.java)

    /** Makes the service available, as the system does, without connecting to it. */
    fun launch() {
        val started = Robolectric.buildService(Playback::class.java).create()
        service = started
        val binder = started.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE))
        shadowOf(app).setComponentNameAndServiceForBindService(name, binder)
    }

    /** Ends the service, as the system does when it needs the memory. */
    fun end() {
        service?.destroy()
        service = null
        rest()
    }

    fun start() {
        launch()
        app.container.player.connect()
        val connecting = MediaController.Builder(app, SessionToken(app, name)).buildAsync()
        waitFor("the controllers") {
            connecting.isDone && app.container.player.state.value.connected
        }
        controller = connecting.get()
    }

    override fun after() {
        if (::controller.isInitialized) controller.release()
        app.container.player.release()
        rest()
        end()
    }
}
