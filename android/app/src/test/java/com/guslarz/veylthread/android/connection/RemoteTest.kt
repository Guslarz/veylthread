package com.guslarz.veylthread.android.connection

import com.guslarz.veylthread.android.input.InputCommand
import java.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteTest {
    private val code = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(56))
    private val store = MemoryPairingStore()
    private val sessions = mutableListOf<TestSession>()
    private val remote = Remote(store, Dispatchers.Unconfined) { TestSession().also(sessions::add) }

    @Test
    fun rejectsInvalidInputWithoutOpeningSession() {
        remote.connect("host/path", code)
        assertTrue(remote.state.value.status.startsWith("Enter a hostname"))

        remote.connect("host", "invalid")
        assertTrue(remote.state.value.status.startsWith("Enter the pairing code"))
        assertTrue(sessions.isEmpty())
        assertEquals(0, store.writes)
    }

    @Test
    fun savesOnlyAfterReadyAndReconnectsWithSavedPairing() {
        remote.connect(" host:5000 ", code)
        val session = sessions.single()
        assertTrue(remote.state.value.connecting)
        assertEquals(0, store.writes)

        val move = InputCommand.Move(10, -5)
        remote.send(move)
        assertTrue(session.commands.isEmpty())
        session.authorization.complete(false)
        assertTrue(remote.state.value.connected)
        assertEquals(SavedPairing("host:5000", code), store.saved)
        assertEquals("host:5000", remote.state.value.savedAddress)

        remote.send(move)
        assertEquals(listOf(move), session.commands)
        remote.disconnect()
        assertTrue(session.stopped)
        assertEquals(ConnectionPhase.DISCONNECTED, remote.state.value.phase)

        remote.connect("host:5000", "")
        val reconnect = sessions.last()
        assertEquals(RemoteAddress("host", 5000), reconnect.destination)
        assertEquals(parseCode(code).secret, reconnect.pairing.secret)
        remote.dispose()
        assertTrue(reconnect.stopped)
    }

    @Test
    fun backgroundClosesSessionAndForegroundRestoresTheSameTarget() {
        remote.connect("host:5000", code)
        val first = sessions.single()
        first.authorization.complete(true)

        remote.suspendConnection()
        assertTrue(first.stopped)
        assertFalse(remote.state.value.connected)
        assertEquals(1, sessions.size)

        remote.resume()
        remote.resume()
        assertEquals(2, sessions.size)
        val resumed = sessions.last()
        assertEquals(first.destination, resumed.destination)
        assertEquals(first.pairing.secret, resumed.pairing.secret)
        assertTrue(remote.state.value.connecting)
        assertFalse(remote.state.value.supportsChords)

        resumed.authorization.complete(true)
        val move = InputCommand.Move(10, -5)
        remote.send(move)
        assertEquals(listOf(move), resumed.commands)
        remote.dispose()
    }

    @Test
    fun explicitDisconnectClearsPendingReconnect() {
        remote.connect("host", code)
        sessions.single().authorization.complete(false)
        remote.disconnect()

        remote.suspendConnection()
        remote.resume()
        assertEquals(1, sessions.size)
        assertFalse(remote.state.value.connected)
        remote.dispose()
    }

    @Test
    fun backgroundBeforeReadyDoesNotScheduleReconnect() {
        remote.connect("host", code)
        val first = sessions.single()
        remote.suspendConnection()
        first.authorization.complete(false)

        remote.resume()
        assertEquals(1, sessions.size)
        assertFalse(remote.state.value.connected)
        remote.dispose()
    }

    @Test
    fun failedReconnectReportsErrorAndLeavesManualConnectAvailable() {
        remote.connect("host", code)
        sessions.single().authorization.complete(false)
        remote.suspendConnection()

        remote.resume()
        val resumed = sessions.last()
        resumed.authorization.completeExceptionally(RemoteFailure("Server unavailable"))
        assertTrue(resumed.stopped)
        assertEquals("Server unavailable", remote.state.value.status)
        assertEquals(ConnectionPhase.DISCONNECTED, remote.state.value.phase)

        remote.resume()
        assertEquals(2, sessions.size)
        remote.connect("host", "")
        assertTrue(remote.state.value.connecting)
        remote.dispose()
    }

    @Test
    fun rejectedReplacementLeavesSavedPairingIntact() {
        val existing = SavedPairing("old-host", code)
        store.saved = existing
        remote.connect(existing.address, "")
        val old = sessions.single()
        remote.connect("new-host", code)
        assertTrue(old.stopped)
        old.authorization.complete(false)
        assertTrue(remote.state.value.connecting)

        val replacement = sessions.last()
        replacement.authorization.completeExceptionally(RemoteFailure("The pairing code was rejected."))
        assertTrue(replacement.stopped)
        assertEquals("The pairing code was rejected.", remote.state.value.status)
        assertEquals(ConnectionPhase.DISCONNECTED, remote.state.value.phase)
        assertEquals(existing, store.saved)
        assertEquals(0, store.writes)
    }

    @Test
    fun fullQueueDisconnectsAndAsksUserToReconnect() {
        remote.connect("host", code)
        val session = sessions.single()
        session.authorization.complete(false)
        session.acceptingCommands = false

        remote.send(InputCommand.Drag(pressed = false))

        assertTrue(session.stopped)
        assertFalse(remote.state.value.connected)
        assertEquals("Connection too slow. Reconnect to continue.", remote.state.value.status)
    }

    @Test
    fun chordSupportBelongsToTheCurrentSession() {
        val chord = InputCommand.Chord(listOf("ctrl", "a"))
        remote.connect("host", code)
        val supported = sessions.single()
        supported.authorization.complete(true)
        assertTrue(remote.state.value.supportsChords)
        remote.send(chord)
        assertEquals(listOf(chord), supported.commands)

        remote.disconnect()
        assertFalse(remote.state.value.supportsChords)
        remote.connect("host", "")
        val legacy = sessions.last()
        legacy.authorization.complete(false)
        assertTrue(remote.state.value.connected)
        assertFalse(remote.state.value.supportsChords)
        remote.send(chord)
        assertTrue(legacy.commands.isEmpty())
        remote.dispose()
    }

    private class MemoryPairingStore : PairingStore {
        var saved = SavedPairing("", "")
        var writes = 0

        override fun load() = saved

        override fun save(pairing: SavedPairing) {
            saved = pairing
            writes++
        }
    }

    private class TestSession : RemoteSession {
        val authorization = CompletableDeferred<Boolean>()
        val commands = mutableListOf<InputCommand>()
        var acceptingCommands = true
        var stopped = false
        lateinit var destination: RemoteAddress
        lateinit var pairing: PairingCode

        override suspend fun run(address: RemoteAddress, pairing: PairingCode, onReady: suspend (supportsChords: Boolean) -> Unit) {
            destination = address
            this.pairing = pairing
            onReady(authorization.await())
            kotlinx.coroutines.awaitCancellation()
        }

        override fun send(command: InputCommand): Boolean = acceptingCommands && commands.add(command)

        override fun stop() {
            stopped = true
        }
    }
}
