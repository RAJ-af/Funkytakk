package com.example

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

data class AppFlags(
    val coinStoreEnabled: Boolean = false,
    val vipEnabled: Boolean = false,
    val minSupportedVersionCode: Int = 0,
    val screenShareEnabled: Boolean = false,
    val callsEnabled: Boolean = false,
    val roomGamesEnabled: Boolean = false,
    val cloudBackupEnabled: Boolean = false,
    val zeroPinBackupEnabled: Boolean = false,
    val chatAblyEnabled: Boolean = false,
    val chatR2MediaEnabled: Boolean = false,
    val gamesHubEnabled: Boolean = false,
    val gamesHubUrl: String = "",
    val roomThemesEnabled: Boolean = false,
    val roomSongsEnabled: Boolean = true
)

/**
 * Reads remote feature/release flags from Supabase `get_app_flags` RPC (anon-readable, pre-login).
 *
 * Security & fail-closed guarantees:
 * - Defaults to `AppFlags(coinStoreEnabled = false, vipEnabled = false, minSupportedVersionCode = 0, screenShareEnabled = false, callsEnabled = false, roomGamesEnabled = false, cloudBackupEnabled = false)`.
 * - Fails closed on network failure, 3s timeout, unexpected payload, or missing/non-typed keys.
 * - Caches the last valid server payload in SharedPreferences (`app_flags_cache`) for immediate cold-start reads.
 * - Debug overrides are compiled/applied ONLY when `BuildConfig.DEBUG` is true and never exist in release UI.
 */
object AppFlagsRepository {
    private const val TAG = "AppFlagsRepository"
    private const val PREFS_NAME = "app_flags_cache"
    private const val KEY_HAS_CACHED = "has_cached"
    private const val KEY_COIN_STORE = "coin_store_enabled"
    private const val KEY_VIP = "vip_enabled"
    private const val KEY_MIN_VERSION = "min_supported_version_code"
    private const val KEY_SCREEN_SHARE = "screen_share_enabled"
    private const val KEY_CALLS = "calls_enabled"
    private const val KEY_ROOM_GAMES = "room_games_enabled"
    private const val KEY_CLOUD_BACKUP = "cloud_backup_enabled"
    private const val KEY_ZERO_PIN_BACKUP = "zero_pin_backup_enabled"
    private const val KEY_CHAT_ABLY = "chat_ably_enabled"
    private const val KEY_CHAT_R2_MEDIA = "chat_r2_media_enabled"
    private const val KEY_GAMES_HUB = "games_hub_enabled"
    private const val KEY_GAMES_HUB_URL = "games_hub_url"
    private const val KEY_ROOM_THEMES = "room_themes_enabled"
    private const val KEY_ROOM_SONGS = "room_songs_enabled"
    private const val STALE_AFTER_MS = 10L * 60L * 1000L
    private const val RPC_TIMEOUT_MS = 3000L

