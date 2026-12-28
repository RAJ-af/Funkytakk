package com.example.store

import android.content.Context
import android.util.Log
import android.util.LruCache
import com.example.AdminSetFrameCalibrationRequest
import com.example.BuildConfig
import com.example.CosmeticSlotInfo
import com.example.EquipItemRequest
import com.example.GetStoreItemsRequest
import com.example.GetUserCosmeticsRequest
import com.example.PurchaseItemRequest
import com.example.PurchaseItemsRequest
import com.example.PurchaseItemsResponse
import com.example.StoreItemRow
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.UnequipSlotRequest
import com.example.UserCosmeticsRow
import com.example.VerifiedOwnedItemRow
import com.example.VerifyOwnedItemsRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class PurchaseItemsResult(
    val bought: List<Long> = emptyList(),
    val alreadyOwned: List<Long> = emptyList(),
    val equipped: List<Long> = emptyList(),
    val coinsSpent: Int = 0,
    val remainingBalance: Int = 0
)

object CosmeticsManager {
    private const val TAG = "CosmeticsManager"

    // 5 minute TTL for cosmetics cache
    private const val CACHE_TTL_MS = 5 * 60 * 1000L

    private data class CachedCosmetic(
        val timestamp: Long,
        val cosmetics: UserCosmeticsRow
    )

    // In-Memory LRU Caches
    private val cosmeticsCache = LruCache<String, CachedCosmetic>(200)
    private val verifiedOwnedCache = LruCache<String, Set<Long>>(300) // key = "$userId_$itemId"

    private val _userWalletBalance = MutableStateFlow<Int>(0)
    val userWalletBalance: StateFlow<Int> = _userWalletBalance.asStateFlow()

    private val _myCosmetics = MutableStateFlow<UserCosmeticsRow?>(null)
    val myCosmetics: StateFlow<UserCosmeticsRow?> = _myCosmetics.asStateFlow()

    private val _userCosmeticsMap = MutableStateFlow<Map<String, UserCosmeticsRow>>(emptyMap())
    val userCosmeticsMap: StateFlow<Map<String, UserCosmeticsRow>> = _userCosmeticsMap.asStateFlow()

    fun getCachedCosmetics(userId: String?): UserCosmeticsRow? {
        if (userId.isNullOrBlank()) return null
        return cosmeticsCache.get(userId)?.cosmetics ?: _userCosmeticsMap.value[userId]
    }

    fun clearForLogout() {
        cosmeticsCache.evictAll()
        verifiedOwnedCache.evictAll()
        _userWalletBalance.value = 0
        _myCosmetics.value = null
        _userCosmeticsMap.value = emptyMap()
    }

    suspend fun getOrCreateWallet(context: Context): Int = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: SupabaseSessionManager.getBearerToken(context)
                ?: "Bearer ${BuildConfig.SUPABASE_ANON_KEY}"

