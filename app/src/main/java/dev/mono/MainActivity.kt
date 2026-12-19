@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.mono

import android.content.*
import android.os.*
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import androidx.datastore.preferences.core.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class MainActivity : ComponentActivity() {
    private var playback by mutableStateOf<Playback?>(null)
    private val connection =
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                playback = (binder as Playback.Local).service
            }

            override fun onServiceDisconnected(name: ComponentName) {
                playback = null
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as Mono
        bindService(
            Intent(this, Playback::class.java).setAction("dev.mono.LOCAL"),
            connection,
            BIND_AUTO_CREATE,
        )
        setContent {
            val preferences by app.settings.data.collectAsStateWithLifecycle(null)
            val cfg = preferences ?: return@setContent
            val dark =
                when (cfg.value("Theme")) {
                    "Light" -> false
                    "Dark" -> true
                    else -> isSystemInDarkTheme()
                }
            val bg =
                if (!dark) Color(0xFFF9F8FC)
                else if (cfg.value("Dark background") == "Black") Color.Black else Color(0xFF101012)
            val primary =
                when (cfg.value("Accent")) {
                    "Mono" -> if (dark) Color.White else Color.Black
                    "System" ->
                        if (Build.VERSION.SDK_INT >= 31) {
                            if (dark) dynamicDarkColorScheme(this).primary
                            else dynamicLightColorScheme(this).primary
                        } else if (dark) Color(0xFFC4BBFF) else Color(0xFF514194)
                    else -> if (dark) Color(0xFFC4BBFF) else Color(0xFF514194)
                }
            val palette =
                if (dark) darkColorScheme(surface = bg, primary = primary, onPrimary = Color.Black)
                else lightColorScheme(surface = bg, primary = primary, onPrimary = Color.White)
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(style, style)
            }
            LaunchedEffect(app) {
                app.notice.collect { Toast.makeText(app, it, Toast.LENGTH_LONG).show() }
            }
            MaterialTheme(colorScheme = palette) {
                Surface(Modifier.fillMaxSize()) {
                    val service = playback
                    if (service != null) {
                        val now by service.state.collectAsStateWithLifecycle()
                        if (now.ready)
                            Box(Modifier.safeDrawingPadding().imePadding()) {
                                Home(app, service, now, cfg)
                            }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        unbindService(connection)
        super.onDestroy()
    }
}

@Composable
fun Tool(
    icon: ImageVector,
    label: String,
    tint: Color = LocalContentColor.current,
    run: () -> Unit,
) {
    IconButton(onClick = run) { Icon(icon, contentDescription = label, tint = tint) }
}

@Composable
fun Options(value: String, labels: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        if (value.isBlank()) Tool(Icons.Rounded.MoreVert, "More") { open = true }
        else
            Box(
                Modifier.heightIn(min = 48.dp).clickable { open = true },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    value,
                    Modifier.background(
                            LocalContentColor.current.copy(alpha = .09f),
                            RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        DropdownMenu(open, { open = false }) {
            labels.forEach { label ->
                DropdownMenuItem(
                    text = {
                        Text(
                            label,
                            color =
                                if (label == value) MaterialTheme.colorScheme.primary
                                else Color.Unspecified,
                        )
                    },
                    onClick = {
                        open = false
                        onPick(label)
                    },
                )
            }
        }
    }
}

@Composable
fun Config(
    app: Mono,
    prefs: Preferences,
    roots: List<String>,
    add: () -> Unit,
    scan: () -> Unit,
    close: () -> Unit,
) {
    BackHandler { close() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Tool(Icons.Rounded.Close, "Close settings", run = close)
            Text("Settings", style = MaterialTheme.typography.titleLarge)
        }
        Text("Music folders", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.primary)
        roots.forEach { root ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    DocumentsContract.getTreeDocumentId(root.toUri()),
                    Modifier.weight(1f).padding(start = 12.dp),
                )
                Tool(Icons.Rounded.RemoveCircleOutline, "Forget folder") {
                    app.pref("roots", (roots - root).joinToString("\n"))
                    runCatching {
                        app.contentResolver.releasePersistableUriPermission(
                            root.toUri(),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                    }
                }
            }
        }
        Row {
            TextButton(onClick = add) { Text("Add folder") }
            TextButton(onClick = scan, enabled = roots.isNotEmpty()) { Text("Rescan") }
        }
        Text(
            "Changes apply on the next manual scan.",
            Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodySmall,
        )
        listOf(
                "Minimum seconds" to listOf("30", "0", "10", "60", "90", "120"),
                "Theme" to listOf("System", "Light", "Dark"),
                "Dark background" to listOf("Charcoal", "Black"),
                "Accent" to listOf("Lavender", "System", "Mono"),
                "Density" to listOf("Normal", "Compact", "Comfortable"),
            )
            .forEach { (key, values) ->
                Row(
                    Modifier.padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(key, Modifier.weight(1f))
                    Options(prefs.value(key, values.first()), values) { app.pref(key, it) }
                }
            }
        Text(
            "Mono 1.0.0  ·  Offline MP3 player",
            Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

fun share(ctx: Context, songs: List<Song>) {
    if (songs.isEmpty()) return
    val streams = ArrayList(songs.map { it.uri.toUri() })
    val action = if (streams.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE
    val send =
        Intent(action).apply {
            type = "audio/mpeg"
            if (streams.size == 1) putExtra(Intent.EXTRA_STREAM, streams.first())
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, streams)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    runCatching { ctx.startActivity(Intent.createChooser(send, "Share music")) }
        .onFailure {
            Toast.makeText(ctx, "Could not share. Try fewer songs.", Toast.LENGTH_SHORT).show()
        }
}

data class Group(val key: String, val name: String, val songs: List<Song>)

data class Page(val groups: List<Group>, val songs: List<Song>, val title: String = "")

fun browse(
    all: List<Song>,
    mixes: List<Mix>,
    group: String,
    opened: String,
    sort: String,
    descending: Boolean,
    search: String,
    global: Boolean,
): Page {
    val comparator =
        when (sort) {
            "Most played" -> compareBy<Song> { it.plays }
            "Artist" -> compareBy { it.artist.lowercase() }
            "Filename" -> compareBy { it.file.lowercase() }
            "Title" -> compareBy { it.title.lowercase() }
            "Duration" -> compareBy { it.duration }
            "Track" -> compareBy { it.track }
            else -> compareBy { it.added }
        }
    fun ordered(songs: List<Song>): List<Song> {
        if (sort == "Saved order") return if (descending) songs.reversed() else songs
        return songs.sortedWith(
            (if (descending) comparator.reversed() else comparator).thenBy { it.id }
        )
    }
    if (group == "Songs" || global)
        return Page(emptyList(), ordered(all.filter { it.matches(search) }))
    val groups =
        if (group == "Playlist") {
            val byId = all.associateBy { it.id }
            mixes.map { Group(it.uid, it.name, it.entries.ids().mapNotNull(byId::get)) }
        } else
            all.groupBy {
                    when (group) {
                        "Artist" -> it.artist
                        "Album" -> it.album
                        else -> it.folder
                    }
                }
                .map { Group(it.key, it.key, it.value) }
    if (opened.isNotEmpty()) {
        val current = groups.find { it.key == opened }
        return Page(
            emptyList(),
            ordered(current?.songs.orEmpty().filter { it.matches(search) }),
            current?.name.orEmpty(),
        )
    }
    val filtered =
        groups.mapNotNull { g ->
            val items =
                if (search.isBlank() || g.name.contains(search, true)) g.songs
                else g.songs.filter { it.matches(search) }
            if (items.isEmpty() && search.isNotBlank()) null else g.copy(songs = items)
        }
    val sorted =
        if (sort == "Track count") filtered.sortedBy { it.songs.size }
        else filtered.sortedBy { it.name.lowercase() }
    val result = if (descending) sorted.reversed() else sorted
    return Page(result, result.flatMap { it.songs }.distinctBy { it.id })
}

fun Song.matches(q: String) =
    q.isBlank() || title.contains(q, true) || artist.contains(q, true) || file.contains(q, true)
