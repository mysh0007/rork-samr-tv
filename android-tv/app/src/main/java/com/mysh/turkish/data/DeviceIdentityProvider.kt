package com.mysh.turkish.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import java.security.MessageDigest

/**
 * Deterministic device fingerprint: a single 64-hex SHA-256 built from
 * ANDROID_ID plus stable hardware properties. Persisted once, then reused,
 * so `hardware_id` and `device_uuid` always carry the same value.
 */
object DeviceIdentityProvider {

    @Volatile
    private var cached: String? = null

    @SuppressLint("HardwareIds")
    fun fingerprint(context: Context): String {
        cached?.let { return it }
        val prefs = context.applicationContext
            .getSharedPreferences("samr_device", Context.MODE_PRIVATE)
        prefs.getString("fp", null)?.let {
            cached = it
            return it
        }
        val androidId = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ANDROID_ID
        ) ?: ""
        val seed = listOf(
            androidId,
            Build.BOARD, Build.BRAND, Build.DEVICE,
            Build.HARDWARE, Build.MANUFACTURER, Build.MODEL,
        ).joinToString("|")

        val digest = MessageDigest.getInstance("SHA-256")
            .digest(seed.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        prefs.edit().putString("fp", digest).apply()
        cached = digest
        return digest
    }
}
