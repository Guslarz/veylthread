package com.guslarz.veylthread.android.touchpad

import com.guslarz.veylthread.android.input.InputCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchpadGestureTest {
    private val commands = mutableListOf<InputCommand>()
    private val send: (InputCommand) -> Unit = { commands.add(it) }

    @Test
    fun touchpadDistinguishesOneAndTwoFingerTaps() {
        gesture().release(1f)
        gesture().apply {
            scroll(0f)
            scroll(1f)
            release(1f)
        }

        assertEquals(listOf(InputCommand.Click(right = false), InputCommand.Click(right = true)), commands)
    }

    @Test
    fun shortTwoFingerSwipesScrollInBothDirectionsWithoutMovingOrClicking() {
        for (direction in listOf(-1, 1)) {
            val gesture = gesture()
            gesture.scroll(direction * 1.5f)
            assertTrue(commands.isEmpty())
            gesture.scroll(direction * 1.5f)
            gesture.scroll(direction * 2f)
            gesture.move(30f, 35f)
            gesture.release(1f)
            assertEquals(listOf(InputCommand.Scroll(-direction)), commands)
            commands.clear()
        }
    }

    @Test
    fun twoFingerScrollPreservesRemainingDistanceAcrossBoundedCommands() {
        val gesture = gesture()
        gesture.scroll(9f)
        gesture.scroll(232f)
        gesture.scroll(1f)

        assertEquals(
            listOf(InputCommand.Scroll(-1), InputCommand.Scroll(-10), InputCommand.Scroll(-2)),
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
