package com.example.repository

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import com.example.BuildConfig
import com.example.ClaimMissionRequest
import com.example.ClaimPassTierRequest
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.store.CosmeticsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class MissionSeasonSummary(
    val id: Long,
    val title: String,
    val language: String
)

@Immutable
data class DailyMissionItem(
    val code: String,
    val title: String,
    val target: Int,
    val progress: Int,
    val done: Boolean,
    val claimed: Boolean,
    val xp: Int,
    val passXp: Int
) {
    val progressFraction: Float
        get() = (progress.toFloat() / target.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
}

@Immutable
data class DailyMissionsState(
    val day: String,
    val season: MissionSeasonSummary?,
    val missions: List<DailyMissionItem>
) {
    val completedCount: Int
        get() = missions.count { it.done || it.claimed }

    val claimableCount: Int
        get() = missions.count { it.done && !it.claimed }
}

@Immutable
data class ClaimMissionOutcome(
    val ok: Boolean,
    val errorCode: String? = null,
    val xp: Int = 0,
    val passXp: Int = 0,
    val leveledUp: Boolean = false
)

@Immutable
data class LanguagePassSeason(
    val id: Long,
    val code: String,
    val title: String,
    val language: String,
    val startsAt: String? = null,
    val endsAt: String? = null,
    val secondsLeft: Long = 0L
)

enum class PassTierStatus {
    CLAIMED,
    CLAIMABLE,
    LOCKED;

    companion object {
        fun fromRaw(raw: String?): PassTierStatus {
            return when (raw?.trim()?.lowercase()) {
                "claimed" -> CLAIMED
                "claimable" -> CLAIMABLE
                else -> LOCKED
            }
        }
    }
}

@Immutable
data class LanguagePassTier(
    val tier: Int,
    val rewardType: String,
    val rewardValue: Int,
    val rewardLabel: String,
    val status: PassTierStatus
)

@Immutable
data class LanguagePassState(
    val active: Boolean = false,
    val live: Boolean = false,
    val season: LanguagePassSeason? = null,
    val passXp: Int = 0,
    val tier: Int = 0,
    val tierXp: Int = 100,
    val maxTier: Int = 20,
    val xpIntoTier: Int = 0,
    val tiers: List<LanguagePassTier> = emptyList()
) {
    val tierProgressFraction: Float
        get() = if (tierXp <= 0) 0f else (xpIntoTier.toFloat() / tierXp.toFloat()).coerceIn(0f, 1f)

    val claimableCount: Int
        get() = tiers.count { it.status == PassTierStatus.CLAIMABLE }
}

@Immutable
data class PassTierReward(
    val type: String,
    val value: Int,
    val label: String
)

@Immutable
data class ClaimPassTierOutcome(
    val ok: Boolean,
    val errorCode: String? = null,
    val tier: Int = 0,
    val reward: PassTierReward? = null,
    val leveledUp: Boolean = false
)

object MissionsAndPassParser {
    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val raw = optString(key, "").trim()
        return if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) null else raw
    }

    fun parseDailyMissions(jsonStr: String): DailyMissionsState? {
        return runCatching {
            val obj = JSONObject(jsonStr)
            if (!obj.optBoolean("ok", true)) return null
            val day = obj.optString("day", "").trim()
            val seasonObj = if (obj.isNull("season")) null else obj.optJSONObject("season")
            val season = seasonObj?.let { s ->
                val title = s.optString("title", "").trim()
                val language = s.optString("language", "").trim()
                if (title.isBlank() && language.isBlank()) null
                else MissionSeasonSummary(
                    id = s.optLong("id", 0L),
                    title = title.ifBlank { language },
                    language = language.ifBlank { title }
                )
            }
            val arr = obj.optJSONArray("missions") ?: JSONArray()
            val missions = buildList {
                for (i in 0 until arr.length()) {
                    val m = arr.optJSONObject(i) ?: continue
                    val code = m.optString("code", "").trim()
                    val title = m.optString("title", "").trim()
                    if (code.isBlank() && title.isBlank()) continue
                    val target = m.optInt("target", 1).coerceAtLeast(1)
                    val progress = m.optInt("progress", 0).coerceIn(0, target)
                    add(
                        DailyMissionItem(
                            code = code,
                            title = title.ifBlank { code },
                            target = target,
                            progress = progress,
                            done = m.optBoolean("done", false),
                            claimed = m.optBoolean("claimed", false),
                            xp = m.optInt("xp", 0).coerceAtLeast(0),
                            passXp = m.optInt("pass_xp", 0).coerceAtLeast(0)
                        )
                    )
                }
            }
            DailyMissionsState(
                day = day,
                season = season,
                missions = missions
            )
        }.getOrNull()
    }

    fun parseClaimMission(jsonStr: String): ClaimMissionOutcome? {
        return runCatching {
            val obj = JSONObject(jsonStr)
            val ok = obj.optBoolean("ok", false)
            if (!ok) {
                return ClaimMissionOutcome(
                    ok = false,
                    errorCode = obj.optNullableString("error") ?: "unknown"
                )
            }
            ClaimMissionOutcome(
                ok = true,
                xp = obj.optInt("xp", 0).coerceAtLeast(0),
                passXp = obj.optInt("pass_xp", 0).coerceAtLeast(0),
                leveledUp = obj.optBoolean("leveled_up", false)
            )
        }.getOrNull()
    }

    fun parseLanguagePass(jsonStr: String): LanguagePassState? {
        return runCatching {
            val obj = JSONObject(jsonStr)
            if (!obj.optBoolean("ok", true)) return null
            val active = obj.optBoolean("active", false)
            if (!active) {
                return LanguagePassState(active = false, live = false)
            }
            val seasonObj = if (obj.isNull("season")) null else obj.optJSONObject("season")
            val season = seasonObj?.let { s ->
                val title = s.optString("title", "").trim()
                val language = s.optString("language", "").trim()
                LanguagePassSeason(
                    id = s.optLong("id", 0L),
                    code = s.optString("code", "").trim(),
                    title = title.ifBlank { language },
                    language = language.ifBlank { title },
                    startsAt = s.optNullableString("starts_at"),
                    endsAt = s.optNullableString("ends_at"),
                    secondsLeft = s.optLong("seconds_left", 0L).coerceAtLeast(0L)
                )
            }
            val arr = obj.optJSONArray("tiers") ?: JSONArray()
            val tiers = buildList {
                for (i in 0 until arr.length()) {
                    val t = arr.optJSONObject(i) ?: continue
                    val tierNum = t.optInt("tier", 0)
                    if (tierNum <= 0) continue
                    val rewardType = t.optString("reward_type", "xp").trim().lowercase()
                    val rewardValue = t.optInt("reward_value", 0).coerceAtLeast(0)
                    val rewardLabel = t.optString("reward_label", "").trim()
                        .ifBlank { "+$rewardValue" }
                    add(
                        LanguagePassTier(
                            tier = tierNum,
                            rewardType = rewardType,
                            rewardValue = rewardValue,
                            rewardLabel = rewardLabel,
                            status = PassTierStatus.fromRaw(t.optNullableString("status"))
                        )
                    )
                }
            }.sortedBy { it.tier }

            val tierXp = obj.optInt("tier_xp", 100).coerceAtLeast(1)
            LanguagePassState(
                active = true,
                live = obj.optBoolean("live", false),
                season = season,
                passXp = obj.optInt("pass_xp", 0).coerceAtLeast(0),
                tier = obj.optInt("tier", 0).coerceAtLeast(0),
                tierXp = tierXp,
                maxTier = obj.optInt("max_tier", tiers.size.coerceAtLeast(1)).coerceAtLeast(1),
                xpIntoTier = obj.optInt("xp_into_tier", 0).coerceAtLeast(0),
                tiers = tiers
            )
        }.getOrNull()
    }

    fun parseClaimPassTier(jsonStr: String): ClaimPassTierOutcome? {
        return runCatching {
            val obj = JSONObject(jsonStr)
            val ok = obj.optBoolean("ok", false)
            if (!ok) {
                return ClaimPassTierOutcome(
                    ok = false,
                    errorCode = obj.optNullableString("error") ?: "unknown"
                )
            }
            val rewardObj = if (obj.isNull("reward")) null else obj.optJSONObject("reward")
            val reward = rewardObj?.let { r ->
                PassTierReward(
                    type = r.optString("type", "xp").trim().lowercase(),
                    value = r.optInt("value", 0).coerceAtLeast(0),
                    label = r.optString("label", "").trim().ifBlank { "Reward" }
                )
            }
            ClaimPassTierOutcome(
                ok = true,
                tier = obj.optInt("tier", 0),
                reward = reward,
                leveledUp = obj.optBoolean("leveled_up", false)
            )
        }.getOrNull()
    }

    fun formatSecondsLeft(secondsLeft: Long, live: Boolean): String {
        if (!live || secondsLeft <= 0L) return "Ended"
        val totalMinutes = (secondsLeft / 60L).coerceAtLeast(1L)
        val totalHours = totalMinutes / 60L
        val days = totalHours / 24L
        val remHours = totalHours % 24L
        val remMinutes = totalMinutes % 60L
        return when {
            days > 0L -> "${days}d ${remHours}h left"
            totalHours > 0L -> "${totalHours}h ${remMinutes}m left"
            else -> "${remMinutes.coerceAtLeast(1L)}m left"
        }
    }

    fun genericClaimErrorMessage(): String = "Something went wrong. Please try again."
}

