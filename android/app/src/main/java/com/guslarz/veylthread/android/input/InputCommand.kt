package com.guslarz.veylthread.android.input

internal sealed interface InputCommand {
    data class Move(val x: Int, val y: Int) : InputCommand
    data class Scroll(val y: Int) : InputCommand
    data class Click(val right: Boolean) : InputCommand
    data class Drag(val pressed: Boolean) : InputCommand
    data class Key(val name: String, val modifiers: Set<String>) : InputCommand
    data class Chord(val keys: List<String>) : InputCommand
    data class Text(val value: String) : InputCommand
}
