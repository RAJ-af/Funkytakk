package com.example.realtime

import android.util.Log
import com.example.diagnostics.CrashAndErrorReporter

object AgoraVoiceManager {
    private const val TAG = "AgoraVoiceManager"
    const val CLIENT_ROLE_BROADCASTER = 1
    const val CLIENT_ROLE_AUDIENCE = 2

    private var rtcEngine: Any? = null

    fun setRtcEngine(engine: Any?) {
        rtcEngine = engine
        Log.d(TAG, "RtcEngine set: $engine")
    }

    fun getRtcEngine(): Any? = rtcEngine

    fun muteLocalAudioStream(muted: Boolean) {
        Log.d(TAG, "muteLocalAudioStream called: muted=$muted")
        val engine = rtcEngine
        if (engine == null) {
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "AGORA_VOICE",
                source = "AgoraVoiceManager.muteLocalAudioStream",
                message = "muteLocalAudioStream called while rtcEngine is null",
                detail = "muted=$muted"
            )
            return
        }
        try {
            val method = engine.javaClass.getMethod("muteLocalAudioStream", Boolean::class.javaPrimitiveType)
            method.invoke(engine, muted)
        } catch (e: Exception) {
            Log.e(TAG, "Error executing muteLocalAudioStream", e)
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = true,
                category = "AGORA_VOICE",
                source = "AgoraVoiceManager.muteLocalAudioStream",
                message = "Error executing muteLocalAudioStream",
                detail = "muted=$muted",
                throwable = e
            )
        }
    }

    fun setClientRole(role: Int) {
        Log.d(TAG, "setClientRole called: role=$role")
        val engine = rtcEngine
        if (engine == null) {
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "AGORA_VOICE",
                source = "AgoraVoiceManager.setClientRole",
                message = "setClientRole called while rtcEngine is null",
                detail = "role=$role"
            )
            return
        }
        try {
            val method = engine.javaClass.getMethod("setClientRole", Int::class.javaPrimitiveType)
            method.invoke(engine, role)
        } catch (e: Exception) {
            Log.e(TAG, "Error executing setClientRole", e)
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = true,
                category = "AGORA_VOICE",
                source = "AgoraVoiceManager.setClientRole",
                message = "Error executing setClientRole",
                detail = "role=$role",
                throwable = e
            )
        }
    }

    fun enableLocalAudio(enabled: Boolean) {
        Log.d(TAG, "enableLocalAudio called: enabled=$enabled")
        val engine = rtcEngine
        if (engine == null) {
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "AGORA_VOICE",
                source = "AgoraVoiceManager.enableLocalAudio",
                message = "enableLocalAudio called while rtcEngine is null",
                detail = "enabled=$enabled"
            )
            return
        }
        try {
            val method = engine.javaClass.getMethod("enableLocalAudio", Boolean::class.javaPrimitiveType)
            method.invoke(engine, enabled)
        } catch (e: Exception) {
            Log.e(TAG, "Error executing enableLocalAudio", e)
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = true,
                category = "AGORA_VOICE",
                source = "AgoraVoiceManager.enableLocalAudio",
                message = "Error executing enableLocalAudio",
                detail = "enabled=$enabled",
                throwable = e
            )
        }
    }

    fun renewToken(token: String) {
        Log.d(TAG, "renewToken called (length=${token.length})")
        val engine = rtcEngine
        if (engine == null) {
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "AGORA_VOICE",
                source = "AgoraVoiceManager.renewToken",
                message = "renewToken called while rtcEngine is null",
                detail = "tokenLength=${token.length}"
            )
            return
        }
        try {
            val method = engine.javaClass.getMethod("renewToken", String::class.java)
            method.invoke(engine, token)
        } catch (e: Exception) {
            Log.e(TAG, "Error executing renewToken", e)
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = true,
                category = "AGORA_VOICE",
                source = "AgoraVoiceManager.renewToken",
                message = "Error executing renewToken",
                detail = "tokenLength=${token.length}",
                throwable = e
            )
        }
    }

    fun leaveChannel() {
        Log.d(TAG, "leaveChannel called")
        try {
            rtcEngine?.let { engine ->
                val method = engine.javaClass.getMethod("leaveChannel")
                method.invoke(engine)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error executing leaveChannel", e)
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = true,
                category = "AGORA_VOICE",
                source = "AgoraVoiceManager.leaveChannel",
                message = "Error executing leaveChannel",
                throwable = e
            )
        }
    }
}
