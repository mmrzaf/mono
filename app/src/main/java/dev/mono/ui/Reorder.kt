package dev.mono.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val EDGE = 72.dp
private val STEP = 14.dp

/**
 * Dragging rows of [list] to a new place. A copy of the held row follows the finger and a line
 * shows the gap it would drop into; the list itself changes once, on release. Near the edges the
 * list scrolls.
 */
@Stable
class Reorder(
    private val list: LazyListState,
    private val edge: Float,
    private val step: Float,
    private val idOf: (LazyListItemInfo) -> Long?,
    private val onDrop: (held: Long, anchor: Long?) -> Unit,
) {
    var held by mutableStateOf<Long?>(null)
        private set

    private var finger by mutableFloatStateOf(0f)
    private var grab = 0f

    /** Where the copy of the held row is drawn, from the top of the list. */
    val top
        get() = finger - grab

    private fun rows() = list.layoutInfo.visibleItemsInfo.filter { idOf(it) != null }

    /** The row the held one would land above, or null when the finger is below them all. */
    private val anchor by derivedStateOf {
        rows().firstOrNull { finger < it.offset + it.size / 2f }?.let(idOf)
    }

    /** Whether the last row in view is the last of the list, so below it is a place to drop. */
    private val atEnd by derivedStateOf {
        rows().lastOrNull()?.index == list.layoutInfo.totalItemsCount - 1
    }

    /** Where the gap the held row would drop into is, from the top of the list. */
    val gap: Int?
        get() {
            val rows = rows()
            val next = rows.firstOrNull { idOf(it) == anchor }
            return next?.offset ?: rows.lastOrNull()?.takeIf { atEnd }?.let { it.offset + it.size }
        }

    /** Picks up the row of [id] at [y] from the centre of the row. */
    fun start(id: Long, y: Float) {
        val row = rows().firstOrNull { idOf(it) == id } ?: return
        grab = row.size / 2f + y
        finger = row.offset + grab
        held = id
    }

    fun drag(delta: Float) {
        finger += delta
    }

    fun drop() {
        val id = held ?: return
        val target = anchor
        val moved = target != id && (target != null || atEnd)
        held = null
        if (moved) onDrop(id, target)
    }

    fun cancel() {
        held = null
    }

    suspend fun scrollAtEdges() {
        while (held != null) {
            withFrameNanos {}
            val info = list.layoutInfo
            val above = info.viewportStartOffset + edge - finger
            val below = finger - (info.viewportEndOffset - edge)
            when {
                above > 0 -> list.scrollBy(-step * (above / edge).coerceAtMost(1f))
                below > 0 -> list.scrollBy(step * (below / edge).coerceAtMost(1f))
            }
        }
    }
}

/**
 * [idOf] returns null for rows that cannot move. [onDrop] gets the held row and the row it was
 * dropped above, or null for the end of the list.
 */
@Composable
fun rememberReorder(
    list: LazyListState,
    idOf: (LazyListItemInfo) -> Long?,
    onDrop: (held: Long, anchor: Long?) -> Unit,
): Reorder {
    val drop by rememberUpdatedState(onDrop)
    val density = LocalDensity.current
    val state =
        remember(list, density) {
            with(density) {
                Reorder(list, EDGE.toPx(), STEP.toPx(), idOf) { held, anchor -> drop(held, anchor) }
            }
        }
    LaunchedEffect(state.held) { state.scrollAtEdges() }
    return state
}

/**
 * The copy of the held row that follows the finger, and over it the line where it would land. Place
 * it over the list.
 */
@Composable
fun HeldRow(reorder: Reorder, row: @Composable (id: Long) -> Unit) {
    val id = reorder.held ?: return
    val color = MaterialTheme.colorScheme.primary
    Surface(
        Modifier.fillMaxWidth().offset { IntOffset(0, reorder.top.roundToInt()) },
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 6.dp,
    ) {
        row(id)
    }
    // The gap is always within half a row of the finger, so under the held row it would be hidden.
    Canvas(Modifier.fillMaxSize()) {
        val y = reorder.gap?.toFloat() ?: return@Canvas
        val inset = 12.dp.toPx()
        drawLine(
            color,
            Offset(inset, y),
            Offset(size.width - inset, y),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

/** Rows that can be dragged slide to their new places, and the held one leaves a faint trace. */
@Composable
fun LazyItemScope.draggable(reorder: Reorder, id: Long): Modifier =
    Modifier.animateItem().alpha(if (reorder.held == id) .3f else 1f)

/**
 * The part of a row that drags it. It has no label because it does nothing for a screen reader,
 * which finds Move up and Move down in the selection menu.
 */
@Composable
fun DragHandle(reorder: Reorder, id: Long, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val row = LocalPinnableContainer.current
    val held = reorder.held == id
    // The gesture lives in this row, so the row must survive being scrolled out of view.
    DisposableEffect(held, row) {
        val pin = if (held) row?.pin() else null
        onDispose { pin?.release() }
    }
    // The held song can leave the list, and then nothing would end the drag.
    DisposableEffect(reorder, id) { onDispose { if (reorder.held == id) reorder.cancel() } }
    Box(
        modifier.size(48.dp).pointerInput(reorder, id) {
            awaitEachGesture {
                val down = awaitFirstDown()
                // Otherwise the row takes a slow start for a long press and changes the selection.
                down.consume()
                val start =
                    awaitVerticalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        ?: return@awaitEachGesture
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                // The handle is centred in its row.
                reorder.start(id, start.position.y - size.height / 2f)
                val released =
                    verticalDrag(start.id) {
                        reorder.drag(it.positionChange().y)
                        it.consume()
                    }
                if (released) reorder.drop() else reorder.cancel()
            }
        },
        propagateMinConstraints = true,
    ) {
        DragMark()
    }
}

@Composable
fun DragMark(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Icon(
            Icons.Rounded.DragHandle,
            contentDescription = null,
            tint = LocalContentColor.current.copy(alpha = .6f),
        )
    }
}
