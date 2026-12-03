package com.example.leaderboard

import android.content.Context
import com.example.BuildConfig
import com.example.DiscoverableProfile
import com.example.GetLeaderboardRequest
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.UserProfile
import com.example.store.CosmeticsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

data class LeaderboardBoard(
    val id: Long,
    val title: String,
    val metric: String,
    val period: String
)

data class LeaderboardEntry(
    val rank: Int,
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String,
    val score: Long,
    val followers: Int,
    val coverUrl: String = "",
    val countryCode: String = "",
    val bio: String = "",
    val nativeLanguages: List<String> = emptyList(),
    val learningLanguages: List<String> = emptyList(),
    val hobbies: List<String> = emptyList(),
    val isVerified: Boolean = false,
    val isOnline: Boolean = false
)

sealed class LeaderboardBoardResult {
    data class Success(
        val board: LeaderboardBoard,
        val generatedAt: String,
        val rows: List<LeaderboardEntry>,
        val fetchedAtMs: Long
    ) : LeaderboardBoardResult()

    data object BoardNotFound : LeaderboardBoardResult()
}

object LeaderboardRepository {

    internal const val CACHE_TTL_MS = 60_000L

    private data class CachedBoardEntry(
        val result: LeaderboardBoardResult.Success,
        val cachedAtMs: Long
    )

    private val boardCache = ConcurrentHashMap<Long, CachedBoardEntry>()
    @Volatile
    private var boardsListCache: Pair<Long, List<LeaderboardBoard>>? = null

    fun clearCache() {
        boardCache.clear()
        boardsListCache = null
    }

    fun formatFollowersCount(followers: Int): String {
        val safeCount = followers.coerceAtLeast(0)
        return if (safeCount == 1) "1 follower" else "$safeCount followers"
    }

