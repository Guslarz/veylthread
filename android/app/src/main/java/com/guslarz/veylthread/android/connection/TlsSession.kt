package com.guslarz.veylthread.android.connection

import com.guslarz.veylthread.android.input.InputCommand
import java.io.BufferedInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val TIMEOUT_MS = 12_000

internal class RemoteFailure(message: String) : IOException(message)

internal class TlsSession : RemoteSession {
    private val events = Channel<JSONObject>(192)
    private val stopped = AtomicBoolean()
    private val socket = Socket()

    override fun send(command: InputCommand): Boolean = events.trySend(command.encode()).isSuccess

    override fun stop() {
        if (stopped.compareAndSet(false, true)) {
            events.cancel()
            runCatching { socket.close() }
        }
    }

    override suspend fun run(address: RemoteAddress, pairing: PairingCode, onReady: suspend (supportsChords: Boolean) -> Unit) {
        withContext(Dispatchers.IO) { exchange(address, pairing, onReady) }
    }

    private suspend fun exchange(address: RemoteAddress, pairing: PairingCode, onReady: suspend (supportsChords: Boolean) -> Unit) {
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
