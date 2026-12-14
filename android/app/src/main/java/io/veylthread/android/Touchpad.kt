package io.veylthread.android

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun Touchpad(modifier: Modifier, enabled: Boolean, send: (JSONObject) -> Unit) {
    val dispatch by rememberUpdatedState(send)
    val gestures = if (enabled) {
        Modifier.pointerInput(Unit) {
            val slop = viewConfiguration.touchSlop
            val scrollStep = 24.dp.toPx()
            val longPress = viewConfiguration.longPressTimeoutMillis
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val deadline = SystemClock.uptimeMillis() + longPress
                var moved = false
                var usedTwoFingers = false
                var dragging = false
                var scroll = 0f
                var pointerRemainder = Offset.Zero
                try {
                    while (true) {
                        val packet = if (!moved && !usedTwoFingers && !dragging) {
                            withTimeoutOrNull((deadline - SystemClock.uptimeMillis()).coerceAtLeast(1)) {
                                awaitPointerEvent()
                            }
                        } else {
                            awaitPointerEvent()
                        }
                        if (packet == null) {
                            dragging = true
                            dispatch(event("button", "button" to "left", "action" to "down"))
                            continue
                        }
                        if (packet.changes.any { it.isConsumed }) break
                        val active = packet.changes.filter { it.pressed }
                        val primary = packet.changes.firstOrNull { it.id == down.id }
                        if (active.isEmpty()) {
                            moved = moved || (primary?.position?.minus(down.position)?.getDistance() ?: 0f) > slop
                            if (!dragging && !moved) {
                                dispatch(event("button", "button" to if (usedTwoFingers) "right" else "left", "action" to "tap"))
                            }
                            break
                        }
                        if (active.size >= 2 && !dragging) {
                            usedTwoFingers = true
                            val continuing = active.take(2).filter { it.previousPressed }
                            if (continuing.size == 2) {
                                scroll += continuing.sumOf { (it.position.y - it.previousPosition.y).toDouble() }.toFloat() / 2
                                if (abs(scroll) >= scrollStep) {
                                    val ticks = (scroll / scrollStep).toInt().coerceIn(-10, 10)
                                    dispatch(event("scroll", "y" to -ticks))
                                    scroll -= ticks * scrollStep
                                    moved = true
                                }
                            }
                        } else if (!usedTwoFingers && primary?.pressed == true) {
                            val delta = if (moved || dragging) primary.position - primary.previousPosition
                            else primary.position - down.position
                            if (moved || dragging || delta.getDistance() > slop) {
                                moved = true
                                pointerRemainder += delta / density
                                val x = pointerRemainder.x.roundToInt()
                                val y = pointerRemainder.y.roundToInt()
                                pointerRemainder -= Offset(x.toFloat(), y.toFloat())
                                sendMotion(x, y, dispatch)
                            }
                        }
                        packet.changes.forEach { it.consume() }
                    }
                } finally {
                    if (dragging) dispatch(event("button", "button" to "left", "action" to "up"))
                }
            }
        }
    } else Modifier
    Surface(
        modifier.then(gestures), shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                if (enabled) "Slide to move · Hold to drag" else "Connect to use the touchpad",
                Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

private fun sendMotion(x: Int, y: Int, send: (JSONObject) -> Unit) {
    var horizontal = x
    var vertical = y
    while (horizontal != 0 || vertical != 0) {
        val stepX = horizontal.coerceIn(-127, 127)
        val stepY = vertical.coerceIn(-127, 127)
        send(event("move", "x" to stepX, "y" to stepY))
        horizontal -= stepX
        vertical -= stepY
    }
}
