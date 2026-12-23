package dev.mono.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import dev.mono.R
import dev.mono.core.Song
import dev.mono.playback.PlayerClient

/** The queue under its header, with whatever [top] puts above both. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QueueList(
    queue: List<Song>,
    current: Long,
    chosen: Set<Long>,
    rowHeight: Int,
    list: LazyListState,
    player: PlayerClient,
    onChoose: (Set<Long>) -> Unit,
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    top: LazyListScope.() -> Unit,
) {
    val reorder =
        rememberReorder(list, { it.key as? Long }) { held, anchor ->
            player.place(if (held in chosen) chosen else setOf(held), anchor)
        }
    val picking = chosen.isNotEmpty()
    Box(modifier) {
        LazyColumn(Modifier.fillMaxSize(), state = list) {
            top()
            stickyHeader(key = "queue") { header() }
            items(queue, key = { it.id }) { song ->
                val toggle = {
                    onChoose(if (song.id in chosen) chosen - song.id else chosen + song.id)
                }
                SongRow(
                    song = song,
                    height = rowHeight,
                    current = song.id == current,
                    picking = picking,
                    selected = song.id in chosen,
                    onClick = { if (picking) toggle() else player.jump(song.id) },
                    onLongClick = toggle,
                    modifier = if (picking) draggable(reorder, song.id) else Modifier,
                    handle = if (picking) ({ DragHandle(reorder, song.id) }) else null,
                )
            }
        }
        HeldRow(reorder) { id ->
            queue.find { it.id == id }?.let { HeldSong(it, rowHeight, id in chosen) }
        }
        // Its handle would lie over the drag handles.
        if (!picking) FastScroller(list, Modifier.align(Alignment.TopEnd)) { null }
    }
}

@Composable
fun QueueHeader(
    chosen: Set<Long>,
    canShuffle: Boolean,
    player: PlayerClient,
    clear: () -> Unit,
    onAdd: () -> Unit,
    onShare: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = ICON_EDGE),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chosen.isEmpty()) {
            Text(
                stringResource(R.string.queue),
                Modifier.weight(1f).padding(start = KEYLINE - ICON_EDGE),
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
            Text(
                plural(R.plurals.selected_count, chosen.size, chosen.size),
                Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Bold,
            )
            IconAction(
                Icons.Rounded.RemoveCircleOutline,
                stringResource(R.string.remove_from_queue),
            ) {
                player.remove(chosen)
                clear()
            }
            AddToPlaylistButton(onClick = onAdd)
            OverflowMenu(
                buildList {
                    add(MenuEntry(stringResource(R.string.share), onClick = onShare))
                    // The handles do this by dragging; the entries are for everyone who cannot.
                    add(MenuEntry(stringResource(R.string.move_up)) { player.move(chosen, -1) })
                    add(MenuEntry(stringResource(R.string.move_down)) { player.move(chosen, 1) })
                }
            )
        }
    }
}

/** Scrolls the row to the middle of the list, once more after the compact bar changed its size. */
suspend fun LazyListState.center(index: Int) {
    repeat(2) {
        val info = layoutInfo
        val row = info.visibleItemsInfo.lastOrNull()?.size ?: 0
        scrollToItem(index, -((info.viewportSize.height - row) / 2).coerceAtLeast(0))
        withFrameNanos {}
    }
}
