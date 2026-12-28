package com.example.repository

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import com.example.BuildConfig
import com.example.GetUserLevelsRequest
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class UserLevelInfo(
    val level: Int = 1,
    val title: String = "Newbie",
    val glowColorHex: String? = null,
    val fetchedAtMs: Long = 0L
)

/**
 * Pure cache & batch planning utilities (kept testable without Android Context or network).
 */
object LevelCacheHelper {
    const val CACHE_TTL_MS = 10L * 60L * 1000L // 10 minutes
    const val MAX_BATCH_SIZE = 100

    private val UUID_REGEX = Regex(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
    )

    fun isValidUuid(id: String?): Boolean {
        val clean = id?.trim() ?: return false
        if (clean.isEmpty() || clean.equals("guest", ignoreCase = true)) return false
        return UUID_REGEX.matches(clean)
    }

    fun isFresh(entry: UserLevelInfo?, nowMs: Long, ttlMs: Long = CACHE_TTL_MS): Boolean {
        if (entry == null) return false
        return (nowMs - entry.fetchedAtMs) in 0L until ttlMs
    }

    fun filterUncachedIds(
        requestedIds: Collection<String>,
        cache: Map<String, UserLevelInfo>,
        inFlightIds: Set<String>,
        nowMs: Long,
        ttlMs: Long = CACHE_TTL_MS
    ): List<String> {
        val result = ArrayList<String>(requestedIds.size)
        val seen = HashSet<String>()
        for (raw in requestedIds) {
            val clean = raw.trim()
            if (!isValidUuid(clean)) continue
            if (!seen.add(clean)) continue
            if (inFlightIds.contains(clean)) continue
            if (isFresh(cache[clean], nowMs, ttlMs)) continue
            result.add(clean)
        }
        return result
    }

    fun chunkBatchIds(ids: List<String>, maxBatchSize: Int = MAX_BATCH_SIZE): List<List<String>> {
        if (ids.isEmpty()) return emptyList()
        return ids.chunked(maxBatchSize.coerceAtLeast(1))
    }

    fun parseBatchResponse(
        jsonStr: String,
        requestedIds: List<String>,
        nowMs: Long
    ): Map<String, UserLevelInfo> {
        val parsed = LinkedHashMap<String, UserLevelInfo>()
        val root = runCatching { JSONObject(jsonStr) }.getOrNull() ?: return parsed
        val dataObj = if (root.has("levels") && root.optJSONObject("levels") != null) {
            root.optJSONObject("levels") ?: root
        } else {
            root
        }

        val keys = dataObj.keys()
        while (keys.hasNext()) {
            val uid = keys.next()
            val entryObj = dataObj.optJSONObject(uid) ?: continue
            val level = entryObj.optInt("level", 1).coerceAtLeast(1)
            val title = if (entryObj.isNull("title")) {
                "Newbie"
            } else {
                entryObj.optString("title", "").trim().ifBlank { "Newbie" }
            }
            val glow = if (entryObj.isNull("glow_color")) {
                null
            } else {
                entryObj.optString("glow_color", "").trim().takeIf {
                    it.isNotEmpty() && !it.equals("null", ignoreCase = true)
                }
            }
            parsed[uid] = UserLevelInfo(
                level = level,
                title = title,
                glowColorHex = glow,
                fetchedAtMs = nowMs
            )
        }

        // Cache missing requested IDs as Lv 1 baseline for TTL window so we don't re-poll
        for (reqId in requestedIds) {
            if (!parsed.containsKey(reqId)) {
                parsed[reqId] = UserLevelInfo(
                    level = 1,
                    title = "Newbie",
                    glowColorHex = null,
                    fetchedAtMs = nowMs
                )
            }
        }
        return parsed
    }
}

/**
 * Coalesces visible user IDs across screens into <=100-ID batches for get_user_levels(),
 * caches answers in memory for 10 minutes, and fails silently so UI never blocks.
 */
object LevelRepository {
    private const val TAG = "LevelRepository"
    private const val COALESCE_WINDOW_MS = 35L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueMutex = Mutex()
    private val cache = ConcurrentHashMap<String, UserLevelInfo>()
    private val pendingIds = LinkedHashSet<String>()
    private val inFlightIds = HashSet<String>()

    private val _levelsByUserId = MutableStateFlow<Map<String, UserLevelInfo>>(emptyMap())
    val levelsByUserId: StateFlow<Map<String, UserLevelInfo>> = _levelsByUserId.asStateFlow()

    @Volatile
    private var flushJob: Job? = null

    fun isValidUuid(id: String?): Boolean = LevelCacheHelper.isValidUuid(id)

