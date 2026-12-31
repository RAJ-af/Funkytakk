package com.example.data

import android.content.Context
import android.util.Log
import com.example.AppBootstrapRequest
import com.example.AppFlagsRepository
import com.example.AuthViewModel
import com.example.BuildConfig
import com.example.GhostModeRepository
import com.example.ModerationManager
import com.example.NotificationsManager
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.SupportChatManager
import com.example.call.DirectCallManager
import com.example.repository.AchievementsChestReferralRepository
import com.example.repository.GamificationRepository
import com.example.repository.GroupChatRepository
import com.example.repository.LevelRepository
import com.example.repository.MissionsAndPassRepository
import com.example.security.DeviceBanManager
import com.example.store.CosmeticsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Coordinates one-call startup hydration via Supabase `app_bootstrap(p_known, p_extra)`.
 *
 * Guarantees:
 * - Immediate cache hydration before the network RPC finishes.
 * - Per-account isolation: clears both data and versions on logout or account switch.
 * - Unchanged sections keep cached data and version.
 * - Errored sections keep old cached data and old version and fall back to their legacy RPC.
 * - Whole-RPC failure falls back to legacy RPCs for all requested sections.
 * - Does not touch login, chat, realtime, heartbeat, push token, or device signal registration.
 */
object AppBootstrapManager {
    private const val TAG = "AppBootstrapManager"
    private const val PREFS_NAME = "app_bootstrap_cache"
    private const val KEY_UID = "cached_uid"
    private const val KEY_VERSIONS_JSON = "versions_json"
    private const val KEY_DATA_JSON = "data_json"
    private const val RPC_TIMEOUT_MS = 10_000L
    private const val CORE_MIN_INTERVAL_MS = 4_000L

    private val mutex = Mutex()

    @Volatile
    private var loadedUid: String? = null

    @Volatile
    private var cachedVersions: Map<String, String> = emptyMap()

    @Volatile
    private var cachedData: Map<String, String> = emptyMap()

    @Volatile
    private var lastCoreSuccessUid: String? = null

    @Volatile
    private var lastCoreSuccessAtMs: Long = 0L

    @Volatile
    private var lastCoreSucceededForGamification: Boolean = false

    @Volatile
    private var lastCoreSucceededForGroups: Boolean = false

    @Volatile
    private var lastCoreSucceededForSupport: Boolean = false

    fun hasRecentGamificationBootstrap(uid: String?): Boolean {
        if (uid.isNullOrBlank()) return false
        return lastCoreSucceededForGamification &&
            lastCoreSuccessUid.equals(uid.trim(), ignoreCase = true) &&
            (System.currentTimeMillis() - lastCoreSuccessAtMs) < 60_000L
    }

    @Volatile
    private var coreInFlightUid: String? = null

    fun hasRecentGroupsBootstrap(uid: String?, maxAgeMs: Long = 30_000L): Boolean {
        if (uid.isNullOrBlank()) return false
        return lastCoreSucceededForGroups &&
            lastCoreSuccessUid.equals(uid.trim(), ignoreCase = true) &&
            (System.currentTimeMillis() - lastCoreSuccessAtMs) < maxAgeMs
    }

    fun isCoreBootstrapInFlightFor(uid: String?): Boolean {
        if (uid.isNullOrBlank()) return false
        return coreInFlightUid.equals(uid.trim(), ignoreCase = true)
    }

    fun hasRecentSupportBootstrap(uid: String?, maxAgeMs: Long = 30_000L): Boolean {
        if (uid.isNullOrBlank()) return false
        return lastCoreSucceededForSupport &&
            lastCoreSuccessUid.equals(uid.trim(), ignoreCase = true) &&
            (System.currentTimeMillis() - lastCoreSuccessAtMs) < maxAgeMs
    }

