package com.example.voice.cf

import android.content.Context
import com.example.BuildConfig
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class CfSfuSessionDescription(
    val type: String,
    val sdp: String
)

data class CfSfuSubscribeResult(
    val requiresImmediateRenegotiation: Boolean,
    val sessionDescription: CfSfuSessionDescription?,
    val mids: List<String>
)

data class CfSfuPublisherRow(
    val sessionId: String,
    val trackName: String?,
    val userId: String?,
    val mid: String?
)

sealed class CfSfuApiResult<out T> {
    data class Success<T>(val data: T) : CfSfuApiResult<T>()
    data class Failure(
        val code: Int,
        val message: String,
        val cause: Throwable? = null
    ) : CfSfuApiResult<Nothing>()
}

/**
 * Authenticated HTTP client for the `cf-sfu` Supabase Edge Function and
 * initial `room_sfu_sessions` REST snapshot.
 * Never logs JWTs, API keys, or SDP payloads.
 */
object CfSfuApiClient {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun edgeUrl(): String = "${SupabaseClient.baseUrl}functions/v1/cf-sfu"

    suspend fun newSession(
        context: Context,
        roomId: String
    ): CfSfuApiResult<String> {
        val body = JSONObject().apply {
            put("action", "new_session")
            put("room_id", roomId)
        }
        return when (val resp = postCfSfu(context, body)) {
            is CfSfuApiResult.Failure -> resp
            is CfSfuApiResult.Success -> {
                val sessionId = resp.data.optString("session_id").ifBlank {
                    resp.data.optString("sessionId")
                }.ifBlank {
                    resp.data.optJSONObject("data")?.optString("session_id").orEmpty()
                }.ifBlank {
                    resp.data.optJSONObject("data")?.optString("sessionId").orEmpty()
                }
                if (sessionId.isBlank()) {
                    CfSfuApiResult.Failure(-2, "new_session response missing session_id")
                } else {
                    CfSfuApiResult.Success(sessionId)
                }
            }
        }
    }

    suspend fun publish(
        context: Context,
        roomId: String,
        sessionId: String,
        description: CfSfuSessionDescription,
        mid: String
    ): CfSfuApiResult<CfSfuSessionDescription> {
        val body = JSONObject().apply {
            put("action", "publish")
            put("room_id", roomId)
            put("session_id", sessionId)
            put("mid", mid)
            put("sessionDescription", JSONObject().apply {
                put("type", description.type)
                put("sdp", description.sdp)
            })
        }
        return when (val resp = postCfSfu(context, body)) {
            is CfSfuApiResult.Failure -> resp
            is CfSfuApiResult.Success -> {
                val remote = parseSessionDescription(resp.data)
                if (remote == null) {
                    CfSfuApiResult.Failure(-2, "publish response missing sessionDescription")
                } else {
                    CfSfuApiResult.Success(remote)
                }
            }
        }
    }

    suspend fun subscribe(
        context: Context,
        roomId: String,
        sessionId: String,
        publisherSessionIds: List<String>
    ): CfSfuApiResult<CfSfuSubscribeResult> {
        val body = JSONObject().apply {
            put("action", "subscribe")
            put("room_id", roomId)
            put("session_id", sessionId)
            put("publisher_session_ids", JSONArray().apply {
                publisherSessionIds.forEach { put(it) }
            })
        }
        return when (val resp = postCfSfu(context, body)) {
            is CfSfuApiResult.Failure -> resp
            is CfSfuApiResult.Success -> {
                val json = resp.data
                val requiresReneg = json.optBoolean("requiresImmediateRenegotiation", false) ||
                    json.optJSONObject("data")?.optBoolean("requiresImmediateRenegotiation", false) == true
                val remoteDesc = parseSessionDescription(json)
                val mids = extractMids(json)
                CfSfuApiResult.Success(
                    CfSfuSubscribeResult(
                        requiresImmediateRenegotiation = requiresReneg,
                        sessionDescription = remoteDesc,
                        mids = mids
                    )
                )
            }
        }
    }

