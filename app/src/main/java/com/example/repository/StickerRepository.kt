package com.example.repository

import android.content.Context
import com.example.FeatureFlags
import com.example.StoreItemRow
import com.example.store.CosmeticsManager
import kotlinx.coroutines.CancellationException

data class StickerItemUiModel(
    val id: String,
    val label: String,
    val previewUrl: String? = null,
    val emojiFallback: String = "✨"
)

data class StickerPackUiModel(
    val id: Long,
    val code: String,
    val name: String,
    val items: List<StickerItemUiModel> = emptyList(),
    val owned: Boolean = false,
    val priceCoins: Int = 0
)

sealed class StickerLoadResult {
    data object Disabled : StickerLoadResult()
    data class Success(val packs: List<StickerPackUiModel>) : StickerLoadResult()
    data class Error(val message: String) : StickerLoadResult()
}

/**
 * Abstraction layer for Sticker data.
 * Future KLIPY integration should plug into a Supabase Edge Function implementation
 * of this interface without embedding any third-party API keys in the client.
 */
interface StickerRepository {
    fun isEnabled(): Boolean
    suspend fun getOwnedChatStickerPacks(context: Context): Result<List<StoreItemRow>>
    suspend fun getStoreStickerPacks(context: Context, ownedOnly: Boolean = false): Result<List<StoreItemRow>>
    suspend fun loadStickerCatalog(context: Context): StickerLoadResult
}

class DefaultStickerRepository(
    private val enabledProvider: () -> Boolean = { FeatureFlags.STICKERS_ENABLED }
) : StickerRepository {

    override fun isEnabled(): Boolean = enabledProvider()

    override suspend fun getOwnedChatStickerPacks(context: Context): Result<List<StoreItemRow>> {
        if (!isEnabled()) return Result.success(emptyList())
        return fetchStoreItemsSafely(context, ownedOnly = true)
    }

    override suspend fun getStoreStickerPacks(context: Context, ownedOnly: Boolean): Result<List<StoreItemRow>> {
        if (!isEnabled()) return Result.success(emptyList())
        return fetchStoreItemsSafely(context, ownedOnly = ownedOnly)
    }

    override suspend fun loadStickerCatalog(context: Context): StickerLoadResult {
        if (!isEnabled()) return StickerLoadResult.Disabled
        // Future KLIPY Supabase Edge Function hook goes here when STICKERS_ENABLED = true.
        val res = fetchStoreItemsSafely(context, ownedOnly = false)
        return res.fold(
            onSuccess = { rows ->
                StickerLoadResult.Success(
                    rows.map { row ->
                        StickerPackUiModel(
                            id = row.id,
                            code = row.code,
                            name = row.name,
                            owned = row.owned,
                            priceCoins = row.price_coins
                        )
                    }
                )
            },
            onFailure = { err ->
                StickerLoadResult.Error(err.message ?: "Unable to load stickers")
            }
        )
    }

    private suspend fun fetchStoreItemsSafely(
        context: Context,
        ownedOnly: Boolean
    ): Result<List<StoreItemRow>> {
        return try {
            CosmeticsManager.getStoreItems(context, type = "sticker_pack", ownedOnly = ownedOnly)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}

object StickerRepositoryProvider {
    val current: StickerRepository = DefaultStickerRepository()
}
