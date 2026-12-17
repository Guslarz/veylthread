package com.guslarz.veylthread.android.connection

import android.content.Context
import android.net.InetAddresses
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

internal const val LAST_DISCOVERED_SERVER = "lastDiscoveredServer"

internal class DiscoveredPairingStore(context: Context) {
    private val settings = context.getSharedPreferences("pairing", Context.MODE_PRIVATE)

    fun contains(id: String): Boolean = settings.contains(id) || legacy(id) != null

    fun remember(server: Server, address: InetAddress) {
        if (address is Inet6Address && address.isLinkLocalAddress) return
        val endpoint = JSONObject().put("id", server.id).put("name", server.name)
            .put("ip", address.hostAddress).put("port", server.port)
        settings.edit().putString(LAST_DISCOVERED_SERVER, endpoint.toString()).apply()
    }

    fun rememberedServer(): Server? {
        val cached = settings.getString(LAST_DISCOVERED_SERVER, null)?.let { value ->
            runCatching {
                val endpoint = JSONObject(value)
                val id = endpoint.getString("id")
                val port = endpoint.getInt("port")
                if (!contains(id) || decode(id).size != 32 || port !in 1..65535) return@runCatching null
                val ip = InetAddresses.parseNumericAddress(endpoint.getString("ip"))
                Server(id, endpoint.getString("name"), listOf(ip), port, null)
            }.getOrNull()
        }
        if (cached != null) return cached

        val manualCode = settings.getString("code", null) ?: return null
        val manualAddress = settings.getString("address", null) ?: return null
        return runCatching {
            val pairing = parseCode(manualCode)
            val address = parseAddress(manualAddress)
            val ip = InetAddresses.parseNumericAddress(address.host)
            if (ip is Inet6Address && ip.isLinkLocalAddress) return@runCatching null
            Server(encode(pairing.pin), address.host, listOf(ip), address.port, null)
        }.getOrNull()
    }

    fun token(id: String): String? {
        val stored = settings.getString(id, null) ?: return legacy(id)?.secret
        return try {
            val bytes = decode(stored)
            require(bytes.size > 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            cipher.updateAAD(id.toByteArray())
            encode(cipher.doFinal(bytes, 12, bytes.size - 12))
        } catch (_: Exception) {
            remove(id)
            null
        }
    }

    fun save(id: String, token: String) {
        if (settings.contains(id)) return
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(id.toByteArray())
        val changes = settings.edit().putString(id, encode(cipher.iv + cipher.doFinal(decode(token))))
        if (legacy(id) != null) changes.remove("address").remove("code")
        if (!changes.commit()) throw IOException("Could not save pairing")
    }

    fun remove(id: String) {
        val changes = settings.edit().remove(id)
        if (legacy(id) != null) changes.remove("address").remove("code")
        val cached = settings.getString(LAST_DISCOVERED_SERVER, null)
        if (cached != null && runCatching { JSONObject(cached).optString("id") }.getOrNull() == id) {
            changes.remove(LAST_DISCOVERED_SERVER)
        }
        changes.apply()
    }

    private fun legacy(id: String): PairingCode? {
        val oldCode = settings.getString("code", null) ?: return null
        return runCatching { parseCode(oldCode) }.getOrNull()?.takeIf { encode(it.pin) == id }
    }

    private fun key(): SecretKey = synchronized(DiscoveredPairingStore::class.java) {
        val alias = "veylthread-pairings"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey) ?: KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore",
        ).run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }
}
