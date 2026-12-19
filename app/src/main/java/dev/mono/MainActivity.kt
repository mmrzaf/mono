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
            "Mono ${BuildConfig.VERSION_NAME}  ·  Offline MP3 player",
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

@Composable
fun Home(app: Mono, service: Playback, now: Now, cfg: Preferences) {
    val context = LocalContext.current
    val all by remember { app.dao.visible() }.collectAsStateWithLifecycle(emptyList())
    val mixes by remember { app.dao.mixes() }.collectAsStateWithLifecycle(emptyList())
    val index = remember(all) { all.associateBy { it.id } }
    val status by app.status.collectAsStateWithLifecycle()
    val roots = cfg.value("roots").lines().filter(String::isNotBlank)
    val choose =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                runCatching {
                        val resolver = app.contentResolver
                        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
                        try {
                            resolver.takePersistableUriPermission(
                                uri,
                                read or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                            )
                        } catch (_: SecurityException) {
                            resolver.takePersistableUriPermission(uri, read)
                        }
                        app.pref("roots", (roots + uri.toString()).distinct().joinToString("\n"))
                    }
                    .onFailure { app.notice.tryEmit("Cannot access this folder") }
            }
        }
    val notifications =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    // Media controls need the notification permission on Android 13+, so ask when playback begins.
    fun play(songs: List<Song>, id: Long? = null, random: Boolean = false) {
        if (
            Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
        )
            notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        service.start(songs, id, random)
    }
    var settings by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf(false) }
    var term by rememberSaveable { mutableStateOf("") }
    var global by rememberSaveable { mutableStateOf(false) }
    val group = cfg.value("group", "Songs")
    val opened = cfg.value("open")
    val top = opened.isEmpty() && group != "Songs" && !global
    val sortKey = if (top) "groups" else if (global) "Songs" else group
    val sorts =
        if (top) listOf("Alphabetical", "Track count")
        else
            (when (sortKey) {
                "Album" -> listOf("Track")
                "Playlist" -> listOf("Saved order")
                else -> emptyList()
            }) + listOf("Recently added", "Title", "Artist", "Most played", "Filename", "Duration")
    val sort = cfg.value("sort$sortKey", sorts.first())
    val desc =
        cfg.value("desc$sortKey", (sort in listOf("Recently added", "Most played")).toString())
            .toBoolean()
    var selected by rememberSaveable { mutableStateOf(longArrayOf()) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    val chosen = remember(selected) { selected.toSet() }
    val list =
        rememberSaveable(saver = LazyListState.Saver) {
            LazyListState(cfg.value("scroll").toIntOrNull() ?: 0)
        }
    var returnIndex by rememberSaveable { mutableIntStateOf(0) }
    var searchIndex by rememberSaveable { mutableIntStateOf(0) }
    var pendingScroll by rememberSaveable { mutableIntStateOf(-1) }
    var edit by remember { mutableStateOf<Mix?>(null) }
    var removeMix by remember { mutableStateOf<Mix?>(null) }
    var delete by remember { mutableStateOf<List<Song>?>(null) }
    val mix = mixes.find { it.uid == opened }
    val rowHeight =
        when (cfg.value("Density")) {
            "Compact" -> 48.dp
            "Comfortable" -> 72.dp
            else -> 60.dp
        }
    val scope = rememberCoroutineScope()
    val page by
        produceState(
            Page(emptyList(), emptyList()),
            all,
            mixes,
            group,
            opened,
            sort,
            desc,
            term,
            global,
        ) {
            value =
                withContext(Dispatchers.Default) {
                    browse(all, mixes, group, opened, sort, desc, term, global)
                }
            if (pendingScroll >= 0) {
                val to = pendingScroll
                pendingScroll = -1
                withFrameNanos {}
                list.scrollToItem(to)
            }
        }
    LaunchedEffect(search, all.isNotEmpty(), group, opened) {
        if (!search && all.isNotEmpty())
            snapshotFlow { list.firstVisibleItemIndex }
                .collectLatest {
                    delay(350)
                    app.pref("scroll", it.toString())
                }
    }
    fun scan() {
        if (roots.isEmpty()) settings = true
        else app.scan(roots, cfg.value("Minimum seconds", "30").toLong() * 1000L)
    }
    fun navigate(to: String, key: String = "") {
        pendingScroll = if (opened.isNotEmpty() && to == group && key.isEmpty()) returnIndex else 0
        if (key.isNotEmpty()) returnIndex = list.firstVisibleItemIndex
        search = false
        term = ""
        global = false
        scope.launch {
            app.settings.edit {
                it[stringPreferencesKey("group")] = to
                it[stringPreferencesKey("open")] = key
            }
        }
    }
    fun done() {
        selected = longArrayOf()
        selecting = false
    }
    fun select(songs: List<Song>) {
        selecting = true
        val ids = songs.mapTo(linkedSetOf()) { it.id }
        selected = (if (chosen.containsAll(ids)) chosen - ids else chosen + ids).toLongArray()
    }
    fun selection() = selected.mapNotNullLong(index)
    fun back() {
        when {
            search -> {
                search = false
                pendingScroll = searchIndex
                term = ""
                global = false
            }
            opened.isNotEmpty() -> navigate(group)
            selecting -> done()
            group != "Songs" -> navigate("Songs")
        }
    }
    BackHandler(search || selecting || opened.isNotEmpty() || group != "Songs") { back() }
    val addFolder = { choose.launch(null) }
    if (settings) {
        Config(
            app,
            cfg,
            roots,
            addFolder,
            {
                scan()
                settings = false
            },
        ) {
            settings = false
        }
        return
    }
    if (expanded && now.song != null) {
        PlayerScreen(service, now, rowHeight, { expanded = false }) {
            edit = Mix(name = "", entries = now.songs.map { it.id }.pack())
        }
    } else
        Column(Modifier.fillMaxSize()) {
            if (selecting)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Tool(Icons.Rounded.Close, "Clear selection") { done() }
                    Text(
                        "${chosen.size} selected",
                        Modifier.weight(1f),
                        fontWeight = FontWeight.Bold,
                    )
                    val editable = mix != null && sort == "Saved order" && !desc && !search
                    Options(
                        "",
                        listOf("Select all") +
                            (if (chosen.isEmpty()) emptyList()
                            else
                                listOf("Save as playlist", "Share") +
                                    (if (mix != null) listOf("Remove from playlist")
                                    else emptyList()) +
                                    (if (editable) listOf("Move up", "Move down")
                                    else emptyList()) +
                                    "Delete files…"),
                    ) { cmd ->
                        when (cmd) {
                            "Select all" ->
                                selected = (chosen + page.songs.map { it.id }).toLongArray()
                            "Save as playlist" -> edit = Mix(name = "", entries = chosen.pack())
                            "Share" -> share(context, selection())
                            "Delete files…" -> delete = selection()
                            else ->
                                if (mix != null) {
                                    val order = mix.entries.ids()
                                    val changed =
                                        if (cmd == "Remove from playlist")
                                            order.filterNot { it in chosen }
                                        else
                                            Order.move(
                                                order,
                                                chosen,
                                                if (cmd == "Move up") -1 else 1,
                                            )
                                    app.tasks.launch {
                                        app.dao.save(mix.copy(entries = changed.pack()))
                                    }
                                    if (cmd == "Remove from playlist") done()
                                }
                        }
                    }
                }
            if (search) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Tool(Icons.Rounded.Close, "Close search") { back() }
                    TextField(
                        term,
                        {
                            term = it
                            pendingScroll = 0
                        },
                        Modifier.weight(1f),
                        placeholder = { Text("Search music") },
                        singleLine = true,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        global,
                        {
                            global = it
                            pendingScroll = 0
                        },
                    )
                    Text("Search all music")
                }
            } else
                Row(
                    Modifier.fillMaxWidth().padding(start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (opened.isNotEmpty()) {
                        Tool(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { back() }
                        Text(
                            page.title,
                            Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Bold,
                        )
                    } else
                        Options(group, listOf("Songs", "Artist", "Album", "Folder", "Playlist")) {
                            navigate(it)
                        }
                    Spacer(Modifier.width(6.dp))
                    Box(if (opened.isEmpty()) Modifier.weight(1f) else Modifier) {
                        Options(
                            sort,
                            sorts + if (desc) "Switch to ascending" else "Switch to descending",
                        ) { choice ->
                            pendingScroll = 0
                            scope.launch {
                                app.settings.edit {
                                    if (!choice.startsWith("Switch"))
                                        it[stringPreferencesKey("sort$sortKey")] = choice
                                    it[stringPreferencesKey("desc$sortKey")] =
                                        (if (choice.startsWith("Switch")) !desc
                                            else choice in listOf("Recently added", "Most played"))
                                            .toString()
                                }
                            }
                        }
                    }
                    Tool(Icons.Rounded.Search, "Search") {
                        searchIndex = list.firstVisibleItemIndex
                        search = true
                    }
                    if (!selecting) {
                        Tool(Icons.Rounded.Shuffle, "Shuffle this collection") {
                            play(page.songs, random = true)
                        }
                        Options(
                            "",
                            listOf("Select", "Rescan", "Settings") +
                                if (mix != null) listOf("Rename playlist", "Delete playlist")
                                else emptyList(),
                        ) {
                            when (it) {
                                "Select" -> selecting = true
                                "Settings" -> settings = true
                                "Rescan" -> scan()
                                "Rename playlist" -> edit = mix
                                "Delete playlist" -> removeMix = mix
                            }
                        }
                    }
                }
            if (status != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(status.orEmpty(), Modifier.padding(10.dp), fontSize = 13.sp)
            }
            if (page.groups.isEmpty() && page.songs.isEmpty()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        when {
                            search -> "No matches"
                            group == "Playlist" && top ->
                                "Select songs, then choose Save as playlist."
                            all.isEmpty() -> "Choose your music folders and scan for MP3s."
                            else -> "No songs here"
                        },
                        textAlign = TextAlign.Center,
                    )
                    if (all.isEmpty() && !search) {
                        TextButton(onClick = addFolder) { Text("Choose folder") }
                        if (roots.isNotEmpty())
                            Button(onClick = ::scan, enabled = status == null) {
                                Text(
                                    if (roots.size == 1) "Scan folder"
                                    else "Scan ${roots.size} folders"
                                )
                            }
                    }
                }
            } else
                LazyColumn(Modifier.weight(1f), state = list) {
                    if (top)
                        items(page.groups, key = { "g" + it.key }) { g ->
                            val count = if (selecting) g.songs.count { it.id in chosen } else 0
                            Row(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = rowHeight)
                                    .combinedClickable(
                                        onClick = { navigate(group, g.key) },
                                        onLongClick = { select(g.songs) },
                                    )
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (selecting) Marker(count, g.songs.size) { select(g.songs) }
                                Text(
                                    g.name,
                                    Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(g.songs.size.toString(), fontSize = 14.sp)
                            }
                        }
                    else
                        items(page.songs, key = { it.id }) { song ->
                            Track(
                                song,
                                now.active == song.id,
                                rowHeight,
                                selecting,
                                song.id in chosen,
                                {
                                    if (selecting) select(listOf(song))
                                    else play(page.songs, song.id)
                                },
                                { select(listOf(song)) },
                            )
                        }
                }
            if (selecting)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf("Play", "Shuffle", "Play next").forEach { label ->
                        TextButton(
                            enabled = chosen.isNotEmpty(),
                            onClick = {
                                if (label == "Play next") service.insert(selection())
                                else play(selection(), random = label == "Shuffle")
                                done()
                            },
                        ) {
                            Text(label)
                        }
                    }
                }
            now.song?.let { Mini(service, now, it) { expanded = true } }
        }
    edit?.let { target ->
        var name by remember(target) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { edit = null },
            title = { Text("Playlist name") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(
                    enabled =
                        name.isNotBlank() &&
                            mixes.none {
                                it.uid != target.uid && it.name.equals(name.trim(), true)
                            },
                    onClick = {
                        app.tasks.launch { app.dao.save(target.copy(name = name.trim())) }
                        edit = null
                        done()
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = { TextButton(onClick = { edit = null }) { Text("Cancel") } },
        )
    }
    removeMix?.let { target ->
        Confirm(
            "Delete ${target.name}? Music files will stay on your phone.",
            { removeMix = null },
        ) {
            app.tasks.launch { app.dao.remove(target) }
            removeMix = null
            navigate("Playlist")
        }
    }
    delete?.let { songs ->
        Confirm(
            "Permanently delete ${songs.size} music files from your phone?",
            { delete = null },
        ) {
            delete = null
            done()
            app.tasks.launch {
                val removed =
                    withContext(Dispatchers.IO) {
                        songs
                            .filter { song ->
                                runCatching {
                                        DocumentsContract.deleteDocument(
                                            app.contentResolver,
                                            song.uri.toUri(),
                                        )
                                    }
                                    .getOrDefault(false)
                            }
                            .map {
                                app.dao.hide(it.id)
                                it.id
                            }
                            .toSet()
                    }
                if (removed.isNotEmpty() && service.state.value.songs.any { it.id in removed })
                    service.remove(removed)
                app.notice.emit("${removed.size} deleted · ${songs.size-removed.size} failed")
            }
        }
    }
}

private fun LongArray.mapNotNullLong(index: Map<Long, Song>) = asList().mapNotNull(index::get)

@Composable
fun Confirm(message: String, cancel: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = cancel,
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = confirm) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = cancel) { Text("Cancel") } },
    )
}
