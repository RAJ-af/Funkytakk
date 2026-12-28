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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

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
 * Pure IST (Asia/Kolkata) calendar-day guard matching the backend's claim_daily_checkin() day boundary.
 */
object DailyStreakGuard {
    private val istTimeZone: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")

    fun currentIstDateString(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance(istTimeZone).apply {
            timeInMillis = nowMillis
        }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
    }

    fun shouldCheckServerToday(lastCheckedIstDay: String?, todayIstDay: String): Boolean {
        return lastCheckedIstDay != todayIstDay
    }

    fun shouldShowStreakCelebration(
        result: DailyCheckinResult,
        lastShownIstDay: String?,
        todayIstDay: String
    ): Boolean {
        return result.ok &&
            result.claimed &&
            result.status.streakDays > 0 &&
            lastShownIstDay != todayIstDay
    }
}

/**
 * Coordinates server-backed XP, Levels, and Daily Check-In streaks.
 * Never awards or computes XP/levels locally.
 */
object GamificationRepository {
    private const val TAG = "GamificationRepo"
    private const val PREFS_NAME = "gamification_daily_checkin_prefs"
    private const val KEY_CHECKED_PREFIX = "checked_ist_day_"
    private const val KEY_SHOWN_PREFIX = "shown_ist_day_"

    private val _myStatus = MutableStateFlow<GamificationStatus?>(null)
    val myStatus: StateFlow<GamificationStatus?> = _myStatus.asStateFlow()

    private val _activeStreakToast = MutableStateFlow<DailyCheckinResult?>(null)
    val activeStreakToast: StateFlow<DailyCheckinResult?> = _activeStreakToast.asStateFlow()

    private val _activeLevelUpEvent = MutableStateFlow<DailyCheckinResult?>(null)
    val activeLevelUpEvent: StateFlow<DailyCheckinResult?> = _activeLevelUpEvent.asStateFlow()

    private val checkinMutex = Mutex()
    private val inMemoryCheckedIstDayByUid = mutableMapOf<String, String>()
    private val inMemoryShownIstDayByUid = mutableMapOf<String, String>()

    fun dismissStreakToast() {
        _activeStreakToast.value = null
    }

    fun dismissLevelUpEvent() {
        _activeLevelUpEvent.value = null
    }

    fun triggerLevelUpCelebration(status: GamificationStatus, coinsReward: Int = 0) {
        _myStatus.value = status
        _activeLevelUpEvent.value = DailyCheckinResult(
            ok = true,
            claimed = false,
            xpGained = 0,
            streakBonus = false,
            leveledUp = true,
            coinsReward = coinsReward.coerceAtLeast(0),
            status = status
        )
    }

    fun resetForLogout() {
        inMemoryCheckedIstDayByUid.clear()
        inMemoryShownIstDayByUid.clear()
        _myStatus.value = null
        _activeStreakToast.value = null
        _activeLevelUpEvent.value = null
        AchievementsChestReferralRepository.resetForLogout()
        MissionsAndPassRepository.resetForLogout()
    }

    /**
     * Checks server claim_daily_checkin() at most once per IST day per signed-in user.
     * Transient offline/auth failures do NOT lock out retries on resume or network recovery,
     * while successful claims persist today's IST date lock so the streak screen never shows twice in one day.
     */
    suspend fun claimDailyCheckinOncePerStart(
        context: Context,
        userId: String,
        skipRedundantStatusFetch: Boolean = false
    ) {
        val cleanUid = userId.trim()
        if (cleanUid.isBlank() || cleanUid == "guest") return

        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val todayIst = DailyStreakGuard.currentIstDateString()

        var verifiedResult: DailyCheckinResult? = null
        var shouldHydrateStatusOnly = false

        checkinMutex.withLock {
            val checkedKey = "$KEY_CHECKED_PREFIX$cleanUid"
            val shownKey = "$KEY_SHOWN_PREFIX$cleanUid"
            val lastCheckedDay = inMemoryCheckedIstDayByUid[cleanUid] ?: prefs.getString(checkedKey, null)

            if (!DailyStreakGuard.shouldCheckServerToday(lastCheckedDay, todayIst)) {
                if (_myStatus.value == null) {
                    shouldHydrateStatusOnly = true
                }
                return@withLock
            }

            try {
                val result = withContext(Dispatchers.IO) {
                    SupabaseSessionManager.ensureActiveSession(appCtx)
                    val token = SupabaseSessionManager.getBearerToken(appCtx)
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
                }

                if (result == null || !result.ok) {
                    return@withLock
                }

                // Server responded cleanly for today's IST day — lock today's check
                inMemoryCheckedIstDayByUid[cleanUid] = todayIst
                val editor = prefs.edit().putString(checkedKey, todayIst)

                val lastShownDay = inMemoryShownIstDayByUid[cleanUid] ?: prefs.getString(shownKey, null)
                if (DailyStreakGuard.shouldShowStreakCelebration(result, lastShownDay, todayIst)) {
                    // Persist shown lock immediately BEFORE exposing UI state so force-close/re-open never double-shows
                    inMemoryShownIstDayByUid[cleanUid] = todayIst
                    editor.putString(shownKey, todayIst).commit()
                    _activeStreakToast.value = result
                } else {
                    if (!result.claimed || result.status.claimedToday) {
                        inMemoryShownIstDayByUid[cleanUid] = todayIst
                        editor.putString(shownKey, todayIst)
                    }
                    editor.apply()
                }
                verifiedResult = result
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.d(TAG, "claim_daily_checkin ignored error: ${t.javaClass.simpleName}")
                return@withLock
            }
        }

        if (shouldHydrateStatusOnly) {
            if (!skipRedundantStatusFetch) {
                refreshMyGamification(appCtx)
            }
            return
        }

        val result = verifiedResult ?: return
        _myStatus.value = result.status
        LevelRepository.updateOwnLevel(cleanUid, result.status)

        if (result.leveledUp) {
            _activeLevelUpEvent.value = result
            if (result.coinsReward > 0) {
                try {
                    CosmeticsManager.getOrCreateWallet(appCtx)
                    com.example.gifting.GiftManager.refreshWallet(appCtx)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {}
            }
        }

        // Refresh newly unlocked achievements, chest/referral, and daily missions/pass after check-in
        AchievementsChestReferralRepository.checkAchievements(appCtx)
        AchievementsChestReferralRepository.refreshMyChests(appCtx)
        AchievementsChestReferralRepository.refreshMyReferral(appCtx)
        MissionsAndPassRepository.refreshMissionsAndPass(appCtx)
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
                LevelRepository.updateOwnLevel(SupabaseSessionManager.getUserId(context), status)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(TAG, "get_my_gamification ignored error: ${t.javaClass.simpleName}")
        }
    }

    fun applyBootstrapJson(rawJson: String?, ownUid: String?): Boolean {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        if (trimmed == "null") return true
        val parsed = GamificationJsonParser.parseStatus(trimmed) ?: return false
        _myStatus.value = parsed
        LevelRepository.updateOwnLevel(ownUid, parsed)
        return true
    }
}
