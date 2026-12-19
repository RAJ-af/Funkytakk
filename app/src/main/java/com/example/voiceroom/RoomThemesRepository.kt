package com.example.voiceroom

import android.content.Context
import android.util.Log
import androidx.compose.ui.graphics.Color
import com.example.BuildConfig
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.ui.screens.RoomTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class RoomThemeEffect(val slug: String) {
    NONE("none"),
    STARS("stars"),
    AURORA("aurora"),
    BUBBLES("bubbles"),
    SNOW("snow"),
    FIREFLIES("fireflies"),
    EMBERS("embers"),
    HEARTS("hearts");

    companion object {
        fun fromSlug(raw: String?): RoomThemeEffect {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.slug == normalized } ?: NONE
        }
    }
}

data class ServerRoomThemeConfig(
    val version: Int = 1,
    val gradientAngleDegrees: Float = 160f,
    val colors: List<Color> = listOf(Color(0xFF0F0C29), Color(0xFF302B63), Color(0xFF24243E)),
    val accentColor: Color = Color(0xFF8E7CFF),
    val seatRingColor: Color = Color(0xFFC3B8FF),
    val isLightText: Boolean = true,
    val effect: RoomThemeEffect = RoomThemeEffect.STARS,
    val effectIntensity: Float = 0.6f
)

data class ServerRoomTheme(
    val key: String,
    val name: String,
    val sortOrder: Int,
    val isActive: Boolean = true,
    val isPremium: Boolean = false,
    val config: ServerRoomThemeConfig = ServerRoomThemeConfig()
) {
    fun toUiRoomTheme(): RoomTheme {
        val primaryStart = config.colors.firstOrNull() ?: Color(0xFF0F0C29)
        val primaryEnd = config.colors.lastOrNull() ?: Color(0xFF24243E)
        val isDark = config.isLightText
        val cardBg = if (isDark) Color(0xFF0B101E).copy(alpha = 0.56f) else Color.White.copy(alpha = 0.78f)
        val cardBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFF0F172A).copy(alpha = 0.12f)
        val primaryText = if (isDark) Color.White else Color(0xFF0F172A)
        val secondaryText = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569)
        val chatBubbleBg = if (isDark) Color(0xFF0B101E).copy(alpha = 0.58f) else Color.White.copy(alpha = 0.84f)
        val chatBubbleText = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
        return RoomTheme(
            name = name,
            description = key,
            isDark = isDark,
            startColor = primaryStart,
            endColor = primaryEnd,
            themeColor = config.accentColor,
            accentColor = config.accentColor,
            bgImageResId = null,
            secondaryGlowColor = config.seatRingColor,
            cardBgColor = cardBg,
            cardBorderColor = cardBorder,
            primaryTextColor = primaryText,
            secondaryTextColor = secondaryText,
            chatBubbleBg = chatBubbleBg,
            chatBubbleText = chatBubbleText,
            isStarryNight = false,
            isNeonLuxe = false
        )
    }
}

data class RoomThemeAccess(
    val premiumRequiresVip: Boolean = false,
    val canUsePremium: Boolean = true
) {
    val shouldLockPremium: Boolean
        get() = premiumRequiresVip && !canUsePremium
}

sealed class ThemeChangeError(val toastMessage: String?, val shouldCloseSheet: Boolean = false) {
    data object TooFast : ThemeChangeError("Slow down a little")
    data object NotHost : ThemeChangeError("Only the host can change the theme")
    data object VipRequired : ThemeChangeError("Premium themes are for VIP hosts")
    data object RoomEnded : ThemeChangeError(null, shouldCloseSheet = true)
    data object Other : ThemeChangeError("Could not change theme")
}

object RoomThemesRepository {
    private const val TAG = "RoomThemesRepository"
    private const val PREFS_NAME = "room_themes_cache"
    private const val KEY_CATALOG_JSON = "catalog_json"
    const val DEFAULT_THEME_KEY = "default"

    val DEFAULT_THEME = ServerRoomTheme(
        key = DEFAULT_THEME_KEY,
        name = "Default",
        sortOrder = 0,
        isActive = true,
        isPremium = false,
        config = ServerRoomThemeConfig(
            version = 1,
            gradientAngleDegrees = 160f,
            colors = listOf(Color(0xFF0B1120), Color(0xFF172038), Color(0xFF070A12)),
            accentColor = Color(0xFF60A5FA),
            seatRingColor = Color(0xFF93C5FD),
            isLightText = true,
            effect = RoomThemeEffect.STARS,
            effectIntensity = 0.5f
        )
    )

