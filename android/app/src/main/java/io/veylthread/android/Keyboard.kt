package io.veylthread.android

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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

private const val START = '\u200b'
private val blankEntry = TextFieldValue(START.toString(), TextRange(1))
private val textMask = VisualTransformation { original ->
    val bullets = buildAnnotatedString {
        for (c in original.text) append(if (c == START) START else '•')
    }
    TransformedText(bullets, OffsetMapping.Identity)
}

internal fun isRemoteCharacter(c: Char): Boolean =
    c in ' '..'~' || c in "ąćęłńóśźżĄĆĘŁŃÓŚŹŻ\t\n"

internal data class TextChange(val backspaces: Int, val appended: String)

internal fun textChange(previous: String, current: String): TextChange {
    val common = previous.commonPrefixWith(current).length
    return TextChange(previous.length - common, current.substring(common))
}

@Composable
internal fun Keyboard(enabled: Boolean, send: (JSONObject) -> Unit) {
    var modifiers by remember(enabled) { mutableStateOf(setOf<String>()) }
    var field by remember(enabled) { mutableStateOf(blankEntry) }
    var mirrored by remember(enabled) { mutableStateOf("") }
    var notice by remember(enabled) { mutableStateOf("") }

    fun key(name: String) {
        send(event("key", "key" to name, "mods" to JSONArray(modifiers.toList())))
        modifiers = emptySet()
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Ctrl" to "ctrl", "Alt" to "alt", "Shift" to "shift").forEach { (label, name) ->
                FilterChip(
                    selected = name in modifiers, enabled = enabled, label = { Text(label) },
                    onClick = {
                        modifiers = if (name in modifiers) modifiers - name else modifiers + name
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
                val supported = stable.filter(::isRemoteCharacter)
                notice = if (supported != stable) "Some characters are unavailable on Raspberry Pi." else ""
                val change = textChange(mirrored, supported)
                if (change.backspaces > 0) {
                    repeat(change.backspaces) { key("backspace") }
                } else if (next.text.isEmpty() && field.text == START.toString()) {
                    key("backspace")
                }
                var typed = change.appended
                if (modifiers.isNotEmpty() && typed.isNotEmpty()) {
                    val first = typed.first().lowercaseChar()
                    if (first in 'a'..'z') {
                        key(first.toString())
                        typed = typed.drop(1)
                    } else {
                        notice = "Use an A–Z key or a button for shortcuts."
                        modifiers = emptySet()
                    }
                }
                typed.chunked(64).forEach { send(event("text", "text" to it)) }
                if (next.composition == null && (next.text.isEmpty() || supported != stable || supported.length > 200)) {
                    field = blankEntry
                    mirrored = ""
                } else {
                    field = next.copy(selection = TextRange(next.text.length))
                    mirrored = supported
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Type on Raspberry Pi") },
            enabled = enabled,
            visualTransformation = textMask,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { key("enter") }),
            maxLines = 2,
        )
        if (notice.isNotEmpty()) Text(notice)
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
