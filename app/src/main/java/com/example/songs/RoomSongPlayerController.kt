package com.example.songs

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.audio.AudioCoordinator
import com.example.hub.GameHubRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Room-scoped Media3 ExoPlayer controller (at most 1 instance per room visit).
 *
 * Guarantees:
 * - `handleAudioFocus = false`, `handleAudioBecomingNoisy = true`, `USAGE_MEDIA / CONTENT_TYPE_MUSIC`.
 * - Foreground-only, no media notification.
 * - Priority enforced via [AudioCoordinator]: call > screen-share audio > voice room > song.
 * - Ducks volume to ~30% when local mic is on.
 * - Clock-offset drift correction (> 1500 ms seeks).
 * - Short disconnect (< 10s) keeps playing; > 10s pauses until reconnect + `song:sync`.
 * - Never logs signed R2 URLs.
 */
class RoomSongPlayerController(
    private val context: Context,
    private val roomId: String
) {
    companion object {
        private const val TAG = "RoomSongPlayer"
    }

    private val appContext = context.applicationContext
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var player: ExoPlayer? = null
    private var loadedTrackKey: String? = null
    private var loadedTrackId: String? = null
    private var endedSentForTrackId: String? = null
    private var latestState: RoomSongState? = null
    private var disconnectPauseJob: Job? = null
    private var pausedForDisconnect = false
    private var attached = false
    private var observerJob: Job? = null

    private val _localMuted = MutableStateFlow(false)
    val localMuted: StateFlow<Boolean> = _localMuted.asStateFlow()

    private val _localVolume = MutableStateFlow(0.85f)
    val localVolume: StateFlow<Float> = _localVolume.asStateFlow()

    fun attach() {
        if (attached) return
        attached = true
        AudioCoordinator.ensureStarted()
        AudioCoordinator.setInVoiceRoom(true)

        observerJob = mainScope.launch {
            launch {
                combine(
                    GameHubRepository.songState,
                    AudioCoordinator.state,
                    _localMuted,
                    _localVolume
                ) { songState, audioState, muted, volume ->
                    Quad(songState, audioState, muted, volume)
                }.collect { (songState, audioState, muted, volume) ->
                    handleUpdate(songState, audioState, muted, volume)
                }
            }
            launch {
                GameHubRepository.isConnected.collect { connected ->
                    handleConnectivity(connected)
                }
            }
        }
    }

    fun setLocalMuted(muted: Boolean) {
        _localMuted.value = muted
        applyVolume()
    }

    fun setLocalVolume(volume: Float) {
        _localVolume.value = volume.coerceIn(0f, 1f)
        applyVolume()
    }

    fun release() {
        attached = false
        observerJob?.cancel()
        observerJob = null
        disconnectPauseJob?.cancel()
        disconnectPauseJob = null
        pausedForDisconnect = false
        stopAndReleasePlayer()
        AudioCoordinator.setInVoiceRoom(false)
    }

    private fun handleConnectivity(connected: Boolean) {
        if (connected) {
            disconnectPauseJob?.cancel()
            disconnectPauseJob = null
            if (pausedForDisconnect) {
                pausedForDisconnect = false
                GameHubRepository.syncRoomSong(roomId)
            }
        } else {
            disconnectPauseJob?.cancel()
            disconnectPauseJob = mainScope.launch {
                delay(RoomSongLogic.DISCONNECT_PAUSE_GRACE_MS)
                val p = player
                if (p != null && p.isPlaying) {
                    pausedForDisconnect = true
                    p.pause()
                    Log.d(TAG, "Paused room song after >10s disconnect")
                }
            }
        }
    }

    private fun handleUpdate(
        songState: RoomSongState?,
        audioState: com.example.audio.AudioCoordinationState,
        muted: Boolean,
        volume: Float
    ) {
        val stateForRoom = songState?.takeIf { it.roomId == roomId }
        latestState = stateForRoom

        // Priority rule: stop & release immediately if call or screen-share audio takes over.
        if (!audioState.canPlaySong) {
            stopAndReleasePlayer()
            return
        }

        if (stateForRoom == null || stateForRoom.isStopped || stateForRoom.songUrl.isNullOrBlank()) {
            stopAndReleasePlayer()
            return
        }

        val url = stateForRoom.songUrl
        val trackId = stateForRoom.trackId.orEmpty()
        val trackKey = "$trackId|${url.hashCode()}"

        val activePlayer = ensurePlayer()
        val effVol = AudioCoordinator.computeEffectiveSongVolume(volume, muted, audioState)
        activePlayer.volume = effVol

        val trackChanged = loadedTrackKey != trackKey
        if (trackChanged) {
            loadedTrackKey = trackKey
            loadedTrackId = trackId
            endedSentForTrackId = null
            Log.d(TAG, "Loading track=$trackId status=${stateForRoom.status}")
            activePlayer.setMediaItem(MediaItem.fromUri(url))
            activePlayer.prepare()
        }

        val targetMs = RoomSongLogic.computeTargetPositionMs(stateForRoom, SystemClock.elapsedRealtime())
        if (stateForRoom.isPlaying && !pausedForDisconnect) {
            if (trackChanged || RoomSongLogic.shouldSeekForDrift(activePlayer.currentPosition, targetMs)) {
                activePlayer.seekTo(targetMs)
            }
            activePlayer.playWhenReady = true
        } else {
            activePlayer.playWhenReady = false
            activePlayer.pause()
            if (trackChanged || RoomSongLogic.shouldSeekForDrift(activePlayer.currentPosition, targetMs)) {
                activePlayer.seekTo(targetMs)
            }
        }
    }

    private fun applyVolume() {
        val p = player ?: return
        p.volume = AudioCoordinator.computeEffectiveSongVolume(
            localVolume = _localVolume.value,
            localMuted = _localMuted.value,
            coordination = AudioCoordinator.state.value
        )
    }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val created = ExoPlayer.Builder(appContext)
            .setAudioAttributes(attrs, false) // handleAudioFocus = false (never steal Agora focus!)
            .setHandleAudioBecomingNoisy(true)
            .build()
        created.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    val tid = loadedTrackId
                    if (!tid.isNullOrBlank() && endedSentForTrackId != tid) {
                        endedSentForTrackId = tid
                        GameHubRepository.emitSongEnded(roomId, tid)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "ExoPlayer fatal error code=${error.errorCodeName}")
                stopAndReleasePlayer()
                Toast.makeText(appContext, "Could not play this song.", Toast.LENGTH_SHORT).show()
            }
        })
        player = created
        return created
    }

    private fun stopAndReleasePlayer() {
        val existing = player ?: return
        player = null
        loadedTrackKey = null
        loadedTrackId = null
        runCatching {
            existing.stop()
            existing.release()
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
