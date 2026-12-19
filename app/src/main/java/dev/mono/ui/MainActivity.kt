package dev.mono.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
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

class MainActivity : ComponentActivity() {
    private val container: Container
        get() = (application as Mono).container

    private val factory by lazy {
        viewModelFactory {
            initializer {
                LibraryViewModel(
                    container.library,
                    container.settings,
                    container.player,
                    container.notices,
                )
            }
            initializer { PlayerViewModel(container.player, container.library, container.notices) }
        }
    }
    private val library: LibraryViewModel by viewModels { factory }
    private val playerModel: PlayerViewModel by viewModels { factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        container.player.connect()
        setContent { MonoApp(library, playerModel, container.player, container.notices) }
    }

    override fun onDestroy() {
        if (isFinishing) container.player.release()
        super.onDestroy()
    }
}

private enum class Screen {
    Library,
    Settings,
}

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
        NotificationPermission(now.playing)
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                Screens(library, playerModel, player, settings, now)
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
) {
    var screen by rememberSaveable { mutableStateOf(Screen.Library) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val song = now.song
    val playlists by playerModel.playlists.collectAsStateWithLifecycle()
    when {
        screen == Screen.Settings -> SettingsScreen(library, settings) { screen = Screen.Library }
        expanded && song != null ->
            PlayerScreen(
                now = now,
                song = song,
                player = player,
                rowHeight = settings.density.rowDp,
                playlists = playlists,
                nameTaken = { library.nameTaken(it, null) },
                onCreatePlaylist = playerModel::createPlaylist,
                onAddToPlaylist = playerModel::addToPlaylist,
                onClose = { expanded = false },
            )
        else ->
            LibraryScreen(
                model = library,
                now = now,
                player = player,
                settings = settings,
                onOpenPlayer = { expanded = true },
                onOpenSettings = { screen = Screen.Settings },
            )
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

/**
 * Android 13 and newer show media controls only with the notification permission, so ask once, when
 * music starts.
 */
@Composable
private fun NotificationPermission(playing: Boolean) {
    val context = LocalContext.current
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(playing) {
        if (
            playing &&
                !asked &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
        ) {
            asked = true
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
