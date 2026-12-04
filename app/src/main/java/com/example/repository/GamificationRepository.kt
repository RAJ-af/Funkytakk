package com.example.repository

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.BuildConfig
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.store.CosmeticsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Immutable
data class GamificationNextLevel(
    val level: Int,
    val title: String,
    val minXp: Int
)

@Immutable
data class GamificationStatus(
    val xp: Int = 0,
    val level: Int = 1,
    val title: String = "Newbie",
    val glowColorHex: String? = null,
    val nextLevel: GamificationNextLevel? = null,
    val xpIntoLevel: Int = 0,
    val xpForNext: Int? = null,
    val streakDays: Int = 0,
    val bestStreak: Int = 0,
    val claimedToday: Boolean = false
)

@Immutable
data class DailyCheckinResult(
    val ok: Boolean,
    val claimed: Boolean,
    val xpGained: Int,
    val streakBonus: Boolean,
    val leveledUp: Boolean,
    val coinsReward: Int,
    val status: GamificationStatus
)

object GamificationJsonParser {
    private fun JSONObject.optNullableString(key: String): String? {
        if (isNull(key)) return null
        val raw = optString(key, "").trim()
        return if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) null else raw
    }

    private fun JSONObject.optNullableInt(key: String): Int? {
        if (isNull(key)) return null
        return optInt(key)
    }

    fun parseStatus(jsonStr: String): GamificationStatus? {
        return runCatching {
            val obj = JSONObject(jsonStr)
            parseStatusObject(obj)
        }.getOrNull()
    }

    fun parseStatusObject(obj: JSONObject): GamificationStatus {
        val nextObj = if (obj.isNull("next_level")) null else obj.optJSONObject("next_level")
        val nextLevel = nextObj?.let {
            GamificationNextLevel(
                level = it.optInt("level", 1),
                title = it.optString("title", "").ifBlank { "Level ${it.optInt("level", 1)}" },
                minXp = it.optInt("min_xp", 0)
            )
        }
        return GamificationStatus(
            xp = obj.optInt("xp", 0).coerceAtLeast(0),
            level = obj.optInt("level", 1).coerceAtLeast(1),
            title = obj.optNullableString("title") ?: "Newbie",
            glowColorHex = obj.optNullableString("glow_color"),
            nextLevel = nextLevel,
            xpIntoLevel = obj.optInt("xp_into_level", 0).coerceAtLeast(0),
            xpForNext = obj.optNullableInt("xp_for_next"),
            streakDays = obj.optInt("streak_days", 0).coerceAtLeast(0),
            bestStreak = obj.optInt("best_streak", 0).coerceAtLeast(0),
            claimedToday = obj.optBoolean("claimed_today", false)
        )
    }

    fun parseDailyCheckin(jsonStr: String): DailyCheckinResult? {
        return runCatching {
            val obj = JSONObject(jsonStr)
            val status = parseStatusObject(obj)
            DailyCheckinResult(
                ok = obj.optBoolean("ok", true),
                claimed = obj.optBoolean("claimed", false),
                xpGained = obj.optInt("xp_gained", 0).coerceAtLeast(0),
                streakBonus = obj.optBoolean("streak_bonus", false),
                leveledUp = obj.optBoolean("leveled_up", false),
                coinsReward = obj.optInt("coins_reward", 0).coerceAtLeast(0),
                status = status
            )
        }.getOrNull()
    }

    fun computeProgressFraction(status: GamificationStatus): Float {
        if (status.nextLevel == null || status.xpForNext == null) return 1f
        if (status.xpForNext <= 0) return 1f
        return (status.xpIntoLevel.toFloat() / status.xpForNext.toFloat()).coerceIn(0f, 1f)
    }

    fun parseServerGlowColor(hex: String?): Color? {
        val clean = hex?.trim()?.removePrefix("#")?.takeIf { it.isNotEmpty() } ?: return null
        return when (clean.length) {
            6 -> clean.toLongOrNull(16)?.let { Color((0xFF000000L or it).toInt()) }
            8 -> clean.toLongOrNull(16)?.let { Color(it.toInt()) }
            else -> null
        }
    }
}

