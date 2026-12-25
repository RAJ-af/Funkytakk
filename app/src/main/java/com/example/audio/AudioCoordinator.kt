package com.example.audio

import com.example.call.DirectCallManager
import com.example.realtime.RoomMicController
import com.example.realtime.RoomScreenShareManager
import com.example.realtime.ScreenShareRole
import com.example.songs.RoomSongLogic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

enum class AudioOwner {
    NONE,
    SONG,
    VOICE_ROOM,
    SCREEN_SHARE_AUDIO,
    DIRECT_CALL
}

data class AudioCoordinationState(
    val owner: AudioOwner = AudioOwner.NONE,
    val canPlaySong: Boolean = false,
    val isInDirectCall: Boolean = false,
    val isScreenShareAudioActive: Boolean = false,
    val isVoiceRoomActive: Boolean = false,
    val isMicOn: Boolean = false,
    val songDuckFactor: Float = 1.0f
)

/**
 * Single central coordinator enforcing audio priority:
 * **call > screen-share audio > voice room > song**
 *
 * Also ducks room song volume to ~30% when the local user's mic is on.
 */
object AudioCoordinator {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _isInVoiceRoom = MutableStateFlow(false)
    private val _isScreenShareAudioFlag = MutableStateFlow(false)
    private val _state = MutableStateFlow(AudioCoordinationState())
    val state: StateFlow<AudioCoordinationState> = _state.asStateFlow()

    @Volatile
    private var started = false

    fun ensureStarted() {
        if (started) return
        synchronized(this) {
            if (started) return
            started = true
            scope.launch {
                combine(
                    DirectCallManager.state,
                    RoomScreenShareManager.state,
                    _isScreenShareAudioFlag,
                    _isInVoiceRoom,
                    RoomMicController.micOn
                ) { callState, shareState, shareAudioFlag, inVoiceRoom, micOn ->
                    evaluate(
                        isInDirectCall = callState.isCallActive,
                        isScreenShareAudioActive = shareAudioFlag && shareState.role != ScreenShareRole.NONE,
                        isVoiceRoomActive = inVoiceRoom,
                        isMicOn = micOn
                    )
                }.collect { next ->
                    _state.value = next
                }
            }
        }
    }

    fun setInVoiceRoom(active: Boolean) {
        ensureStarted()
        _isInVoiceRoom.value = active
        if (!active) {
            _isScreenShareAudioFlag.value = false
        }
    }

    fun setScreenShareAudioActive(active: Boolean) {
        ensureStarted()
        _isScreenShareAudioFlag.value = active
    }

    /**
     * Pure testable priority calculation.
     */
    fun evaluate(
        isInDirectCall: Boolean,
        isScreenShareAudioActive: Boolean,
        isVoiceRoomActive: Boolean,
        isMicOn: Boolean
    ): AudioCoordinationState {
        val owner = when {
            isInDirectCall -> AudioOwner.DIRECT_CALL
            isScreenShareAudioActive -> AudioOwner.SCREEN_SHARE_AUDIO
            isVoiceRoomActive -> AudioOwner.VOICE_ROOM
            else -> AudioOwner.NONE
        }
        val canPlaySong = !isInDirectCall && !isScreenShareAudioActive && isVoiceRoomActive
        val duckFactor = if (canPlaySong && isMicOn) RoomSongLogic.MIC_DUCK_VOLUME else 1.0f
        return AudioCoordinationState(
            owner = owner,
            canPlaySong = canPlaySong,
            isInDirectCall = isInDirectCall,
            isScreenShareAudioActive = isScreenShareAudioActive,
            isVoiceRoomActive = isVoiceRoomActive,
            isMicOn = isMicOn,
            songDuckFactor = duckFactor
        )
    }

    fun computeEffectiveSongVolume(
        localVolume: Float,
        localMuted: Boolean,
        coordination: AudioCoordinationState
    ): Float {
        if (localMuted || !coordination.canPlaySong) return 0f
        return (localVolume.coerceIn(0f, 1f) * coordination.songDuckFactor.coerceIn(0f, 1f))
            .coerceIn(0f, 1f)
    }
}
