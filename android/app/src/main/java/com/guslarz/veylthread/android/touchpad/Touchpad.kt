package com.guslarz.veylthread.android.touchpad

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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.guslarz.veylthread.android.input.InputCommand

@Composable
internal fun Touchpad(modifier: Modifier, enabled: Boolean, sensitivity: Float, send: (InputCommand) -> Unit) {
    val dispatch by rememberUpdatedState(send)
    val currentSensitivity by rememberUpdatedState(sensitivity)
    val gestures = if (enabled) {
        Modifier.pointerInput(Unit) {
            val slop = viewConfiguration.touchSlop
            val scrollStep = 24.dp.toPx()
            val longPress = viewConfiguration.longPressTimeoutMillis
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val deadline = SystemClock.uptimeMillis() + longPress
                val gesture = TouchpadGesture(slop, scrollStep, density, currentSensitivity) { dispatch(it) }
                try {
                    while (true) {
                        val packet = if (gesture.waitingForLongPress) {
                            withTimeoutOrNull((deadline - SystemClock.uptimeMillis()).coerceAtLeast(1)) {
                                awaitPointerEvent()
                            }
                        } else {
                            awaitPointerEvent()
                        }
                        if (packet == null) {
                            gesture.hold()
                            continue
                        }
                        if (packet.changes.any { it.isConsumed }) break
                        val active = packet.changes.filter { it.pressed }
                        val primary = packet.changes.firstOrNull { it.id == down.id }
                        if (active.isEmpty()) {
                            gesture.release(primary?.position?.minus(down.position)?.getDistance() ?: 0f)
                            break
                        }
                        if (active.size >= 2 && !gesture.dragging) {
                            val (first, second) = active
                            val delta = if (first.previousPressed && second.previousPressed) {
                                ((first.position.y - first.previousPosition.y).toDouble() +
                                    (second.position.y - second.previousPosition.y)).toFloat() / 2
                            } else null
                            gesture.scroll(delta)
                        } else if (primary?.pressed == true) {
                            val origin = if (gesture.moving) primary.previousPosition else down.position
                            val delta = primary.position - origin
                            gesture.move(delta.x, delta.y)
                        }
                        packet.changes.forEach { it.consume() }
                    }
                } finally {
                    gesture.finish()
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
