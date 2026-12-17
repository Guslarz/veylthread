package com.guslarz.veylthread.android.touchpad

import com.guslarz.veylthread.android.connection.MAX_MOTION
import com.guslarz.veylthread.android.connection.MAX_SCROLL
import com.guslarz.veylthread.android.input.InputCommand
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal class TouchpadGesture(
    private val slop: Float,
    private val scrollStep: Float,
    private val density: Float,
    private val sensitivity: Float,
    private val send: (InputCommand) -> Unit,
) {
    private var moved = false
    private var usedTwoFingers = false
    private var scroll = 0f
    private var remainderX = 0f
    private var remainderY = 0f

    var dragging = false
        private set
    val moving: Boolean get() = moved || dragging
    val waitingForLongPress: Boolean get() = !moving && !usedTwoFingers

    fun hold() {
        dragging = true
        send(InputCommand.Drag(pressed = true))
    }

    fun release(distance: Float) {
        if (!dragging && !moved && distance <= slop) {
            send(InputCommand.Click(right = usedTwoFingers))
        }
    }

    fun scroll(delta: Float?) {
        usedTwoFingers = true
        if (delta == null) return
        scroll += delta
        if (abs(scroll) >= scrollStep) {
            val ticks = (scroll / scrollStep).toInt().coerceIn(-MAX_SCROLL, MAX_SCROLL)
            send(InputCommand.Scroll(-ticks))
            scroll -= ticks * scrollStep
            moved = true
        }
    }

    fun move(dx: Float, dy: Float) {
        if (usedTwoFingers || (!moving && sqrt(dx * dx + dy * dy) <= slop)) return
        moved = true
        remainderX += dx / density * sensitivity
        remainderY += dy / density * sensitivity
        var x = remainderX.roundToInt()
        var y = remainderY.roundToInt()
        remainderX -= x.toFloat()
        remainderY -= y.toFloat()
        while (x != 0 || y != 0) {
            val stepX = x.coerceIn(-MAX_MOTION, MAX_MOTION)
            val stepY = y.coerceIn(-MAX_MOTION, MAX_MOTION)
            send(InputCommand.Move(stepX, stepY))
            x -= stepX
            y -= stepY
        }
    }

    fun finish() {
        if (dragging) {
            dragging = false
            send(InputCommand.Drag(pressed = false))
        }
    }
}
