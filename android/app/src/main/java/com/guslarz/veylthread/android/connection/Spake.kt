package com.guslarz.veylthread.android.connection

import cafe.cryptography.curve25519.CompressedEdwardsY
import cafe.cryptography.curve25519.Constants
import cafe.cryptography.curve25519.EdwardsPoint
import cafe.cryptography.curve25519.Scalar
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private fun point(hex: String): EdwardsPoint =
    CompressedEdwardsY(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()).decompress()

private val maskA = point("d048032c6ea0b6d697ddc2e86bda85a33adac920f1bf18e1b0c6d166a5cecdaf")
private val maskB = point("d3bfb518f44f3430f29d0c92af503865a1ed3281dc69b35dd868ba85f886c4ab")

internal class SpakeClient(
    code: String,
    private val secret: Scalar = Scalar.fromBytesModOrderWide(ByteArray(64).also(SecureRandom()::nextBytes)),
) {
    private val w = Scalar.fromBytesModOrderWide(MessageDigest.getInstance("SHA-512").digest(code.toByteArray()))
    val publicPoint: ByteArray = Constants.ED25519_BASEPOINT.multiply(secret)
        .add(maskA.multiply(w)).compress().toByteArray()

    fun confirm(peerBytes: ByteArray, fingerprint: ByteArray, peerProof: ByteArray): ByteArray? {
        val peer = CompressedEdwardsY(peerBytes).decompress()
        require(peer.compress().toByteArray().contentEquals(peerBytes))
        val shared = peer.subtract(maskB.multiply(w)).multiplyByCofactor().multiply(secret)
        require(!shared.isIdentity)
        val transcript = ByteArrayOutputStream()
        for (part in listOf(
            "veylthread-client".toByteArray(), "veylthread-server".toByteArray(),
            publicPoint, peerBytes, shared.compress().toByteArray(), w.toByteArray().reversedArray(),
        )) {
            transcript.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(part.size.toLong()).array())
            transcript.write(part)
        }
        val bytes = transcript.toByteArray()
        val key = MessageDigest.getInstance("SHA-256").digest(bytes).copyOfRange(16, 32)
        val extracted = hmac(ByteArray(32), key)
        val keys = hmac(extracted, "ConfirmationKeys".toByteArray() + fingerprint + byteArrayOf(1))
        val serverProof = hmac(keys.copyOfRange(16, 32), bytes)
        return if (MessageDigest.isEqual(serverProof, peerProof)) hmac(keys.copyOfRange(0, 16), bytes) else null
    }
}

private fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
    init(SecretKeySpec(key, "HmacSHA256"))
    doFinal(data)
}
