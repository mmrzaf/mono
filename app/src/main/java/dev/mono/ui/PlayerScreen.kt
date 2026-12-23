package dev.mono.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mono.R
import dev.mono.core.Playlist
import dev.mono.core.Song
import dev.mono.core.clock
import dev.mono.playback.PlayerClient
import kotlinx.coroutines.launch

/** Height the title, controls and a few queue rows need; the artwork gets the rest. */
private val CONTROLS_AND_QUEUE = 460.dp
/** The same beside the queue, where only the title and controls need room. */
private val CONTROLS = 300.dp
private val MAX_ART = 280.dp
private val MIN_ART = 96.dp
private val TWO_PANES = 600.dp

/** The rows before the first song: the queue header, and above that the player when stacked. */
private const val BESIDE = 1
private const val STACKED = 2

@Composable
fun PlayerScreen(
    now: NowPlaying,
    song: Song,
    player: PlayerClient,
    rowHeight: Int,
    playlists: List<Playlist>,
    nameTaken: (String) -> Boolean,
    onCreatePlaylist: (String, List<Long>) -> Unit,
    onAddToPlaylist: (Playlist, List<Long>) -> Unit,
    onClose: () -> Unit,
) {
    var chosen by remember { mutableStateOf(emptySet<Long>()) }
    // Songs can leave the queue while they are selected.
    LaunchedEffect(now.queue) {
        if (chosen.isNotEmpty())
            chosen = now.queue.map { it.id }.filterTo(HashSet()) { it in chosen }
    }
    var naming by remember { mutableStateOf<List<Long>?>(null) }
    var adding by remember { mutableStateOf<List<Long>?>(null) }
    BackHandler { if (chosen.isEmpty()) onClose() else chosen = emptySet() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val queue by rememberUpdatedState(now.queue)

    fun chosenSongs() = queue.filter { it.id in chosen }
    val header: @Composable () -> Unit = {
        QueueHeader(
            chosen = chosen,
            canShuffle = now.queue.size > 1,
            player = player,
            clear = { chosen = emptySet() },
            onAdd = { adding = chosenSongs().map { it.id } },
            onShare = { share(context, chosenSongs()) },
        )
    }

    // Opaque, because it slides over the library.
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val beside = maxWidth > maxHeight && maxWidth >= TWO_PANES
        val spare = maxHeight - if (beside) CONTROLS else CONTROLS_AND_QUEUE
        val width = if (beside) maxWidth / 2 else maxWidth
        val art = spare.coerceAtMost(MAX_ART).coerceAtMost(width - 64.dp)
        key(beside) {
            val list = rememberLazyListState()
            val before = if (beside) BESIDE else STACKED

            suspend fun showCurrent() {
                val index = queue.indexOfFirst { it.id == song.id }
                if (index >= 0) list.center(before + index)
            }
            val block: @Composable () -> Unit = {
                PlayerBlock(
                    now,
                    song,
                    player,
                    art,
                    onAdd = { adding = listOf(song.id) },
                    onShowInQueue = { scope.launch { showCurrent() } },
                )
            }
            val songs: @Composable (Modifier, LazyListScope.() -> Unit) -> Unit = { modifier, top ->
                QueueList(
                    queue = now.queue,
                    current = song.id,
                    chosen = chosen,
                    rowHeight = rowHeight,
                    list = list,
                    player = player,
                    onChoose = { chosen = it },
                    header = header,
                    modifier = modifier,
                    top = top,
                )
            }
            Column(Modifier.fillMaxSize()) {
                TopRow(onClose) { naming = queue.map { it.id } }
                if (beside) {
                    LaunchedEffect(Unit) { showCurrent() }
                    Row(Modifier.weight(1f)) {
                        Column(
                            Modifier.weight(1f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            block()
                        }
                        songs(Modifier.weight(1f)) {}
                    }
                } else {
                    val compact by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
                    if (compact) {
                        MiniPlayer(
                            now,
                            song,
                            player,
                            openLabel = stringResource(R.string.show_player),
                            onOpen = { scope.launch { list.animateScrollToItem(0) } },
                        )
                    }
                    songs(Modifier.weight(1f)) { item(key = "player") { block() } }
                }
            }
        }
    }
    naming?.let { ids ->
        NameDialog(
            initial = "",
            taken = nameTaken,
            onSave = {
                onCreatePlaylist(it, ids)
                naming = null
            },
            onDismiss = { naming = null },
        )
    }
    adding?.let { ids ->
        fun done() {
            chosen = emptySet()
            adding = null
        }
        AddToPlaylist(
            ids,
            playlists,
            nameTaken,
            onCreate = {
                onCreatePlaylist(it, ids)
                done()
            },
            onAdd = {
                onAddToPlaylist(it, ids)
                done()
            },
            onDismiss = { adding = null },
        )
    }
}

@Composable
private fun TopRow(onClose: () -> Unit, onSaveQueue: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = ICON_EDGE),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(
            Icons.Rounded.KeyboardArrowDown,
            stringResource(R.string.collapse_player),
            onClick = onClose,
        )
        Spacer(Modifier.weight(1f))
        OverflowMenu(
            listOf(
                MenuEntry(stringResource(R.string.save_queue_as_playlist), onClick = onSaveQueue)
            )
        )
    }
}

@Composable
private fun PlayerBlock(
    now: NowPlaying,
    song: Song,
    player: PlayerClient,
    art: Dp,
    onAdd: () -> Unit,
    onShowInQueue: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (art >= MIN_ART) Cover(song, art, corner = 24.dp)
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SongTitle(
                song,
                large = true,
                modifier =
                    Modifier.weight(1f)
                        .clickable(
                            onClickLabel = stringResource(R.string.show_in_queue),
                            onClick = onShowInQueue,
                        ),
            )
            AddToPlaylistButton(onClick = onAdd)
            RepeatToggle(now.repeatOne) { player.setRepeatOne(!now.repeatOne) }
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Seek(song, now.playing, player)
            Transport(now.playing, player, large = true)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun RepeatToggle(on: Boolean, onToggle: () -> Unit) {
    val state = stringResource(if (on) R.string.on else R.string.off)
    val primary = MaterialTheme.colorScheme.primary
    // The ring is the state's shape, so it reads without relying on color alone.
    Box(
        Modifier.semantics { stateDescription = state }
            .background(if (on) primary.copy(alpha = .22f) else Color.Transparent, CircleShape)
    ) {
        IconAction(
            Icons.Rounded.RepeatOne,
            stringResource(R.string.repeat_song),
            tint = if (on) primary else LocalContentColor.current.copy(alpha = .6f),
            onClick = onToggle,
        )
    }
}

@Composable
private fun Seek(song: Song, playing: Boolean, player: PlayerClient) {
    val playhead = rememberPlayhead(player, playing, song.id)
    SeekBar(song, playhead, player, rail = 4.dp, thumb = 7.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(clock(playhead.shown), fontSize = 13.sp)
        Text(clock(song.duration), fontSize = 13.sp)
    }
}
