package com.example.repository

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import com.example.BuildConfig
import com.example.OpenChestRequest
import com.example.RedeemReferralRequest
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
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class NewUnlockedBadge(
    val code: String,
    val name: String,
    val description: String,
    val iconUrl: String? = null
)

@Immutable
data class AchievementBadgeItem(
    val code: String,
    val name: String,
    val description: String,
    val iconUrl: String? = null,
    val earned: Boolean = false,
    val awardedAt: String? = null,
    val progressValue: Int? = null,
    val progressThreshold: Int? = null
)

@Immutable
data class MysteryChestItem(
    val id: Long,
    val source: String,
    val createdAt: String? = null
)

@Immutable
data class ChestReward(
    val label: String,
    val type: String,
    val value: Int,
    val icon: String
)

@Immutable
data class ChestsState(
    val unopenedCount: Int = 0,
    val chests: List<MysteryChestItem> = emptyList(),
    val isLoading: Boolean = false
)

@Immutable
data class OpenChestOutcome(
    val ok: Boolean,
    val errorCode: String? = null,
    val reward: ChestReward? = null,
    val leveledUp: Boolean = false,
    val unopenedLeft: Int = 0
)

@Immutable
data class ReferralInfo(
    val enabled: Boolean = false,
    val code: String = "",
    val referredCount: Int = 0,
    val maxRewards: Int = 20,
    val alreadyUsedACode: Boolean = false,
    val canEnterCode: Boolean = false
)

@Immutable
data class RedeemReferralOutcome(
    val ok: Boolean,
    val errorCode: String? = null,
    val chestsForYou: Int = 0
)

object Step2GamificationParser {
    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val raw = optString(key, "").trim()
        return if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) null else raw
    }

    fun parseCheckAchievements(jsonStr: String): List<NewUnlockedBadge> {
        return runCatching {
            val obj = JSONObject(jsonStr)
            if (!obj.optBoolean("ok", true)) return emptyList()
            val arr = obj.optJSONArray("new_badges") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val code = item.optString("code", "").trim()
                    val name = item.optString("name", "").trim()
                    if (code.isBlank() && name.isBlank()) continue
                    add(
                        NewUnlockedBadge(
                            code = code,
                            name = name.ifBlank { code },
                            description = item.optString("description", "").trim(),
                            iconUrl = item.optNullableString("icon_url")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun parseMyBadges(jsonStr: String): List<AchievementBadgeItem>? {
        return runCatching {
            val obj = JSONObject(jsonStr)
            if (!obj.optBoolean("ok", true)) return null
            val arr = obj.optJSONArray("badges") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val progObj = if (item.isNull("progress")) null else item.optJSONObject("progress")
                    val code = item.optString("code", "").trim()
                    val name = item.optString("name", "").trim()
                    if (code.isBlank() && name.isBlank()) continue
                    add(
                        AchievementBadgeItem(
                            code = code,
                            name = name.ifBlank { code },
                            description = item.optString("description", "").trim(),
                            iconUrl = item.optNullableString("icon_url"),
                            earned = item.optBoolean("earned", false),
                            awardedAt = item.optNullableString("awarded_at"),
                            progressValue = progObj?.optInt("value", 0),
                            progressThreshold = progObj?.optInt("threshold", 1)?.coerceAtLeast(1)
                        )
                    )
                }
            }
        }.getOrNull()
    }

    fun parseMyChests(jsonStr: String): ChestsState? {
        return runCatching {
            val obj = JSONObject(jsonStr)
            if (!obj.optBoolean("ok", true)) return null
            val arr = obj.optJSONArray("chests") ?: JSONArray()
            val chests = buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val id = item.optLong("id", -1L)
                    if (id <= 0L) continue
                    add(
                        MysteryChestItem(
                            id = id,
                            source = item.optString("source", "").trim(),
                            createdAt = item.optNullableString("created_at")
                        )
                    )
                }
            }
            val unopened = obj.optInt("unopened", chests.size).coerceAtLeast(0)
            ChestsState(
                unopenedCount = unopened,
                chests = chests,
                isLoading = false
            )
        }.getOrNull()
    }

    fun parseOpenChest(jsonStr: String): OpenChestOutcome? {
        return runCatching {
            val obj = JSONObject(jsonStr)
            val ok = obj.optBoolean("ok", false)
            if (!ok) {
                return OpenChestOutcome(
                    ok = false,
                    errorCode = obj.optNullableString("error") ?: "unknown"
                )
            }
            val rewardObj = obj.optJSONObject("reward")
            val reward = rewardObj?.let {
                ChestReward(
                    label = it.optString("label", "").trim().ifBlank { "Reward" },
                    type = it.optString("type", "").trim(),
                    value = it.optInt("value", 0),
                    icon = it.optString("icon", "gift").trim().ifBlank { "gift" }
                )
            }
            OpenChestOutcome(
                ok = true,
                reward = reward,
                leveledUp = obj.optBoolean("leveled_up", false),
                unopenedLeft = obj.optInt("unopened_left", 0).coerceAtLeast(0)
            )
        }.getOrNull()
    }

    fun parseMyReferral(jsonStr: String): ReferralInfo? {
        return runCatching {
            val obj = JSONObject(jsonStr)
            if (!obj.optBoolean("ok", true)) return null
            ReferralInfo(
                enabled = obj.optBoolean("enabled", false),
                code = obj.optString("code", "").trim().uppercase(),
                referredCount = obj.optInt("referred_count", 0).coerceAtLeast(0),
                maxRewards = obj.optInt("max_rewards", 20).coerceAtLeast(1),
                alreadyUsedACode = obj.optBoolean("already_used_a_code", false),
                canEnterCode = obj.optBoolean("can_enter_code", false)
            )
        }.getOrNull()
    }

    fun parseRedeemReferral(jsonStr: String): RedeemReferralOutcome? {
        return runCatching {
            val obj = JSONObject(jsonStr)
            val ok = obj.optBoolean("ok", false)
            if (!ok) {
                return RedeemReferralOutcome(
                    ok = false,
                    errorCode = obj.optNullableString("error") ?: "unknown"
                )
            }
            RedeemReferralOutcome(
                ok = true,
                chestsForYou = obj.optInt("chests_for_you", 1).coerceAtLeast(1)
            )
        }.getOrNull()
    }

    fun chestSourceLabel(source: String?): String {
        return when (source?.trim()?.lowercase()) {
            "level_up" -> "Level up reward"
            "streak_7" -> "7-day streak reward"
            "referral" -> "Friend invite reward"
            "referral_welcome" -> "Welcome gift"
            else -> "Mystery reward"
        }
    }

    fun chestErrorMessage(errorCode: String?): String {
        return when (errorCode?.trim()?.lowercase()) {
            "chest_not_found" -> "This chest was already opened. List refreshed."
            else -> "Something went wrong. Please try again."
        }
    }

    fun referralErrorMessage(errorCode: String?): String {
        return when (errorCode?.trim()?.lowercase()) {
            "invalid_code" -> "That code is not valid."
            "own_code" -> "You cannot use your own code."
            "already_redeemed" -> "You already used an invite code."
            "too_late" -> "Invite codes can only be used in your first days."
            "not_allowed" -> "This code cannot be used on this account."
            "referrer_limit" -> "This code has reached its limit."
            "referral_disabled" -> "Invites are not available right now."
            else -> "Something went wrong. Please try again."
        }
    }

    fun sanitizeReferralInput(raw: String): String {
        return raw.uppercase().filter { it.isLetterOrDigit() }.take(8)
    }
}

