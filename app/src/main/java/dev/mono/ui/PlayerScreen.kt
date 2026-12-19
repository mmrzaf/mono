package dev.mono.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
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
private val MAX_ART = 280.dp
private val MIN_ART = 96.dp

/** The player block and the queue header come before the first queue row in the list. */
private const val QUEUE_START = 2

@OptIn(ExperimentalFoundationApi::class)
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
    var naming by remember { mutableStateOf<List<Long>?>(null) }
    var adding by remember { mutableStateOf<List<Long>?>(null) }
    BackHandler { if (chosen.isEmpty()) onClose() else chosen = emptySet() }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val queue by rememberUpdatedState(now.queue)
    val compact by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The artwork takes whatever height the controls and a few queue rows leave over.
        val art =
            (maxHeight - CONTROLS_AND_QUEUE).coerceAtMost(MAX_ART).coerceAtMost(maxWidth - 64.dp)
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconAction(
                    Icons.Rounded.KeyboardArrowDown,
                    stringResource(R.string.collapse_player),
                    onClick = onClose,
                )
                Spacer(Modifier.weight(1f))
                OverflowMenu(
                    listOf(
                        MenuEntry(stringResource(R.string.save_queue_as_playlist)) {
                            naming = queue.map { it.id }
                        }
                    )
                )
            }
            if (compact) {
                MiniPlayer(
                    now,
                    song,
                    player,
                    openLabel = stringResource(R.string.show_player),
                    onOpen = { scope.launch { list.animateScrollToItem(0) } },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            LazyColumn(Modifier.weight(1f), state = list) {
                item(key = "player") {
                    PlayerBlock(
                        now = now,
                        song = song,
                        player = player,
                        art = art,
                        onShowInQueue = {
                            scope.launch {
                                val index = queue.indexOfFirst { it.id == song.id }
                                if (index >= 0) list.center(QUEUE_START + index)
                            }
                        },
                    )
                }
                stickyHeader(key = "queue") {
                    QueueHeader(
                        chosen = chosen,
                        canShuffle = now.queue.size > 1,
                        hasPlaylists = playlists.isNotEmpty(),
                        player = player,
                        clear = { chosen = emptySet() },
                        onSave = { naming = queue.filter { it.id in chosen }.map { it.id } },
                        onAdd = { adding = queue.filter { it.id in chosen }.map { it.id } },
                        onShare = { share(context, queue.filter { it.id in chosen }) },
                    )
                }
                items(now.queue, key = { it.id }) { entry ->
                    val toggle = {
                        chosen = if (entry.id in chosen) chosen - entry.id else chosen + entry.id
                    }
                    SongRow(
                        song = entry,
                        height = rowHeight,
                        current = entry.id == song.id,
                        picking = chosen.isNotEmpty(),
                        selected = entry.id in chosen,
                        onClick = { if (chosen.isEmpty()) player.jump(entry.id) else toggle() },
                        onLongClick = toggle,
                    )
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
                chosen = emptySet()
                naming = null
            },
            onDismiss = { naming = null },
        )
    }
    adding?.let { ids ->
        PlaylistPicker(
            playlists,
            onPick = {
                onAddToPlaylist(it, ids)
                chosen = emptySet()
                adding = null
            },
            onNew = {
                adding = null
                naming = ids
            },
            onDismiss = { adding = null },
        )
    }
}

@Composable
private fun PlayerBlock(
    now: NowPlaying,
    song: Song,
    player: PlayerClient,
    art: Dp,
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
            RepeatToggle(now.repeatOne) { player.setRepeatOne(!now.repeatOne) }
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Seek(song, now.playing, player)
            Transport(now.playing, player, large = true)
        }
        HorizontalDivider(
            Modifier.padding(top = 12.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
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
    val position = rememberPosition(player, playing, song.id)
    SeekBar(song, position, player, rail = 4.dp, thumb = 7.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(clock(position.longValue), fontSize = 13.sp)
        Text(clock(song.duration), fontSize = 13.sp)
    }
}

@Composable
private fun QueueHeader(
    chosen: Set<Long>,
    canShuffle: Boolean,
    hasPlaylists: Boolean,
    player: PlayerClient,
    clear: () -> Unit,
    onSave: () -> Unit,
    onAdd: () -> Unit,
    onShare: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chosen.isEmpty()) {
            Text(
                stringResource(R.string.queue),
                Modifier.weight(1f).padding(start = 6.dp),
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
            IconAction(
                Icons.Rounded.Shuffle,
                stringResource(R.string.shuffle_queue),
                enabled = canShuffle,
                onClick = player::shuffleQueue,
            )
        } else {
            IconAction(Icons.Rounded.Close, stringResource(R.string.cancel), onClick = clear)
            Text(chosen.size.toString(), Modifier.weight(1f), fontWeight = FontWeight.Bold)
            IconAction(Icons.Rounded.ArrowUpward, stringResource(R.string.move_up)) {
                player.move(chosen, -1)
            }
            IconAction(Icons.Rounded.ArrowDownward, stringResource(R.string.move_down)) {
                player.move(chosen, 1)
            }
            IconAction(
                Icons.Rounded.RemoveCircleOutline,
                stringResource(R.string.remove_from_queue),
            ) {
                player.remove(chosen)
                clear()
            }
            OverflowMenu(
                buildList {
                    add(MenuEntry(stringResource(R.string.save_as_playlist), onClick = onSave))
                    if (hasPlaylists)
                        add(MenuEntry(stringResource(R.string.add_to_playlist), onClick = onAdd))
                    add(MenuEntry(stringResource(R.string.share), onClick = onShare))
                }
            )
        }
    }
}

/** Scrolls the row to the middle of the list, once more after the compact bar changed its size. */
private suspend fun LazyListState.center(index: Int) {
    repeat(2) {
        val info = layoutInfo
        val row = info.visibleItemsInfo.lastOrNull()?.size ?: 0
        scrollToItem(index, -((info.viewportSize.height - row) / 2).coerceAtLeast(0))
        withFrameNanos {}
    }
}