/**
 * Server-authoritative Daily Missions & Language Pass repository.
 * Never computes or awards XP, Pass XP, or rewards locally.
 */
object MissionsAndPassRepository {
    private const val TAG = "MissionsAndPassRepo"

    private val _missionsState = MutableStateFlow<DailyMissionsState?>(null)
    val missionsState: StateFlow<DailyMissionsState?> = _missionsState.asStateFlow()

    private val _missionsLoading = MutableStateFlow(false)
    val missionsLoading: StateFlow<Boolean> = _missionsLoading.asStateFlow()

    private val _missionsError = MutableStateFlow<String?>(null)
    val missionsError: StateFlow<String?> = _missionsError.asStateFlow()

    private val _claimingMissionCodes = MutableStateFlow<Set<String>>(emptySet())
    val claimingMissionCodes: StateFlow<Set<String>> = _claimingMissionCodes.asStateFlow()

    private val _passState = MutableStateFlow<LanguagePassState?>(null)
    val passState: StateFlow<LanguagePassState?> = _passState.asStateFlow()

    private val _passLoading = MutableStateFlow(false)
    val passLoading: StateFlow<Boolean> = _passLoading.asStateFlow()

    private val _passError = MutableStateFlow<String?>(null)
    val passError: StateFlow<String?> = _passError.asStateFlow()