    suspend fun renegotiate(
        context: Context,
        roomId: String,
        sessionId: String,
        description: CfSfuSessionDescription
    ): CfSfuApiResult<JSONObject> {
        val body = JSONObject().apply {
            put("action", "renegotiate")
            put("room_id", roomId)
            put("session_id", sessionId)
            put("sessionDescription", JSONObject().apply {
                put("type", description.type)
                put("sdp", description.sdp)
            })
        }
        return postCfSfu(context, body)
    }

    suspend fun leave(
        context: Context,
        roomId: String,
        sessionId: String,
        mids: List<String>
    ): CfSfuApiResult<JSONObject> {
        val body = JSONObject().apply {
            put("action", "leave")
            put("room_id", roomId)
            put("session_id", sessionId)
            put("mids", JSONArray().apply {
                mids.forEach { put(it) }
            })
        }
        return postCfSfu(context, body)
    }

    /**
     * Initial REST snapshot of active publishers in `room_sfu_sessions` where `track_name` is not null.
     */
    suspend fun fetchActivePublishers(
        context: Context,
        roomId: String
    ): CfSfuApiResult<List<CfSfuPublisherRow>> = withContext(Dispatchers.IO) {
        val encodedRoomId = try {
            URLEncoder.encode(roomId, "UTF-8")
        } catch (_: Exception) {
            roomId
        }
        val url = "${SupabaseClient.baseUrl}rest/v1/room_sfu_sessions" +
            "?room_id=eq.$encodedRoomId&track_name=not.is.null&select=*"

        var attempt = 0
        while (attempt < 2) {
            val bearer = resolveBearer(context, forceRefresh = attempt > 0)
                ?: return@withContext CfSfuApiResult.Failure(401, "Not authenticated")
            val request = Request.Builder()
                .url(url)
                .get()
                .header("Authorization", bearer)
                .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                .header("Accept", "application/json")
                .build()
            try {
                httpClient.newCall(request).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (resp.code == 401 && attempt == 0) {
                        attempt++
                        continue
                    }
                    if (!resp.isSuccessful) {
                        return@withContext CfSfuApiResult.Failure(
                            resp.code,
                            extractSafeErrorMessage(raw, "REST room_sfu_sessions HTTP ${resp.code}")
                        )
                    }
                    val arr = JSONArray(raw.ifBlank { "[]" })
                    val rows = buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val row = parsePublisherRow(obj) ?: continue
                            if (!row.trackName.isNullOrBlank()) {
                                add(row)
                            }
                        }
                    }
                    return@withContext CfSfuApiResult.Success(rows)
                }
            } catch (e: Exception) {
                return@withContext CfSfuApiResult.Failure(
                    -1,
                    e.message ?: e.javaClass.simpleName,
                    e
                )
            }
        }
        CfSfuApiResult.Failure(401, "Authentication retry exhausted")
    }

    internal fun parsePublisherRow(obj: JSONObject): CfSfuPublisherRow? {
        val sid = obj.optString("session_id").ifBlank { obj.optString("sessionId") }.trim()
        if (sid.isBlank()) return null
        val trackName = obj.opt("track_name")
            ?.takeUnless { it == JSONObject.NULL }
            ?.toString()
            ?.takeIf { it.isNotBlank() && it != "null" }
            ?: obj.opt("trackName")
                ?.takeUnless { it == JSONObject.NULL }
                ?.toString()
                ?.takeIf { it.isNotBlank() && it != "null" }
        val userId = obj.opt("user_id")
            ?.takeUnless { it == JSONObject.NULL }
            ?.toString()
            ?.takeIf { it.isNotBlank() && it != "null" }
        val mid = obj.opt("mid")
            ?.takeUnless { it == JSONObject.NULL }
            ?.toString()
            ?.takeIf { it.isNotBlank() && it != "null" }
        return CfSfuPublisherRow(
            sessionId = sid,
            trackName = trackName,
            userId = userId,
            mid = mid
        )
    }

    private suspend fun postCfSfu(
        context: Context,
        payload: JSONObject
    ): CfSfuApiResult<JSONObject> = withContext(Dispatchers.IO) {
        val url = edgeUrl()
        val bodyStr = payload.toString()
        val actionName = payload.optString("action", "unknown")

        var attempt = 0
        while (attempt < 2) {
            val bearer = resolveBearer(context, forceRefresh = attempt > 0)
                ?: return@withContext CfSfuApiResult.Failure(401, "$actionName: not authenticated")

            val req = Request.Builder()
                .url(url)
                .post(bodyStr.toRequestBody(jsonMediaType))
                .header("Authorization", bearer)
                .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                .header("Content-Type", "application/json; charset=utf-8")
                .build()

            try {
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (resp.code == 401 && attempt == 0) {
                        attempt++
                        continue
                    }
                    if (!resp.isSuccessful) {
                        return@withContext CfSfuApiResult.Failure(
                            resp.code,
                            extractSafeErrorMessage(raw, "$actionName HTTP ${resp.code}")
                        )
                    }
                    val json = try {
                        if (raw.isBlank()) JSONObject() else JSONObject(raw)
                    } catch (_: Exception) {
                        return@withContext CfSfuApiResult.Failure(
                            -2,
                            "$actionName returned invalid JSON"
                        )
                    }
                    return@withContext CfSfuApiResult.Success(json)
                }
            } catch (e: Exception) {
                return@withContext CfSfuApiResult.Failure(
                    -1,
                    "$actionName error: ${e.message ?: e.javaClass.simpleName}",
                    e
                )
            }
        }
        CfSfuApiResult.Failure(401, "$actionName: auth retry exhausted")
    }

    private suspend fun resolveBearer(context: Context, forceRefresh: Boolean): String? {
        return try {
            if (forceRefresh) {
                SupabaseSessionManager.forceRefreshSession(context)
            } else {
                SupabaseSessionManager.ensureActiveSession(context)
            }
            SupabaseSessionManager.getAuthenticatedBearerToken(context)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseSessionDescription(root: JSONObject): CfSfuSessionDescription? {
        val obj = root.optJSONObject("sessionDescription")
            ?: root.optJSONObject("session_description")
            ?: root.optJSONObject("data")?.optJSONObject("sessionDescription")
            ?: root.optJSONObject("data")?.optJSONObject("session_description")
            ?: return null
        val type = obj.optString("type").trim()
        val sdp = obj.optString("sdp")
        if (type.isBlank() || sdp.isBlank()) return null
        return CfSfuSessionDescription(type = type, sdp = sdp)
    }

    private fun extractMids(root: JSONObject): List<String> {
        val out = LinkedHashSet<String>()
        fun collectFromTracks(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val mid = item.optString("mid").trim()
                if (mid.isNotBlank()) out.add(mid)
            }
        }
        fun collectFromMids(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val mid = arr.optString(i).trim()
                if (mid.isNotBlank()) out.add(mid)
            }
        }
        collectFromTracks(root.optJSONArray("tracks"))
        collectFromTracks(root.optJSONObject("data")?.optJSONArray("tracks"))
        collectFromMids(root.optJSONArray("mids"))
        collectFromMids(root.optJSONObject("data")?.optJSONArray("mids"))
        val singleMid = root.optString("mid").trim()
        if (singleMid.isNotBlank()) out.add(singleMid)
        return out.toList()
    }

    private fun extractSafeErrorMessage(rawBody: String, fallback: String): String {
        if (rawBody.isBlank()) return fallback
        return try {
            val json = JSONObject(rawBody)
            val msg = json.optString("error")
                .ifBlank { json.optString("message") }
                .ifBlank { json.optString("errorDescription") }
                .ifBlank { fallback }
            // Keep short and strip anything resembling a bearer token just in case
            msg.replace(Regex("Bearer\\s+\\S+", RegexOption.IGNORE_CASE), "Bearer [redacted]")
                .take(160)
        } catch (_: Exception) {
            fallback
        }
    }
}