    /**
     * Immediately restores cached core sections into in-memory repositories/ViewModel
     * so the UI can show cached data at once before `app_bootstrap` returns.
     */
    suspend fun hydrateCoreFromCache(
        context: Context,
        uid: String,
        authViewModel: AuthViewModel?
    ) = withContext(Dispatchers.IO) {
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return@withContext
        val snapshot = mutex.withLock {
            loadCacheLocked(context.applicationContext, cleanUid)
            cachedData
        }
        if (snapshot.isNotEmpty()) {
            applySections(context.applicationContext, cleanUid, authViewModel, snapshot, AppBootstrapHelper.CORE_SECTIONS.toSet())
        }
    }

    /**
     * Runs the core `app_bootstrap(p_known, [])` startup call with cached versions.
     * Deduplicates back-to-back calls inside [CORE_MIN_INTERVAL_MS] unless [force] is true.
     */
    suspend fun runCoreBootstrap(
        context: Context,
        uid: String,
        authViewModel: AuthViewModel?,
        force: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return@withContext false

        // Always show cached data immediately before network work
        val initialCache = mutex.withLock {
            loadCacheLocked(appCtx, cleanUid)
            if (!force &&
                lastCoreSuccessUid.equals(cleanUid, ignoreCase = true) &&
                (System.currentTimeMillis() - lastCoreSuccessAtMs) < CORE_MIN_INTERVAL_MS
            ) {
                return@withContext true
            }
            Pair(cachedVersions, cachedData)
        }

        if (initialCache.second.isNotEmpty()) {
            applySections(appCtx, cleanUid, authViewModel, initialCache.second, AppBootstrapHelper.CORE_SECTIONS.toSet())
        }

        mutex.withLock {
            loadCacheLocked(appCtx, cleanUid)
            if (!force &&
                lastCoreSuccessUid.equals(cleanUid, ignoreCase = true) &&
                (System.currentTimeMillis() - lastCoreSuccessAtMs) < CORE_MIN_INTERVAL_MS
            ) {
                return@withContext true
            }

            val known = AppBootstrapHelper.buildKnownMap(cachedVersions, cachedData, emptyList())
            coreInFlightUid = cleanUid
            val parsed = try {
                executeBootstrapRpc(appCtx, known, emptyList())
            } finally {
                coreInFlightUid = null
            }

            if (parsed == null) {
                if (BuildConfig.DEBUG) {
                    Log.w(TAG, "app_bootstrap failed; falling back to legacy core RPCs")
                }
                fallbackLegacySections(appCtx, cleanUid, authViewModel, AppBootstrapHelper.CORE_SECTIONS.toSet())
                return@withContext false
            }

            val merged = AppBootstrapHelper.merge(
                cachedVersions = cachedVersions,
                cachedData = cachedData,
                response = parsed,
                requestedSections = AppBootstrapHelper.CORE_SECTIONS
            )

            // Save data and versions together atomically (errored sections keep old cache & old version)
            persistCacheLocked(appCtx, cleanUid, merged.versions, merged.data)

            // Apply only changed sections returned in `data`
            if (merged.changedSections.isNotEmpty()) {
                applySections(appCtx, cleanUid, authViewModel, merged.changedSections, merged.changedSections.keys)
            }

            // Fall back to legacy calls ONLY for sections listed in `errors`
            if (merged.erroredSections.isNotEmpty()) {
                if (BuildConfig.DEBUG) {
                    Log.w(TAG, "app_bootstrap section errors=${merged.erroredSections}; falling back for those only")
                }
                fallbackLegacySections(appCtx, cleanUid, authViewModel, merged.erroredSections)
            }

            lastCoreSuccessUid = cleanUid
            lastCoreSuccessAtMs = System.currentTimeMillis()
            lastCoreSucceededForGamification = AppBootstrapHelper.SEC_GAMIFICATION !in merged.erroredSections
            lastCoreSucceededForGroups = AppBootstrapHelper.SEC_GROUPS !in merged.erroredSections
            lastCoreSucceededForSupport = AppBootstrapHelper.SEC_SUPPORT !in merged.erroredSections
            true
        }
    }

