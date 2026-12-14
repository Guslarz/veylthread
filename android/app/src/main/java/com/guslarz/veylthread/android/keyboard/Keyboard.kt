package com.guslarz.veylthread.android.keyboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.guslarz.veylthread.android.input.InputCommand

private const val START = '\u200b'
private val blankEntry = TextFieldValue(START.toString(), TextRange(1))
private val textMask = VisualTransformation { original ->
    val bullets = buildAnnotatedString {
        for (c in original.text) append(if (c == START) START else '•')
    }
    TransformedText(bullets, OffsetMapping.Identity)
}

@Composable
internal fun Keyboard(enabled: Boolean, send: (InputCommand) -> Unit) {
    var input by remember(enabled) { mutableStateOf(KeyboardInput()) }
    var field by remember(enabled) { mutableStateOf(blankEntry) }

    fun key(name: String) {
        input = input.press(name, send)
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Ctrl" to "ctrl", "Alt" to "alt", "Shift" to "shift").forEach { (label, name) ->
                FilterChip(
                    selected = name in input.modifiers, enabled = enabled, label = { Text(label) },
                    onClick = {
                        input = input.toggle(name)
                    },
                )
            }
        }
        KeyRow(
            listOf("Esc" to "escape", "Tab" to "tab", "Enter" to "enter", "⌫" to "backspace"),
            enabled,
            ::key,
        )
        KeyRow(listOf("←" to "left", "↑" to "up", "↓" to "down", "→" to "right"), enabled, ::key)
        OutlinedTextField(
            value = field,
            onValueChange = { next ->
                val stable = next.text.take(next.composition?.start ?: next.text.length)
                    .replace(START.toString(), "")
                val edit = input.edit(
                    stable,
                    composing = next.composition != null,
                    empty = next.text.isEmpty(),
                    wasPlaceholder = field.text == START.toString(),
                    send = send,
                )
                input = edit.input
                field = if (edit.resetField) blankEntry else next.copy(selection = TextRange(next.text.length))
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Type on Raspberry Pi") },
            enabled = enabled,
            visualTransformation = textMask,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { key("enter") }),
            maxLines = 2,
        )
        if (input.notice.isNotEmpty()) Text(input.notice)
    }
}

@Composable
private fun KeyRow(keys: List<Pair<String, String>>, enabled: Boolean, onKey: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        keys.forEach { (label, name) ->
            OutlinedButton(
                onClick = { onKey(name) }, enabled = enabled, modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp),
            ) { Text(label) }
        }
    }
}
