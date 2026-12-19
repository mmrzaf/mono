@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.mono

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlinx.coroutines.*

fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

@Composable
fun Marker(count: Int, size: Int, pick: () -> Unit) {
    Tool(
        when {
            count == 0 -> Icons.Rounded.RadioButtonUnchecked
            count == size -> Icons.Rounded.CheckCircle
            else -> Icons.Rounded.RemoveCircle
        },
        if (count == 0) "Select" else "Selected $count of $size",
        MaterialTheme.colorScheme.primary,
        pick,
    )
}

@Composable
fun Title(song: Song, big: Boolean = false) {
    Column {
        Text(
            song.title,
            maxLines = if (big) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (big) 20.sp else 16.sp,
            lineHeight = if (big) 24.sp else 20.sp,
        )
        Text(
            song.artist,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            color = LocalContentColor.current.copy(alpha = .78f),
        )
    }
}

@Composable
fun Track(
    song: Song,
    current: Boolean,
    height: Dp,
    selecting: Boolean,
    selected: Boolean,
    tap: () -> Unit,
    hold: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 8.dp)
            .heightIn(min = height)
            .clip(RoundedCornerShape(8.dp))
            .background(if (current) primary.copy(alpha = .22f) else Color.Transparent)
            .combinedClickable(onClick = tap, onLongClick = hold)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) Marker(if (selected) 1 else 0, 1, tap)
        else if (current)
            Icon(
                Icons.Rounded.Equalizer,
                "Current song",
                Modifier.padding(end = 10.dp).size(18.dp),
                tint = primary,
            )
        Box(Modifier.weight(1f)) { Title(song) }
        Text(clock(song.duration), Modifier.padding(start = 8.dp), fontSize = 14.sp)
    }
}

@Composable
private fun Transport(service: Playback, now: Now, large: Boolean) {
    val play = if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (large) 22.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tool(Icons.Rounded.SkipPrevious, "Previous") { service.step(-1) }
        IconButton(
            onClick = service::toggle,
            modifier =
                if (large)
                    Modifier.size(60.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                else Modifier,
        ) {
            Icon(
                play,
                if (now.playing) "Pause" else "Play",
                Modifier.size(if (large) 36.dp else 28.dp),
                tint =
                    if (large) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.primary,
            )
        }
        Tool(Icons.Rounded.SkipNext, "Next") { service.step(1) }
    }
}

@Composable
fun Mini(service: Playback, now: Now, song: Song, expand: () -> Unit) {
    Column {
        Box(Modifier.fillMaxWidth().height(22.dp), contentAlignment = Alignment.Center) {
            Seek(service, song, true)
        }
        Row(
            Modifier.padding(start = 17.dp, end = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClick = expand),
                contentAlignment = Alignment.CenterStart,
            ) {
                Title(song)
            }
            Transport(service, now, false)
        }
    }
}

@Composable
fun Seek(service: Playback, song: Song, mini: Boolean) {
    val ms by service.progress.collectAsStateWithLifecycle()
    var drag by remember(song.id) { mutableStateOf<Float?>(null) }
    val duration = song.duration.coerceAtLeast(1)
    val ratio = drag ?: (ms.toFloat() / duration).coerceIn(0f, 1f)
    fun finish() {
        drag?.let { service.seek((it * duration).toLong()) }
        drag = null
    }
    if (mini) {
        Box(
            Modifier.fillMaxSize().pointerInput(song.id) {
                detectHorizontalDragGestures(
                    onDragEnd = ::finish,
                    onDragCancel = { drag = null },
                ) { change, _ ->
                    drag = (change.position.x / size.width).coerceIn(0f, 1f)
                }
            },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier.fillMaxWidth()
                    .height(3.dp)
                    .background(LocalContentColor.current.copy(alpha = .24f))
            )
            Box(
                Modifier.fillMaxWidth(ratio)
                    .height(3.dp)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    } else {
        Slider(ratio, { drag = it }, onValueChangeFinished = ::finish)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clock((ratio * duration).toLong()), fontSize = 13.sp)
            Text(clock(duration), fontSize = 13.sp)
        }
    }
}

@Composable
fun Cover(song: Song) {
    val app = LocalContext.current.applicationContext
    val image by
        produceState<ImageBitmap?>(null, song.uri, song.modified) {
            value = null
            value =
                withContext(Dispatchers.IO) {
                    runCatching {
                            val bytes =
                                MediaMetadataRetriever().use {
                                    it.setDataSource(app, song.uri.toUri())
                                    it.embeddedPicture
                                } ?: return@runCatching null
                            val opt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opt)
                            opt.inJustDecodeBounds = false
                            while (maxOf(opt.outWidth, opt.outHeight) / opt.inSampleSize > 512) opt
                                .inSampleSize *= 2
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opt)
                                ?.asImageBitmap()
                        }
                        .getOrNull()
                }
        }
    Box(
        Modifier.size(68.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(LocalContentColor.current.copy(alpha = .1f)),
        contentAlignment = Alignment.Center,
    ) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Icon(
                Icons.Rounded.MusicNote,
                null,
                tint = LocalContentColor.current.copy(alpha = .45f),
            )
    }
}