    /**
     * Fetches on-demand extra sections (`missions`, `language_pass`, `referral`, `chests`)
     * via `app_bootstrap(p_known, p_extra)` only when those screens open.
     */
    suspend fun runExtraBootstrap(
        context: Context,
        sections: List<String>,
        authViewModel: AuthViewModel? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val cleanUid = SupabaseSessionManager.getUserId(appCtx)?.trim().orEmpty()
        val extraRequested = sections.filter { it in AppBootstrapHelper.EXTRA_SECTIONS }.distinct()
        if (cleanUid.isBlank() || extraRequested.isEmpty()) return@withContext false

        // Hydrate any cached extra sections immediately before hitting the network
        val initialCache = mutex.withLock {
            loadCacheLocked(appCtx, cleanUid)
            cachedData
        }
        val cachedExtras = initialCache.filterKeys { it in extraRequested }
        if (cachedExtras.isNotEmpty()) {
            applySections(appCtx, cleanUid, authViewModel, cachedExtras, cachedExtras.keys)
        }

        mutex.withLock {
            loadCacheLocked(appCtx, cleanUid)
            val known = AppBootstrapHelper.buildKnownMap(cachedVersions, cachedData, extraRequested)
            val parsed = executeBootstrapRpc(appCtx, known, extraRequested)

            if (parsed == null) {
                if (BuildConfig.DEBUG) {
                    Log.w(TAG, "app_bootstrap extra=$extraRequested failed; falling back to legacy RPCs")
                }
                fallbackLegacySections(appCtx, cleanUid, authViewModel, extraRequested.toSet())
                return@withContext false
            }

            val merged = AppBootstrapHelper.merge(
                cachedVersions = cachedVersions,
                cachedData = cachedData,
                response = parsed,
                requestedSections = AppBootstrapHelper.CORE_SECTIONS + extraRequested
            )

            persistCacheLocked(appCtx, cleanUid, merged.versions, merged.data)

            if (merged.changedSections.isNotEmpty()) {
                applySections(appCtx, cleanUid, authViewModel, merged.changedSections, merged.changedSections.keys)
            }

            val erroredExtras = merged.erroredSections.filter { it in extraRequested }.toSet()
            if (erroredExtras.isNotEmpty()) {
                fallbackLegacySections(appCtx, cleanUid, authViewModel, erroredExtras)
            }
            true
        }
    }

    /**
     * Clears both cached data and versions (in-memory + SharedPreferences).
     * Called on logout, remote sign-out, or account switch.
     */
    fun clear(context: Context? = null) {
        loadedUid = null
        cachedVersions = emptyMap()
        cachedData = emptyMap()
        lastCoreSuccessUid = null
        lastCoreSuccessAtMs = 0L
        lastCoreSucceededForGamification = false
        lastCoreSucceededForGroups = false
        lastCoreSucceededForSupport = false
        if (context != null) {
            runCatching {
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .apply()
            }
        }
    }

