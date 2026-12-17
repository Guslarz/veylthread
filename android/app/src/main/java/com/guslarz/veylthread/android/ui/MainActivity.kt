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
import com.guslarz.veylthread.android.connection.DiscoveredPairingStore
import com.guslarz.veylthread.android.connection.Discovery
import com.guslarz.veylthread.android.connection.PreferencesPairingStore
import com.guslarz.veylthread.android.connection.Remote
import com.guslarz.veylthread.android.connection.TlsSession
import kotlinx.coroutines.Dispatchers

private const val LAN_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

class MainActivity : ComponentActivity() {
    private lateinit var remote: Remote
    private lateinit var discovery: Discovery
    private var foreground = false
    private var permissionDenied by mutableStateOf(false)
    private val requestLan = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        permissionDenied = !allowed
        if (allowed && foreground) {
            remote.resume()
            discovery.start()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        remote = Remote(
            PreferencesPairingStore(getSharedPreferences("pairing", MODE_PRIVATE)),
            Dispatchers.Main.immediate,
            ::TlsSession,
        )
        val pairings = DiscoveredPairingStore(this)
        discovery = Discovery(this, pairings, { remote.probe(it, pairings) }, remote::stopProbe)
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
                val probeStatus by remote.probeStatus.collectAsState()
                VeylthreadScreen(
                    connection = connection,
                    permissionDenied = permissionDenied,
                    discoveryPhase = discovery.phase,
                    servers = discovery.servers,
                    probeStatus = probeStatus,
                    isPaired = { pairings.contains(it.id) },
                    discover = ::discover,
                    stopSearch = discovery::pause,
                    probe = { remote.probe(it, pairings) },
                    connect = { server, code -> remote.connect(server, code, pairings) },
                    connectManually = { address, code ->
                        if (permissionAllowed()) remote.connect(address, code) else discover()
                    },
                    disconnect = remote::disconnect,
                    send = remote::send,
                )
            }
        }
    }

    private fun permissionAllowed(): Boolean =
        Build.VERSION.SDK_INT < 37 || checkSelfPermission(LAN_PERMISSION) == PackageManager.PERMISSION_GRANTED

    private fun discover() {
        if (permissionAllowed()) {
            permissionDenied = false
            discovery.start()
        } else {
            requestLan.launch(LAN_PERMISSION)
        }
    }

    override fun onStart() {
        super.onStart()
        foreground = true
        if (permissionAllowed()) remote.resume()
        if (!permissionDenied || permissionAllowed()) discover()
    }

    override fun onStop() {
        foreground = false
        discovery.stop()
        remote.suspendConnection()
        super.onStop()
    }

    override fun onDestroy() {
        remote.dispose()
        super.onDestroy()
    }
}
