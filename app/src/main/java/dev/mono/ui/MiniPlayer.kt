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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.mono.R
import dev.mono.core.Song
import dev.mono.core.clock
import dev.mono.playback.PlayerClient
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val POLL_MS = 500L

/** Where the song is, and where a finger on the seek bar would take it. */
@Stable
class Playhead(position: Long) {
    var position by mutableLongStateOf(position)
    var target by mutableStateOf<Long?>(null)

    /** The time to show: the target while dragging, otherwise the position. */
    val shown
        get() = target ?: position
}

/**
 * The playhead of the song. The position is read when [songId] or [playing] changes and, while
 * playing, twice a second, and only while the composable that asks for it is on screen.
 */
@Composable
fun rememberPlayhead(player: PlayerClient, playing: Boolean, songId: Long): Playhead {
    val playhead = remember(songId) { Playhead(player.position()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(player, lifecycle, playing, playhead) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            playhead.position = player.position()
            while (playing) {
                delay(POLL_MS)
                playhead.position = player.position()
            }
        }
    }
    return playhead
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

/**
 * A seek bar that follows a finger and seeks on tap or release. The touch area is taller than the
 * rail it draws; a [thumb] radius above zero draws a handle at the playhead.
 */
@Composable
fun SeekBar(
    song: Song,
    playhead: Playhead,
    player: PlayerClient,
    rail: Dp = 3.dp,
    thumb: Dp = 0.dp,
) {
    val duration = song.duration.coerceAtLeast(1)
    val ratio = (playhead.shown.toFloat() / duration).coerceIn(0f, 1f)

    fun seek(to: Long) {
        player.seek(to)
        playhead.position = player.position()
    }
    val label = stringResource(R.string.seek)
    val time = stringResource(R.string.seek_time, clock(playhead.shown), clock(song.duration))
    val track = LocalContentColor.current.copy(alpha = .24f)
    val fill = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxWidth()
            .height(maxOf(28.dp, thumb * 2 + 12.dp))
            .semantics {
                contentDescription = label
                stateDescription = time
                progressBarRangeInfo = ProgressBarRangeInfo(ratio, 0f..1f)
                setProgress {
                    seek((it.coerceIn(0f, 1f) * duration).toLong())
                    true
                }
            }
            .pointerInput(playhead, duration) {
                // The rail starts and ends a thumb's radius inside the touch area.
                val inset = thumb.toPx()
                fun time(x: Float) =
                    (((x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f) * duration).toLong()
                coroutineScope {
                    launch { detectTapGestures { seek(time(it.x)) } }
                    launch {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                playhead.target?.let(::seek)
                                playhead.target = null
                            },
                            onDragCancel = { playhead.target = null },
                        ) { change, _ ->
                            playhead.target = time(change.position.x)
                        }
                    }
                }
            }
            .drawBehind {
                val inset = thumb.toPx()
                val width = size.width - 2 * inset
                val y = size.height / 2
                val stroke = rail.toPx()
                val cap = StrokeCap.Round
                drawLine(track, Offset(inset, y), Offset(inset + width, y), stroke, cap)
                drawLine(fill, Offset(inset, y), Offset(inset + width * ratio, y), stroke, cap)
                if (inset > 0f) drawCircle(fill, inset, Offset(inset + width * ratio, y))
            }
    )
}

@Composable
fun MiniPlayer(
    now: NowPlaying,
    song: Song,
    player: PlayerClient,
    onOpen: () -> Unit,
    openLabel: String = stringResource(R.string.open_player),
) {
    val playhead = rememberPlayhead(player, now.playing, song.id)
    Column(Modifier.fillMaxWidth()) {
        SeekBar(song, playhead, player)
        Row(
            Modifier.padding(start = KEYLINE, end = ICON_EDGE, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f)
                    .heightIn(min = 52.dp)
                    .clickable(onClickLabel = openLabel, onClick = onOpen),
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
