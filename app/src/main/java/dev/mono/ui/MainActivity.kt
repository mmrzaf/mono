package dev.mono.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.mono.Container
import dev.mono.Mono
import dev.mono.Notices
import dev.mono.data.Settings
import dev.mono.playback.PlayerClient
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val container: Container
        get() = (application as Mono).container

    private val factory by lazy {
        viewModelFactory {
            initializer {
                LibraryViewModel(
                    container.library,
                    container.playlists,
                    container.settings,
                    container.player,
                )
            }
            initializer {
                PlayerViewModel(container.player, container.library, container.playlists)
            }
        }
    }
    private val library: LibraryViewModel by viewModels { factory }
    private val playerModel: PlayerViewModel by viewModels { factory }

    /**
     * The interface is written in English, so on a phone in another language its direction and
     * numbers stay English too. Names from the music still follow their own letters.
     */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        applyOverrideConfiguration(Configuration().apply { setLocale(Locale.ENGLISH) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MonoApp(library, playerModel, container.player, container.notices) }
    }

    override fun onStart() {
        super.onStart()
        container.player.connect()
    }

    override fun onDestroy() {
        if (isFinishing) container.player.release()
        super.onDestroy()
    }
}

private enum class Screen {
    Library,
    Player,
    Settings,
}

private const val SLIDE_MS = 220
private const val FADE_MS = 120

@Composable
private fun MonoApp(
    library: LibraryViewModel,
    playerModel: PlayerViewModel,
    player: PlayerClient,
    notices: Notices,
) {
    val loaded by library.settings.collectAsStateWithLifecycle()
    val settings = loaded ?: return
    MonoTheme(settings) {
        val snackbar = remember { SnackbarHostState() }
        val now by playerModel.now.collectAsStateWithLifecycle()
        SystemBars(isDark(settings))
        Notifications(notices, snackbar)
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                Screens(library, playerModel, player, settings, now, snackbar)
            }
        }
    }
}

@Composable
private fun Screens(
    library: LibraryViewModel,
    playerModel: PlayerViewModel,
    player: PlayerClient,
    settings: Settings,
    now: NowPlaying,
    snackbar: SnackbarHostState,
) {
    var screen by rememberSaveable { mutableStateOf(Screen.Library) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val song = now.song
    val playlists by playerModel.playlists.collectAsStateWithLifecycle()
    // Emptying the queue closes the player for good, or the next song would open it unasked. The
    // song is also missing for a moment after launch, which must not close anything.
    var hadSong by remember { mutableStateOf(false) }
    LaunchedEffect(song == null) {
        if (song == null && hadSong) expanded = false
        hadSong = song != null
    }
    val target =
        when {
            screen == Screen.Settings -> Screen.Settings
            expanded && song != null -> Screen.Player
            else -> Screen.Library
        }
    AnimatedContent(target, transitionSpec = { transition() }, label = "screen") { shown ->
        when (shown) {
            Screen.Settings ->
                WithSnackbar(snackbar) {
                    SettingsScreen(library, settings) { screen = Screen.Library }
                }
            Screen.Player ->
                WithSnackbar(snackbar) {
                    // The song is gone while the player slides away from an emptied queue.
                    if (song != null)
                        PlayerScreen(
                            now = now,
                            song = song,
                            player = player,
                            rowHeight = settings.density.rowDp,
                            playlists = playlists.orEmpty(),
                            nameTaken = { library.nameTaken(it, null) },
                            onCreatePlaylist = playerModel::createPlaylist,
                            onAddToPlaylist = playerModel::addToPlaylist,
                            onClose = { expanded = false },
                        )
                }
            Screen.Library ->
                LibraryScreen(
                    model = library,
                    now = now,
                    player = player,
                    settings = settings,
                    snackbar = snackbar,
                    onOpenPlayer = { expanded = true },
                    onOpenSettings = { screen = Screen.Settings },
                )
        }
    }
}

/** The player rises from the mini player and sinks back into it. Settings fade in and out. */
private fun AnimatedContentTransitionScope<Screen>.transition(): ContentTransform =
    when {
        targetState == Screen.Player ->
            slideInVertically(tween(SLIDE_MS)) { it } togetherWith fadeOut(tween(SLIDE_MS))
        initialState == Screen.Player ->
            (fadeIn(tween(SLIDE_MS)) togetherWith slideOutVertically(tween(SLIDE_MS)) { it })
                .apply { targetContentZIndex = -1f }
        else -> fadeIn(tween(FADE_MS)) togetherWith fadeOut(tween(FADE_MS))
    }

/** A screen with notices along its bottom edge. The library places them above the mini player. */
@Composable
private fun WithSnackbar(snackbar: SnackbarHostState, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        content()
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun SystemBars(dark: Boolean) {
    val activity = LocalActivity.current as ComponentActivity
    LaunchedEffect(dark) {
        val style =
            if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        activity.enableEdgeToEdge(style, style)
    }
}

/** Shows notices from anywhere in the app as snackbars, one at a time. */
@Composable
private fun Notifications(notices: Notices, snackbar: SnackbarHostState) {
    val resources = LocalContext.current.resources
    LaunchedEffect(notices) {
        notices.flow.collect { notice ->
            val action = notice.action?.text(resources)
            val result =
                snackbar.showSnackbar(
                    notice.message.text(resources),
                    actionLabel = action,
                    duration = if (action != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
            if (result == SnackbarResult.ActionPerformed) notice.onAction()
        }
    }
}
