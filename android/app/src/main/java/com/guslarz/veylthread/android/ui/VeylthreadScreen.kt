package com.guslarz.veylthread.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.guslarz.veylthread.android.connection.ConnectionState
import com.guslarz.veylthread.android.input.InputCommand
import com.guslarz.veylthread.android.keyboard.Keyboard
import com.guslarz.veylthread.android.keyboard.KeyboardMode
import com.guslarz.veylthread.android.touchpad.Touchpad

@Composable
internal fun VeylthreadScreen(
    connection: ConnectionState,
    permissionDenied: Boolean,
    connect: (String, String) -> Unit,
    disconnect: () -> Unit,
    send: (InputCommand) -> Unit,
) {
    var keyboard by rememberSaveable { mutableStateOf(false) }
    var keyboardMode by rememberSaveable { mutableStateOf(KeyboardMode.Live) }
    var setup by rememberSaveable { mutableStateOf(connection.savedAddress.isBlank()) }
    LaunchedEffect(connection.connected) {
        if (connection.connected) setup = false
    }
    val typing = keyboardMode == KeyboardMode.Live && connection.connected &&
        WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val compact = !setup && keyboard && (keyboardMode == KeyboardMode.Manual || typing)
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding()
                .padding(if (compact) 8.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!compact) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Veylthread", style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = { setup = !setup }) { Text(if (setup) "Done" else "Connection") }
                }
                Text(
                    if (permissionDenied) "Allow Nearby devices in Android settings to reach Raspberry Pi."
                    else connection.status,
                    color = if (connection.connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (setup) {
                ConnectionForm(connection, connect, disconnect)
            } else {
                if (!compact && !connection.connected && !connection.connecting) {
                    OutlinedButton(onClick = {
                        if (connection.savedAddress.isBlank()) setup = true else connect(connection.savedAddress, "")
                    }) { Text("Connect") }
                }
                if (!compact) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !keyboard, onClick = { keyboard = false },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) { Text("Touchpad") }
                        SegmentedButton(
                            selected = keyboard, onClick = { keyboard = true },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) { Text("Keyboard") }
                    }
                }
                if (keyboard) {
                    Keyboard(
                        connection = connection,
                        send = send,
                        mode = keyboardMode,
                        showTouchpad = compact,
                        imeVisible = typing,
                        onModeChange = { keyboardMode = it },
                        onTouchpad = {
                            keyboardMode = KeyboardMode.Live
                            keyboard = false
                        },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                } else {
                    Touchpad(Modifier.weight(1f).fillMaxWidth(), connection.connected, send)
                }
            }
        }
    }
}

@Composable
private fun ConnectionForm(
    connection: ConnectionState,
    connect: (String, String) -> Unit,
    disconnect: () -> Unit,
) {
    var address by remember(connection.savedAddress) { mutableStateOf(connection.savedAddress) }
    var code by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            address, { address = it }, Modifier.fillMaxWidth(),
            label = { Text("Raspberry Pi address") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        )
        OutlinedTextField(
            code, { code = it }, Modifier.fillMaxWidth(),
            label = { Text("Pairing code") }, singleLine = true,
            supportingText = { Text("Paste the code shown by the Veylthread server.") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { connect(address, code) },
                enabled = address.isNotBlank() && !connection.connecting,
            ) { Text("Connect") }
            if (connection.connected || connection.connecting) {
                OutlinedButton(onClick = disconnect) { Text("Disconnect") }
            }
        }
    }
}