            val resp = SupabaseClient.api.getOrCreateWallet(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token
            )
            if (resp.isSuccessful) {
                val bodyStr = resp.body()?.string()?.trim().orEmpty()
                val coins = bodyStr.toIntOrNull()
                    ?: JSONObject(bodyStr.ifEmpty { "{}" }).optInt("coins", 0)
                _userWalletBalance.value = coins
                return@withContext coins
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching wallet balance", e)
        }
        return@withContext _userWalletBalance.value
    }

    suspend fun getStoreItems(
        context: Context,
        type: String? = null,
        ownedOnly: Boolean = false
    ): Result<List<StoreItemRow>> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val resp = SupabaseClient.api.getStoreItems(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = GetStoreItemsRequest(p_type = type, p_owned_only = ownedOnly)
            )

            if (resp.isSuccessful) {
                Result.success(resp.body().orEmpty())
            } else {
                val errStr = resp.errorBody()?.string().orEmpty()
                Result.failure(Exception(errStr.ifEmpty { "Failed to load store items" }))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading store items", e)
            Result.failure(e)
        }
    }

    suspend fun purchaseItem(context: Context, itemId: Long): Result<Int> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val resp = SupabaseClient.api.purchaseItem(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = PurchaseItemRequest(p_item_id = itemId)
            )

            val rawBody = if (resp.isSuccessful) resp.body()?.string().orEmpty() else resp.errorBody()?.string().orEmpty()
            val jsonObj = runCatching { JSONObject(rawBody) }.getOrNull()

            if (resp.isSuccessful) {
                val remaining = jsonObj?.optInt("remaining_balance", _userWalletBalance.value) ?: _userWalletBalance.value
                _userWalletBalance.value = remaining
                Result.success(remaining)
            } else {
                val errorMsg = jsonObj?.optString("message")
                    ?: jsonObj?.optString("error")
                    ?: rawBody
                val mappedMsg = when {
                    errorMsg.contains("insufficient_coins", ignoreCase = true) ->
                        if (com.example.AppFlagsRepository.flags.value.coinStoreEnabled) {
                            "Insufficient coins! Earn or buy more coins."
                        } else {
                            "You don't have enough coins."
                        }
                    errorMsg.contains("already_owned", ignoreCase = true) -> "You already own this item!"
                    errorMsg.contains("item_not_found", ignoreCase = true) -> "Item not found in store."
                    else -> errorMsg.ifEmpty { "Purchase failed" }
                }
                Result.failure(Exception(mappedMsg))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error purchasing item", e)
            Result.failure(e)
        }
    }

    fun updateWalletBalance(newBalance: Int) {
        _userWalletBalance.value = newBalance
        try {
            com.example.gifting.GiftManager.updateWalletBalance(newBalance)
        } catch (_: Exception) {}
    }

    suspend fun purchaseItems(
        context: Context,
        itemIds: List<Long>,
        apply: Boolean
    ): Result<PurchaseItemsResult> = withContext(Dispatchers.IO) {
        if (itemIds.isEmpty()) return@withContext Result.failure(Exception("No items selected."))
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Please sign in to purchase."))

            val reqBody = PurchaseItemsRequest(p_item_ids = itemIds, p_equip = apply)

            if (BuildConfig.DEBUG) {
                Log.d(TAG, "[purchaseItems] Request JSON: {\"p_item_ids\":$itemIds,\"p_equip\":$apply}")
            }

            val resp = SupabaseClient.api.purchaseItems(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = reqBody
            )

            val rawBody = if (resp.isSuccessful) resp.body()?.string().orEmpty() else resp.errorBody()?.string().orEmpty()
            
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "[purchaseItems] Response code: ${resp.code()}, body: $rawBody")
            }

            val jsonObj = runCatching { JSONObject(rawBody) }.getOrNull()

            if (resp.isSuccessful) {
                val boughtList = mutableListOf<Long>()
                jsonObj?.optJSONArray("bought")?.let { arr ->
                    for (i in 0 until arr.length()) boughtList.add(arr.optLong(i))
                }
                val alreadyOwnedList = mutableListOf<Long>()
                jsonObj?.optJSONArray("already_owned")?.let { arr ->
                    for (i in 0 until arr.length()) alreadyOwnedList.add(arr.optLong(i))
                }
                val equippedList = mutableListOf<Long>()
                jsonObj?.optJSONArray("equipped")?.let { arr ->
                    for (i in 0 until arr.length()) equippedList.add(arr.optLong(i))
                }
                val coinsSpent = jsonObj?.optInt("coins_spent", 0) ?: 0
                val remaining = jsonObj?.optInt("remaining_balance", _userWalletBalance.value) ?: _userWalletBalance.value

                updateWalletBalance(remaining)

                val myUid = SupabaseSessionManager.getUserId(context).orEmpty()
                if (myUid.isNotBlank()) {
                    cosmeticsCache.remove(myUid)
                    refreshMyCosmetics(context, myUid)
                }

                Result.success(
                    PurchaseItemsResult(
                        bought = boughtList,
                        alreadyOwned = alreadyOwnedList,
                        equipped = equippedList,
                        coinsSpent = coinsSpent,
                        remainingBalance = remaining
                    )
                )
            } else {
                val errorMsg = jsonObj?.optString("message")
                    ?: jsonObj?.optString("error")
                    ?: rawBody
                val mappedMsg = when {
                    errorMsg.contains("insufficient_coins", ignoreCase = true) -> "You don't have enough coins."
                    errorMsg.contains("item_not_found", ignoreCase = true) -> "Item not found in store."
                    errorMsg.contains("no_items", ignoreCase = true) -> "No items selected."
                    errorMsg.contains("too_many_items", ignoreCase = true) -> "Too many items selected."
                    errorMsg.contains("not_authenticated", ignoreCase = true) -> "Please sign in to purchase."
                    else -> "Something went wrong. Please try again."
                }
                Result.failure(Exception(mappedMsg))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in purchaseItems", e)
            Result.failure(Exception("Something went wrong. Please try again."))
        }
    }

    suspend fun equipItem(context: Context, itemId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val resp = SupabaseClient.api.equipItem(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = EquipItemRequest(p_item_id = itemId)
            )

            if (resp.isSuccessful) {
                // Invalidate caller's cosmetics cache & refresh
                val myUid = SupabaseSessionManager.getUserId(context).orEmpty()
                if (myUid.isNotBlank()) {
                    cosmeticsCache.remove(myUid)
                    refreshMyCosmetics(context, myUid)
                }
                Result.success(Unit)
            } else {
                val errStr = resp.errorBody()?.string().orEmpty()
                val mappedMsg = when {
                    errStr.contains("not_owned", ignoreCase = true) -> "You must buy this item before equipping!"
                    errStr.contains("not_equippable", ignoreCase = true) -> "This item cannot be equipped in this slot."
                    else -> errStr.ifEmpty { "Equip failed" }
                }
                Result.failure(Exception(mappedMsg))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error equipping item", e)
            Result.failure(e)
        }
    }

    suspend fun unequipSlot(context: Context, slot: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val resp = SupabaseClient.api.unequipSlot(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = UnequipSlotRequest(p_slot = slot)
            )

            if (resp.isSuccessful) {
                val myUid = SupabaseSessionManager.getUserId(context).orEmpty()
                if (myUid.isNotBlank()) {
                    cosmeticsCache.remove(myUid)
                    refreshMyCosmetics(context, myUid)
                }
                Result.success(Unit)
            } else {
                Result.failure(Exception("Unequip failed"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error unequipping slot", e)
            Result.failure(e)
        }
    }

    suspend fun getUserCosmetics(
        context: Context,
        userIds: List<String>
    ): Map<String, UserCosmeticsRow> = withContext(Dispatchers.IO) {
        val cleanIds = userIds.filter { it.isNotBlank() }.distinct()
        if (cleanIds.isEmpty()) return@withContext emptyMap()

        val now = System.currentTimeMillis()
        val result = mutableMapOf<String, UserCosmeticsRow>()
        val missingIds = mutableListOf<String>()

        for (id in cleanIds) {
            val cached = cosmeticsCache.get(id)
            if (cached != null && (now - cached.timestamp) < CACHE_TTL_MS) {
                result[id] = cached.cosmetics
            } else {
                missingIds.add(id)
            }
        }

        if (missingIds.isNotEmpty()) {
            try {
                SupabaseSessionManager.ensureActiveSession(context)
                val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                    ?: SupabaseSessionManager.getBearerToken(context)
                    ?: "Bearer ${BuildConfig.SUPABASE_ANON_KEY}"

                // Batch up to 100 max per call
                val chunked = missingIds.chunked(100)
                for (chunk in chunked) {
                    // Try get_user_cosmetics_v2 first, fallback to get_user_cosmetics if needed
                    val resp = try {
                        val v2Resp = SupabaseClient.api.getUserCosmeticsV2(
                            apiKey = BuildConfig.SUPABASE_ANON_KEY,
                            auth = token,
                            body = GetUserCosmeticsRequest(p_user_ids = chunk)
                        )
                        if (v2Resp.isSuccessful) v2Resp else SupabaseClient.api.getUserCosmetics(
                            apiKey = BuildConfig.SUPABASE_ANON_KEY,
                            auth = token,
                            body = GetUserCosmeticsRequest(p_user_ids = chunk)
                        )
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        SupabaseClient.api.getUserCosmetics(
                            apiKey = BuildConfig.SUPABASE_ANON_KEY,
                            auth = token,
                            body = GetUserCosmeticsRequest(p_user_ids = chunk)
                        )
                    }

                    if (resp.isSuccessful) {
                        resp.body().orEmpty().forEach { row ->
                            cosmeticsCache.put(row.user_id, CachedCosmetic(now, row))
                            result[row.user_id] = row
                            val frameRaw = row.avatar_frame?.config
                            if (frameRaw != null) {
                                val parsed = runCatching { CosmeticsConfigParser.parseAvatarFrame(frameRaw) }.getOrNull()
                                val asset = parsed?.asset
                                if (asset != null && asset.url.isNotBlank()) {
                                    preloadFrameAsset(context, asset.url, asset.version)
                                }
                            }
                        }
                    }
                }
                if (result.isNotEmpty()) {
                    _userCosmeticsMap.value = _userCosmeticsMap.value + result
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Error fetching user cosmetics", t)
            }
        }

        return@withContext result
    }

    fun preloadFrameAsset(context: Context, url: String?, version: Int = 1) {
        if (url.isNullOrBlank() || url == "null") return
        val appCtx = context.applicationContext
        val cacheKey = "${url}_v${version.coerceAtLeast(1)}"
        val request = coil.request.ImageRequest.Builder(appCtx)
            .data(url)
            .memoryCacheKey(cacheKey)
            .diskCacheKey(cacheKey)
            .diskCachePolicy(coil.request.CachePolicy.ENABLED)
            .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
            .apply {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    decoderFactory(coil.decode.ImageDecoderDecoder.Factory())
                }
            }
            .build()
        coil.Coil.imageLoader(appCtx).enqueue(request)
    }

    suspend fun setFrameCalibration(
        context: Context,
        code: String,
        innerRatio: Float,
        offsetX: Float,
        offsetY: Float,
        overflowRatio: Float
    ): Result<Map<String, Any?>> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Please sign in to calibrate frames."))

            fun round4(v: Float): Double = kotlin.math.round(v.toDouble() * 10000.0) / 10000.0

            val resp = SupabaseClient.api.adminSetFrameCalibration(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = AdminSetFrameCalibrationRequest(
                    p_code = code,
                    p_inner_ratio = round4(innerRatio),
                    p_offset_x = round4(offsetX),
                    p_offset_y = round4(offsetY),
                    p_overflow_ratio = round4(overflowRatio)
                )
            )

            val rawBody = if (resp.isSuccessful) resp.body()?.string().orEmpty() else resp.errorBody()?.string().orEmpty()
            if (resp.isSuccessful) {
                val assetMap = parseJsonObjectToMap(rawBody)
                // Evict cached cosmetics for any users using this frame code so every screen refreshes
                val affectedUids = _userCosmeticsMap.value
                    .filter { (_, row) -> row.avatar_frame?.code == code }
                    .keys
                    .toList()
                affectedUids.forEach { cosmeticsCache.remove(it) }
                val myUid = SupabaseSessionManager.getUserId(context).orEmpty()
                if (myUid.isNotBlank()) {
                    cosmeticsCache.remove(myUid)
                    refreshMyCosmetics(context, myUid)
                }
                if (affectedUids.isNotEmpty()) {
                    getUserCosmetics(context, affectedUids)
                }
                Result.success(assetMap)
            } else {
                val jsonObj = runCatching { JSONObject(rawBody) }.getOrNull()
                val errText = listOfNotNull(
                    jsonObj?.optString("message"),
                    jsonObj?.optString("error"),
                    jsonObj?.optString("details"),
                    rawBody
                ).joinToString(" ").lowercase()
                val mappedMsg = when {
                    errText.contains("forbidden") || resp.code() == 403 -> "Only admins can do this"
                    errText.contains("invalid_inner_ratio") -> "Inner ratio must be between 0.30 and 0.95."
                    errText.contains("invalid_offset") -> "Offset X and Y must be between -0.25 and 0.25."
                    errText.contains("invalid_overflow_ratio") -> "Overflow must be between 0.00 and 0.50."
                    errText.contains("not_an_asset_frame") -> "Only asset frames can be calibrated."
                    else -> jsonObj?.optString("message")?.takeIf { it.isNotBlank() } ?: "Failed to save calibration."
                }
                Result.failure(Exception(mappedMsg))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting frame calibration", e)
            Result.failure(Exception(e.message ?: "Failed to save calibration."))
        }
    }

    private fun parseJsonObjectToMap(raw: String): Map<String, Any?> {
        if (raw.isBlank()) return emptyMap()
        return try {
            jsonObjectToMap(JSONObject(raw))
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun jsonObjectToMap(obj: JSONObject): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            out[k] = when (v) {
                null, JSONObject.NULL -> null
                is JSONObject -> jsonObjectToMap(v)
                is org.json.JSONArray -> (0 until v.length()).map { idx ->
                    val elem = v.opt(idx)
                    when (elem) {
                        null, JSONObject.NULL -> null
                        is JSONObject -> jsonObjectToMap(elem)
                        else -> elem
                    }
                }
                else -> v
            }
        }
        return out
    }

    suspend fun refreshMyCosmetics(context: Context, myUserId: String) {
        if (myUserId.isBlank()) return
        cosmeticsCache.remove(myUserId)
        val map = getUserCosmetics(context, listOf(myUserId))
        val row = map[myUserId]
        if (row != null) {
            _myCosmetics.value = row
            _userCosmeticsMap.value = _userCosmeticsMap.value + (myUserId to row)
        }
    }

    /**
     * Hydrates the `cosmetics` section returned by `app_bootstrap` (same shape as `get_user_cosmetics_v2`).
     */
    fun applyBootstrapJson(context: Context, myUserId: String, rawJson: String?): Boolean {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        if (trimmed == "null" || trimmed == "[]") return true
        return try {
            val listType = com.squareup.moshi.Types.newParameterizedType(List::class.java, UserCosmeticsRow::class.java)
            val adapter = com.example.data.AppBootstrapHelper.moshi.adapter<List<UserCosmeticsRow>>(listType)
            val rows: List<UserCosmeticsRow> = when {
                trimmed.startsWith("[") -> adapter.fromJson(trimmed).orEmpty()
                trimmed.startsWith("{") -> {
                    val single = com.example.data.AppBootstrapHelper.moshi.adapter(UserCosmeticsRow::class.java).fromJson(trimmed)
                    if (single != null) listOf(single) else emptyList()
                }
                else -> return false
            }
            val now = System.currentTimeMillis()
            val updates = HashMap<String, UserCosmeticsRow>(rows.size)
            for (row in rows) {
                if (row.user_id.isBlank()) continue
                cosmeticsCache.put(row.user_id, CachedCosmetic(now, row))
                updates[row.user_id] = row
                if (myUserId.isNotBlank() && row.user_id.equals(myUserId, ignoreCase = true)) {
                    _myCosmetics.value = row
                }
                val frameRaw = row.avatar_frame?.config
                if (frameRaw != null) {
                    val parsed = runCatching { CosmeticsConfigParser.parseAvatarFrame(frameRaw) }.getOrNull()
                    val asset = parsed?.asset
                    if (asset != null && asset.url.isNotBlank()) {
                        preloadFrameAsset(context, asset.url, asset.version)
                    }
                }
            }
            if (updates.isNotEmpty()) {
                _userCosmeticsMap.value = _userCosmeticsMap.value + updates
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun batchFetchUserCosmetics(context: Context, userIds: List<String>) {
        getUserCosmetics(context, userIds)
    }

    suspend fun verifyOwnedItem(
        context: Context,
        userId: String,
        itemId: Long
    ): Boolean = withContext(Dispatchers.IO) {
        if (userId.isBlank() || itemId <= 0L) return@withContext false

        val cacheKey = "${userId}_$itemId"
        val cached = verifiedOwnedCache.get(userId)
        if (cached != null && cached.contains(itemId)) {
            return@withContext true
        }

        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: SupabaseSessionManager.getBearerToken(context)
                ?: "Bearer ${BuildConfig.SUPABASE_ANON_KEY}"

            val resp = SupabaseClient.api.verifyOwnedItems(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = VerifyOwnedItemsRequest(p_user_id = userId, p_item_ids = listOf(itemId))
            )

            if (resp.isSuccessful) {
                val verifiedRows = resp.body().orEmpty()
                val isVerified = verifiedRows.any { it.item_id == itemId }
                if (isVerified) {
                    val currentSet = verifiedOwnedCache.get(userId) ?: emptySet()
                    verifiedOwnedCache.put(userId, currentSet + itemId)
                }
                return@withContext isVerified
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Error verifying owned item", t)
        }

        return@withContext false
    }
}
