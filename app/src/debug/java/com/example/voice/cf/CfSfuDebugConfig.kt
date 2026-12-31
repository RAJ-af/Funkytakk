package com.example.voice.cf

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Debug-only configuration switch for the isolated Cloudflare SFU voice client.
 * Completely separate from Agora and remote server flags.
 */
object CfSfuDebugConfig {
    private const val PREFS_NAME = "cf_sfu_debug_prefs"
    private const val KEY_ENABLED = "cf_sfu_debug_enabled"
    private const val KEY_LAST_ROOM_ID = "cf_sfu_debug_last_room_id"

    private val _isEnabled = MutableStateFlow(false)
    val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _lastRoomId = MutableStateFlow("")
    val lastRoomId: StateFlow<String> = _lastRoomId.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _isEnabled.value = prefs.getBoolean(KEY_ENABLED, false)
            _lastRoomId.value = prefs.getString(KEY_LAST_ROOM_ID, "").orEmpty()
            loaded = true
        }
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        ensureLoaded(context)
        _isEnabled.value = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun setLastRoomId(context: Context, roomId: String) {
        ensureLoaded(context)
        val trimmed = roomId.trim()
        _lastRoomId.value = trimmed
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_ROOM_ID, trimmed)
            .apply()
    }
}
