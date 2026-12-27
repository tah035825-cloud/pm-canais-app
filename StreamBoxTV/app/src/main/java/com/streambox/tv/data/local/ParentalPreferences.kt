package com.streambox.tv.data.local

import android.content.Context

class ParentalPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("streambox_prefs", Context.MODE_PRIVATE)
    private val posPrefs = context.getSharedPreferences("patoense_playback_positions", Context.MODE_PRIVATE)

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

    fun isLowMemoryMode(): Boolean = prefs.getBoolean(KEY_LOW_MEMORY, false)

    fun setLowMemoryMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOW_MEMORY, enabled).apply()
    }

    fun getSortMode(): String = prefs.getString(KEY_SORT_MODE, "RECENT") ?: "RECENT"

    fun setSortMode(mode: String) {
        prefs.edit().putString(KEY_SORT_MODE, mode).apply()
    }

    fun getLastSyncTime(profileId: Long): Long =
        prefs.getLong("${KEY_LAST_SYNC_PREFIX}$profileId", 0L)

    fun setLastSyncTime(profileId: Long, timestampMs: Long) {
        prefs.edit().putLong("${KEY_LAST_SYNC_PREFIX}$profileId", timestampMs).apply()
    }

    fun getPlaybackPosition(key: String): Long =
        posPrefs.getLong(key, 0L)

    fun savePlaybackPosition(key: String, positionMs: Long) {
        if (positionMs > 5000L) {
            posPrefs.edit().putLong(key, positionMs).apply()
        } else {
            posPrefs.edit().remove(key).apply()
        }
    }

    companion object {
        private const val KEY_ENABLED = "parental_enabled"
        private const val KEY_PIN = "parental_pin"
        private const val KEY_BUFFER_MODE = "player_buffer_mode"
        private const val KEY_LOW_MEMORY = "low_memory_mode"
        private const val KEY_SORT_MODE = "catalog_sort_mode"
        private const val KEY_LAST_SYNC_PREFIX = "last_sync_at_"
        const val AUTO_SYNC_INTERVAL_MS = 6L * 60L * 60L * 1000L // 6 horas
    }
}
