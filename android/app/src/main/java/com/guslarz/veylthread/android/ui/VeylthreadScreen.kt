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
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.guslarz.veylthread.android.connection.ConnectionState
import com.guslarz.veylthread.android.connection.DiscoveryPhase
import com.guslarz.veylthread.android.connection.Server
import com.guslarz.veylthread.android.input.InputCommand
import com.guslarz.veylthread.android.keyboard.Keyboard
import com.guslarz.veylthread.android.keyboard.KeyboardMode
import com.guslarz.veylthread.android.touchpad.Touchpad

@Composable
internal fun VeylthreadScreen(
    connection: ConnectionState,
    permissionDenied: Boolean,
    discoveryPhase: DiscoveryPhase,
    servers: List<Server>,
    probeStatus: Map<String, String>,
    isPaired: (Server) -> Boolean,
    discover: () -> Unit,
    stopSearch: () -> Unit,
    probe: (Server) -> Unit,
    connect: (Server, String) -> Unit,
    connectManually: (String, String) -> Unit,
    disconnect: () -> Unit,
    touchpadSensitivity: Int,
    onTouchpadSensitivityChange: (Int) -> Unit,
    send: (InputCommand) -> Unit,
    aboutSettings: @Composable () -> Unit,
) {
    var keyboard by rememberSaveable { mutableStateOf(false) }
    var keyboardMode by rememberSaveable { mutableStateOf(KeyboardMode.Live) }
    var setup by rememberSaveable { mutableStateOf(true) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var manualConnection by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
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
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Veylthread", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = { settingsOpen = true }) { Text("Settings") }
                    TextButton(onClick = { setup = !setup }) { Text(if (setup) "Done" else "Connection") }
                }
                Text(
                    if (permissionDenied && (!setup || manualConnection)) "Allow Nearby devices in Android settings to reach Raspberry Pi."
                    else connection.status,
                    color = if (connection.connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (setup) {
                if (!manualConnection) {
                    DiscoveryStatus(discoveryPhase, permissionDenied, discover, stopSearch)
                }
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (manualConnection) {
                        ConnectionForm(connection, connectManually, disconnect)
                    } else {
                        for (server in servers) {
                            val paired = isPaired(server)
                            OutlinedButton(
                                onClick = {
                                    selected = server.id
                                    if (paired) connect(server, "")
                                },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !connection.connecting,
                            ) { Text(if (paired) "${server.name} · Paired" else server.name) }
                            if (selected == server.id && !paired) {
                                CodeForm(
                                    server.id, probeStatus[server.id], connection.connecting,
                                    { connect(server, it) }, { probe(server) },
                                )
                            }
                        }
                        if (connection.connected || connection.connecting) {
                            OutlinedButton(onClick = disconnect) { Text("Disconnect") }
                        }
                    }
                    TextButton(onClick = { manualConnection = !manualConnection }) {
                        Text(if (manualConnection) "Find servers automatically" else "Connect by address")
                    }
                }
            } else {
                if (!compact && !connection.connected && !connection.connecting) {
                    OutlinedButton(onClick = {
                        val server = servers.firstOrNull { it.id == selected }
                        when {
                            server != null && isPaired(server) -> connect(server, "")
                            manualConnection && connection.savedAddress.isNotBlank() -> connectManually(connection.savedAddress, "")
                            else -> setup = true
                        }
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
                    Touchpad(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        enabled = connection.connected,
                        sensitivity = touchpadSensitivity / 100f,
                        send = send,
                    )
                }
            }
        }
    }
    if (settingsOpen) {
        SettingsDialog(touchpadSensitivity, onTouchpadSensitivityChange, aboutSettings) { settingsOpen = false }
    }
}

@Composable
private fun DiscoveryStatus(
    phase: DiscoveryPhase,
    permissionDenied: Boolean,
    discover: () -> Unit,
    stopSearch: () -> Unit,
) {
    val label = if (permissionDenied) "Allow local network access to find servers." else when (phase) {
        DiscoveryPhase.STARTING -> "Starting search…"
        DiscoveryPhase.SEARCHING -> "Searching the local network…"
        DiscoveryPhase.STOPPING -> "Stopping search…"
        DiscoveryPhase.STOPPED -> "Search stopped."
        DiscoveryPhase.FAILED -> "Search interrupted."
    }
    val searching = !permissionDenied && (phase == DiscoveryPhase.STARTING || phase == DiscoveryPhase.SEARCHING)
    val stopping = !permissionDenied && phase == DiscoveryPhase.STOPPING
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
            if (searching) {
                TextButton(onClick = stopSearch) { Text("Stop search") }
            } else if (!stopping) {
                TextButton(onClick = discover) { Text("Find servers") }
            }
        }
        if (searching || stopping) LinearProgressIndicator(Modifier.fillMaxWidth())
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
        Modifier.fillMaxWidth(),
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

@Composable
private fun CodeForm(id: String, status: String?, connecting: Boolean, connect: (String) -> Unit, probe: () -> Unit) {
    var code by remember(id) { mutableStateOf("") }
    OutlinedTextField(
        code, { if (it.length <= 6 && it.all { digit -> digit in '0'..'9' }) code = it },
        Modifier.fillMaxWidth(),
        label = { Text("Pairing code") }, singleLine = true,
        supportingText = { Text(status ?: "Request a code from the server.") },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                connect(code)
                code = ""
            },
            enabled = code.length == 6 && !connecting,
        ) { Text("Pair and connect") }
        OutlinedButton(onClick = probe, enabled = !connecting) {
            Text("Request code")
        }
    }
}
