package dev.mono.ui

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dev.mono.core.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Art(val image: ImageBitmap?)

private val cache = LruCache<Long, Art>(4)

/** The large cover is about this many pixels wide on the densest phones. */
private const val EDGE = 640

/**
 * Embedded artwork for the song, or a neutral placeholder. Only the playing song's cover is ever
 * loaded.
 */
@Composable
fun Cover(song: Song, size: Dp, modifier: Modifier = Modifier, corner: Dp = 8.dp) {
    val context = LocalContext.current.applicationContext
    val art by
        produceState<Art?>(cache[song.id], song.id, song.uri) {
            value = cache[song.id] ?: withContext(Dispatchers.IO) { load(context, song) }
        }
    val tint = MaterialTheme.colorScheme.onSurface
    Box(
        modifier.size(size).clip(RoundedCornerShape(corner)).background(tint.copy(alpha = .08f)),
        contentAlignment = Alignment.Center,
    ) {
        art?.image?.let {
            Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
            ?: Icon(
                Icons.Rounded.MusicNote,
                null,
                Modifier.size(size / 2),
                tint = tint.copy(alpha = .45f),
            )
    }
}

private fun load(context: android.content.Context, song: Song): Art {
    val image =
        try {
            val bytes =
                MediaMetadataRetriever().use {
                    it.setDataSource(context, song.uri.toUri())
                    it.embeddedPicture
                }
            bytes?.let { decode(it) }
        } catch (e: Exception) {
            null
        }
    return Art(image).also { cache.put(song.id, it) }
}

/**
 * Decodes at a size near what the screen needs, so a large embedded image cannot exhaust memory.
 */
private fun decode(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= EDGE) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}
