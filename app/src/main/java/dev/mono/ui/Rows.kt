package dev.mono.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mono.R
import dev.mono.core.Group
import dev.mono.core.Song
import dev.mono.core.clock

/** Title and artist, with the wording for a missing artist. */
@Composable
fun SongTitle(song: Song, modifier: Modifier = Modifier, large: Boolean = false) {
    Column(modifier) {
        BidiText(
            song.title,
            Modifier.fillMaxWidth(),
            fontWeight = FontWeight.SemiBold,
            fontSize = if (large) 20.sp else 16.sp,
            maxLines = if (large) 2 else 1,
        )
        BidiText(
            song.artist.ifBlank { stringResource(R.string.unknown_artist) },
            Modifier.fillMaxWidth(),
            color = LocalContentColor.current.copy(alpha = .78f),
            fontSize = 14.sp,
        )
    }
}

/** How much of a group is selected: a circle, a check, or a dash for part of it. */
@Composable
fun Marker(selected: Int, total: Int, onClick: (() -> Unit)?) {
    val (icon, label) =
        when {
            selected == 0 -> Icons.Rounded.RadioButtonUnchecked to stringResource(R.string.select)
            selected == total -> Icons.Rounded.CheckCircle to stringResource(R.string.deselect)
            else -> Icons.Rounded.RemoveCircle to stringResource(R.string.deselect)
        }
    val tint = MaterialTheme.colorScheme.primary
    if (onClick == null) Icon(icon, null, Modifier.size(24.dp), tint = tint)
    else IconAction(icon, label, tint = tint, onClick = onClick)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    song: Song,
    height: Int,
    current: Boolean,
    picking: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    handle: (@Composable () -> Unit)? = null,
) {
    val primary = MaterialTheme.colorScheme.primary
    val playing = stringResource(R.string.playing)
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .heightIn(min = height.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (current) primary.copy(alpha = .20f) else Color.Transparent)
            .semantics(mergeDescendants = true) {
                if (picking) this.selected = selected
                if (current) stateDescription = playing
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picking) {
            Marker(if (selected) 1 else 0, 1, null)
            Box(Modifier.size(12.dp))
        } else if (current) {
            Icon(
                Icons.Rounded.Equalizer,
                null,
                Modifier.padding(end = 10.dp).size(18.dp),
                tint = primary,
            )
        }
        SongTitle(song, modifier = Modifier.weight(1f))
        Text(clock(song.duration), Modifier.padding(start = 8.dp), fontSize = 14.sp)
        handle?.invoke()
    }
}

/** A song row as it looks while it is dragged. */
@Composable
fun HeldSong(song: Song, height: Int, selected: Boolean) =
    SongRow(
        song,
        height,
        current = false,
        picking = true,
        selected = selected,
        onClick = {},
        onLongClick = {},
        handle = { DragMark(Modifier.size(48.dp)) },
    )

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupRow(
    group: Group,
    height: Int,
    picking: Boolean,
    selectedCount: Int,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) {
    val name = group.name.ifBlank { stringResource(R.string.unknown) }
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = height.dp)
            .combinedClickable(onClick = onOpen, onLongClick = onToggle)
            .padding(start = if (picking) ICON_EDGE else KEYLINE, end = KEYLINE),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picking) Marker(selectedCount, group.songs.size, onToggle)
        BidiText(name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
        Text(group.songs.size.toString(), Modifier.padding(start = 8.dp), fontSize = 14.sp)
    }
}
