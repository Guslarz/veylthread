package com.guslarz.veylthread.android.connection

import cafe.cryptography.curve25519.Scalar
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpakeTest {
    @Test
    fun verifiesCodeAndBindsCertificate() {
        // Generated independently using libsodium. The server verifies the same transcript.
        val client = SpakeClient("012345", Scalar.ONE)
        val pin = ByteArray(32) { 0x42 }
        val point = bytes("26909a91f00f68ae07d60c2fec66c4845db634b3146a00182696bc2ec882570b")
        val proof = bytes("40e4ae90a967ea8efc9df5945f8c63df7b082fba2e5c2505c674a22f6d509c23")
        assertArrayEquals(
            bytes("37f953170da6432a605f84ed81c33d555a766ce9ff1468b750394f1b7ddbd602"),
            client.publicPoint,
        )
        assertArrayEquals(
            bytes("268c1ec598371aa650e543dd7117909275e52c68092a2a74e58509f39bff321c"),
            client.confirm(point, pin, proof),
        )
        assertNull(SpakeClient("012346", Scalar.ONE).confirm(point, pin, proof))
        pin[0] = 0x43
        assertNull(client.confirm(point, pin, proof))
    }

    private fun bytes(hex: String): ByteArray = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
