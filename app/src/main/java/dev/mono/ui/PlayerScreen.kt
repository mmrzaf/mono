package dev.mono.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mono.R
import dev.mono.core.Song
import dev.mono.core.clock
import dev.mono.playback.PlayerClient
import kotlinx.coroutines.launch

/** Height the title, controls and a few queue rows need; the artwork gets the rest. */
private val CONTROLS_AND_QUEUE = 460.dp
private val MAX_ART = 280.dp
private val MIN_ART = 96.dp

@Composable
fun PlayerScreen(
    now: NowPlaying,
    song: Song,
    player: PlayerClient,
    rowHeight: Int,
    nameTaken: (String) -> Boolean,
    onSaveQueue: (String) -> Unit,
    onClose: () -> Unit,
) {
    var chosen by remember { mutableStateOf(emptySet<Long>()) }
    var naming by remember { mutableStateOf(false) }
    BackHandler { if (chosen.isEmpty()) onClose() else chosen = emptySet() }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val queue by rememberUpdatedState(now.queue)
    var previous by remember { mutableStateOf<Long?>(null) }
    val visible by
        remember(song.id) {
            derivedStateOf { list.layoutInfo.visibleItemsInfo.any { it.key == song.id } }
        }

    // Center the song when the player opens, and keep following it while the listener is following.
    // Once the listener has scrolled away, a change of song leaves the list where it is.
    LaunchedEffect(song.id) {
        withFrameNanos {}
        val following =
            previous == null || list.layoutInfo.visibleItemsInfo.any { it.key == previous }
        previous = song.id
        val index = queue.indexOfFirst { it.id == song.id }
        if (following && index >= 0) list.center(index)
    }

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
                        MenuEntry(stringResource(R.string.save_queue_as_playlist)) { naming = true }
                    )
                )
            }
            if (art >= MIN_ART)
                Cover(song, art, Modifier.align(Alignment.CenterHorizontally), corner = 24.dp)
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SongTitle(song, large = true, modifier = Modifier.weight(1f))
                RepeatToggle(now.repeatOne) { player.setRepeatOne(!now.repeatOne) }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SeekSlider(song, player)
                Transport(now.playing, player, large = true)
            }
            HorizontalDivider(
                Modifier.padding(top = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            QueueHeader(
                chosen = chosen,
                canShuffle = now.queue.size > 1,
                locate = !visible,
                onLocate = {
                    scope.launch {
                        queue
                            .indexOfFirst { it.id == song.id }
                            .takeIf { it >= 0 }
                            ?.let { list.center(it) }
                    }
                },
                player = player,
                clear = { chosen = emptySet() },
            )
            LazyColumn(Modifier.weight(1f), state = list) {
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
    if (naming)
        NameDialog(
            initial = "",
            taken = nameTaken,
            onSave = {
                onSaveQueue(it)
                naming = false
            },
            onDismiss = { naming = false },
        )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekSlider(song: Song, player: PlayerClient) {
    val position = rememberPosition(player)
    var drag by remember(song.id) { mutableStateOf<Float?>(null) }
    val duration = song.duration.coerceAtLeast(1)
    val ratio = drag ?: (position.longValue.toFloat() / duration).coerceIn(0f, 1f)
    val label = stringResource(R.string.seek)
    val interaction = remember { MutableInteractionSource() }
    Slider(
        ratio,
        { drag = it },
        Modifier.semantics { contentDescription = label },
        thumb = { SliderDefaults.Thumb(interaction, thumbSize = DpSize(14.dp, 14.dp)) },
        track = { SliderDefaults.Track(it, drawStopIndicator = null, thumbTrackGapSize = 0.dp) },
        onValueChangeFinished = {
            drag?.let {
                player.seek((it * duration).toLong())
                position.longValue = player.position()
            }
            drag = null
        },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(clock((ratio * duration).toLong()), fontSize = 13.sp)
        Text(clock(duration), fontSize = 13.sp)
    }
}

@Composable
private fun QueueHeader(
    chosen: Set<Long>,
    canShuffle: Boolean,
    locate: Boolean,
    onLocate: () -> Unit,
    player: PlayerClient,
    clear: () -> Unit,
) {
    Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (chosen.isEmpty()) {
            Text(
                stringResource(R.string.queue),
                Modifier.weight(1f).padding(start = 6.dp),
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
            if (locate)
                IconAction(
                    Icons.Rounded.MyLocation,
                    stringResource(R.string.locate_song),
                    onClick = onLocate,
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
        }
    }
}

private suspend fun LazyListState.center(index: Int) {
    val info = layoutInfo
    val row = info.visibleItemsInfo.firstOrNull()?.size ?: 0
    scrollToItem(index, -((info.viewportSize.height - row) / 2).coerceAtLeast(0))
}