    private val mutex = Mutex()
    @Volatile
    private var initialized = false

    private val _themes = MutableStateFlow(listOf(DEFAULT_THEME))
    val themes: StateFlow<List<ServerRoomTheme>> = _themes.asStateFlow()

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cached = prefs.getString(KEY_CATALOG_JSON, null)
            val parsed = parseCatalogJson(cached)
            if (parsed.isNotEmpty()) {
                _themes.value = parsed
            }
            initialized = true
        }
    }

    fun resolveTheme(themeKey: String?, catalog: List<ServerRoomTheme> = _themes.value): ServerRoomTheme {
        val target = themeKey?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: DEFAULT_THEME_KEY
        return catalog.firstOrNull { it.key.equals(target, ignoreCase = true) }
            ?: catalog.firstOrNull { it.key.equals(DEFAULT_THEME_KEY, ignoreCase = true) }
            ?: DEFAULT_THEME
    }

    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun refreshAsync(context: Context) {
        val appCtx = context.applicationContext
        init(appCtx)
        refreshScope.launch {
            refreshThemes(appCtx)
        }
    }

    suspend fun refreshThemes(context: Context): List<ServerRoomTheme> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        init(appCtx)
        mutex.withLock {
            try {
                val bearer = SupabaseSessionManager.getAuthenticatedBearerToken(appCtx)
                    ?: "Bearer ${BuildConfig.SUPABASE_ANON_KEY}"
                val response = SupabaseClient.api.getRoomThemes(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = bearer
                )
                if (response.isSuccessful) {
                    val raw = response.body()?.string().orEmpty()
                    val parsed = parseCatalogJson(raw)
                    if (parsed.isNotEmpty()) {
                        _themes.value = parsed
                        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_CATALOG_JSON, raw)
                            .apply()
                    }
                } else if (BuildConfig.DEBUG) {
                    Log.w(TAG, "getRoomThemes HTTP ${response.code()}")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) {
                    Log.w(TAG, "refreshThemes failed: ${e.message}")
                }
            }
            _themes.value
        }
    }

    suspend fun fetchRoomThemeAccess(context: Context): RoomThemeAccess = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext RoomThemeAccess()
            val response = SupabaseClient.api.getRoomThemeAccessRpc(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = bearer
            )
            if (!response.isSuccessful) return@withContext RoomThemeAccess()
            val raw = response.body()?.string().orEmpty()
            parseThemeAccessJson(raw)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "fetchRoomThemeAccess failed: ${e.message}")
            }
            RoomThemeAccess()
        }
    }

    sealed class SetThemeResult {
        data class Success(val themeKey: String) : SetThemeResult()
        data class Failure(val error: ThemeChangeError) : SetThemeResult()
    }

    suspend fun setRoomTheme(
        context: Context,
        roomId: String,
        themeKey: String
    ): SetThemeResult = withContext(Dispatchers.IO) {
        if (!SupabaseSessionManager.isValidUuid(roomId) || themeKey.isBlank()) {
            return@withContext SetThemeResult.Failure(ThemeChangeError.Other)
        }
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext SetThemeResult.Failure(ThemeChangeError.Other)
            val response = SupabaseClient.api.setRoomThemeRpc(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = bearer,
                body = mapOf(
                    "p_room_id" to roomId,
                    "p_theme_key" to themeKey
                )
            )
            if (response.isSuccessful) {
                val raw = response.body()?.string().orEmpty()
                val appliedKey = runCatching {
                    JSONObject(raw).optString("theme_key", themeKey).ifBlank { themeKey }
                }.getOrDefault(themeKey)
                SetThemeResult.Success(appliedKey)
            } else {
                val errBody = runCatching { response.errorBody()?.string() }.getOrNull()
                SetThemeResult.Failure(mapSetRoomThemeError(errBody))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "setRoomTheme failed: ${e.message}")
            }
            SetThemeResult.Failure(ThemeChangeError.Other)
        }
    }

    internal fun parseCatalogJson(raw: String?): List<ServerRoomTheme> {
        if (raw.isNullOrBlank() || !raw.trim().startsWith("[")) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<ServerRoomTheme>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("key", "").trim()
                if (key.isEmpty()) continue
                val name = obj.optString("name", key).trim().ifEmpty { key }
                val sortOrder = obj.optInt("sort_order", i)
                val isActive = if (obj.has("is_active") && !obj.isNull("is_active")) {
                    obj.optBoolean("is_active", true)
                } else true
                if (!isActive) continue
                val isPremium = obj.optBoolean("is_premium", false)
                val configRaw = when (val c = obj.opt("config")) {
                    is JSONObject -> c.toString()
                    is String -> c
                    else -> null
                }
                result.add(
                    ServerRoomTheme(
                        key = key,
                        name = name,
                        sortOrder = sortOrder,
                        isActive = true,
                        isPremium = isPremium,
                        config = parseThemeConfig(configRaw)
                    )
                )
            }
            result.sortedBy { it.sortOrder }
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseThemeConfig(rawJson: String?): ServerRoomThemeConfig {
        val fallback = DEFAULT_THEME.config
        if (rawJson.isNullOrBlank() || !rawJson.trim().startsWith("{")) return fallback
        return try {
            val obj = JSONObject(rawJson)
            val version = obj.optInt("version", 1)
            val bgObj = obj.optJSONObject("background")
            val angle = bgObj?.optDouble("angle", 160.0)?.toFloat()?.takeIf { it.isFinite() } ?: 160f
            val colorsArray = bgObj?.optJSONArray("colors")
            val parsedColors = mutableListOf<Color>()
            if (colorsArray != null) {
                for (i in 0 until minOf(colorsArray.length(), 4)) {
                    parseHexColor(colorsArray.optString(i, ""))?.let { parsedColors.add(it) }
                }
            }
            val safeColors = if (parsedColors.size >= 2) parsedColors else fallback.colors
            val accent = parseHexColor(obj.optString("accent", "")) ?: fallback.accentColor
            val seatRing = parseHexColor(obj.optString("seat_ring", "")) ?: accent
            val textMode = obj.optString("text_mode", "light").trim().lowercase()
            val isLightText = textMode != "dark"
            val effect = RoomThemeEffect.fromSlug(obj.optString("effect", "none"))
            val intensityRaw = obj.optDouble("effect_intensity", 0.6).toFloat()
            val intensity = if (intensityRaw.isFinite()) intensityRaw.coerceIn(0f, 1f) else 0f
            ServerRoomThemeConfig(
                version = version,
                gradientAngleDegrees = angle,
                colors = safeColors,
                accentColor = accent,
                seatRingColor = seatRing,
                isLightText = isLightText,
                effect = effect,
                effectIntensity = intensity
            )
        } catch (_: Exception) {
            fallback
        }
    }

    internal fun parseThemeAccessJson(rawJson: String?): RoomThemeAccess {
        if (rawJson.isNullOrBlank() || !rawJson.trim().startsWith("{")) return RoomThemeAccess()
        return try {
            val obj = JSONObject(rawJson)
            RoomThemeAccess(
                premiumRequiresVip = obj.optBoolean("premium_requires_vip", false),
                canUsePremium = obj.optBoolean("can_use_premium", true)
            )
        } catch (_: Exception) {
            RoomThemeAccess()
        }
    }

    internal fun mapSetRoomThemeError(errorBody: String?): ThemeChangeError {
        val text = errorBody?.lowercase().orEmpty()
        return when {
            text.contains("too_fast") -> ThemeChangeError.TooFast
            text.contains("not_host") -> ThemeChangeError.NotHost
            text.contains("vip_required") -> ThemeChangeError.VipRequired
            text.contains("room_ended") -> ThemeChangeError.RoomEnded
            else -> ThemeChangeError.Other
        }
    }

    internal fun parseHexColor(raw: String?): Color? {
        val clean = raw?.trim()?.removePrefix("#").orEmpty()
        if (clean.length != 6 && clean.length != 8) return null
        return try {
            val value = clean.toLong(16)
            if (clean.length == 6) {
                Color((0xFF000000L or value).toInt())
            } else {
                Color(value.toInt())
            }
        } catch (_: Exception) {
            null
        }
    }
}
