package com.guslarz.veylthread.android.touchpad

import com.guslarz.veylthread.android.input.InputCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchpadGestureTest {
    private val commands = mutableListOf<InputCommand>()
    private val send: (InputCommand) -> Unit = { commands.add(it) }

    @Test
    fun touchpadDistinguishesTapsAndScrolling() {
        gesture().release(1f)
        gesture().apply {
            scroll(null)
            release(1f)
        }
        gesture().apply {
            scroll(9f)
            scroll(246f)
            scroll(1f)
            release(1f)
        }
        assertEquals(
            listOf(
                InputCommand.Click(right = false),
                InputCommand.Click(right = true),
                InputCommand.Scroll(-10),
                InputCommand.Scroll(-2),
            ),
            commands,
        )
    }

    @Test
    fun touchpadPreservesMotionAndReleasesCancelledDrag() {
        val gesture = gesture()
        gesture.move(1f, 0f)
        assertTrue(gesture.waitingForLongPress)
        gesture.hold()
        gesture.move(600f, -260f)
        gesture.finish()

        assertEquals(
            listOf(
                InputCommand.Drag(pressed = true),
                InputCommand.Move(127, -127),
                InputCommand.Move(127, -3),
                InputCommand.Move(46, 0),
                InputCommand.Drag(pressed = false),
            ),
            commands,
        )
    }

    private fun gesture() = TouchpadGesture(slop = 2f, scrollStep = 20f, density = 2f, send = send)
}