    private suspend fun executeBootstrapRpc(
        appCtx: Context,
        known: Map<String, String>,
        extra: List<String>
    ): AppBootstrapHelper.BootstrapResponse? {
        return withTimeoutOrNull(RPC_TIMEOUT_MS) {
            try {
                SupabaseSessionManager.ensureActiveSession(appCtx)
                var bearer = SupabaseSessionManager.getAuthenticatedBearerToken(appCtx)
                    ?: return@withTimeoutOrNull null
                var resp = SupabaseClient.api.appBootstrapRpc(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = bearer,
                    body = AppBootstrapRequest(p_known = known, p_extra = extra)
                )
                if (resp.code() == 401) {
                    SupabaseSessionManager.forceRefreshSession(appCtx)
                    bearer = SupabaseSessionManager.getAuthenticatedBearerToken(appCtx)
                        ?: return@withTimeoutOrNull null
                    resp = SupabaseClient.api.appBootstrapRpc(
                        apiKey = BuildConfig.SUPABASE_ANON_KEY,
                        auth = bearer,
                        body = AppBootstrapRequest(p_known = known, p_extra = extra)
                    )
                }
                if (!resp.isSuccessful) {
                    if (BuildConfig.DEBUG) {
                        Log.w(TAG, "app_bootstrap HTTP ${resp.code()}")
                    }
                    return@withTimeoutOrNull null
                }
                val raw = resp.body()?.string().orEmpty()
                AppBootstrapHelper.parseResponse(raw)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) {
                    Log.w(TAG, "app_bootstrap exception: ${e.javaClass.simpleName}")
                }
                null
            }
        }
    }

    private fun loadCacheLocked(appCtx: Context, uid: String) {
        if (loadedUid != null && loadedUid.equals(uid, ignoreCase = true)) {
            return
        }
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedUid = prefs.getString(KEY_UID, "").orEmpty()
        if (!storedUid.equals(uid, ignoreCase = true)) {
            // Account switch or first run: wipe previous account's data AND versions immediately
            prefs.edit().clear().apply()
            loadedUid = uid
            cachedVersions = emptyMap()
            cachedData = emptyMap()
            lastCoreSuccessUid = null
            lastCoreSuccessAtMs = 0L
            lastCoreSucceededForGamification = false
            lastCoreSucceededForGroups = false
            lastCoreSucceededForSupport = false
            return
        }
        loadedUid = uid
        cachedVersions = AppBootstrapHelper.parseStringMap(prefs.getString(KEY_VERSIONS_JSON, null))
        cachedData = AppBootstrapHelper.parseStringMap(prefs.getString(KEY_DATA_JSON, null))
    }

    private fun persistCacheLocked(
        appCtx: Context,
        uid: String,
        versions: Map<String, String>,
        data: Map<String, String>
    ) {
        loadedUid = uid
        cachedVersions = versions
        cachedData = data
        runCatching {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_UID, uid)
                .putString(KEY_VERSIONS_JSON, AppBootstrapHelper.serializeStringMap(versions))
                .putString(KEY_DATA_JSON, AppBootstrapHelper.serializeStringMap(data))
                .apply()
        }
    }

    private suspend fun applySections(
        appCtx: Context,
        uid: String,
        authViewModel: AuthViewModel?,
        data: Map<String, String>,
        sections: Set<String>
    ) {
        for (section in sections) {
            val raw = data[section] ?: continue
            try {
                when (section) {
                    AppBootstrapHelper.SEC_FLAGS -> AppFlagsRepository.applyBootstrapJson(appCtx, raw)
                    AppBootstrapHelper.SEC_MODERATION -> {
                        val mod = ModerationManager.parseModerationRowsJson(raw, uid)
                        authViewModel?.setModerationStatus(mod)
                    }
                    AppBootstrapHelper.SEC_ACCOUNT_REVIEW -> {
                        authViewModel?.applyBootstrapAccountReviewJson(raw)
                    }
                    AppBootstrapHelper.SEC_BAN -> {
                        DeviceBanManager.applyBootstrapBanStatusJson(appCtx, uid, raw)
                    }
                    AppBootstrapHelper.SEC_DELETION -> {
                        authViewModel?.applyBootstrapDeletionJson(appCtx, raw)
                    }
                    AppBootstrapHelper.SEC_SUPPORT -> {
                        SupportChatManager.applyBootstrapSessionJson(appCtx, raw)
                    }
                    AppBootstrapHelper.SEC_GHOST -> {
                        GhostModeRepository.applyBootstrapJson(appCtx, uid, raw)
                    }
                    AppBootstrapHelper.SEC_GAMIFICATION -> {
                        GamificationRepository.applyBootstrapJson(raw, uid)
                    }
                    AppBootstrapHelper.SEC_LEVELS -> {
                        LevelRepository.applyBootstrapJson(raw, uid)
                    }
                    AppBootstrapHelper.SEC_COSMETICS -> {
                        CosmeticsManager.applyBootstrapJson(appCtx, uid, raw)
                    }
                    AppBootstrapHelper.SEC_GROUPS -> {
                        GroupChatRepository.applyBootstrapGroupsJson(appCtx, uid, raw)
                    }
                    AppBootstrapHelper.SEC_ACTIVE_CALL -> {
                        DirectCallManager.applyBootstrapActiveCallJson(appCtx, raw)
                    }
                    AppBootstrapHelper.SEC_UNREAD_NOTIFICATIONS -> {
                        AppBootstrapHelper.parseUnreadCount(raw)?.let { count ->
                            NotificationsManager.applyBootstrapUnreadCount(uid, count)
                        }
                    }
                    AppBootstrapHelper.SEC_MISSIONS -> {
                        MissionsAndPassRepository.applyBootstrapMissionsJson(raw)
                    }
                    AppBootstrapHelper.SEC_LANGUAGE_PASS -> {
                        MissionsAndPassRepository.applyBootstrapLanguagePassJson(raw)
                    }
                    AppBootstrapHelper.SEC_REFERRAL -> {
                        AchievementsChestReferralRepository.applyBootstrapReferralJson(raw)
                    }
                    AppBootstrapHelper.SEC_CHESTS -> {
                        AchievementsChestReferralRepository.applyBootstrapChestsJson(raw)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (BuildConfig.DEBUG) {
                    Log.w(TAG, "Failed to apply bootstrap section=$section: ${t.javaClass.simpleName}")
                }
            }
        }
    }

    private suspend fun fallbackLegacySections(
        appCtx: Context,
        uid: String,
        authViewModel: AuthViewModel?,
        sections: Set<String>
    ) = coroutineScope {
        sections.map { section ->
            async {
                try {
                    when (section) {
                        AppBootstrapHelper.SEC_FLAGS -> AppFlagsRepository.refresh(appCtx)
                        AppBootstrapHelper.SEC_MODERATION -> authViewModel?.refreshModerationStatusOnly(appCtx)
                        AppBootstrapHelper.SEC_ACCOUNT_REVIEW -> authViewModel?.checkAccountReview(appCtx)
                        AppBootstrapHelper.SEC_BAN -> DeviceBanManager.checkBanStatusFallback(appCtx)
                        AppBootstrapHelper.SEC_DELETION -> authViewModel?.checkDeletionStatus(appCtx)
                        AppBootstrapHelper.SEC_SUPPORT -> SupportChatManager.fetchSupportSession(appCtx, force = true)
                        AppBootstrapHelper.SEC_GHOST -> GhostModeRepository.refresh(appCtx)
                        AppBootstrapHelper.SEC_GAMIFICATION -> GamificationRepository.refreshMyGamification(appCtx)
                        AppBootstrapHelper.SEC_LEVELS -> LevelRepository.requestLevel(appCtx, uid)
                        AppBootstrapHelper.SEC_COSMETICS -> CosmeticsManager.refreshMyCosmetics(appCtx, uid)
                        AppBootstrapHelper.SEC_GROUPS -> GroupChatRepository.syncUserGroups(appCtx, force = true)
                        AppBootstrapHelper.SEC_ACTIVE_CALL -> DirectCallManager.syncActiveCallOnStart(appCtx)
                        AppBootstrapHelper.SEC_UNREAD_NOTIFICATIONS -> NotificationsManager.fetchNotifications(appCtx)
                        AppBootstrapHelper.SEC_MISSIONS -> MissionsAndPassRepository.refreshDailyMissions(appCtx)
                        AppBootstrapHelper.SEC_LANGUAGE_PASS -> MissionsAndPassRepository.refreshLanguagePass(appCtx)
                        AppBootstrapHelper.SEC_REFERRAL -> AchievementsChestReferralRepository.refreshMyReferral(appCtx)
                        AppBootstrapHelper.SEC_CHESTS -> AchievementsChestReferralRepository.refreshMyChests(appCtx)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {}
            }
        }.awaitAll()
    }
}