    suspend fun fetchBoards(
        context: Context,
        forceRefresh: Boolean = false
    ): Result<List<LeaderboardBoard>> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            boardsListCache?.let { (ts, cached) ->
                if (now - ts < CACHE_TTL_MS) {
                    return@withContext Result.success(cached)
                }
            }
        }

        try {
            SupabaseSessionManager.ensureActiveSession(context)
            var token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(IllegalStateException("Please sign in to view the leaderboard."))

            var resp = SupabaseClient.api.getLeaderboardBoardsRpc(auth = token)
            if (resp.code() == 401) {
                SupabaseSessionManager.forceRefreshSession(context)
                token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                    ?: return@withContext Result.failure(IllegalStateException("Session expired. Please sign in again."))
                resp = SupabaseClient.api.getLeaderboardBoardsRpc(auth = token)
            }

            if (!resp.isSuccessful) {
                return@withContext Result.failure(
                    IllegalStateException("Unable to load leaderboard tabs (${resp.code()}).")
                )
            }

            val raw = resp.body()?.string().orEmpty()
            val boards = parseBoardsJson(raw)
            boardsListCache = System.currentTimeMillis() to boards
            Result.success(boards)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchLeaderboard(
        context: Context,
        boardId: Long,
        limit: Int = 50,
        cachedProfiles: List<UserProfile> = emptyList(),
        forceRefresh: Boolean = false
    ): Result<LeaderboardBoardResult> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            val cached = boardCache[boardId]
            if (cached != null && now - cached.cachedAtMs < CACHE_TTL_MS) {
                return@withContext Result.success(cached.result)
            }
        }

        try {
            SupabaseSessionManager.ensureActiveSession(context)
            var token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(IllegalStateException("Please sign in to view the leaderboard."))

            val request = GetLeaderboardRequest(p_board_id = boardId, p_limit = limit)
            var resp = SupabaseClient.api.getLeaderboardRpc(auth = token, body = request)
            if (resp.code() == 401) {
                SupabaseSessionManager.forceRefreshSession(context)
                token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                    ?: return@withContext Result.failure(IllegalStateException("Session expired. Please sign in again."))
                resp = SupabaseClient.api.getLeaderboardRpc(auth = token, body = request)
            }

            if (!resp.isSuccessful) {
                return@withContext Result.failure(
                    IllegalStateException("Unable to load leaderboard (${resp.code()}).")
                )
            }

            val raw = resp.body()?.string().orEmpty()
            val parsed = parseLeaderboardJson(
                raw = raw,
                cachedProfiles = cachedProfiles,
                nowMs = System.currentTimeMillis()
            ) ?: return@withContext Result.failure(IllegalStateException("Unexpected leaderboard response."))

            if (parsed is LeaderboardBoardResult.BoardNotFound) {
                boardCache.remove(boardId)
                boardsListCache = null
                Result.success(parsed)
            } else if (parsed is LeaderboardBoardResult.Success) {
                val uids = parsed.rows.map { it.userId }.filter { it.isNotBlank() }.distinct()
                val enrichedRows = if (uids.isNotEmpty()) {
                    val profileLookup = fetchDiscoverableProfilesLookup(token = token, userIds = uids)
                    try {
                        CosmeticsManager.batchFetchUserCosmetics(context, uids)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                    parsed.rows.map { entry ->
                        val dp = profileLookup[entry.userId]
                        if (dp == null) {
                            entry
                        } else {
                            entry.copy(
                                coverUrl = entry.coverUrl.ifBlank { dp.cover_url.orEmpty() },
                                countryCode = entry.countryCode.ifBlank { dp.country_code.orEmpty() },
                                bio = entry.bio.ifBlank { dp.bio.orEmpty() },
                                nativeLanguages = if (entry.nativeLanguages.isEmpty()) dp.native_languages.orEmpty() else entry.nativeLanguages,
                                learningLanguages = if (entry.learningLanguages.isEmpty()) dp.learning_languages.orEmpty() else entry.learningLanguages,
                                hobbies = if (entry.hobbies.isEmpty()) dp.hobbies.orEmpty() else entry.hobbies,
                                isVerified = entry.isVerified || (dp.is_verified == true),
                                isOnline = entry.isOnline || (dp.is_online == true)
                            )
                        }
                    }
                } else {
                    parsed.rows
                }
                val enrichedResult = parsed.copy(rows = enrichedRows)
                boardCache[boardId] = CachedBoardEntry(enrichedResult, System.currentTimeMillis())
                Result.success(enrichedResult)
            } else {
                Result.success(parsed)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun fetchDiscoverableProfilesLookup(
        token: String,
        userIds: List<String>
    ): Map<String, DiscoverableProfile> {
        val out = mutableMapOf<String, DiscoverableProfile>()
        for (chunk in userIds.chunked(25)) {
            try {
                val resp = SupabaseClient.api.getDiscoverableProfiles(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = token,
                    options = mapOf("auth_user_id" to "in.(${chunk.joinToString(",")})")
                )
                if (resp.isSuccessful) {
                    resp.body().orEmpty().forEach { dp ->
                        if (dp.auth_user_id.isNotBlank()) {
                            out[dp.auth_user_id] = dp
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
        }
        return out
    }

    internal fun parseBoardsJson(raw: String): List<LeaderboardBoard> {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("[")) return emptyList()
        return try {
            val arr = JSONArray(trimmed)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", -1L)
                    val title = obj.optString("title", "").trim()
                    if (id > 0L && title.isNotEmpty()) {
                        add(
                            LeaderboardBoard(
                                id = id,
                                title = title,
                                metric = obj.optString("metric", "").trim(),
                                period = obj.optString("period", "").trim()
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseLeaderboardJson(
        raw: String,
        cachedProfiles: List<UserProfile> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): LeaderboardBoardResult? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return null
        return try {
            val obj = JSONObject(trimmed)
            val ok = obj.optBoolean("ok", false)
            if (!ok) {
                val err = obj.optString("error", "").trim()
                return if (err == "board_not_found") {
                    LeaderboardBoardResult.BoardNotFound
                } else {
                    null
                }
            }

            val boardObj = obj.optJSONObject("board")
            val board = LeaderboardBoard(
                id = boardObj?.optLong("id", 0L) ?: 0L,
                title = boardObj?.optString("title", "").orEmpty(),
                metric = boardObj?.optString("metric", "").orEmpty(),
                period = boardObj?.optString("period", "").orEmpty()
            )
            val generatedAt = obj.optString("generated_at", "")
            val profileMap = cachedProfiles.associateBy { it.uid }
            val rowsArr = obj.optJSONArray("rows") ?: JSONArray()

            val entries = buildList {
                for (i in 0 until rowsArr.length()) {
                    val row = rowsArr.optJSONObject(i) ?: continue
                    val rank = row.optInt("rank", i + 1)
                    val userId = row.optString("user_id", "").trim()
                    val username = row.optString("username", "").trim()
                    val profileName = row.optString("profile_name", "").trim()
                    val avatarUrl = row.optString("avatar_url", "").trim()
                    val score = row.optLong("score", 0L)
                    val followers = row.optInt("followers", 0).coerceAtLeast(0)
                    val cached = profileMap[userId]

                    val resolvedDisplayName = profileName
                        .ifBlank { cached?.displayName.orEmpty() }
                        .ifBlank { username }
                        .ifBlank { "User" }
                    val resolvedUsername = username.ifBlank { cached?.username.orEmpty() }

                    add(
                        LeaderboardEntry(
                            rank = rank,
                            userId = userId,
                            displayName = resolvedDisplayName,
                            username = resolvedUsername,
                            avatarUrl = avatarUrl.ifBlank { cached?.avatar.orEmpty() },
                            score = score,
                            followers = followers,
                            coverUrl = cached?.coverUrl.orEmpty(),
                            countryCode = cached?.countryCode.orEmpty(),
                            bio = cached?.bio.orEmpty(),
                            nativeLanguages = cached?.nativeLanguage
                                ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty(),
                            learningLanguages = cached?.learningLanguage
                                ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty(),
                            hobbies = cached?.hobbies.orEmpty(),
                            isVerified = row.optBoolean("is_verified", false),
                            isOnline = row.optBoolean("is_online", false)
                        )
                    )
                }
            }

            LeaderboardBoardResult.Success(
                board = board,
                generatedAt = generatedAt,
                rows = entries,
                fetchedAtMs = nowMs
            )
        } catch (_: Exception) {
            null
        }
    }
}