    const val UPDATE_URL = "https://funkytalk.app/download" // TODO: replace with release download URL

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + com.example.util.networkOnlyExceptionHandler(TAG)
    )
    private val refreshMutex = Mutex()

    @Volatile
    private var initialized = false

    @Volatile
    private var lastFetchAtMs: Long = 0L

    @Volatile
    private var serverFlags = AppFlags()

    // Debug-only overrides (never settable or active in release builds)
    @Volatile
    private var debugOverrideCoinStore: Boolean? = null

    @Volatile
    private var debugOverrideVip: Boolean? = null

    @Volatile
    private var debugOverrideMinVersion: Int? = null

    @Volatile
    private var debugOverrideScreenShare: Boolean? = null

    @Volatile
    private var debugOverrideCalls: Boolean? = null

    @Volatile
    private var debugOverrideRoomGames: Boolean? = null

    @Volatile
    private var debugOverrideCloudBackup: Boolean? = null

    @Volatile
    private var debugOverrideZeroPinBackup: Boolean? = null

    @Volatile
    private var debugOverrideChatAbly: Boolean? = null

    @Volatile
    private var debugOverrideChatR2Media: Boolean? = null

    @Volatile
    private var debugOverrideGamesHub: Boolean? = null

    private val _flags = MutableStateFlow(AppFlags())
    val flags: StateFlow<AppFlags> = _flags.asStateFlow()

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getBoolean(KEY_HAS_CACHED, false)) {
                serverFlags = AppFlags(
                    coinStoreEnabled = prefs.getBoolean(KEY_COIN_STORE, false),
                    vipEnabled = prefs.getBoolean(KEY_VIP, false),
                    minSupportedVersionCode = prefs.getInt(KEY_MIN_VERSION, 0).coerceAtLeast(0),
                    screenShareEnabled = prefs.getBoolean(KEY_SCREEN_SHARE, false),
                    callsEnabled = prefs.getBoolean(KEY_CALLS, false),
                    roomGamesEnabled = prefs.getBoolean(KEY_ROOM_GAMES, false),
                    cloudBackupEnabled = prefs.getBoolean(KEY_CLOUD_BACKUP, false),
                    zeroPinBackupEnabled = prefs.getBoolean(KEY_ZERO_PIN_BACKUP, false),
                    chatAblyEnabled = prefs.getBoolean(KEY_CHAT_ABLY, false),
                    chatR2MediaEnabled = prefs.getBoolean(KEY_CHAT_R2_MEDIA, false),
                    gamesHubEnabled = prefs.getBoolean(KEY_GAMES_HUB, false),
                    gamesHubUrl = prefs.getString(KEY_GAMES_HUB_URL, "").orEmpty(),
                    roomThemesEnabled = prefs.getBoolean(KEY_ROOM_THEMES, false),
                    roomSongsEnabled = prefs.getBoolean(KEY_ROOM_SONGS, true)
                )
                publishEffectiveFlags()
            } else {
                serverFlags = AppFlags()
                publishEffectiveFlags()
            }
            initialized = true
        }
    }

    fun refreshAsync(context: Context) {
        val appContext = context.applicationContext
        init(appContext)
        scope.launch {
            refresh(appContext)
        }
    }

    fun refreshIfStale(context: Context) {
        val appContext = context.applicationContext
        init(appContext)
        val now = System.currentTimeMillis()
        if (lastFetchAtMs == 0L || (now - lastFetchAtMs) > STALE_AFTER_MS) {
            scope.launch {
                refresh(appContext)
            }
        }
    }

    suspend fun refresh(context: Context): AppFlags {
        val appContext = context.applicationContext
        init(appContext)
        return refreshMutex.withLock {
            val fetched = withTimeoutOrNull(RPC_TIMEOUT_MS) {
                try {
                    val response = SupabaseClient.api.getAppFlags(
                        apiKey = BuildConfig.SUPABASE_ANON_KEY,
                        auth = "Bearer ${BuildConfig.SUPABASE_ANON_KEY}"
                    )
                    if (!response.isSuccessful) {
                        if (BuildConfig.DEBUG) {
                            Log.w(TAG, "get_app_flags returned HTTP ${response.code()}; failing closed")
                        }
                        return@withTimeoutOrNull null
                    }
                    val raw = response.body()?.string()?.trim().orEmpty()
                    parseFlagsJson(raw)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (BuildConfig.DEBUG) {
                        Log.w(TAG, "get_app_flags failed: ${e.javaClass.simpleName}; failing closed")
                    }
                    null
                }
            }

            if (fetched != null) {
                saveAndPublishFlags(appContext, fetched)
            } else {
                // Fail closed when RPC fails, times out, or returns an unexpected payload.
                serverFlags = AppFlags()
            }
            publishEffectiveFlags()
            _flags.value
        }
    }

    /**
     * Hydrates remote flags from `app_bootstrap` without issuing a redundant `get_app_flags` RPC.
     */
    fun applyBootstrapJson(context: Context, rawJson: String): Boolean {
        val appContext = context.applicationContext
        init(appContext)
        val parsed = parseFlagsJson(rawJson) ?: return false
        saveAndPublishFlags(appContext, parsed)
        return true
    }

    private fun saveAndPublishFlags(appContext: Context, fetched: AppFlags) {
        serverFlags = fetched
        lastFetchAtMs = System.currentTimeMillis()
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HAS_CACHED, true)
            .putBoolean(KEY_COIN_STORE, fetched.coinStoreEnabled)
            .putBoolean(KEY_VIP, fetched.vipEnabled)
            .putInt(KEY_MIN_VERSION, fetched.minSupportedVersionCode)
            .putBoolean(KEY_SCREEN_SHARE, fetched.screenShareEnabled)
            .putBoolean(KEY_CALLS, fetched.callsEnabled)
            .putBoolean(KEY_ROOM_GAMES, fetched.roomGamesEnabled)
            .putBoolean(KEY_CLOUD_BACKUP, fetched.cloudBackupEnabled)
            .putBoolean(KEY_ZERO_PIN_BACKUP, fetched.zeroPinBackupEnabled)
            .putBoolean(KEY_CHAT_ABLY, fetched.chatAblyEnabled)
            .putBoolean(KEY_CHAT_R2_MEDIA, fetched.chatR2MediaEnabled)
            .putBoolean(KEY_GAMES_HUB, fetched.gamesHubEnabled)
            .putString(KEY_GAMES_HUB_URL, fetched.gamesHubUrl)
            .putBoolean(KEY_ROOM_THEMES, fetched.roomThemesEnabled)
            .putBoolean(KEY_ROOM_SONGS, fetched.roomSongsEnabled)
            .apply()
        publishEffectiveFlags()
    }

    internal fun parseFlagsJson(raw: String): AppFlags? {
        if (raw.isBlank() || !raw.startsWith("{")) return null
        return try {
            val obj = JSONObject(raw)
            val coinStore = when (val v = obj.opt(KEY_COIN_STORE)) {
                is Boolean -> v
                else -> false
            }
            val vip = when (val v = obj.opt(KEY_VIP)) {
                is Boolean -> v
                else -> false
            }
            val minVersion = when (val v = obj.opt(KEY_MIN_VERSION)) {
                is Number -> v.toInt().coerceAtLeast(0)
                else -> 0
            }
            val screenShare = when (val v = obj.opt(KEY_SCREEN_SHARE)) {
                is Boolean -> v
                else -> false
            }
            val calls = when (val v = obj.opt(KEY_CALLS)) {
                is Boolean -> v
                else -> false
            }
            val roomGames = when (val v = obj.opt(KEY_ROOM_GAMES)) {
                is Boolean -> v
                else -> false
            }
            val cloudBackup = when (val v = obj.opt(KEY_CLOUD_BACKUP)) {
                is Boolean -> v
                else -> false
            }
            val zeroPinBackup = when (val v = obj.opt(KEY_ZERO_PIN_BACKUP)) {
                is Boolean -> v
                else -> false
            }
            val chatAbly = when (val v = obj.opt(KEY_CHAT_ABLY)) {
                is Boolean -> v
                else -> false
            }
            val chatR2Media = when (val v = obj.opt(KEY_CHAT_R2_MEDIA)) {
                is Boolean -> v
                else -> false
            }
            val gamesHub = when (val v = obj.opt(KEY_GAMES_HUB)) {
                is Boolean -> v
                is String -> v.equals("true", ignoreCase = true)
                else -> false
            }
            val gamesHubUrl = obj.optString(KEY_GAMES_HUB_URL, "").trim().let {
                if (it == "null") "" else it
            }
            val roomThemes = when (val v = obj.opt(KEY_ROOM_THEMES)) {
                is Boolean -> v
                is String -> v.equals("true", ignoreCase = true)
                else -> false
            }
            val roomSongs = when (val v = obj.opt(KEY_ROOM_SONGS)) {
                is Boolean -> v
                is String -> v.equals("true", ignoreCase = true)
                else -> true
            }
            AppFlags(
                coinStoreEnabled = coinStore,
                vipEnabled = vip,
                minSupportedVersionCode = minVersion,
                screenShareEnabled = screenShare,
                callsEnabled = calls,
                roomGamesEnabled = roomGames,
                cloudBackupEnabled = cloudBackup,
                zeroPinBackupEnabled = zeroPinBackup,
                chatAblyEnabled = chatAbly,
                chatR2MediaEnabled = chatR2Media,
                gamesHubEnabled = gamesHub,
                gamesHubUrl = gamesHubUrl,
                roomThemesEnabled = roomThemes,
                roomSongsEnabled = roomSongs
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun publishEffectiveFlags() {
        _flags.value = if (BuildConfig.DEBUG) {
            AppFlags(
                coinStoreEnabled = debugOverrideCoinStore ?: serverFlags.coinStoreEnabled,
                vipEnabled = debugOverrideVip ?: serverFlags.vipEnabled,
                minSupportedVersionCode = debugOverrideMinVersion ?: serverFlags.minSupportedVersionCode,
                screenShareEnabled = debugOverrideScreenShare ?: serverFlags.screenShareEnabled,
                callsEnabled = debugOverrideCalls ?: serverFlags.callsEnabled,
                roomGamesEnabled = debugOverrideRoomGames ?: serverFlags.roomGamesEnabled,
                cloudBackupEnabled = debugOverrideCloudBackup ?: serverFlags.cloudBackupEnabled,
                zeroPinBackupEnabled = debugOverrideZeroPinBackup ?: serverFlags.zeroPinBackupEnabled,
                chatAblyEnabled = debugOverrideChatAbly ?: serverFlags.chatAblyEnabled,
                chatR2MediaEnabled = debugOverrideChatR2Media ?: serverFlags.chatR2MediaEnabled,
                gamesHubEnabled = debugOverrideGamesHub ?: serverFlags.gamesHubEnabled,
                gamesHubUrl = serverFlags.gamesHubUrl,
                roomThemesEnabled = serverFlags.roomThemesEnabled,
                roomSongsEnabled = serverFlags.roomSongsEnabled
            )
        } else {
            serverFlags
        }
    }

    // -------------------------------------------------------------------------
    // Debug-only overrides (no-op in release builds)
    // -------------------------------------------------------------------------
    fun setDebugCoinStoreOverride(enabled: Boolean?) {
        if (!BuildConfig.DEBUG) return
        debugOverrideCoinStore = enabled
        publishEffectiveFlags()
    }

    fun setDebugVipOverride(enabled: Boolean?) {
        if (!BuildConfig.DEBUG) return
        debugOverrideVip = enabled
        publishEffectiveFlags()
    }

    fun setDebugMinVersionOverride(versionCode: Int?) {
        if (!BuildConfig.DEBUG) return
        debugOverrideMinVersion = versionCode?.coerceAtLeast(0)
        publishEffectiveFlags()
    }

    fun setDebugScreenShareOverride(enabled: Boolean?) {
        if (!BuildConfig.DEBUG) return
        debugOverrideScreenShare = enabled
        publishEffectiveFlags()
    }

    fun setDebugCallsOverride(enabled: Boolean?) {
        if (!BuildConfig.DEBUG) return
        debugOverrideCalls = enabled
        publishEffectiveFlags()
    }

    fun setDebugRoomGamesOverride(enabled: Boolean?) {
        if (!BuildConfig.DEBUG) return
        debugOverrideRoomGames = enabled
        publishEffectiveFlags()
    }

    fun setDebugCloudBackupOverride(enabled: Boolean?) {
        if (!BuildConfig.DEBUG) return
        debugOverrideCloudBackup = enabled
        publishEffectiveFlags()
    }

    fun setDebugZeroPinBackupOverride(enabled: Boolean?) {
        if (!BuildConfig.DEBUG) return
        debugOverrideZeroPinBackup = enabled
        publishEffectiveFlags()
    }

    fun setDebugChatAblyOverride(enabled: Boolean?) {
        if (!BuildConfig.DEBUG) return
        debugOverrideChatAbly = enabled
        publishEffectiveFlags()
    }

    fun setDebugChatR2MediaOverride(enabled: Boolean?) {
        if (!BuildConfig.DEBUG) return
        debugOverrideChatR2Media = enabled
        publishEffectiveFlags()
    }

    fun setDebugGamesHubOverride(enabled: Boolean?) {
        if (!BuildConfig.DEBUG) return
        debugOverrideGamesHub = enabled
        publishEffectiveFlags()
    }

    fun hasDebugOverrides(): Boolean {
        if (!BuildConfig.DEBUG) return false
        return debugOverrideCoinStore != null ||
            debugOverrideVip != null ||
            debugOverrideMinVersion != null ||
            debugOverrideScreenShare != null ||
            debugOverrideCalls != null ||
            debugOverrideRoomGames != null ||
            debugOverrideCloudBackup != null ||
            debugOverrideZeroPinBackup != null ||
            debugOverrideChatAbly != null ||
            debugOverrideChatR2Media != null ||
            debugOverrideGamesHub != null
    }

    fun clearDebugOverrides() {
        if (!BuildConfig.DEBUG) return
        debugOverrideCoinStore = null
        debugOverrideVip = null
        debugOverrideMinVersion = null
        debugOverrideScreenShare = null
        debugOverrideCalls = null
        debugOverrideRoomGames = null
        debugOverrideCloudBackup = null
        debugOverrideZeroPinBackup = null
        debugOverrideChatAbly = null
        debugOverrideChatR2Media = null
        debugOverrideGamesHub = null
        publishEffectiveFlags()
    }
}
