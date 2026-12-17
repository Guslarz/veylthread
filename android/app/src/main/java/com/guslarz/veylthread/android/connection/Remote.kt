package com.guslarz.veylthread.android.connection

import com.guslarz.veylthread.android.input.InputCommand
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class SavedPairing(val address: String, val code: String)

internal interface PairingStore {
    fun load(): SavedPairing
    fun save(pairing: SavedPairing)
}

internal interface RemoteSession {
    suspend fun run(address: RemoteAddress, pairing: PairingCode, onReady: suspend (supportsChords: Boolean) -> Unit)
    fun send(command: InputCommand): Boolean
    fun stop()
}

internal enum class ConnectionPhase { DISCONNECTED, CONNECTING, CONNECTED }

internal data class ConnectionState(
    val savedAddress: String,
    val status: String = "Disconnected",
    val phase: ConnectionPhase = ConnectionPhase.DISCONNECTED,
    val supportsChords: Boolean = false,
) {
    val connecting: Boolean get() = phase == ConnectionPhase.CONNECTING
    val connected: Boolean get() = phase == ConnectionPhase.CONNECTED
}

// Call actions on the same thread that owns the dispatcher.
internal class Remote(
    private val store: PairingStore,
    private val dispatcher: CoroutineDispatcher,
    private val openSession: () -> RemoteSession,
) {
    private class Attempt(val session: RemoteSession, val job: Job)

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var current: Attempt? = null
    private var reconnectAction: (() -> Unit)? = null
    private val connection = MutableStateFlow(ConnectionState(store.load().address))
    val state = connection.asStateFlow()

    fun connect(address: String, code: String) {
        disconnect()
        val enteredAddress = address.trim()
        val saved = store.load()
        val resolvedCode = code.ifBlank { if (enteredAddress == saved.address) saved.code else "" }
        val destination = try {
            parseAddress(address)
        } catch (_: Exception) {
            update("Enter a hostname or IP address, optionally with a port.")
            return
        }
        val pairing = try {
            parseCode(resolvedCode)
        } catch (_: IllegalArgumentException) {
            update("Enter the pairing code shown on Raspberry Pi.")
            return
        }

        connectManual(destination, pairing, SavedPairing(enteredAddress, resolvedCode))
    }

    private fun connectManual(destination: RemoteAddress, pairing: PairingCode, saved: SavedPairing) {
        val session = openSession()
        start(
            session,
            run = { ready -> session.run(destination, pairing, ready) },
            reconnect = { connectManual(destination, pairing, saved) },
            save = {
                store.save(saved)
                saved.address
            },
        )
    }

    fun connect(server: Server, code: String, pairings: DiscoveredPairingStore) {
        if (!pairings.contains(server.id) && !code.matches(Regex("[0-9]{6}"))) {
            update("Enter the six-digit code from the server notification.")
            return
        }
        disconnect()
        connectDiscovered(server, code, pairings)
    }

    private fun connectDiscovered(server: Server, code: String, pairings: DiscoveredPairingStore) {
        val session = TlsSession()
        start(
            session,
            run = { ready -> session.run(server, code, pairings, ready) },
            reconnect = { connectDiscovered(server, "", pairings) },
            save = { store.load().address },
        )
    }

    private val probes = mutableMapOf<String, Attempt>()
    private val probeMessages = MutableStateFlow<Map<String, String>>(emptyMap())
    val probeStatus = probeMessages.asStateFlow()

    fun probe(server: Server, pairings: DiscoveredPairingStore) {
        if (pairings.contains(server.id) || server.id in probes) return
        val session = TlsSession()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                session.probe(server)
                probeMessages.value += server.id to "Enter the six-digit code from the server notification."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (probes[server.id]?.session === session) {
                    probeMessages.value += server.id to userMessage(failure)
                }
            } finally {
                session.stop()
                if (probes[server.id]?.session === session) probes.remove(server.id)
            }
        }
        probes[server.id] = Attempt(session, job)
        probeMessages.value += server.id to "Requesting code…"
        job.start()
    }

    fun stopProbe(id: String) {
        val attempt = probes.remove(id)
        attempt?.session?.stop()
        attempt?.job?.cancel()
        probeMessages.value -= id
    }

    private fun start(
        session: RemoteSession,
        run: suspend (suspend (Boolean) -> Unit) -> Unit,
        reconnect: () -> Unit,
        save: () -> String,
    ) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                run { supportsChords ->
                    withContext(dispatcher) {
                        if (current?.session === session) {
                            val savedAddress = save()
                            reconnectAction = reconnect
                            connection.value = ConnectionState(
                                savedAddress = savedAddress,
                                status = "Connected",
                                phase = ConnectionPhase.CONNECTED,
                                supportsChords = supportsChords,
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (current?.session === session) {
                    update(userMessage(failure))
                }
            } finally {
                session.stop()
                if (current?.session === session) {
                    current = null
                    reconnectAction = null
                    connection.value = connection.value.copy(phase = ConnectionPhase.DISCONNECTED, supportsChords = false)
                }
            }
        }
        current = Attempt(session, job)
        update("Connecting…", ConnectionPhase.CONNECTING)
        job.start()
    }

    fun send(command: InputCommand) {
        val session = current?.session ?: return
        val connection = state.value
        if (!connection.connected || (command is InputCommand.Chord && !connection.supportsChords)) return
        if (!session.send(command)) {
            disconnect()
            update("Connection too slow. Reconnect to continue.")
        }
    }

    fun resume() {
        if (current == null) reconnectAction?.invoke()
    }

    fun suspendConnection() {
        val attempt = current
        current = null
        attempt?.session?.stop()
        attempt?.job?.cancel()
        update("Disconnected")
    }

    fun disconnect() {
        reconnectAction = null
        suspendConnection()
    }

    fun dispose() {
        disconnect()
        probes.keys.toList().forEach(::stopProbe)
        scope.cancel()
    }

    private fun update(status: String, phase: ConnectionPhase = ConnectionPhase.DISCONNECTED) {
        connection.value = connection.value.copy(status = status, phase = phase, supportsChords = false)
    }
}

private fun userMessage(failure: Exception): String = when (failure) {
    is RemoteFailure -> failure.message.orEmpty()
    is SSLHandshakeException -> "Could not verify the Raspberry Pi certificate."
    else -> "Connection lost or unavailable. Check the address and Wi-Fi."
}
