package com.guslarz.veylthread.android.keyboard

import com.guslarz.veylthread.android.input.InputCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardInputTest {
    private val commands = mutableListOf<InputCommand>()
    private val send: (InputCommand) -> Unit = { commands.add(it) }

    @Test
    fun mapsEditsAndPolishText() {
        assertEquals(TextChange(2, "ęślę"), textChange("gxy", "gęślę"))
        assertEquals(TextChange(1, ""), textChange("ab", "a"))
        assertTrue("Zażółć gęślą jaźń!".all(::isRemoteCharacter))
        assertFalse(isRemoteCharacter('☺'))
    }

    @Test
    fun keyboardPreservesEditsPolishTextAndOneShotShortcuts() {
        val initial = KeyboardInput().toggle("ctrl")
        val typed = initial.edit("Aż", composing = false, empty = false, wasPlaceholder = true, send = send)
        assertFalse(typed.resetField)
        assertTrue(typed.input.modifiers.isEmpty())
        assertEquals(listOf(InputCommand.Key("a", setOf("ctrl")), InputCommand.Text("ż")), commands)

        commands.clear()
        val replaced = typed.input.edit("Aę☺", composing = false, empty = false, wasPlaceholder = false, send = send)
        assertEquals(listOf(InputCommand.Key("backspace", emptySet()), InputCommand.Text("ę")), commands)
        assertTrue(replaced.resetField)
        assertTrue(replaced.input.notice.isNotEmpty())
    }

    @Test
    fun forwardsComposingTextAndAvoidsRepeatingItOnCommit() {
        val first = KeyboardInput().edit("g", composing = true, empty = false, wasPlaceholder = true, send = send)
        assertEquals(listOf(InputCommand.Text("g")), commands)

        commands.clear()
        val correction = first.input.edit("G", composing = true, empty = false, wasPlaceholder = false, send = send)
        assertEquals(listOf(InputCommand.Key("backspace", emptySet()), InputCommand.Text("G")), commands)

        commands.clear()
        correction.input.edit("G", composing = false, empty = false, wasPlaceholder = false, send = send)
        assertTrue(commands.isEmpty())
    }

    @Test
    fun keyboardChunksTextAndCanDeleteOnAnEmptyField() {
        val text = "ą".repeat(135)
        KeyboardInput().edit(text, composing = false, empty = false, wasPlaceholder = true, send = send)
        val chunks = commands.map { (it as InputCommand.Text).value }
        assertEquals(listOf(64, 64, 7), chunks.map { it.length })
        assertEquals(text, chunks.joinToString(""))

        commands.clear()
        val deleted = KeyboardInput().edit("", composing = false, empty = true, wasPlaceholder = true, send = send)
        assertTrue(deleted.resetField)
        assertEquals(listOf(InputCommand.Key("backspace", emptySet())), commands)
    }
}
