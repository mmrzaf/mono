package dev.mono.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.mono.R
import dev.mono.core.Song
import dev.mono.playback.PlayerClient
import kotlinx.coroutines.delay

private const val POLL_MS = 500L

/** The playhead, refreshed only while the composable that asks for it is on screen. */
@Composable
fun rememberPosition(player: PlayerClient): MutableLongState {
    val position = remember { mutableLongStateOf(player.position()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(player, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                position.longValue = player.position()
                delay(POLL_MS)
            }
        }
    }
    return position
}

@Composable
fun Transport(playing: Boolean, player: PlayerClient, large: Boolean) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (large) 24.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(
            Icons.Rounded.SkipPrevious,
            stringResource(R.string.previous),
            onClick = player::previous,
        )
        IconButton(
            onClick = player::toggle,
            modifier =
                if (large)
                    Modifier.size(64.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                else Modifier,
        ) {
            Icon(
                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                stringResource(if (playing) R.string.pause else R.string.play),
                Modifier.size(if (large) 36.dp else 28.dp),
                tint =
                    if (large) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.primary,
            )
        }
        IconAction(Icons.Rounded.SkipNext, stringResource(R.string.next), onClick = player::next)
    }
}

/** A thin seek bar with a taller touch area. It follows a finger and seeks on tap or release. */
@Composable
private fun ThinSeek(song: Song, position: MutableLongState, player: PlayerClient) {
    var drag by remember(song.id) { mutableStateOf<Float?>(null) }
    val duration = song.duration.coerceAtLeast(1)
    val ratio = drag ?: (position.longValue.toFloat() / duration).coerceIn(0f, 1f)

    fun seek(to: Float) {
        player.seek((to * duration).toLong())
        position.longValue = player.position()
    }
    val label = stringResource(R.string.seek)
    Box(
        Modifier.fillMaxWidth()
            .height(28.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(ratio, 0f..1f)
                setProgress {
                    seek(it.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(song.id) {
                detectTapGestures { seek((it.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(song.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        drag?.let(::seek)
                        drag = null
                    },
                    onDragCancel = { drag = null },
                ) { change, _ ->
                    drag = (change.position.x / size.width).coerceIn(0f, 1f)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val rail = LocalContentColor.current.copy(alpha = .24f)
        Box(Modifier.fillMaxWidth().height(3.dp).background(rail))
        Box(Modifier.fillMaxWidth(ratio).height(3.dp).background(MaterialTheme.colorScheme.primary))
    }
}

@Composable
fun MiniPlayer(now: NowPlaying, song: Song, player: PlayerClient, onOpen: () -> Unit) {
    val position = rememberPosition(player)
    Column(Modifier.fillMaxWidth()) {
        ThinSeek(song, position, player)
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f)
                    .heightIn(min = 52.dp)
                    .clickable(
                        onClickLabel = stringResource(R.string.open_player),
                        onClick = onOpen,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(song, 44.dp)
                Spacer(Modifier.width(12.dp))
                SongTitle(song, modifier = Modifier.weight(1f))
            }
            Transport(now.playing, player, large = false)
        }
    }
}

/** Divider that separates the mini player from the list above it. */
@Composable
fun MiniPlayerDivider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
