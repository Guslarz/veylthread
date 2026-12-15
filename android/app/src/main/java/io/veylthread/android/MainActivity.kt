package io.veylthread.android

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

private const val LAN_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

class MainActivity : ComponentActivity() {
    private lateinit var remote: Remote
    private var pendingConnect: (() -> Unit)? = null
    private var permissionDenied by mutableStateOf(false)
    private val requestLan = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        permissionDenied = !allowed
        if (allowed) pendingConnect?.invoke()
        pendingConnect = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        remote = Remote(this)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFBCEAD2),
                    onPrimary = Color(0xFF15362C),
                    secondary = Color(0xFFE7CB91),
                    background = Color(0xFF142124),
                    surface = Color(0xFF142124),
                    surfaceVariant = Color(0xFF263B3F),
                ),
            ) {
                Veylthread(remote, permissionDenied, ::connect)
            }
        }
    }

    private fun connect(address: String, code: String) {
        if (Build.VERSION.SDK_INT < 37 || checkSelfPermission(LAN_PERMISSION) == PackageManager.PERMISSION_GRANTED) {
            permissionDenied = false
            remote.connect(address, code)
        } else {
            pendingConnect = { remote.connect(address, code) }
            requestLan.launch(LAN_PERMISSION)
        }
    }

    override fun onStop() {
        remote.disconnect()
        super.onStop()
    }

    override fun onDestroy() {
        remote.dispose()
        super.onDestroy()
    }
}

@Composable
private fun Veylthread(remote: Remote, permissionDenied: Boolean, connect: (String, String) -> Unit) {
    var keyboard by rememberSaveable { mutableStateOf(false) }
    var keyboardMode by rememberSaveable { mutableStateOf(KeyboardMode.Live) }
    var setup by rememberSaveable { mutableStateOf(remote.savedAddress.isBlank()) }
    LaunchedEffect(remote.connected) {
        if (remote.connected) setup = false
    }
    val typing = keyboardMode == KeyboardMode.Live && remote.connected &&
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
                    else remote.status,
                    color = if (remote.connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (setup) {
                ConnectionForm(remote, connect)
            } else {
                if (!compact && !remote.connected && !remote.connecting) {
                    OutlinedButton(onClick = {
                        if (remote.savedAddress.isBlank()) setup = true else connect(remote.savedAddress, "")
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
                        remote = remote,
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
                    Touchpad(Modifier.weight(1f).fillMaxWidth(), remote.connected, remote::send)
                }
            }
        }
    }
}

@Composable
private fun ConnectionForm(remote: Remote, connect: (String, String) -> Unit) {
    var address by remember(remote.savedAddress) { mutableStateOf(remote.savedAddress) }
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
                enabled = address.isNotBlank() && !remote.connecting,
            ) { Text("Connect") }
            if (remote.connected || remote.connecting) {
                OutlinedButton(onClick = remote::disconnect) { Text("Disconnect") }
            }
        }
    }
}
