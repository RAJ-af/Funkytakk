package com.example.songs

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class UserSong(
    val id: String,
    val title: String,
    val ext: String = "mp3",
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val createdAt: String? = null
)

data class SongLibraryLimits(
    val maxSongs: Int = 5,
    val dailyMax: Int? = null,
    val uploadedToday: Int = 0,
    val maxFileMb: Int = 15,
    val maxDurationMs: Long = 600_000L
)

data class SongLibraryResult(
    val songs: List<UserSong>,
    val limits: SongLibraryLimits
)

data class SongQueueItem(
    val id: String,
    val title: String,
    val durationMs: Long,
    val addedBy: String
)

data class RoomSongState(
    val roomId: String,
    val trackId: String? = null,
    val songUrl: String? = null,
    val title: String = "",
    val durationMs: Long = 0L,
    val status: String = "stopped", // playing | paused | stopped
    val positionMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val serverNowMs: Long = 0L,
    val startedBy: String = "",
    val queue: List<SongQueueItem> = emptyList(),
    val reason: String? = null,
    val localReceivedElapsedMs: Long = 0L
) {
    val isPlaying: Boolean get() = status.equals("playing", ignoreCase = true)
    val isPaused: Boolean get() = status.equals("paused", ignoreCase = true)
    val isStopped: Boolean get() = status.equals("stopped", ignoreCase = true) || trackId.isNullOrBlank()
    val hasActiveOrQueued: Boolean get() = (!isStopped && !trackId.isNullOrBlank()) || queue.isNotEmpty()
}

data class PresignUploadResult(
    val songId: String,
    val putUrl: String,
    val putHeaders: Map<String, String>
)

sealed interface RoomSongResult<out T> {
    data class Ok<T>(val data: T) : RoomSongResult<T>
    data class Err(val code: String, val message: String) : RoomSongResult<Nothing>
}

object RoomSongLogic {
    const val MAX_TITLE_LEN = 80
    const val DRIFT_SEEK_THRESHOLD_MS = 1_500L
    const val DISCONNECT_PAUSE_GRACE_MS = 10_000L
    const val MIC_DUCK_VOLUME = 0.30f

    private val ALLOWED_MIME_TO_EXT = mapOf(
        "audio/mpeg" to "mp3",
        "audio/mp3" to "mp3",
        "audio/x-mpeg" to "mp3",
        "audio/mp4" to "m4a",
        "audio/x-m4a" to "m4a",
        "audio/aac" to "m4a",
        "audio/ogg" to "ogg",
        "application/ogg" to "ogg",
        "audio/opus" to "ogg"
    )

    private val ALLOWED_EXTENSIONS = setOf("mp3", "m4a", "ogg")

    fun mapRoomSongError(rawCode: String?): String {
        val code = rawCode?.trim()?.lowercase(Locale.US).orEmpty()
        return when (code) {
            "library_full" -> "Your song library is full. Delete a song to upload another."
            "daily_limit" -> "Daily upload limit reached. Try again tomorrow."
            "bad_ext", "unsupported_type" -> "Use MP3, M4A or OGG"
            "bad_size", "too_large" -> "File exceeds the maximum allowed size."
            "bad_duration" -> "Song length is outside the allowed limit."
            "feature_off", "disabled" -> "Room songs are currently disabled."
            "upload_missing" -> "Upload was not found. Please retry."
            "size_mismatch" -> "Uploaded file size mismatch. Please retry."
            "song_in_use" -> "This song is currently playing or queued."
            "not_found", "song_not_found" -> "Song not found."
            "not_allowed", "forbidden", "not_host" -> "Only the host or staff can control room music."
            "not_in_room" -> "Join the voice room first."
            "room_ended" -> "This voice room has ended."
            "hub_unreachable" -> "Music server is unreachable. Try again."
            "hub_refused" -> "Music server refused this action."
            "unauthorized" -> "Please sign in again."
            "network_error" -> "Network error. Check your connection."
            else -> "Could not complete request. Please try again."
        }
    }

    fun mapMimeToExt(mimeType: String?, fileName: String? = null): String? {
        val mime = mimeType?.trim()?.lowercase(Locale.US).orEmpty()
        if (mime.contains("wav") || mime == "audio/x-wav" || mime == "audio/wave") {
            return null
        }
        ALLOWED_MIME_TO_EXT[mime]?.let { return it }

        val extFromName = fileName
            ?.substringAfterLast('.', "")
            ?.trim()
            ?.lowercase(Locale.US)
            .orEmpty()
        if (extFromName == "wav") return null
        return extFromName.takeIf { it in ALLOWED_EXTENSIONS }
    }

    fun sanitizeSongTitle(rawFileName: String?): String {
        val base = rawFileName
            ?.substringAfterLast('/')
            ?.substringBeforeLast('.')
            ?.replace(Regex("[\\r\\n\\t]+"), " ")
            ?.trim()
            .orEmpty()
        val fallback = if (base.isBlank()) "Untitled Song" else base
        return fallback.take(MAX_TITLE_LEN)
    }

    fun formatDurationMs(durationMs: Long): String {
        val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }

    /**
     * Computes expected playback position in ms using server clock offset:
     * clock_offset = server_now_ms - localReceivedElapsedMs
     * target = position_ms + (localNowElapsedMs + clock_offset - updated_at_ms)
     */
    fun computeTargetPositionMs(
        state: RoomSongState,
        localNowElapsedMs: Long
    ): Long {
        if (!state.isPlaying) {
            return clampDuration(state.positionMs, state.durationMs)
        }
        val clockOffset = if (state.serverNowMs > 0L) {
            state.serverNowMs - state.localReceivedElapsedMs
        } else {
            0L
        }
        val elapsedSinceUpdate = if (state.updatedAtMs > 0L && state.serverNowMs > 0L) {
            ((localNowElapsedMs + clockOffset) - state.updatedAtMs).coerceAtLeast(0L)
        } else {
            (localNowElapsedMs - state.localReceivedElapsedMs).coerceAtLeast(0L)
        }
        return clampDuration(state.positionMs + elapsedSinceUpdate, state.durationMs)
    }