    private val _claimingPassTiers = MutableStateFlow<Set<Int>>(emptySet())
    val claimingPassTiers: StateFlow<Set<Int>> = _claimingPassTiers.asStateFlow()

    private val claimMissionMutex = Mutex()
    private val claimPassTierMutex = Mutex()

    fun resetForLogout() {
        _missionsState.value = null
        _missionsLoading.value = false
        _missionsError.value = null
        _claimingMissionCodes.value = emptySet()
        _passState.value = null
        _passLoading.value = false
        _passError.value = null
        _claimingPassTiers.value = emptySet()
    }

    fun applyBootstrapMissionsJson(rawJson: String?): Boolean {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        if (trimmed == "null") return true
        val parsed = MissionsAndPassParser.parseDailyMissions(trimmed) ?: return false
        _missionsState.value = parsed
        _missionsError.value = null
        _missionsLoading.value = false
        return true
    }

    fun applyBootstrapLanguagePassJson(rawJson: String?): Boolean {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        if (trimmed == "null") return true
        val parsed = MissionsAndPassParser.parseLanguagePass(trimmed) ?: return false
        _passState.value = parsed
        _passError.value = null
        _passLoading.value = false
        return true
    }

    suspend fun refreshMissionsAndPass(context: Context) {
        val appCtx = context.applicationContext
        try {
            coroutineScope {
                val missionsJob = async { refreshDailyMissions(appCtx) }
                val passJob = async { refreshLanguagePass(appCtx) }
                missionsJob.await()
                passJob.await()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(TAG, "refreshMissionsAndPass error: ${t.javaClass.simpleName}")
        }
    }

    suspend fun refreshDailyMissions(context: Context): DailyMissionsState? {
        if (_missionsState.value == null) {
            _missionsLoading.value = true
        }
        return try {
            val loaded = withContext(Dispatchers.IO) {
                val token = SupabaseSessionManager.getBearerToken(context)
                if (token.isBlank() || token == "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                    return@withContext null
                }
                val resp = SupabaseClient.api.getDailyMissionsRpc(auth = token)
                if (!resp.isSuccessful) {
                    Log.d(TAG, "get_daily_missions HTTP ${resp.code()}")
                    return@withContext null
                }
                val raw = resp.body()?.string().orEmpty()
                if (raw.isBlank()) null else MissionsAndPassParser.parseDailyMissions(raw)
            }
            if (loaded != null) {
                _missionsState.value = loaded
                _missionsError.value = null
            } else if (_missionsState.value == null) {
                _missionsError.value = "Could not load daily missions"
            }
            loaded ?: _missionsState.value
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(TAG, "get_daily_missions error: ${t.javaClass.simpleName}")
            if (_missionsState.value == null) {
                _missionsError.value = "Could not load daily missions"
            }
            _missionsState.value
        } finally {
            _missionsLoading.value = false
        }
    }

    suspend fun refreshLanguagePass(context: Context): LanguagePassState? {
        if (_passState.value == null) {
            _passLoading.value = true
        }
        return try {
            val loaded = withContext(Dispatchers.IO) {
                val token = SupabaseSessionManager.getBearerToken(context)
                if (token.isBlank() || token == "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                    return@withContext null
                }
                val resp = SupabaseClient.api.getLanguagePassRpc(auth = token)
                if (!resp.isSuccessful) {
                    Log.d(TAG, "get_language_pass HTTP ${resp.code()}")
                    return@withContext null
                }
                val raw = resp.body()?.string().orEmpty()
                if (raw.isBlank()) null else MissionsAndPassParser.parseLanguagePass(raw)
            }
            if (loaded != null) {
                _passState.value = loaded
                _passError.value = null
            } else if (_passState.value == null) {
                _passError.value = "Could not load Language Pass"
            }
            loaded ?: _passState.value
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(TAG, "get_language_pass error: ${t.javaClass.simpleName}")
            if (_passState.value == null) {
                _passError.value = "Could not load Language Pass"
            }
            _passState.value
        } finally {
            _passLoading.value = false
        }
    }

    suspend fun claimMission(context: Context, missionCode: String): ClaimMissionOutcome {
        val code = missionCode.trim()
        if (code.isBlank()) {
            return ClaimMissionOutcome(ok = false, errorCode = "mission_not_found")
        }
        return claimMissionMutex.withLock {
            _claimingMissionCodes.value = _claimingMissionCodes.value + code
            try {
                val appCtx = context.applicationContext
                val outcome = withContext(Dispatchers.IO) {
                    val token = SupabaseSessionManager.getBearerToken(appCtx)
                    if (token.isBlank() || token == "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                        return@withContext ClaimMissionOutcome(ok = false, errorCode = "not_signed_in")
                    }
                    val resp = SupabaseClient.api.claimMissionRpc(
                        auth = token,
                        body = ClaimMissionRequest(p_code = code)
                    )
                    val raw = if (resp.isSuccessful) {
                        resp.body()?.string().orEmpty()
                    } else {
                        resp.errorBody()?.string().orEmpty()
                    }
                    MissionsAndPassParser.parseClaimMission(raw)
                        ?: ClaimMissionOutcome(ok = false, errorCode = "http_${resp.code()}")
                }

                if (outcome.ok) {
                    val prevStatus = GamificationRepository.myStatus.value
                    refreshDailyMissions(appCtx)
                    GamificationRepository.refreshMyGamification(appCtx)
                    refreshLanguagePass(appCtx)
                    if (outcome.leveledUp) {
                        val refreshed = GamificationRepository.myStatus.value ?: prevStatus
                        if (refreshed != null) {
                            GamificationRepository.triggerLevelUpCelebration(refreshed, coinsReward = 0)
                        }
                    }
                } else if (outcome.errorCode.equals("not_completed", ignoreCase = true) ||
                    outcome.errorCode.equals("already_claimed", ignoreCase = true)
                ) {
                    refreshDailyMissions(appCtx)
                }

                outcome
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.d(TAG, "claim_mission error: ${t.javaClass.simpleName}")
                ClaimMissionOutcome(ok = false, errorCode = "network_error")
            } finally {
                _claimingMissionCodes.value = _claimingMissionCodes.value - code
            }
        }
    }

    suspend fun claimPassTier(context: Context, tier: Int): ClaimPassTierOutcome {
        if (tier <= 0) {
            return ClaimPassTierOutcome(ok = false, errorCode = "tier_not_found")
        }
        return claimPassTierMutex.withLock {
            _claimingPassTiers.value = _claimingPassTiers.value + tier
            try {
                val appCtx = context.applicationContext
                val outcome = withContext(Dispatchers.IO) {
                    val token = SupabaseSessionManager.getBearerToken(appCtx)
                    if (token.isBlank() || token == "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                        return@withContext ClaimPassTierOutcome(ok = false, errorCode = "not_signed_in")
                    }
                    val resp = SupabaseClient.api.claimPassTierRpc(
                        auth = token,
                        body = ClaimPassTierRequest(p_tier = tier)
                    )
                    val raw = if (resp.isSuccessful) {
                        resp.body()?.string().orEmpty()
                    } else {
                        resp.errorBody()?.string().orEmpty()
                    }
                    MissionsAndPassParser.parseClaimPassTier(raw)
                        ?: ClaimPassTierOutcome(ok = false, errorCode = "http_${resp.code()}")
                }

                if (outcome.ok) {
                    val prevStatus = GamificationRepository.myStatus.value
                    val rewardType = outcome.reward?.type.orEmpty()
                    refreshLanguagePass(appCtx)
                    if (outcome.leveledUp || rewardType == "xp") {
                        GamificationRepository.refreshMyGamification(appCtx)
                    }
                    if (outcome.leveledUp) {
                        val refreshed = GamificationRepository.myStatus.value ?: prevStatus
                        if (refreshed != null) {
                            val coins = if (rewardType == "coins") outcome.reward?.value ?: 0 else 0
                            GamificationRepository.triggerLevelUpCelebration(refreshed, coinsReward = coins)
                        }
                    }
                    when (rewardType) {
                        "chest" -> {
                            AchievementsChestReferralRepository.refreshMyChests(appCtx)
                        }
                        "coins" -> {
                            try {
                                CosmeticsManager.getOrCreateWallet(appCtx)
                                com.example.gifting.GiftManager.refreshWallet(appCtx)
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Throwable) {}
                        }
                        "badge" -> {
                            AchievementsChestReferralRepository.refreshMyBadges(appCtx)
                        }
                    }
                } else if (outcome.errorCode.equals("already_claimed", ignoreCase = true) ||
                    outcome.errorCode.equals("tier_not_reached", ignoreCase = true)
                ) {
                    refreshLanguagePass(appCtx)
                }

                outcome
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.d(TAG, "claim_pass_tier error: ${t.javaClass.simpleName}")
                ClaimPassTierOutcome(ok = false, errorCode = "network_error")
            } finally {
                _claimingPassTiers.value = _claimingPassTiers.value - tier
            }
        }
    }
}
