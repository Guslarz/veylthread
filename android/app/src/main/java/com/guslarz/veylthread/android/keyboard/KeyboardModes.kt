package com.guslarz.veylthread.android.keyboard

import android.content.Context
import android.content.pm.ActivityInfo
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.guslarz.veylthread.android.connection.ConnectionState
import com.guslarz.veylthread.android.input.InputCommand
import org.json.JSONArray
import org.json.JSONException

internal enum class KeyboardMode { Live, Shortcuts, Manual }

@Composable
internal fun Keyboard(
    connection: ConnectionState,
    send: (InputCommand) -> Unit,
    mode: KeyboardMode,
    showTouchpad: Boolean,
    imeVisible: Boolean,
    onModeChange: (KeyboardMode) -> Unit,
    onTouchpad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selected by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var notice by rememberSaveable { mutableStateOf("") }
    val activity = LocalActivity.current
    val context = LocalContext.current
    val shortcuts = remember(context) { ShortcutStore(context) }
    val canSend = connection.connected && connection.supportsChords

    fun sendChord(keys: List<String>) {
        send(InputCommand.Chord(keys))
    }

    if (mode == KeyboardMode.Manual && activity != null) {
        DisposableEffect(activity) {
            val previousOrientation = activity.requestedOrientation
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose { activity.requestedOrientation = previousOrientation }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showTouchpad) {
                TextButton(onClick = onTouchpad) { Text("Touchpad") }
            }
            SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                KeyboardMode.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = mode == option,
                        onClick = {
                            onModeChange(option)
                            notice = ""
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, KeyboardMode.entries.size),
                    ) { Text(option.name) }
                }
            }
        }
        if (mode != KeyboardMode.Live && connection.connected && !connection.supportsChords) {
            Text("Update the Raspberry Pi server to send key combinations.")
        }
        when (mode) {
            KeyboardMode.Live -> LiveKeyboard(connection.connected, imeVisible, send)
            KeyboardMode.Shortcuts -> Shortcuts(
                shortcuts = shortcuts.entries,
                canSend = canSend,
                onAdd = {
                    selected = emptyList()
                    onModeChange(KeyboardMode.Manual)
                },
                onSend = ::sendChord,
                onMove = shortcuts::move,
                onRemove = shortcuts::remove,
            )
            KeyboardMode.Manual -> ManualKeyboard(
                selected = selected,
                canSend = canSend,
                notice = if (connection.connected) notice else notice.ifEmpty { connection.status },
                onToggle = { id ->
                    val updated = if (id in selected) selected - id else selected + id
                    selected = shortcutOrder.filter { it in updated }
                    notice = ""
                },
                onSend = { sendChord(selected) },
                onSave = {
                    notice = if (shortcuts.add(selected.toList())) "Shortcut saved." else "Shortcut already saved."
                },
            )
        }
    }
}

private class ShortcutStore(context: Context) {
    private val preferences = context.getSharedPreferences("keyboard_shortcuts", Context.MODE_PRIVATE)
    var entries by mutableStateOf(load())
        private set

    private fun load(): List<List<String>> {
        val stored = try {
            JSONArray(preferences.getString("entries", "[]"))
        } catch (_: JSONException) {
            return emptyList()
        }
        return (0 until stored.length()).mapNotNull { index ->
            val row = stored.optJSONArray(index) ?: return@mapNotNull null
            val keys = (0 until row.length()).map { row.optString(it) }
            keys.takeIf { it.isNotEmpty() && it.all(keyLabels::containsKey) && it.toSet().size == it.size }
        }
    }

    private fun save(updated: List<List<String>>) {
        val stored = JSONArray()
        updated.forEach { stored.put(JSONArray(it)) }
        preferences.edit { putString("entries", stored.toString()) }
        entries = updated
    }

    fun add(keys: List<String>): Boolean {
        if (keys in entries) return false
        save(entries + listOf(keys))
        return true
    }

    fun move(keys: List<String>, offset: Int) {
        val from = entries.indexOf(keys)
        val to = from + offset
        if (from in entries.indices && to in entries.indices) {
            save(entries.toMutableList().apply { add(to, removeAt(from)) })
        }
    }

    fun remove(keys: List<String>) {
        save(entries.filterNot { it == keys })
    }
}

