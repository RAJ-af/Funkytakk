package com.example.store

import android.content.Context
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class SpinWheelItem(
    val id: Long,
    val label: String,
    val icon: String,
    val colorHex: String?
)

data class SpinWheelConfig(
    val code: String,
    val title: String,
    val isOpen: Boolean,
    val closedTitle: String,
    val closedMessage: String,
    val spinsPerDay: Int,
    val spinsUsedToday: Int,
    val spinsLeft: Int,
    val items: List<SpinWheelItem>
)

data class SpinWinItem(
    val id: Long,
    val label: String,
    val icon: String,
    val colorHex: String?,
    val rewardType: String,
    val rewardValue: Int
)

sealed class SpinWheelResult {
    data class Success(
        val item: SpinWinItem,
        val index: Int,
        val spinsLeft: Int
    ) : SpinWheelResult()

    data object WheelClosed : SpinWheelResult()
    data object DailyLimit : SpinWheelResult()
    data object WheelNotReady : SpinWheelResult()
    data class Error(val message: String) : SpinWheelResult()
}

object SpinWheelRepository {

    const val SPECIAL_OFFERS_CODE = "special_offers"
    const val DEFAULT_CLOSED_TITLE = "Special Offers Spin is\nCurrently Closed"
    const val DEFAULT_CLOSED_MESSAGE =
        "Special coin purchase offers are currently closed.\nDiscounts & bonus coin spins will unlock soon!"
    const val GENERIC_SPIN_ERROR = "Something went wrong. Please try again."

    suspend fun fetchSpinWheel(
        context: Context,
        code: String = SPECIAL_OFFERS_CODE
    ): Result<SpinWheelConfig> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            var token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(IllegalStateException("Please sign in to access Special Offers."))

            var paramName = "p_code"
            var resp = SupabaseClient.api.getSpinWheelRpc(
                auth = token,
                body = mapOf(paramName to code)
            )
            if (resp.code() == 401) {
                SupabaseSessionManager.forceRefreshSession(context)
                token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                    ?: return@withContext Result.failure(IllegalStateException("Session expired. Please sign in again."))
                resp = SupabaseClient.api.getSpinWheelRpc(
                    auth = token,
                    body = mapOf(paramName to code)
                )
            }
            if (resp.code() == 404) {
                val errBody = resp.errorBody()?.string().orEmpty()
                if (errBody.contains("PGRST202")) {
                    paramName = "p_wheel_code"
                    resp = SupabaseClient.api.getSpinWheelRpc(
                        auth = token,
                        body = mapOf(paramName to code)
                    )
                } else {
                    return@withContext Result.failure(IllegalStateException("Unable to load wheel (404)."))
                }
            }

            if (!resp.isSuccessful) {
                return@withContext Result.failure(
                    IllegalStateException("Unable to load wheel (${resp.code()}).")
                )
            }

            val raw = resp.body()?.string().orEmpty()
            val config = parseSpinWheelJson(raw)
                ?: return@withContext Result.failure(IllegalStateException("Unable to read wheel configuration."))
            Result.success(config)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Executes the server-decided spin RPC. Never retries automatically on execution errors,
     * timeouts, or JSON failures so a single tap cannot double-spend a daily spin.
     * Only refreshes an expired 401 auth token or resolves PostgREST PGRST202 signature lookup
     * (meaning the function did not run at all).
     */
    suspend fun spinWheel(
        context: Context,
        code: String = SPECIAL_OFFERS_CODE
    ): SpinWheelResult = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            var token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext SpinWheelResult.Error("Please sign in to spin.")

            var resp = SupabaseClient.api.spinWheelRpc(
                auth = token,
                body = mapOf("p_code" to code)
            )
            if (resp.code() == 401) {
                SupabaseSessionManager.forceRefreshSession(context)
                token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                    ?: return@withContext SpinWheelResult.Error("Session expired. Please sign in again.")
                resp = SupabaseClient.api.spinWheelRpc(
                    auth = token,
                    body = mapOf("p_code" to code)
                )
            }
            if (resp.code() == 404) {
                val errBody = resp.errorBody()?.string().orEmpty()
                if (errBody.contains("PGRST202")) {
                    resp = SupabaseClient.api.spinWheelRpc(
                        auth = token,
                        body = mapOf("p_wheel_code" to code)
                    )
                } else {
                    return@withContext SpinWheelResult.Error(GENERIC_SPIN_ERROR)
                }
            }

            if (!resp.isSuccessful) {
                return@withContext SpinWheelResult.Error(GENERIC_SPIN_ERROR)
            }