/**
 * Coordinates server-backed XP, Levels, and Daily Check-In streaks.
 * Never awards or computes XP/levels locally.
 */
object GamificationRepository {
    private const val TAG = "GamificationRepo"

    private val _myStatus = MutableStateFlow<GamificationStatus?>(null)
    val myStatus: StateFlow<GamificationStatus?> = _myStatus.asStateFlow()

    private val _activeStreakToast = MutableStateFlow<DailyCheckinResult?>(null)
    val activeStreakToast: StateFlow<DailyCheckinResult?> = _activeStreakToast.asStateFlow()

    private val _activeLevelUpEvent = MutableStateFlow<DailyCheckinResult?>(null)
    val activeLevelUpEvent: StateFlow<DailyCheckinResult?> = _activeLevelUpEvent.asStateFlow()

    private val checkinLock = Any()
    @Volatile
    private var attemptedCheckinUid: String? = null

    fun dismissStreakToast() {
        _activeStreakToast.value = null
    }

    fun dismissLevelUpEvent() {
        _activeLevelUpEvent.value = null
    }

    fun resetForLogout() {
        synchronized(checkinLock) {
            attemptedCheckinUid = null
        }
        _myStatus.value = null
        _activeStreakToast.value = null
        _activeLevelUpEvent.value = null
    }

    /**
     * Calls claim_daily_checkin() once per app start for the signed-in user.
     * Fails silently and never blocks UI.
     */
    suspend fun claimDailyCheckinOncePerStart(context: Context, userId: String) {
        val cleanUid = userId.trim()
        if (cleanUid.isBlank() || cleanUid == "guest") return

        val shouldRun = synchronized(checkinLock) {
            if (attemptedCheckinUid == cleanUid) {
                false
            } else {
                attemptedCheckinUid = cleanUid
                true
            }
        }
        if (!shouldRun) return

        try {
            val result = withContext(Dispatchers.IO) {
                val token = SupabaseSessionManager.getBearerToken(context)
                if (token.isBlank() || token == "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                    return@withContext null
                }
                val resp = SupabaseClient.api.claimDailyCheckinRpc(auth = token)
                if (!resp.isSuccessful) {
                    Log.d(TAG, "claim_daily_checkin HTTP ${resp.code()}")
                    return@withContext null
                }
                val raw = resp.body()?.string().orEmpty()
                if (raw.isBlank()) return@withContext null
                GamificationJsonParser.parseDailyCheckin(raw)
            } ?: return

            _myStatus.value = result.status

            if (result.claimed) {
                _activeStreakToast.value = result
            }
            if (result.leveledUp) {
                _activeLevelUpEvent.value = result
                if (result.coinsReward > 0) {
                    try {
                        CosmeticsManager.getOrCreateWallet(context.applicationContext)
                        com.example.gifting.GiftManager.refreshWallet(context.applicationContext)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {}
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(TAG, "claim_daily_checkin ignored error: ${t.javaClass.simpleName}")
        }
    }

    /**
     * Fetches current server gamification status for the signed-in user.
     * Safe to call on profile open; never blocks UI or throws.
     */
    suspend fun refreshMyGamification(context: Context) {
        try {
            val status = withContext(Dispatchers.IO) {
                val token = SupabaseSessionManager.getBearerToken(context)
                if (token.isBlank() || token == "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                    return@withContext null
                }
                val resp = SupabaseClient.api.getMyGamificationRpc(auth = token)
                if (!resp.isSuccessful) {
                    Log.d(TAG, "get_my_gamification HTTP ${resp.code()}")
                    return@withContext null
                }
                val raw = resp.body()?.string().orEmpty()
                if (raw.isBlank()) return@withContext null
                GamificationJsonParser.parseStatus(raw)
            }
            if (status != null) {
                _myStatus.value = status
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(TAG, "get_my_gamification ignored error: ${t.javaClass.simpleName}")
        }
    }
}
