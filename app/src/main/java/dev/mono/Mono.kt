package dev.mono

import android.app.Application
import androidx.room.Room
import dev.mono.data.Catalog
import dev.mono.data.Library
import dev.mono.data.PlaybackStore
import dev.mono.data.Playlists
import dev.mono.data.SettingsStore
import dev.mono.playback.PlayerClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class Mono : Application() {
    val container by lazy { Container(this) }
}

/** Builds the app's long-lived objects once and hands them to whoever needs them. */
class Container(app: Application) {
    /**
     * Outlives every screen. Work that must finish after the screen closes, such as scans, runs
     * here.
     */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val notices = Notices()
    val settings = SettingsStore(app, scope)
    private val db = Room.databaseBuilder(app, Catalog::class.java, "mono.db").build()
    val library = Library(app, db, scope, notices)
    val playlists = Playlists(db, scope, notices)
    val playbackStore = PlaybackStore(db)
    val player = PlayerClient(app)
}