/**
 * Coordinates Step 2 gamification features strictly via Supabase RPCs:
 * - Achievements / Badges (check_achievements, get_my_badges)
 * - Mystery Chests (get_my_chests, open_chest)
 * - Invite Friends / Referral (get_my_referral, redeem_referral)
 */
object AchievementsChestReferralRepository {
    private const val TAG = "GamificationStep2"
    private const val PREF_FILE = "funky_talk_prefs"

    private val _badgePopupQueue = MutableStateFlow<List<NewUnlockedBadge>>(emptyList())
    private val _activeBadgePopup = MutableStateFlow<NewUnlockedBadge?>(null)
    val badgePopupFlow: StateFlow<NewUnlockedBadge?> = _activeBadgePopup.asStateFlow()

    private val _badges = MutableStateFlow<List<AchievementBadgeItem>>(emptyList())
    val badges: StateFlow<List<AchievementBadgeItem>> = _badges.asStateFlow()

    private val _badgesLoading = MutableStateFlow(false)
    val badgesLoading: StateFlow<Boolean> = _badgesLoading.asStateFlow()

    private val _chestsState = MutableStateFlow(ChestsState())
    val chestsState: StateFlow<ChestsState> = _chestsState.asStateFlow()

    private val _referralInfo = MutableStateFlow<ReferralInfo?>(null)
    val referralInfo: StateFlow<ReferralInfo?> = _referralInfo.asStateFlow()

    private val openChestMutex = Mutex()
    private val popupLock = Any()

    fun dismissCurrentBadgePopup() {
        synchronized(popupLock) {
            val remaining = _badgePopupQueue.value.drop(1)
            _badgePopupQueue.value = remaining
            _activeBadgePopup.value = remaining.firstOrNull()
        }
    }