    fun getCachedLevel(userId: String?, nowMs: Long = System.currentTimeMillis()): UserLevelInfo? {
        val clean = userId?.trim()?.takeIf { LevelCacheHelper.isValidUuid(it) } ?: return null
        val entry = cache[clean] ?: return null
        return if (LevelCacheHelper.isFresh(entry, nowMs)) entry else null
    }

    fun updateOwnLevel(userId: String?, status: GamificationStatus?) {
        if (status == null) return
        val clean = userId?.trim()?.takeIf { LevelCacheHelper.isValidUuid(it) } ?: return
        val info = UserLevelInfo(
            level = status.level.coerceAtLeast(1),
            title = status.title.ifBlank { "Newbie" },
            glowColorHex = status.glowColorHex,
            fetchedAtMs = System.currentTimeMillis()
        )
        cache[clean] = info
        _levelsByUserId.value = HashMap(cache)
    }

    fun applyBootstrapJson(rawJson: String?, ownUid: String?): Boolean {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        if (trimmed == "null" || trimmed == "[]") return true
        val reqIds = ownUid?.trim()?.takeIf { LevelCacheHelper.isValidUuid(it) }?.let { listOf(it) } ?: emptyList()
        val parsed = LevelCacheHelper.parseBatchResponse(
            jsonStr = trimmed,
            requestedIds = reqIds,
            nowMs = System.currentTimeMillis()
        )
        if (parsed.isNotEmpty()) {
            cache.putAll(parsed)
            _levelsByUserId.value = HashMap(cache)
        }
        return true
    }

    fun requestLevel(context: Context, userId: String?) {
        val clean = userId?.trim() ?: return
        if (!LevelCacheHelper.isValidUuid(clean)) return
        prefetchLevels(context, listOf(clean))
    }

    fun prefetchLevels(context: Context, userIds: Collection<String>) {
        if (userIds.isEmpty()) return
        val appContext = context.applicationContext
        scope.launch {
            val nowMs = System.currentTimeMillis()
            val shouldSchedule = queueMutex.withLock {
                val needed = LevelCacheHelper.filterUncachedIds(
                    requestedIds = userIds,
                    cache = cache,
                    inFlightIds = inFlightIds,
                    nowMs = nowMs
                )
                if (needed.isEmpty()) {
                    false
                } else {
                    pendingIds.addAll(needed)
                    flushJob == null || flushJob?.isActive != true
                }
            }
            if (shouldSchedule) {
                flushJob = scope.launch {
                    delay(COALESCE_WINDOW_MS)
                    flushPendingBatches(appContext)
                }
            }
        }
    }

    suspend fun clearCache() {
        queueMutex.withLock {
            pendingIds.clear()
            inFlightIds.clear()
        }
        cache.clear()
        _levelsByUserId.value = emptyMap()
    }

    private suspend fun flushPendingBatches(appContext: Context) {
        while (true) {
            val nowMs = System.currentTimeMillis()
            val batchToFetch: List<String> = queueMutex.withLock {
                val filtered = LevelCacheHelper.filterUncachedIds(
                    requestedIds = pendingIds,
                    cache = cache,
                    inFlightIds = inFlightIds,
                    nowMs = nowMs
                )
                pendingIds.clear()
                if (filtered.isEmpty()) {
                    emptyList()
                } else {
                    val firstChunk = filtered.take(LevelCacheHelper.MAX_BATCH_SIZE)
                    if (filtered.size > LevelCacheHelper.MAX_BATCH_SIZE) {
                        pendingIds.addAll(filtered.drop(LevelCacheHelper.MAX_BATCH_SIZE))
                    }
                    inFlightIds.addAll(firstChunk)
                    firstChunk
                }
            }
            if (batchToFetch.isEmpty()) break

            try {
                val token = SupabaseSessionManager.getBearerToken(appContext)
                if (token.isNotBlank() && token != "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                    val resp = SupabaseClient.api.getUserLevelsRpc(
                        auth = token,
                        body = GetUserLevelsRequest(p_user_ids = batchToFetch)
                    )
                    if (resp.isSuccessful) {
                        val raw = resp.body()?.string().orEmpty()
                        if (raw.isNotBlank()) {
                            val parsed = LevelCacheHelper.parseBatchResponse(
                                jsonStr = raw,
                                requestedIds = batchToFetch,
                                nowMs = System.currentTimeMillis()
                            )
                            if (parsed.isNotEmpty()) {
                                cache.putAll(parsed)
                                _levelsByUserId.value = HashMap(cache)
                            }
                        }
                    } else {
                        Log.d(TAG, "get_user_levels HTTP ${resp.code()}")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.d(TAG, "get_user_levels ignored error: ${t.javaClass.simpleName}")
            } finally {
                queueMutex.withLock {
                    inFlightIds.removeAll(batchToFetch.toSet())
                }
            }
        }
    }
}
