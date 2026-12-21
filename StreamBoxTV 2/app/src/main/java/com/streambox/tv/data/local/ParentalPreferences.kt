package com.streambox.tv.data.local

import android.content.Context

class ParentalPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("streambox_prefs", Context.MODE_PRIVATE)

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun getPin(): String = prefs.getString(KEY_PIN, "0000") ?: "0000"

    fun setPin(pin: String) {
        prefs.edit().putString(KEY_PIN, pin).apply()
    }

    fun verifyPin(input: String): Boolean = input == getPin()

    fun getBufferMode(): String = prefs.getString(KEY_BUFFER_MODE, "NORMAL") ?: "NORMAL"

    fun setBufferMode(mode: String) {
        prefs.edit().putString(KEY_BUFFER_MODE, mode).apply()
    }

    companion object {
        private const val KEY_ENABLED = "parental_enabled"
        private const val KEY_PIN = "parental_pin"
        private const val KEY_BUFFER_MODE = "player_buffer_mode"
    }
}