    private fun enqueueBadges(newItems: List<NewUnlockedBadge>) {
        if (newItems.isEmpty()) return
        synchronized(popupLock) {
            val existingCodes = _badgePopupQueue.value.map { it.code }.toSet()
            val merged = _badgePopupQueue.value + newItems.filter { it.code !in existingCodes }
            _badgePopupQueue.value = merged
            _activeBadgePopup.value = merged.firstOrNull()
        }
    }

    fun resetForLogout() {
        synchronized(popupLock) {
            _badgePopupQueue.value = emptyList()
            _activeBadgePopup.value = null
        }
        _badges.value = emptyList()
        _chestsState.value = ChestsState()
        _referralInfo.value = null
    }

    /**
     * Checks whether any new achievement badges were unlocked right now.
     * Safe to call after daily check-in and room join/leave; fails silently.
     */
    suspend fun checkAchievements(context: Context) {
        try {
            val unlocked = withContext(Dispatchers.IO) {
                val token = SupabaseSessionManager.getBearerToken(context)
                if (token.isBlank() || token == "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                    return@withContext emptyList()
                }
                val resp = SupabaseClient.api.checkAchievementsRpc(auth = token)
                if (!resp.isSuccessful) {
                    Log.d(TAG, "check_achievements HTTP ${resp.code()}")
                    return@withContext emptyList()
                }
                val raw = resp.body()?.string().orEmpty()
                if (raw.isBlank()) emptyList() else Step2GamificationParser.parseCheckAchievements(raw)
            }
            if (unlocked.isNotEmpty()) {
                enqueueBadges(unlocked)
                refreshMyBadges(context)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(TAG, "check_achievements ignored error: ${t.javaClass.simpleName}")
        }
    }

    suspend fun refreshMyBadges(context: Context): List<AchievementBadgeItem> {
        _badgesLoading.value = _badges.value.isEmpty()
        return try {
            val loaded = withContext(Dispatchers.IO) {
                val token = SupabaseSessionManager.getBearerToken(context)
                if (token.isBlank() || token == "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                    return@withContext null
                }
                val resp = SupabaseClient.api.getMyBadgesRpc(auth = token)
                if (!resp.isSuccessful) {
                    Log.d(TAG, "get_my_badges HTTP ${resp.code()}")
                    return@withContext null
                }
                val raw = resp.body()?.string().orEmpty()
                if (raw.isBlank()) null else Step2GamificationParser.parseMyBadges(raw)
            }
            if (loaded != null) {
                _badges.value = loaded
                loaded
            } else {
                _badges.value
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(TAG, "get_my_badges error: ${t.javaClass.simpleName}")
            _badges.value
        } finally {
            _badgesLoading.value = false
        }
    }

    fun applyBootstrapChestsJson(rawJson: String?): Boolean {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        if (trimmed == "null") return true
        val parsed = Step2GamificationParser.parseMyChests(trimmed) ?: return false
        _chestsState.value = parsed
        return true
    }

    fun applyBootstrapReferralJson(rawJson: String?): Boolean {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        if (trimmed == "null") return true
        val parsed = Step2GamificationParser.parseMyReferral(trimmed) ?: return false
        _referralInfo.value = parsed
        return true
    }

    suspend fun refreshMyChests(context: Context): ChestsState {
        return try {
            val loaded = withContext(Dispatchers.IO) {
                val token = SupabaseSessionManager.getBearerToken(context)
                if (token.isBlank() || token == "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                    return@withContext null
                }
                val resp = SupabaseClient.api.getMyChestsRpc(auth = token)
                if (!resp.isSuccessful) {
                    Log.d(TAG, "get_my_chests HTTP ${resp.code()}")
                    return@withContext null
                }
                val raw = resp.body()?.string().orEmpty()
                if (raw.isBlank()) null else Step2GamificationParser.parseMyChests(raw)
            }
            if (loaded != null) {
                _chestsState.value = loaded
                loaded
            } else {
                _chestsState.value
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(TAG, "get_my_chests error: ${t.javaClass.simpleName}")
            _chestsState.value
        }
    }

    /**
     * Opens the specified chest (no automatic retry, protected by mutex against double taps).
     */
    suspend fun openChest(context: Context, chestId: Long): OpenChestOutcome {
        return openChestMutex.withLock {
            try {
                val outcome = withContext(Dispatchers.IO) {
                    val token = SupabaseSessionManager.getBearerToken(context)
                    if (token.isBlank() || token == "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                        return@withContext OpenChestOutcome(ok = false, errorCode = "not_signed_in")
                    }
                    val resp = SupabaseClient.api.openChestRpc(
                        auth = token,
                        body = OpenChestRequest(p_chest_id = chestId)
                    )
                    val raw = if (resp.isSuccessful) {
                        resp.body()?.string().orEmpty()
                    } else {
                        resp.errorBody()?.string().orEmpty()
                    }
                    Step2GamificationParser.parseOpenChest(raw)
                        ?: OpenChestOutcome(ok = false, errorCode = "http_${resp.code()}")
                }

                if (outcome.ok) {
                    val prevStatus = GamificationRepository.myStatus.value
                    if (outcome.leveledUp || outcome.reward?.type.equals("xp", ignoreCase = true)) {
                        GamificationRepository.refreshMyGamification(context)
                    }
                    if (outcome.leveledUp) {
                        val refreshed = GamificationRepository.myStatus.value ?: prevStatus
                        if (refreshed != null) {
                            val coins = if (outcome.reward?.type.equals("coins", ignoreCase = true)) {
                                outcome.reward?.value ?: 0
                            } else 0
                            GamificationRepository.triggerLevelUpCelebration(refreshed, coinsReward = coins)
                        }
                    }
                    if (outcome.reward?.type.equals("coins", ignoreCase = true)) {
                        try {
                            CosmeticsManager.getOrCreateWallet(context.applicationContext)
                            com.example.gifting.GiftManager.refreshWallet(context.applicationContext)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {}
                    }
                    refreshMyChests(context)
                } else if (outcome.errorCode.equals("chest_not_found", ignoreCase = true)) {
                    refreshMyChests(context)
                }

                outcome
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.d(TAG, "open_chest error: ${t.javaClass.simpleName}")
                OpenChestOutcome(ok = false, errorCode = "network_error")
            }
        }
    }

    suspend fun refreshMyReferral(context: Context): ReferralInfo? {
        return try {
            val loaded = withContext(Dispatchers.IO) {
                val token = SupabaseSessionManager.getBearerToken(context)
                if (token.isBlank() || token == "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                    return@withContext null
                }
                val resp = SupabaseClient.api.getMyReferralRpc(auth = token)
                if (!resp.isSuccessful) {
                    Log.d(TAG, "get_my_referral HTTP ${resp.code()}")
                    return@withContext null
                }
                val raw = resp.body()?.string().orEmpty()
                if (raw.isBlank()) null else Step2GamificationParser.parseMyReferral(raw)
            }
            if (loaded != null) {
                _referralInfo.value = loaded
            }
            loaded
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(TAG, "get_my_referral error: ${t.javaClass.simpleName}")
            null
        }
    }

    suspend fun redeemReferral(context: Context, rawCode: String): RedeemReferralOutcome {
        val code = Step2GamificationParser.sanitizeReferralInput(rawCode)
        if (code.length != 8) {
            return RedeemReferralOutcome(ok = false, errorCode = "invalid_code")
        }
        return try {
            val outcome = withContext(Dispatchers.IO) {
                val token = SupabaseSessionManager.getBearerToken(context)
                if (token.isBlank() || token == "Bearer ${BuildConfig.SUPABASE_ANON_KEY}") {
                    return@withContext RedeemReferralOutcome(ok = false, errorCode = "not_signed_in")
                }
                val resp = SupabaseClient.api.redeemReferralRpc(
                    auth = token,
                    body = RedeemReferralRequest(p_code = code)
                )
                val raw = if (resp.isSuccessful) {
                    resp.body()?.string().orEmpty()
                } else {
                    resp.errorBody()?.string().orEmpty()
                }
                Step2GamificationParser.parseRedeemReferral(raw)
                    ?: RedeemReferralOutcome(ok = false, errorCode = "http_${resp.code()}")
            }
            if (outcome.ok) {
                refreshMyChests(context)
                refreshMyReferral(context)
            }
            outcome
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(TAG, "redeem_referral error: ${t.javaClass.simpleName}")
            RedeemReferralOutcome(ok = false, errorCode = "network_error")
        }
    }

    fun hasDismissedOnboardingReferralPrompt(context: Context, userId: String): Boolean {
        val cleanUid = userId.trim()
        if (cleanUid.isBlank() || cleanUid == "guest") return true
        return context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            .getBoolean("referral_prompt_dismissed_$cleanUid", false)
    }

    fun markOnboardingReferralPromptDismissed(context: Context, userId: String) {
        val cleanUid = userId.trim()
        if (cleanUid.isBlank() || cleanUid == "guest") return
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("referral_prompt_dismissed_$cleanUid", true)
            .apply()
    }
}
