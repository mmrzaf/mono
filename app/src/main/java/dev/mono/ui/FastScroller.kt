package dev.mono.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** A list shorter than this many screens is quicker to fling than to drag. */
private const val SCREENS = 4
private const val LINGER_MS = 1_200L
private val THUMB = 56.dp

/**
 * A handle at the edge of a long list that appears while it scrolls. Dragging it crosses the whole
 * list, and [label] says where in the list a row is.
 */
@Composable
fun FastScroller(list: LazyListState, modifier: Modifier = Modifier, label: (Int) -> String?) {
    val long by
        remember(list) {
            derivedStateOf {
                val info = list.layoutInfo
                info.totalItemsCount > info.visibleItemsInfo.size * SCREENS
            }
        }
    var dragging by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    val active = dragging || list.isScrollInProgress
    LaunchedEffect(active) {
        if (active) shown = true
        else {
            delay(LINGER_MS)
            shown = false
        }
    }
    val opacity = animateFloatAsState(if (shown && long) 1f else 0f, label = "scroller")
    val visible by remember { derivedStateOf { opacity.value > 0f } }
    if (!visible) return

    BoxWithConstraints(
        modifier.fillMaxHeight().graphicsLayer { alpha = opacity.value }.clearAndSetSemantics {}
    ) {
        val track = with(LocalDensity.current) { (maxHeight - THUMB).toPx() }.coerceAtLeast(1f)
        val travel by rememberUpdatedState(track)
        // While dragging the handle follows the finger, and otherwise it follows the list.
        var held by remember { mutableFloatStateOf(0f) }
        fun place() = (list.progress() * travel).coerceIn(0f, travel)
        Box(
            Modifier.align(Alignment.TopEnd)
                .offset { IntOffset(0, (if (dragging) held else place()).roundToInt()) }
                .size(32.dp, THUMB)
                .pointerInput(list) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            held = place()
                            dragging = true
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, delta ->
                        change.consume()
                        held = (held + delta).coerceIn(0f, travel)
                        list.requestScrollToItem((held / travel * list.lastTop()).roundToInt())
                    }
                },
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                Modifier.padding(end = 3.dp)
                    .size(if (dragging) 7.dp else 5.dp, THUMB)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
            )
        }
        val text = if (dragging) label(list.firstVisibleItemIndex) else null
        if (text != null)
            Surface(
                Modifier.align(Alignment.TopEnd).offset {
                    IntOffset(-44.dp.roundToPx(), held.roundToInt())
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
            ) {
                Text(
                    text,
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
    }
}

/** The index of the first row when the list is scrolled to its end. */
private fun LazyListState.lastTop() =
    (layoutInfo.totalItemsCount - layoutInfo.visibleItemsInfo.size + 1).coerceAtLeast(1)

private fun LazyListState.progress(): Float {
    val row = layoutInfo.visibleItemsInfo.firstOrNull()?.size?.coerceAtLeast(1) ?: return 0f
    return (firstVisibleItemIndex + firstVisibleItemScrollOffset.toFloat() / row) / lastTop()
}
