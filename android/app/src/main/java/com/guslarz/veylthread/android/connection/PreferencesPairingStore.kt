package com.guslarz.veylthread.android.connection

import android.content.SharedPreferences

internal class PreferencesPairingStore(private val preferences: SharedPreferences) : PairingStore {
    override fun load() = SavedPairing(
        preferences.getString("address", "").orEmpty(),
        preferences.getString("code", null).orEmpty(),
    )

    override fun save(pairing: SavedPairing) {
        preferences.edit().putString("address", pairing.address).putString("code", pairing.code)
            .remove(LAST_DISCOVERED_SERVER).apply()
    }
}