@Composable
private fun Shortcuts(
    shortcuts: List<List<String>>,
    canSend: Boolean,
    onAdd: () -> Unit,
    onSend: (List<String>) -> Unit,
    onMove: (List<String>, Int) -> Unit,
    onRemove: (List<String>) -> Unit,
) {
    LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { OutlinedButton(onClick = onAdd) { Text("Add shortcut") } }
        if (shortcuts.isEmpty()) item { Text("No saved shortcuts.") }
        itemsIndexed(shortcuts, key = { _, keys -> keys.joinToString(",") }) { index, keys ->
            val label = keys.joinToString(" + ") { keyLabels.getValue(it) }
            Column(Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { onSend(keys) },
                    enabled = canSend,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(label) }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onMove(keys, -1) }, enabled = index > 0) { Text("Move up") }
                    TextButton(
                        onClick = { onMove(keys, 1) },
                        enabled = index < shortcuts.lastIndex,
                    ) { Text("Move down") }
                    TextButton(onClick = { onRemove(keys) }) { Text("Remove") }
                }
            }
        }
    }
}

@Composable
private fun ManualKeyboard(
    selected: List<String>,
    canSend: Boolean,
    notice: String,
    onToggle: (String) -> Unit,
    onSend: () -> Unit,
    onSave: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onSend, enabled = selected.isNotEmpty() && canSend) { Text("Send") }
            OutlinedButton(onClick = onSave, enabled = selected.isNotEmpty()) { Text("Save") }
            if (notice.isNotEmpty()) Text(notice)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val boardWidth = maxOf(maxWidth, 570.dp)
            val rowGap = 3.dp
            val keyHeight = ((maxHeight - rowGap * (manualRows.size - 1)) / manualRows.size)
                .coerceIn(34.dp, 52.dp)
            Column(
                Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())
                    .width(boardWidth),
                verticalArrangement = Arrangement.spacedBy(rowGap),
            ) {
                manualRows.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        row.forEach { key ->
                            val checked = key.id in selected
                            Surface(
                                modifier = Modifier.weight(key.width)
                                    .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle(key.id) }),
                                shape = MaterialTheme.shapes.extraSmall,
                                color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            ) {
                                Box(
                                    Modifier.heightIn(min = keyHeight).padding(horizontal = 2.dp),
                                    contentAlignment = Alignment.Center,
                                ) { Text(key.label, style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class ManualKey(val id: String, val label: String, val width: Float = 1f)

private fun alphaNumericKeys(chars: String) = chars.map { ManualKey(it.toString(), it.uppercase()) }

private val manualRows = listOf(
    listOf(ManualKey("escape", "Esc")) + (1..12).map { ManualKey("f$it", "F$it") } +
        listOf(ManualKey("printscreen", "PrtSc"), ManualKey("scrolllock", "ScrLk"), ManualKey("pause", "Pause")),
    listOf(ManualKey("grave", "`")) + alphaNumericKeys("1234567890") + listOf(
        ManualKey("minus", "-"), ManualKey("equal", "="), ManualKey("backspace", "Backspace", 2f),
        ManualKey("insert", "Ins"), ManualKey("home", "Home"), ManualKey("pageup", "PgUp"),
    ),
    listOf(ManualKey("tab", "Tab", 1.5f)) + alphaNumericKeys("qwertyuiop") + listOf(
        ManualKey("leftbracket", "["), ManualKey("rightbracket", "]"), ManualKey("backslash", "\\", 1.5f),
        ManualKey("delete", "Del"), ManualKey("end", "End"), ManualKey("pagedown", "PgDn"),
    ),
    listOf(ManualKey("capslock", "Caps Lock", 1.75f)) + alphaNumericKeys("asdfghjkl") + listOf(
        ManualKey("semicolon", ";"), ManualKey("apostrophe", "'"), ManualKey("enter", "Enter", 2.25f),
    ),
    listOf(ManualKey("shift", "Shift", 2.25f)) + alphaNumericKeys("zxcvbnm") + listOf(
        ManualKey("comma", ","), ManualKey("period", "."), ManualKey("slash", "/"),
        ManualKey("rightshift", "R Shift", 2.75f), ManualKey("up", "↑"),
    ),
    listOf(
        ManualKey("ctrl", "Ctrl", 1.25f), ManualKey("meta", "Super", 1.25f), ManualKey("alt", "Alt", 1.25f),
        ManualKey("space", "Space", 6f), ManualKey("altgr", "AltGr", 1.25f), ManualKey("rightmeta", "R Super", 1.25f),
        ManualKey("menu", "Menu", 1.25f), ManualKey("rightctrl", "R Ctrl", 1.25f),
        ManualKey("left", "←"), ManualKey("down", "↓"), ManualKey("right", "→"),
    ),
)

private val keyLabels = manualRows.flatten().associate { it.id to it.label }
private val shortcutOrder = (
    listOf("ctrl", "rightctrl", "alt", "altgr", "shift", "rightshift", "meta", "rightmeta") + keyLabels.keys
).distinct()
