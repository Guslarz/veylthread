package com.guslarz.veylthread.android.connection

import android.content.Context
import android.net.Network
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import java.net.InetAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal data class Server(
    val id: String,
    val name: String,
    val addresses: List<InetAddress>,
    val port: Int,
    val network: Network?,
)

internal enum class DiscoveryPhase { STARTING, SEARCHING, STOPPING, STOPPED, FAILED }

internal class Discovery(
    context: Context,
    private val pairings: DiscoveredPairingStore,
    private val onFound: (Server) -> Unit,
    private val onLost: (String) -> Unit,
) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    private val executor = context.mainExecutor
    private var scan: Scan? = null
    private var resolving = false
    private val found = mutableMapOf<String, Server>()
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private var cached: Server? = null
    private var cachedCheck: TlsSession? = null
    var servers by mutableStateOf<List<Server>>(emptyList())
        private set
    var phase by mutableStateOf(DiscoveryPhase.STOPPED)
        private set

    fun start() {
        if (scan != null) return
        clearFound()
        val listener = Scan()
        scan = listener
        phase = DiscoveryPhase.STARTING
        checkCachedServer()
        try {
            listener.acquireLock()
            nsd.discoverServices("_veylthread._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: RuntimeException) {
            finishScan(listener, DiscoveryPhase.FAILED)
        }
    }

    private fun checkCachedServer() {
        if (cached != null || cachedCheck != null) return
        val server = pairings.rememberedServer() ?: return
        val session = TlsSession()
        cachedCheck = session
        scope.launch {
            try {
                session.checkCertificate(server)
                if (cachedCheck === session && found.values.none { it.id == server.id }) {
                    cached = server
                    publish()
                }
            } catch (_: IOException) {
                // DNS-SD can still locate a moved or temporarily unavailable server.
            } finally {
                session.stop()
                if (cachedCheck === session) cachedCheck = null
            }
        }
    }

    fun pause() {
        val listener = scan ?: return
        if (phase == DiscoveryPhase.STOPPING) return
        phase = DiscoveryPhase.STOPPING
        cancelCachedCheck()
        try {
            nsd.stopServiceDiscovery(listener)
        } catch (_: RuntimeException) {
            finishScan(listener, DiscoveryPhase.FAILED)
        }
    }

    fun stop() {
        val listener = scan
        val stopRequested = phase == DiscoveryPhase.STOPPING
        if (listener != null) {
            finishScan(listener, DiscoveryPhase.STOPPED)
            if (!stopRequested) runCatching { nsd.stopServiceDiscovery(listener) }
        }
        phase = DiscoveryPhase.STOPPED
        cancelCachedCheck()
        cached = null
        clearFound()
    }

    private fun cancelCachedCheck() {
        cachedCheck?.stop()
        cachedCheck = null
    }

    private fun finishScan(listener: Scan, result: DiscoveryPhase) {
        if (scan !== listener) return
        scan = null
        listener.releaseLock()
        if (Build.VERSION.SDK_INT >= 34) listener.unwatchAll()
        phase = result
    }

    private fun clearFound() {
        found.values.map(Server::id).distinct().forEach(onLost)
        found.clear()
        publish()
    }

    @Suppress("DEPRECATION")
    private fun resolveNext() {
        val listener = scan ?: return
        if (phase != DiscoveryPhase.SEARCHING || resolving) return
        val info = listener.pending.removeFirstOrNull() ?: return
        resolving = true
        val resolver = object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = complete(null)
            override fun onServiceResolved(info: NsdServiceInfo) = complete(info)
            private fun complete(resolved: NsdServiceInfo?) {
                executor.execute {
                    resolving = false
                    if (resolved != null) listener.update(info.serviceName, resolved)
                    resolveNext()
                }
            }
        }
        try {
            nsd.resolveService(info, resolver)
        } catch (_: RuntimeException) {
            resolver.onResolveFailed(info, NsdManager.FAILURE_INTERNAL_ERROR)
        }
    }

    private fun publish() {
        servers = (found.values + listOfNotNull(cached)).distinctBy(Server::id).sortedBy(Server::name)
    }

    private inner class Scan : NsdManager.DiscoveryListener {
        val pending = ArrayDeque<NsdServiceInfo>()
        val visible = mutableSetOf<String>()
        private var lock: WifiManager.MulticastLock? = null
        private val callbacks = mutableMapOf<String, NsdManager.ServiceInfoCallback>()

        fun acquireLock() {
            if (Build.VERSION.SDK_INT < 34) {
                lock = wifi?.createMulticastLock("veylthread-discovery")
                lock?.acquire()
            }
        }

        fun releaseLock() {
            lock?.takeIf(WifiManager.MulticastLock::isHeld)?.release()
        }

        override fun onDiscoveryStarted(type: String) {
            executor.execute {
                if (scan === this && phase == DiscoveryPhase.STARTING) phase = DiscoveryPhase.SEARCHING
            }
        }

        override fun onDiscoveryStopped(type: String) {
            executor.execute { finishScan(this, DiscoveryPhase.STOPPED) }
        }

        override fun onStartDiscoveryFailed(type: String, errorCode: Int) = failed()
        override fun onStopDiscoveryFailed(type: String, errorCode: Int) = failed()

        private fun failed() {
            executor.execute { finishScan(this, DiscoveryPhase.FAILED) }
        }

        override fun onServiceFound(info: NsdServiceInfo) {
            executor.execute {
                if (scan === this && phase == DiscoveryPhase.SEARCHING && visible.add(info.serviceName)) {
                    if (Build.VERSION.SDK_INT >= 34) watch(info) else resolve(info)
                }
            }
        }

        override fun onServiceLost(info: NsdServiceInfo) {
            executor.execute {
                if (scan === this && phase == DiscoveryPhase.SEARCHING) {
                    visible.remove(info.serviceName)
                    if (Build.VERSION.SDK_INT >= 34) unwatch(info.serviceName)
                    pending.removeAll { it.serviceName == info.serviceName }
                    drop(info.serviceName)
                }
            }
        }

        private fun resolve(info: NsdServiceInfo) {
            pending.addLast(info)
            resolveNext()
        }

        @RequiresApi(34)
        private fun watch(info: NsdServiceInfo) {
            val name = info.serviceName
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    if (callbacks[name] === this) {
                        callbacks.remove(name)
                        resolve(info)
                    }
                }

                override fun onServiceUpdated(info: NsdServiceInfo) {
                    if (callbacks[name] === this) update(name, info)
                }

                override fun onServiceLost() {
                    if (callbacks[name] === this && phase == DiscoveryPhase.SEARCHING) drop(name)
                }

                override fun onServiceInfoCallbackUnregistered() = Unit
            }
            callbacks[name] = callback
            try {
                nsd.registerServiceInfoCallback(info, executor, callback)
            } catch (_: RuntimeException) {
                callbacks.remove(name)
                resolve(info)
            }
        }

        @RequiresApi(34)
        fun unwatchAll() = callbacks.keys.toList().forEach(::unwatch)

        @RequiresApi(34)
        private fun unwatch(name: String) {
            val callback = callbacks.remove(name) ?: return
            runCatching { nsd.unregisterServiceInfoCallback(callback) }
        }

        @Suppress("DEPRECATION")
        fun update(name: String, info: NsdServiceInfo) {
            if (scan !== this || phase != DiscoveryPhase.SEARCHING || name !in visible) return
            val id = info.attributes["id"]?.decodeToString().orEmpty()
            val pin = runCatching { decode(id) }.getOrNull()
            val addresses = if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
            if (pin?.size != 32 || encode(pin) != id || addresses.isEmpty() || info.port !in 1..65535) return
            val network = if (Build.VERSION.SDK_INT >= 33) info.network else null
            val server = Server(id, info.serviceName, addresses, info.port, network)
            if (cached?.id == id) cached = null
            val alreadyFound = found.values.any { it.id == id }
            val previous = found.put(name, server)
            if (previous != null && previous.id != id && found.values.none { it.id == previous.id }) onLost(previous.id)
            publish()
            if (!alreadyFound) onFound(server)
        }

        private fun drop(name: String) {
            val lost = found.remove(name)
            if (lost != null && found.values.none { it.id == lost.id }) onLost(lost.id)
            publish()
        }
    }
}
