package com.guslarz.veylthread.android.touchpad

import com.guslarz.veylthread.android.input.InputCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchpadGestureTest {
    private val commands = mutableListOf<InputCommand>()
    private val send: (InputCommand) -> Unit = { commands.add(it) }

    @Test
    fun touchpadDistinguishesTapsAndScrollingAtAnySensitivity() {
        for (sensitivity in listOf(0.5f, 1f, 2f)) {
            commands.clear()
            gesture(sensitivity).apply {
                move(1f, 0f)
                assertTrue(waitingForLongPress)
                release(1f)
            }
            gesture(sensitivity).apply {
                scroll(null)
                release(1f)
            }
            gesture(sensitivity).apply {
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

    @Test
    fun sensitivityScalesMotionAndAccumulatesFractionalDeltas() {
        for ((sensitivity, distance) in listOf(0.5f to 3, 1f to 6, 2f to 12)) {
            commands.clear()
            gesture(sensitivity).apply {
                move(8f, -8f)
                repeat(4) { move(1f, -1f) }
            }
            val moves = commands.filterIsInstance<InputCommand.Move>()
            assertEquals(distance, moves.sumOf { it.x })
            assertEquals(-distance, moves.sumOf { it.y })
        }
    }

    @Test
    fun increasedSensitivityScalesDragAndSplitsLargeDeltas() {
        gesture(2f).apply {
            hold()
            move(180f, -140f)
            finish()
        }
        assertEquals(
            listOf(
                InputCommand.Drag(pressed = true),
                InputCommand.Move(127, -127),
                InputCommand.Move(53, -13),
                InputCommand.Drag(pressed = false),
            ),
            commands,
        )
    }

    private fun gesture(sensitivity: Float = 1f) =
        TouchpadGesture(slop = 2f, scrollStep = 20f, density = 2f, sensitivity = sensitivity, send = send)
}