            val raw = resp.body()?.string().orEmpty()
            parseSpinResultJson(raw)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            SpinWheelResult.Error(GENERIC_SPIN_ERROR)
        }
    }

    internal fun parseSpinWheelJson(raw: String): SpinWheelConfig? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return null
        return try {
            val obj = JSONObject(trimmed)
            if (!obj.optBoolean("ok", false)) return null
            val code = obj.optNonNullString("code") ?: SPECIAL_OFFERS_CODE
            val title = obj.optNonNullString("title") ?: "Special Offers Spin"
            val isOpen = obj.optBoolean("is_open", false)
            val closedTitle = obj.optNonNullString("closed_title") ?: DEFAULT_CLOSED_TITLE
            val closedMessage = obj.optNonNullString("closed_message") ?: DEFAULT_CLOSED_MESSAGE
            val spinsPerDay = obj.optInt("spins_per_day", 1).coerceAtLeast(0)
            val spinsUsedToday = obj.optInt("spins_used_today", 0).coerceAtLeast(0)
            val spinsLeft = obj.optInt("spins_left", (spinsPerDay - spinsUsedToday).coerceAtLeast(0))
                .coerceAtLeast(0)

            val itemsArr = obj.optJSONArray("items") ?: JSONArray()
            val items = buildList {
                for (i in 0 until itemsArr.length()) {
                    val itemObj = itemsArr.optJSONObject(i) ?: continue
                    val id = itemObj.optLong("id", (i + 1).toLong())
                    val label = itemObj.optNonNullString("label") ?: continue
                    val icon = itemObj.optNonNullString("icon")?.lowercase() ?: "coin"
                    val colorHex = itemObj.optNonNullString("color")
                    add(
                        SpinWheelItem(
                            id = id,
                            label = label,
                            icon = icon,
                            colorHex = colorHex
                        )
                    )
                }
            }

            SpinWheelConfig(
                code = code,
                title = title,
                isOpen = isOpen,
                closedTitle = closedTitle,
                closedMessage = closedMessage,
                spinsPerDay = spinsPerDay,
                spinsUsedToday = spinsUsedToday,
                spinsLeft = spinsLeft,
                items = items
            )
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseSpinResultJson(raw: String): SpinWheelResult {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return SpinWheelResult.Error(GENERIC_SPIN_ERROR)
        return try {
            val obj = JSONObject(trimmed)
            if (!obj.optBoolean("ok", false)) {
                return when (obj.optNonNullString("error")?.lowercase()) {
                    "wheel_closed" -> SpinWheelResult.WheelClosed
                    "daily_limit" -> SpinWheelResult.DailyLimit
                    "wheel_not_ready" -> SpinWheelResult.WheelNotReady
                    else -> SpinWheelResult.Error(GENERIC_SPIN_ERROR)
                }
            }

            val itemObj = obj.optJSONObject("item") ?: return SpinWheelResult.Error(GENERIC_SPIN_ERROR)
            val index = obj.optInt("index", -1)
            if (index < 0) return SpinWheelResult.Error(GENERIC_SPIN_ERROR)
            val spinsLeft = obj.optInt("spins_left", 0).coerceAtLeast(0)

            val winItem = SpinWinItem(
                id = itemObj.optLong("id", 0L),
                label = itemObj.optNonNullString("label").orEmpty(),
                icon = itemObj.optNonNullString("icon")?.lowercase() ?: "coin",
                colorHex = itemObj.optNonNullString("color"),
                rewardType = itemObj.optNonNullString("reward_type")?.lowercase() ?: "nothing",
                rewardValue = itemObj.optInt("reward_value", 0)
            )
            SpinWheelResult.Success(
                item = winItem,
                index = index,
                spinsLeft = spinsLeft
            )
        } catch (_: Exception) {
            SpinWheelResult.Error(GENERIC_SPIN_ERROR)
        }
    }

    internal fun formatSpinRewardMessage(rewardType: String, rewardValue: Int): String {
        return when (rewardType.lowercase()) {
            "coins" -> "You won +$rewardValue coins!"
            "discount_percent" -> "$rewardValue% off your next coin purchase (valid 7 days)"
            "coin_multiplier" -> "${rewardValue}x coins on your next purchase (valid 7 days)"
            else -> "Better luck next time"
        }
    }

    /**
     * Parses `#RRGGBB` (or `RRGGBB`) into an ARGB Long (e.g. `0xFFFFB627L`), or null if invalid.
     */
    internal fun parseHexColorArgbOrNull(hex: String?): Long? {
        val cleaned = hex?.trim()?.removePrefix("#") ?: return null
        if (cleaned.length != 6 && cleaned.length != 8) return null
        val parsed = cleaned.toLongOrNull(16) ?: return null
        return if (cleaned.length == 6) (0xFF000000L or parsed) else parsed
    }

    /**
     * Computes the target clockwise wheel rotation (in degrees) so that [targetIndex] stops centered
     * under the top downward pointer (`-90f`), given slice `i` rests at `-90f + i * (360f / sliceCount)`
     * at 0° rotation.
     */
    internal fun computeTargetRotation(
        currentRotationDeg: Float,
        targetIndex: Int,
        sliceCount: Int,
        extraTurns: Int = 6
    ): Float {
        if (sliceCount <= 0) return currentRotationDeg
        val safeIndex = targetIndex.coerceIn(0, sliceCount - 1)
        val sweep = 360f / sliceCount.toFloat()
        val desiredMod = (((-safeIndex * sweep) % 360f) + 360f) % 360f
        val currentMod = ((currentRotationDeg % 360f) + 360f) % 360f
        val deltaMod = ((desiredMod - currentMod) % 360f + 360f) % 360f
        return currentRotationDeg + extraTurns.coerceAtLeast(0) * 360f + deltaMod
    }

    private fun JSONObject.optNonNullString(key: String): String? {
        if (isNull(key)) return null
        val value = optString(key, "").trim()
        return value.takeIf { it.isNotEmpty() }
    }
}