    fun shouldSeekForDrift(currentPositionMs: Long, targetPositionMs: Long): Boolean {
        return kotlin.math.abs(currentPositionMs - targetPositionMs) > DRIFT_SEEK_THRESHOLD_MS
    }

    private fun clampDuration(posMs: Long, durationMs: Long): Long {
        val safePos = posMs.coerceAtLeast(0L)
        return if (durationMs > 0L) safePos.coerceAtMost(durationMs) else safePos
    }

    fun parseSongLibraryJson(obj: JSONObject): SongLibraryResult {
        val songsArr = obj.optJSONArray("songs") ?: JSONArray()
        val songs = buildList {
            for (i in 0 until songsArr.length()) {
                val item = songsArr.optJSONObject(i) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() && it != "null" } ?: continue
                add(
                    UserSong(
                        id = id,
                        title = item.optString("title", "Untitled Song").ifBlank { "Untitled Song" },
                        ext = item.optString("ext", "mp3").ifBlank { "mp3" },
                        sizeBytes = item.optLong("size_bytes", item.optLong("size", 0L)).coerceAtLeast(0L),
                        durationMs = item.optLong("duration_ms", 0L).coerceAtLeast(0L),
                        createdAt = item.optString("created_at").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        }
        val limObj = obj.optJSONObject("limits") ?: obj
        val dailyMaxRaw = when {
            limObj.has("daily_max") && !limObj.isNull("daily_max") -> limObj.optInt("daily_max", -1).takeIf { it >= 0 }
            obj.has("daily_max") && !obj.isNull("daily_max") -> obj.optInt("daily_max", -1).takeIf { it >= 0 }
            else -> null
        }
        val limits = SongLibraryLimits(
            maxSongs = limObj.optInt("max_songs", limObj.optInt("library_max", 5)).coerceAtLeast(1),
            dailyMax = dailyMaxRaw,
            uploadedToday = limObj.optInt("uploaded_today", limObj.optInt("daily_used", 0)).coerceAtLeast(0),
            maxFileMb = limObj.optInt("max_file_mb", 15).coerceAtLeast(1),
            maxDurationMs = limObj.optLong("max_duration_ms", 600_000L).coerceAtLeast(1_000L)
        )
        return SongLibraryResult(songs = songs, limits = limits)
    }

    fun parseRoomSongState(obj: JSONObject, localReceivedElapsedMs: Long): RoomSongState? {
        val roomId = obj.optString("room_id")
            .ifBlank { obj.optString("roomId") }
            .takeIf { it.isNotBlank() && it != "null" }
            ?: return null
        val queueArr = obj.optJSONArray("queue") ?: JSONArray()
        val queue = buildList {
            for (i in 0 until queueArr.length()) {
                val q = queueArr.optJSONObject(i) ?: continue
                val id = q.optString("id").takeIf { it.isNotBlank() && it != "null" } ?: continue
                add(
                    SongQueueItem(
                        id = id,
                        title = q.optString("title", "Song").ifBlank { "Song" },
                        durationMs = q.optLong("duration_ms", q.optLong("durationMs", 0L)).coerceAtLeast(0L),
                        addedBy = q.optString("added_by").ifBlank { q.optString("addedBy") }.ifBlank { "Host" }
                    )
                )
            }
        }
        return RoomSongState(
            roomId = roomId,
            trackId = obj.optString("track_id").ifBlank { obj.optString("trackId") }.takeIf { it.isNotBlank() && it != "null" },
            songUrl = obj.optString("song_url").ifBlank { obj.optString("songUrl") }.takeIf { it.isNotBlank() && it != "null" },
            title = obj.optString("title").takeUnless { it == "null" }.orEmpty(),
            durationMs = obj.optLong("duration_ms", obj.optLong("durationMs", 0L)).coerceAtLeast(0L),
            status = obj.optString("status", "stopped").ifBlank { "stopped" },
            positionMs = obj.optLong("position_ms", obj.optLong("positionMs", 0L)).coerceAtLeast(0L),
            updatedAtMs = obj.optLong("updated_at_ms", obj.optLong("updatedAtMs", 0L)).coerceAtLeast(0L),
            serverNowMs = obj.optLong("server_now_ms", obj.optLong("serverNowMs", 0L)).coerceAtLeast(0L),
            startedBy = obj.optString("started_by").ifBlank { obj.optString("startedBy") }.takeUnless { it == "null" }.orEmpty(),
            queue = queue,
            reason = obj.optString("reason").takeIf { it.isNotBlank() && it != "null" },
            localReceivedElapsedMs = localReceivedElapsedMs
        )
    }

    /**
     * Checks whether a JWT payload carries `staff: true` without verifying signature
     * (signature is enforced strictly by the server; this only controls UI buttons).
     */
    fun parseJwtStaffClaim(jwt: String?): Boolean {
        if (jwt.isNullOrBlank()) return false
        val parts = jwt.split('.')
        if (parts.size < 2) return false
        return try {
            val padded = parts[1].replace('-', '+').replace('_', '/').let {
                val rem = it.length % 4
                if (rem == 0) it else it + "=".repeat(4 - rem)
            }
            val decoded = String(java.util.Base64.getDecoder().decode(padded), Charsets.UTF_8)
            val obj = JSONObject(decoded)
            obj.optBoolean("staff", false)
        } catch (_: Throwable) {
            false
        }
    }
}
