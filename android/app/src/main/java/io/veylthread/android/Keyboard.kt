package io.veylthread.android

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

private const val START = '\u200b'
private val blankEntry = TextFieldValue(START.toString(), TextRange(1))

internal fun isRemoteCharacter(c: Char): Boolean =
    c in ' '..'~' || c in "ąćęłńóśźżĄĆĘŁŃÓŚŹŻ\t\n"

internal data class TextChange(val backspaces: Int, val appended: String)

internal fun textChange(previous: String, current: String): TextChange {
    val common = previous.commonPrefixWith(current).length
    return TextChange(previous.length - common, current.substring(common))
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun LiveKeyboard(enabled: Boolean, imeVisible: Boolean, send: (JSONObject) -> Unit) {
    val focus = remember { FocusRequester() }
    val ime = LocalSoftwareKeyboardController.current
    fun showKeyboard() {
        focus.requestFocus()
        ime?.show()
    }

    LaunchedEffect(enabled) {
        if (enabled) showKeyboard()
    }
    DisposableEffect(ime) {
        onDispose { ime?.hide() }
    }

    var modifiers by remember(enabled) { mutableStateOf(setOf<String>()) }
    var field by remember(enabled) { mutableStateOf(blankEntry) }
    var mirrored by remember(enabled) { mutableStateOf("") }
    var notice by remember(enabled) { mutableStateOf("") }

    fun key(name: String) {
        send(event("key", "key" to name, "mods" to JSONArray(modifiers.toList())))
        modifiers = emptySet()
    }

    fun edit(next: TextFieldValue) {
        val typedText = next.text.replace(START.toString(), "")
        val supported = typedText.filter(::isRemoteCharacter)
        notice = if (supported != typedText) "Some characters are unavailable on Raspberry Pi." else ""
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
        if (next.composition == null && (next.text.isEmpty() || supported != typedText || supported.length > 200)) {
            field = blankEntry
            mirrored = ""
        } else {
            field = next.copy(selection = TextRange(next.text.length))
            mirrored = supported
        }
    }

    Box(Modifier.fillMaxWidth()) {
        // Keep the IME connected to an editor while the Pi displays the typed text.
        InterceptPlatformTextInput(interceptor = { request, nextHandler ->
            nextHandler.startInputMethod { info ->
                request.createInputConnection(info).also {
                    info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_FULLSCREEN
                }
            }
        }) {
            BasicTextField(
                value = field,
                onValueChange = ::edit,
                modifier = Modifier.align(Alignment.TopEnd).size(1.dp).alpha(0f)
                    .focusRequester(focus).clearAndSetSemantics { hideFromAccessibility() },
                enabled = enabled,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { key("enter") }),
            )
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (enabled && !imeVisible) {
                FilledTonalButton(onClick = ::showKeyboard, modifier = Modifier.fillMaxWidth()) {
                    Text("Show keyboard")
                }
            }
            if (notice.isNotEmpty()) Text(notice)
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
        }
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
