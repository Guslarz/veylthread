package com.guslarz.veylthread.android.ui

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.guslarz.veylthread.android.connection.PreferencesPairingStore
import com.guslarz.veylthread.android.connection.Remote
import com.guslarz.veylthread.android.connection.TlsSession
import kotlinx.coroutines.Dispatchers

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
        remote = Remote(
            PreferencesPairingStore(getSharedPreferences("pairing", MODE_PRIVATE)),
            Dispatchers.Main.immediate,
            ::TlsSession,
        )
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
                val connection by remote.state.collectAsState()
                VeylthreadScreen(connection, permissionDenied, ::connect, remote::disconnect, remote::send)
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
