package com.example.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CallAudioState(
    val isSpeakerOn: Boolean = false,
    val isBluetoothConnected: Boolean = false,
    val activeRouteLabel: String = "Earpiece"
)

/**
 * Manages voice-call audio routing (earpiece, speakerphone, Bluetooth / wired headsets),
 * Android audio focus, MODE_IN_COMMUNICATION, and incoming ringtone + vibration.
 */
object CallAudioController {
    private const val TAG = "CallAudioController"

    private val _audioState = MutableStateFlow(CallAudioState())
    val audioState: StateFlow<CallAudioState> = _audioState.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var audioManager: AudioManager? = null

    @Volatile
    private var focusRequest: AudioFocusRequest? = null

    @Volatile
    private var isCallAudioActive = false

    @Volatile
    private var userRequestedSpeaker = false

    @Volatile
    private var activeRingtone: Ringtone? = null

    @Volatile
    private var activeVibrator: Vibrator? = null

    @Volatile
    private var isRinging = false

    private val mainHandler = Handler(Looper.getMainLooper())

    private var deviceCallback: AudioDeviceCallback? = null

    @Volatile
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL

    @Volatile
    private var onExternalAudioFocusLoss: (() -> Unit)? = null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                Log.d(TAG, "AudioFocus lost permanently")
                onExternalAudioFocusLoss?.invoke()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                Log.d(TAG, "AudioFocus lost transiently")
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (isCallAudioActive) {
                    applyRouting()
                }
            }
        }
    }

    fun startIncomingRinging(context: Context) {
        val ctx = context.applicationContext
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (isRinging) return
        isRinging = true

        runCatching {
            if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                val ringtone = RingtoneManager.getRingtone(ctx, uri)
                if (ringtone != null) {
                    ringtone.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        ringtone.isLooping = true
                    }
                    ringtone.play()
                    activeRingtone = ringtone
                }
            }
        }.onFailure {
            Log.w(TAG, "Ringtone play skipped: ${it.message}")
        }

        runCatching {
            if (am.ringerMode != AudioManager.RINGER_MODE_SILENT) {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                if (vibrator != null && vibrator.hasVibrator()) {
                    activeVibrator = vibrator
                    val pattern = longArrayOf(0L, 750L, 950L)
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
                }
            }
        }.onFailure {
            Log.w(TAG, "Vibration skipped: ${it.message}")
        }
    }

    fun stopIncomingRinging() {
        isRinging = false
        runCatching {
            activeRingtone?.stop()
        }
        activeRingtone = null
        runCatching {
            activeVibrator?.cancel()
        }
        activeVibrator = null
    }

    fun startCallAudio(
        context: Context,
        startOnSpeaker: Boolean = false,
        onPermanentFocusLoss: (() -> Unit)? = null
    ) {
        stopIncomingRinging()
        val ctx = context.applicationContext
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        appContext = ctx
        audioManager = am
        onExternalAudioFocusLoss = onPermanentFocusLoss
        userRequestedSpeaker = startOnSpeaker

        if (!isCallAudioActive) {
            previousAudioMode = runCatching { am.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        }
        isCallAudioActive = true

        // Request voice communication focus
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(focusChangeListener, mainHandler)
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        }.onFailure {
            Log.w(TAG, "AudioFocus request failed: ${it.message}")
        }

        runCatching {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
        }

        registerDeviceCallback(am)
        applyRouting()
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        userRequestedSpeaker = enabled
        if (isCallAudioActive) {
            applyRouting()
        } else {
            _audioState.update { it.copy(isSpeakerOn = enabled) }
        }
    }

    fun toggleSpeaker(): Boolean {
        val next = !_audioState.value.isSpeakerOn
        setSpeakerEnabled(next)
        return next
    }

    fun release() {
        stopIncomingRinging()
        onExternalAudioFocusLoss = null
        val am = audioManager ?: appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        isCallAudioActive = false
        userRequestedSpeaker = false

        if (am != null) {
            unregisterDeviceCallback(am)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { am.clearCommunicationDevice() }
            } else {
                @Suppress("DEPRECATION")
                runCatching {
                    am.isBluetoothScoOn = false
                    am.stopBluetoothSco()
                    am.isSpeakerphoneOn = false
                }
            }
            focusRequest?.let { req ->
                runCatching { am.abandonAudioFocusRequest(req) }
            }
            focusRequest = null
            runCatching {
                am.mode = AudioManager.MODE_NORMAL
            }
        }
        _audioState.value = CallAudioState(
            isSpeakerOn = false,
            isBluetoothConnected = false,
            activeRouteLabel = "Earpiece"
        )
    }

    private fun registerDeviceCallback(am: AudioManager) {
        if (deviceCallback != null) return
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                if (isCallAudioActive) applyRouting()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                if (isCallAudioActive) applyRouting()
            }
        }
        deviceCallback = cb
        runCatching { am.registerAudioDeviceCallback(cb, mainHandler) }
    }

    private fun unregisterDeviceCallback(am: AudioManager) {
        val cb = deviceCallback ?: return
        deviceCallback = null
        runCatching { am.unregisterAudioDeviceCallback(cb) }
    }

    private fun applyRouting() {
        val am = audioManager ?: return
        if (!isCallAudioActive) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            applyRoutingApi31(am)
        } else {
            applyRoutingLegacy(am)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun applyRoutingApi31(am: AudioManager) {
        val devices = runCatching { am.availableCommunicationDevices }.getOrDefault(emptyList())
        val btDevice = devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_HEARING_AID
        }
        val wiredDevice = devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val speakerDevice = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        val earpieceDevice = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }

        val target = when {
            userRequestedSpeaker && speakerDevice != null -> speakerDevice
            btDevice != null -> btDevice
            wiredDevice != null -> wiredDevice
            earpieceDevice != null -> earpieceDevice
            speakerDevice != null -> speakerDevice
            else -> null
        }

        if (target != null) {
            runCatching { am.setCommunicationDevice(target) }
                .onFailure { Log.w(TAG, "setCommunicationDevice failed: ${it.message}") }
        }

        val usingSpeaker = target?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        val routeLabel = when (target?.type) {
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_HEARING_AID -> "Bluetooth"
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET -> "Headset"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
            else -> "Earpiece"
        }

        _audioState.value = CallAudioState(
            isSpeakerOn = usingSpeaker,
            isBluetoothConnected = btDevice != null,
            activeRouteLabel = routeLabel
        )
    }

    @Suppress("DEPRECATION")
    private fun applyRoutingLegacy(am: AudioManager) {
        val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }
            .getOrDefault(emptyList())
        val hasBt = outputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        }
        val hasWired = outputs.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }

        val useSpeaker = userRequestedSpeaker
        val useBt = !useSpeaker && hasBt

        runCatching {
            if (useBt) {
                am.isSpeakerphoneOn = false
                am.startBluetoothSco()
                am.isBluetoothScoOn = true
            } else {
                am.isBluetoothScoOn = false
                am.stopBluetoothSco()
                am.isSpeakerphoneOn = useSpeaker
            }
        }

        val routeLabel = when {
            useSpeaker -> "Speaker"
            useBt -> "Bluetooth"
            hasWired -> "Headset"
            else -> "Earpiece"
        }

        _audioState.value = CallAudioState(
            isSpeakerOn = useSpeaker,
            isBluetoothConnected = hasBt,
            activeRouteLabel = routeLabel
        )
    }
}
