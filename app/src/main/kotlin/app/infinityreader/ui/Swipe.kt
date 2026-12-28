package app.infinityreader.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.infinityreader.core.SwipeAction
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private fun iconFor(a: SwipeAction): ImageVector = when (a) {
    SwipeAction.SAVE -> Icons.Bookmark
    SwipeAction.HIDE -> Icons.Hide
    SwipeAction.SHARE -> Icons.Share
    SwipeAction.OPEN_LIVE -> Icons.Loop
    SwipeAction.COLLAPSE -> Icons.Up
    SwipeAction.COPY -> Icons.Copy
    SwipeAction.NONE -> Icons.Close
}

/**
 * A row that can be pushed either way. It follows the finger, can be caught again while it springs back,
 * and offers the same actions by name to a screen reader.
 */
@Composable
fun SwipeRow(start: SwipeAction, end: SwipeAction, onAction: (SwipeAction) -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val look = LocalLook.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val reach = with(LocalDensity.current) { 88.dp.toPx() }
    var armed by remember { mutableStateOf(false) }
    val drag = rememberDraggableState { d ->
        scope.launch {
            val raw = offset.value + d
            val allowed = if (raw > 0) start != SwipeAction.NONE else end != SwipeAction.NONE
            // Past the trigger point the row gets heavier, so the edge can be felt.
            val next = if (!allowed) 0f else if (abs(raw) > reach && raw.sign == d.sign) offset.value + d * 0.35f else raw
            offset.snapTo(next.coerceIn(-reach * 1.6f, reach * 1.6f))
            val now = abs(offset.value) >= reach
            if (now != armed) { armed = now; if (now) look.buzz() }
        }
    }
    val actions = listOf(start, end).filter { it != SwipeAction.NONE }.distinct().map { a -> CustomAccessibilityAction(a.label) { onAction(a); true } }
    Box(modifier.semantics { customActions = actions }.draggable(drag, Orientation.Horizontal, onDragStopped = {
        val fired = if (abs(offset.value) >= reach) (if (offset.value > 0) start else end) else null
        armed = false
        fired?.let(onAction)
        if (look.motion) offset.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) else offset.snapTo(0f)
    })) {
        val x = offset.value
        if (x != 0f) {
            val a = if (x > 0) start else end
            Box(Modifier.matchParentSize().background(if (armed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Icon(iconFor(a), null, Modifier.align(if (x > 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 28.dp),
                    tint = if (armed) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box(Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }) { content() }
    }
}
