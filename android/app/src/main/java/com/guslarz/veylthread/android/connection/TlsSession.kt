package com.guslarz.veylthread.android.connection

import android.net.Network
import com.guslarz.veylthread.android.input.InputCommand
import java.io.BufferedInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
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

internal class RemoteFailure(message: String, val reason: String = "") : IOException(message)

internal class TlsSession : RemoteSession {
    private val events = Channel<JSONObject>(192)
    private val stopped = AtomicBoolean()
    private val socket = AtomicReference<Socket?>()

    override fun send(command: InputCommand): Boolean = events.trySend(command.encode()).isSuccess

    override fun stop() {
        if (stopped.compareAndSet(false, true)) {
            events.cancel()
            runCatching { socket.getAndSet(null)?.close() }
        }
    }

    suspend fun probe(server: Server) = withContext(Dispatchers.IO) {
        secureSocket(server.id, server.addresses.map { InetSocketAddress(it, server.port) }, server.network).use { secure ->
            secure.outputStream.send(event("pair_probe", "version" to 1))
            BufferedInputStream(secure.inputStream).receive().expect("pair_pending")
        }
    }

    suspend fun checkCertificate(server: Server) = withContext(Dispatchers.IO) {
        val endpoint = InetSocketAddress(server.addresses.single(), server.port)
        secureSocket(server.id, listOf(endpoint), server.network, connectTimeoutMs = 900, readTimeoutMs = 900).close()
    }

    private fun secureSocket(
        id: String,
        endpoints: List<InetSocketAddress>,
        network: Network?,
        connectTimeoutMs: Int = 3_000,
        readTimeoutMs: Int = TIMEOUT_MS,
    ): SSLSocket {
        val pin = decode(id)
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
                throw CertificateException("Client certificates are not accepted")
            }

            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                val certificate = chain.firstOrNull() ?: throw CertificateException("Missing certificate")
                certificate.checkValidity()
                val digest = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
                if (!MessageDigest.isEqual(pin, digest)) {
                    throw CertificateException("Certificate does not match server identity")
                }
            }
        }
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        var failure: IOException? = null
        for (address in endpoints) {
            val raw = Socket()
            socket.set(raw)
            try {
                if (stopped.get()) throw IOException("Connection cancelled")
                network?.bindSocket(raw)
                raw.tcpNoDelay = true
                raw.connect(address, connectTimeoutMs)
                raw.soTimeout = readTimeoutMs
                val secure = tls.socketFactory.createSocket(raw, address.hostString, address.port, true) as SSLSocket
                try {
                    secure.enabledProtocols = arrayOf("TLSv1.3")
                    secure.startHandshake()
                    return secure
                } catch (error: IOException) {
                    runCatching { secure.close() }
                    throw error
                }
            } catch (error: IOException) {
                runCatching { raw.close() }
                if (error is SSLHandshakeException || stopped.get()) throw error
                failure = error
            }
        }
        throw failure ?: IOException("Server has no address")
    }

    override suspend fun run(address: RemoteAddress, pairing: PairingCode, onReady: suspend (Boolean) -> Unit) {
        withContext(Dispatchers.IO) {
            val secure = secureSocket(encode(pairing.pin), listOf(InetSocketAddress(address.host, address.port)), null)
            exchange(secure, onReady) { input, output ->
                output.send(event("hello", "version" to 1, "token" to pairing.secret))
                input.receive().expect("ready")
            }
        }
    }

    suspend fun run(server: Server, code: String, pairings: DiscoveredPairingStore, onReady: suspend (Boolean) -> Unit) {
        withContext(Dispatchers.IO) {
            val secure = secureSocket(server.id, server.addresses.map { InetSocketAddress(it, server.port) }, server.network)
            exchange(secure, onReady) { input, output ->
                val token = pairings.token(server.id) ?: pair(server.id, code, pairings, input, output)
                output.send(event("hello", "version" to 1, "token" to token))
                val reply = try {
                    input.receive().expect("ready")
                } catch (failure: RemoteFailure) {
                    if (failure.reason != "auth") throw failure
                    pairings.remove(server.id)
                    throw RemoteFailure("The server no longer recognizes this pairing. Request a new code.")
                }
                pairings.save(server.id, token)
                pairings.remember(server, secure.inetAddress)
                reply
            }
        }
    }

    private suspend fun exchange(
        secure: SSLSocket,
        onReady: suspend (Boolean) -> Unit,
        authenticate: (BufferedInputStream, OutputStream) -> JSONObject,
    ) {
        try {
            val output = secure.outputStream
            val input = BufferedInputStream(secure.inputStream)
            val reply = authenticate(input, output)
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

private fun pair(
    id: String,
    code: String,
    pairings: DiscoveredPairingStore,
    input: BufferedInputStream,
    output: OutputStream,
): String {
    if (code.isEmpty()) throw RemoteFailure("Request a new pairing code.")
    val exchange = SpakeClient(code)
    output.send(event("pair", "version" to 1, "point" to encode(exchange.publicPoint)))
    val challenge = input.receive().expect("pair_challenge")
    val proof = exchange.confirm(
        decode(challenge.getString("point")), decode(id), decode(challenge.getString("proof")),
    ) ?: throw RemoteFailure("The pairing code was rejected.")
    val token = encode(ByteArray(24).also(SecureRandom()::nextBytes))
    // Persist before sending so a lost acknowledgement can be recovered with hello.
    pairings.save(id, token)
    output.send(event("pair_confirm", "version" to 1, "proof" to encode(proof), "token" to token))
    try {
        input.receive().expect("paired")
    } catch (failure: RemoteFailure) {
        pairings.remove(id)
        throw failure
    }
    return token
}

private fun JSONObject.expect(type: String): JSONObject {
    if (optString("type") == "error") throw serverFailure(this)
    if (optString("type") != type || optInt("version") != 1) {
        throw RemoteFailure("The server uses an incompatible protocol.")
    }
    return this
}

private fun serverFailure(reply: JSONObject): RemoteFailure {
    val reason = reply.optString("reason")
    return RemoteFailure(
        when (reason) {
            "auth" -> "The pairing code was rejected."
            "busy" -> "Another phone is already connected."
            "input" -> "The server could not send input to Raspberry Pi."
            "notification" -> "Open the server desktop session to receive the pairing code."
            "pair_expired" -> "No active code. Request a new code."
            "pair_attempts" -> "Too many attempts. Wait a minute before requesting another code."
            "pairing" -> "The server could not save the pairing."
            else -> "The server rejected a protocol message."
        },
        reason,
    )
}
