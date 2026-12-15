package io.veylthread.android

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

private const val DEFAULT_PORT = 47717
private const val TIMEOUT_MS = 12_000

internal data class RemoteAddress(val host: String, val port: Int)

internal fun parseAddress(value: String): RemoteAddress {
    val parsed = URI("tcp://${value.trim()}")
    val host = parsed.host?.removeSurrounding("[", "]")
    require(!host.isNullOrEmpty() && parsed.userInfo == null && parsed.path.isNullOrEmpty())
    require(parsed.query == null && parsed.fragment == null)
    val port = if (parsed.port == -1) DEFAULT_PORT else parsed.port
    require(port in 1..65535)
    return RemoteAddress(host, port)
}

internal class PairingCode(val pin: ByteArray, val secret: String)

internal fun parseCode(value: String): PairingCode {
    val code = Base64.getUrlDecoder().decode(value.filterNot(Char::isWhitespace))
    require(code.size == 56)
    return PairingCode(
        code.copyOfRange(0, 32),
        Base64.getUrlEncoder().withoutPadding().encodeToString(code.copyOfRange(32, 56)),
    )
}

internal fun event(type: String, vararg fields: Pair<String, Any>): JSONObject =
    JSONObject().put("type", type).apply {
        fields.forEach { (key, value) -> put(key, value) }
    }

internal class Remote(context: Context) {
    private val settings = context.getSharedPreferences("pairing", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var current: Attempt? = null
    var savedAddress by mutableStateOf(settings.getString("address", "").orEmpty())
        private set
    var status by mutableStateOf("Disconnected")
        private set
    var connected by mutableStateOf(false)
        private set
    var supportsChords by mutableStateOf(false)
        private set
    var connecting by mutableStateOf(false)
        private set

    fun connect(address: String, code: String) {
        disconnect()
        val storedCode = settings.getString("code", null).orEmpty()
        val resolvedCode = code.ifBlank { if (address.trim() == savedAddress) storedCode else "" }
        val destination = try {
            parseAddress(address)
        } catch (_: Exception) {
            status = "Enter a hostname or IP address, optionally with a port."
            return
        }
        val pairing = try {
            parseCode(resolvedCode)
        } catch (_: IllegalArgumentException) {
            status = "Enter the pairing code shown on Raspberry Pi."
            return
        }

        val attempt = Attempt()
        current = attempt
        status = "Connecting…"
        connecting = true
        attempt.job = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    attempt.run(destination, pairing) { chords ->
                        withContext(Dispatchers.Main.immediate) {
                            if (current === attempt) {
                                savedAddress = address.trim()
                                settings.edit().putString("address", savedAddress)
                                    .putString("code", resolvedCode).apply()
                                status = "Connected"
                                connecting = false
                                supportsChords = chords
                                connected = true
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (current === attempt) {
                    status = when (failure) {
                        is RemoteFailure -> failure.message.orEmpty()
                        is SSLHandshakeException -> "Could not verify the Raspberry Pi certificate."
                        else -> "Connection lost or unavailable. Check the address and Wi-Fi."
                    }
                }
            } finally {
                attempt.stop()
                if (current === attempt) {
                    current = null
                    connected = false
                    connecting = false
                }
            }
        }
        attempt.job?.invokeOnCompletion { attempt.stop() }
    }

    fun send(message: JSONObject) {
        val attempt = current ?: return
        if (connected && attempt.events.trySend(message).isFailure) {
            disconnect()
            status = "Connection too slow. Reconnect to continue."
        }
    }

    fun disconnect() {
        val attempt = current
        current = null
        attempt?.stop()
        attempt?.job?.cancel()
        connected = false
        connecting = false
        status = "Disconnected"
    }

    fun dispose() {
        disconnect()
        scope.cancel()
    }
}

private class RemoteFailure(message: String) : IOException(message)

private class Attempt {
    val events = Channel<JSONObject>(192)
    var job: Job? = null
    private val stopped = AtomicBoolean()
    private val socket = Socket()

    fun stop() {
        if (stopped.compareAndSet(false, true)) {
            events.cancel()
            runCatching { socket.close() }
        }
    }

    suspend fun run(address: RemoteAddress, pairing: PairingCode, onReady: suspend (Boolean) -> Unit) {
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
                throw CertificateException("Client certificates are not accepted")
            }

            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                val certificate = chain.firstOrNull() ?: throw CertificateException("Missing certificate")
                certificate.checkValidity()
                val digest = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
                if (!MessageDigest.isEqual(pairing.pin, digest)) {
                    throw CertificateException("Certificate does not match pairing code")
                }
            }
        }
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        socket.tcpNoDelay = true
        socket.connect(InetSocketAddress(address.host, address.port), 5_000)
        socket.soTimeout = TIMEOUT_MS
        val secure = tls.socketFactory.createSocket(socket, address.host, address.port, false) as SSLSocket
        try {
            secure.enabledProtocols = arrayOf("TLSv1.3")
            secure.startHandshake()
            val output = secure.outputStream
            val input = BufferedInputStream(secure.inputStream)
            output.send(event("hello", "version" to 1, "token" to pairing.secret))
            val reply = input.receive()
            if (reply.optString("type") == "error") throw serverFailure(reply)
            if (reply.optString("type") != "ready" || reply.optInt("version") != 1) {
                throw RemoteFailure("The server uses an incompatible protocol.")
            }
            onReady(reply.optBoolean("chords"))
            coroutineScope {
                val writer = launch {
                    try {
                        for (message in events) output.send(message)
                    } catch (failure: IOException) {
                        stop()
                        throw failure
                    }
                }
                val heartbeat = launch {
                    while (true) {
                        delay(3_000)
                        events.send(event("ping"))
                    }
                }
                try {
                    while (true) {
                        val response = input.receive()
                        when (response.optString("type")) {
                            "pong" -> Unit
                            "error" -> throw serverFailure(response)
                            else -> throw RemoteFailure("Unexpected message from the server.")
                        }
                    }
                } finally {
                    stop()
                    heartbeat.cancel()
                    writer.cancel()
                }
            }
        } finally {
            stop()
            runCatching { secure.close() }
        }
    }
}

private fun serverFailure(reply: JSONObject): RemoteFailure = RemoteFailure(
    when (reply.optString("reason")) {
        "auth" -> "The pairing code was rejected."
        "busy" -> "Another phone is already connected."
        "input" -> "The server could not send input to Raspberry Pi."
        else -> "The server rejected a protocol message."
    },
)

private fun OutputStream.send(message: JSONObject) {
    val data = "${message}\n".toByteArray(Charsets.UTF_8)
    if (data.size > 4096) throw IOException("Message is too long")
    write(data)
    flush()
}

private fun BufferedInputStream.receive(): JSONObject {
    val frame = ByteArrayOutputStream()
    repeat(4096) {
        val next = read()
        if (next == -1) throw IOException("Server closed the connection")
        if (next == '\n'.code) return JSONObject(frame.toString("UTF-8"))
        frame.write(next)
    }
    throw IOException("Message is too long")
}
