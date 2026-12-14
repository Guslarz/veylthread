package com.guslarz.veylthread.android.keyboard

import com.guslarz.veylthread.android.connection.MAX_TEXT_LENGTH
import com.guslarz.veylthread.android.input.InputCommand

internal fun isRemoteCharacter(c: Char): Boolean =
    c in ' '..'~' || c in "ąćęłńóśźżĄĆĘŁŃÓŚŹŻ\t\n"

internal data class TextChange(val backspaces: Int, val appended: String)

internal fun textChange(previous: String, current: String): TextChange {
    val common = previous.commonPrefixWith(current).length
    return TextChange(previous.length - common, current.substring(common))
}

internal data class KeyboardEdit(val input: KeyboardInput, val resetField: Boolean)

internal data class KeyboardInput(
    val modifiers: Set<String> = emptySet(),
    val notice: String = "",
    private val mirrored: String = "",
) {
    fun toggle(name: String): KeyboardInput =
        copy(modifiers = if (name in modifiers) modifiers - name else modifiers + name)

    fun press(name: String, send: (InputCommand) -> Unit): KeyboardInput {
        send(InputCommand.Key(name, modifiers))
        return copy(modifiers = emptySet())
    }

    fun edit(
        stable: String,
        composing: Boolean,
        empty: Boolean,
        wasPlaceholder: Boolean,
        send: (InputCommand) -> Unit,
    ): KeyboardEdit {
        val supported = stable.filter(::isRemoteCharacter)
        var input = copy(notice = if (supported != stable) "Some characters are unavailable on Raspberry Pi." else "")
        val change = textChange(mirrored, supported)
        val backspaces = if (change.backspaces == 0 && empty && wasPlaceholder) 1 else change.backspaces
        repeat(backspaces) { input = input.press("backspace", send) }

        var typed = change.appended
        if (input.modifiers.isNotEmpty() && typed.isNotEmpty()) {
            val first = typed.first().lowercaseChar()
            if (first in 'a'..'z') {
                input = input.press(first.toString(), send)
                typed = typed.drop(1)
            } else {
                input = input.copy(modifiers = emptySet(), notice = "Use an A–Z key or a button for shortcuts.")
            }
        }
        typed.chunked(MAX_TEXT_LENGTH).forEach { send(InputCommand.Text(it)) }
        val resetField = !composing && (empty || supported != stable || supported.length > 200)
        return KeyboardEdit(input.copy(mirrored = if (resetField) "" else supported), resetField)
    }
}
