package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max

private const val PREFS_NAME = "funky_talk_prefs"
private const val KEY_APP_DARK_THEME = "app_dark_theme"
private const val KEY_APP_THEME_STYLE = "app_theme_style"
private const val KEY_GRADIENT_PRIMARY_ARGB = "app_gradient_primary_argb"
private const val KEY_GRADIENT_SECONDARY_ARGB = "app_gradient_secondary_argb"
private const val KEY_GRADIENT_USE_SECOND_COLOR = "app_gradient_use_second_color"
private const val KEY_GRADIENT_FLOW_STYLE = "app_gradient_flow_style"
private const val KEY_GRADIENT_GLOW_INTENSITY = "app_gradient_glow_intensity"
private const val KEY_GRADIENT_SURFACE_STYLE = "app_gradient_surface_style"
private const val KEY_NEON_LUXE_DEFAULT_APPLIED_V1 = "app_neon_luxe_default_v1"

// Backup keys for instant 1-tap theme & UI rollback
private const val KEY_BACKUP_EXISTS = "app_theme_backup_exists"
private const val KEY_BACKUP_LABEL = "app_theme_backup_label"
private const val KEY_BACKUP_STYLE = "app_theme_backup_style"
private const val KEY_BACKUP_DARK = "app_theme_backup_dark"
private const val KEY_BACKUP_PRIMARY_ARGB = "app_theme_backup_primary"
private const val KEY_BACKUP_SECONDARY_ARGB = "app_theme_backup_secondary"
private const val KEY_BACKUP_USE_SECOND = "app_theme_backup_use_second"
private const val KEY_BACKUP_FLOW_STYLE = "app_theme_backup_flow"
private const val KEY_BACKUP_GLOW = "app_theme_backup_glow"
private const val KEY_BACKUP_SURFACE = "app_theme_backup_surface"
private const val KEY_BACKUP_UI_MODE = "app_theme_backup_ui_mode"

private const val KEY_EXPERIMENT_UI_MODE = "exp_main_ui_mode"
private const val KEY_EXPERIMENT_HOME = "exp_redesigned_home"
private const val KEY_EXPERIMENT_BOTTOM_BAR = "exp_floating_bottom_bar"
private const val KEY_EXPERIMENT_DISCOVER_CHATS = "exp_redesigned_discover_chats"
private const val KEY_EXPERIMENT_PROFILE = "exp_redesigned_profile"
private const val KEY_EXPERIMENT_OPEN_UI_ISLAND = "exp_open_ui_living_island"
private const val KEY_EXPERIMENT_OPEN_UI_HOME = "exp_open_ui_remixed_home"
private const val KEY_EXPERIMENT_OPEN_UI_DOCK = "exp_open_ui_remixed_dock"
private const val KEY_EXPERIMENT_OPEN_UI_CARDS = "exp_open_ui_remixed_cards"
private const val KEY_OPEN_UI_DEFAULT_APPLIED_V1 = "exp_open_ui_default_applied_v1"
private const val KEY_REX_DESIGN_DEFAULT_APPLIED_V1 = "exp_rex_design_default_applied_v1"

// Neon Luxe core palette (#EFF8FF, #BBEF1F, #0D0303, #FF0055)
val NeonLuxeIceMist = Color(0xFFEFF8FF)
val NeonLuxeVoltLime = Color(0xFFBBEF1F)
val NeonLuxeObsidian = Color(0xFF0D0303)
val NeonLuxeCrimson = Color(0xFFFF0055)

private const val DEFAULT_GRADIENT_PRIMARY_ARGB = 0xFFBBEF1F.toInt()
private const val DEFAULT_GRADIENT_SECONDARY_ARGB = 0xFFFF0055.toInt()
private const val DEFAULT_GRADIENT_GLOW_INTENSITY = 0.58f

enum class AppThemeStyle {
    CLASSIC,
    MINIMAL_GRADIENT
}

enum class GradientFlowStyle(val label: String, val subtitle: String) {
    AURORA_GLOW("Aurora", "Diagonal glow"),
    SILK_ANGLE("Silk Angle", "45° wash"),
    HORIZON("Horizon", "Vertical fade"),
    DUAL_MESH("Dual Mesh", "Balanced corners")
}

enum class MinimalSurfaceStyle(val label: String, val darkAlpha: Float, val lightAlpha: Float) {
    FROSTED_GLASS("Frosted Glass", 0.78f, 0.88f),
    CRISP_MINIMAL("Crisp Clean", 0.90f, 0.97f),
    SOFT_MATTE("Soft Matte", 0.96f, 1.0f)
}

enum class MainScreenUiMode(val label: String) {
    CLASSIC("Classic UI"),
    MODERN_MINIMAL("Minimalist UI"),
    OPEN_UI_REMIX("Open UI Remix"),
    REX_DESIGN("Rex Design")
}

@Immutable
data class UiExperimentConfig(
    val uiMode: MainScreenUiMode = MainScreenUiMode.REX_DESIGN,
    val redesignedHome: Boolean = true,
    val floatingGlassBottomBar: Boolean = true,
    val redesignedDiscoverAndChats: Boolean = true,
    val redesignedProfile: Boolean = true,
    val openUiLivingIsland: Boolean = true,
    val openUiRemixedHome: Boolean = true,
    val openUiRemixedDock: Boolean = true,
    val openUiRemixedCards: Boolean = true
) {
    val isModernMinimalActive: Boolean
        get() = uiMode == MainScreenUiMode.MODERN_MINIMAL
    val isOpenUiRemixActive: Boolean
        get() = uiMode == MainScreenUiMode.OPEN_UI_REMIX
    val isRexDesignActive: Boolean
        get() = uiMode == MainScreenUiMode.REX_DESIGN
    val isClassicActive: Boolean
        get() = uiMode == MainScreenUiMode.CLASSIC

    val useModernHome: Boolean
        get() = (isModernMinimalActive || isOpenUiRemixActive || isRexDesignActive) && redesignedHome
    val useFloatingDock: Boolean
        get() = (isModernMinimalActive || isOpenUiRemixActive || isRexDesignActive) && floatingGlassBottomBar
    val useModernDiscoverAndChats: Boolean
        get() = (isModernMinimalActive || isOpenUiRemixActive || isRexDesignActive) && redesignedDiscoverAndChats
    val useModernProfile: Boolean
        get() = (isModernMinimalActive || isOpenUiRemixActive || isRexDesignActive) && redesignedProfile

    val useLivingIsland: Boolean
        get() = isOpenUiRemixActive && openUiLivingIsland
    val useRemixedHome: Boolean
        get() = isOpenUiRemixActive && openUiRemixedHome
    val useRemixedDock: Boolean
        get() = (isOpenUiRemixActive || isRexDesignActive) && openUiRemixedDock
    val useRemixedCards: Boolean
        get() = (isOpenUiRemixActive || isRexDesignActive) && openUiRemixedCards
}

@Immutable
data class CustomGradientThemeConfig(
    val primaryArgb: Int = DEFAULT_GRADIENT_PRIMARY_ARGB,
    val secondaryArgb: Int = DEFAULT_GRADIENT_SECONDARY_ARGB,
    val useSecondColor: Boolean = true,
    val flowStyle: GradientFlowStyle = GradientFlowStyle.AURORA_GLOW,
    val glowIntensity: Float = DEFAULT_GRADIENT_GLOW_INTENSITY,
    val surfaceStyle: MinimalSurfaceStyle = MinimalSurfaceStyle.FROSTED_GLASS
) {
    val primaryColor: Color get() = Color(primaryArgb)
    val secondaryColor: Color? get() = if (useSecondColor) Color(secondaryArgb) else null
    val activeColorCount: Int get() = if (useSecondColor) 2 else 1
}

@Immutable
data class ThemeRollbackBackup(
    val label: String,
    val themeStyle: AppThemeStyle,
    val isDark: Boolean,
    val gradientConfig: CustomGradientThemeConfig,
    val uiMode: MainScreenUiMode
)

@Immutable
data class MinimalGradientPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val primaryArgb: Int,
    val secondaryArgb: Int,
    val useSecondColor: Boolean = true,
    val flowStyle: GradientFlowStyle = GradientFlowStyle.AURORA_GLOW
)

val MinimalGradientPresets: List<MinimalGradientPreset> = listOf(
    MinimalGradientPreset(
        id = "neon_luxe",
        name = "Neon Luxe",
        subtitle = "Obsidian · Lime · Rose",
        primaryArgb = 0xFFBBEF1F.toInt(),
        secondaryArgb = 0xFFFF0055.toInt(),
        useSecondColor = true,
        flowStyle = GradientFlowStyle.AURORA_GLOW
    ),
    MinimalGradientPreset(
        id = "aurora_indigo",
        name = "Aurora Indigo",
        subtitle = "Indigo · Cyan",
        primaryArgb = 0xFF6366F1.toInt(),
        secondaryArgb = 0xFF22D3EE.toInt(),
        useSecondColor = true,
        flowStyle = GradientFlowStyle.AURORA_GLOW
    ),
    MinimalGradientPreset(
        id = "velvet_dusk",
        name = "Velvet Dusk",
        subtitle = "Violet · Rose",
        primaryArgb = 0xFF8B5CF6.toInt(),
        secondaryArgb = 0xFFEC4899.toInt(),
        useSecondColor = true,
        flowStyle = GradientFlowStyle.DUAL_MESH
    ),
    MinimalGradientPreset(
        id = "nordic_mint",
        name = "Nordic Mint",
        subtitle = "Emerald · Sky",
        primaryArgb = 0xFF10B981.toInt(),
        secondaryArgb = 0xFF0EA5E9.toInt(),
        useSecondColor = true,
        flowStyle = GradientFlowStyle.SILK_ANGLE
    ),
    MinimalGradientPreset(
        id = "amber_dusk",
        name = "Amber Horizon",
        subtitle = "Gold · Coral",
        primaryArgb = 0xFFF59E0B.toInt(),
        secondaryArgb = 0xFFFB7185.toInt(),
        useSecondColor = true,
        flowStyle = GradientFlowStyle.HORIZON
    ),
    MinimalGradientPreset(
        id = "glacier_cobalt",
        name = "Glacier Blue",
        subtitle = "Cobalt · Iris",
        primaryArgb = 0xFF3B82F6.toInt(),
        secondaryArgb = 0xFF818CF8.toInt(),
        useSecondColor = true,
        flowStyle = GradientFlowStyle.AURORA_GLOW
    ),
    MinimalGradientPreset(
        id = "crimson_sunset",
        name = "Crimson Silk",
        subtitle = "Ruby · Peach",
        primaryArgb = 0xFFF43F5E.toInt(),
        secondaryArgb = 0xFFFB923C.toInt(),
        useSecondColor = true,
        flowStyle = GradientFlowStyle.SILK_ANGLE
    ),
    MinimalGradientPreset(
        id = "mono_slate",
        name = "Mono Slate",
        subtitle = "1-Color Minimal",
        primaryArgb = 0xFF64748B.toInt(),
        secondaryArgb = 0xFF64748B.toInt(),
        useSecondColor = false,
        flowStyle = GradientFlowStyle.HORIZON
    ),
    MinimalGradientPreset(
        id = "mono_obsidian",
        name = "Deep Ink",
        subtitle = "1-Color Slate",
        primaryArgb = 0xFF475569.toInt(),
        secondaryArgb = 0xFF475569.toInt(),
        useSecondColor = false,
        flowStyle = GradientFlowStyle.AURORA_GLOW
    )
)

fun isNeonLuxePalette(primaryArgb: Int, secondaryArgb: Int, useSecondColor: Boolean): Boolean {
    if (!useSecondColor) return false
    val lime = NeonLuxeVoltLime.toArgb()
    val rose = NeonLuxeCrimson.toArgb()
    return (primaryArgb == lime && secondaryArgb == rose) ||
        (primaryArgb == rose && secondaryArgb == lime)
}

/**
 * Global multi-theme controller:
 *  - MINIMAL_GRADIENT (Default): Neon Luxe (#0D0303 / #EFF8FF / #BBEF1F / #FF0055) and custom dual-color gradients
 *  - CLASSIC: Warm Cream White + Mango / Cocoa Dark + Mango
 *  Includes automatic snapshot backup so users can roll back cleanly with 1 tap.
 */
object AppThemeManager {
    private val _isDarkTheme = MutableStateFlow(true)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    private val _themeStyle = MutableStateFlow(AppThemeStyle.MINIMAL_GRADIENT)
    val themeStyle: StateFlow<AppThemeStyle> = _themeStyle.asStateFlow()

    private val _customGradientConfig = MutableStateFlow(CustomGradientThemeConfig())
    val customGradientConfig: StateFlow<CustomGradientThemeConfig> = _customGradientConfig.asStateFlow()

    private val _rollbackBackup = MutableStateFlow<ThemeRollbackBackup?>(null)
    val rollbackBackup: StateFlow<ThemeRollbackBackup?> = _rollbackBackup.asStateFlow()

    @Volatile
    private var initialized = false

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hasMigratedNeonDefault = prefs.getBoolean(KEY_NEON_LUXE_DEFAULT_APPLIED_V1, false)
        val hasSavedStyle = prefs.contains(KEY_APP_THEME_STYLE)

        val storedDark = prefs.getBoolean(KEY_APP_DARK_THEME, !hasSavedStyle)
        val rawStyle = prefs.getString(KEY_APP_THEME_STYLE, AppThemeStyle.MINIMAL_GRADIENT.name)
        val parsedStyle = when (rawStyle) {
            AppThemeStyle.MINIMAL_GRADIENT.name, "YEETALK_GRADIENT" -> AppThemeStyle.MINIMAL_GRADIENT
            AppThemeStyle.CLASSIC.name -> AppThemeStyle.CLASSIC
            else -> AppThemeStyle.MINIMAL_GRADIENT
        }
        val pArgb = prefs.getInt(KEY_GRADIENT_PRIMARY_ARGB, DEFAULT_GRADIENT_PRIMARY_ARGB)
        val sArgb = prefs.getInt(KEY_GRADIENT_SECONDARY_ARGB, DEFAULT_GRADIENT_SECONDARY_ARGB)
        val useSecond = prefs.getBoolean(KEY_GRADIENT_USE_SECOND_COLOR, true)
        val flowStyle = runCatching {
            GradientFlowStyle.valueOf(
                prefs.getString(KEY_GRADIENT_FLOW_STYLE, GradientFlowStyle.AURORA_GLOW.name)
                    ?: GradientFlowStyle.AURORA_GLOW.name
            )
        }.getOrDefault(GradientFlowStyle.AURORA_GLOW)
        val glowIntensity = prefs.getFloat(KEY_GRADIENT_GLOW_INTENSITY, DEFAULT_GRADIENT_GLOW_INTENSITY)
            .coerceIn(0.25f, 1.0f)
        val surfaceStyle = runCatching {
            MinimalSurfaceStyle.valueOf(
                prefs.getString(KEY_GRADIENT_SURFACE_STYLE, MinimalSurfaceStyle.FROSTED_GLASS.name)
                    ?: MinimalSurfaceStyle.FROSTED_GLASS.name
            )
        }.getOrDefault(MinimalSurfaceStyle.FROSTED_GLASS)

        val storedGradConfig = CustomGradientThemeConfig(
            primaryArgb = pArgb,
            secondaryArgb = sArgb,
            useSecondColor = useSecond,
            flowStyle = flowStyle,
            glowIntensity = glowIntensity,
            surfaceStyle = surfaceStyle
        )

        if (!hasMigratedNeonDefault) {
            val storedUiMode = runCatching {
                MainScreenUiMode.valueOf(
                    prefs.getString(KEY_EXPERIMENT_UI_MODE, MainScreenUiMode.MODERN_MINIMAL.name)
                        ?: MainScreenUiMode.MODERN_MINIMAL.name
                )
            }.getOrDefault(MainScreenUiMode.MODERN_MINIMAL)

            // Snapshot any pre-existing user theme (or classic default) for effortless rollback
            val priorStyle = if (hasSavedStyle) parsedStyle else AppThemeStyle.CLASSIC
            val priorDark = if (prefs.contains(KEY_APP_DARK_THEME)) storedDark else false
            val priorUiMode = if (prefs.contains(KEY_EXPERIMENT_UI_MODE)) storedUiMode else MainScreenUiMode.CLASSIC
            val priorBackup = ThemeRollbackBackup(
                label = describeThemeLabel(priorStyle, priorDark, storedGradConfig, priorUiMode),
                themeStyle = priorStyle,
                isDark = priorDark,
                gradientConfig = storedGradConfig,
                uiMode = priorUiMode
            )
            persistBackupToPrefs(prefs, priorBackup)
            _rollbackBackup.value = priorBackup

            val neonConfig = CustomGradientThemeConfig(
                primaryArgb = DEFAULT_GRADIENT_PRIMARY_ARGB,
                secondaryArgb = DEFAULT_GRADIENT_SECONDARY_ARGB,
                useSecondColor = true,
                flowStyle = GradientFlowStyle.AURORA_GLOW,
                glowIntensity = DEFAULT_GRADIENT_GLOW_INTENSITY,
                surfaceStyle = MinimalSurfaceStyle.FROSTED_GLASS
            )
            _themeStyle.value = AppThemeStyle.MINIMAL_GRADIENT
            _isDarkTheme.value = true
            _customGradientConfig.value = neonConfig

            prefs.edit()
                .putBoolean(KEY_NEON_LUXE_DEFAULT_APPLIED_V1, true)
                .putString(KEY_APP_THEME_STYLE, AppThemeStyle.MINIMAL_GRADIENT.name)
                .putBoolean(KEY_APP_DARK_THEME, true)
                .putInt(KEY_GRADIENT_PRIMARY_ARGB, neonConfig.primaryArgb)
                .putInt(KEY_GRADIENT_SECONDARY_ARGB, neonConfig.secondaryArgb)
                .putBoolean(KEY_GRADIENT_USE_SECOND_COLOR, true)
                .putString(KEY_GRADIENT_FLOW_STYLE, neonConfig.flowStyle.name)
                .putFloat(KEY_GRADIENT_GLOW_INTENSITY, neonConfig.glowIntensity)
                .putString(KEY_GRADIENT_SURFACE_STYLE, neonConfig.surfaceStyle.name)
                .apply()
        } else {
            _isDarkTheme.value = storedDark
            _themeStyle.value = parsedStyle
            _customGradientConfig.value = storedGradConfig
            _rollbackBackup.value = readBackupFromPrefs(prefs)
        }
        initialized = true
    }

    private fun describeThemeLabel(
        style: AppThemeStyle,
        isDark: Boolean,
        grad: CustomGradientThemeConfig,
        uiMode: MainScreenUiMode
    ): String {
        val modeSuffix = if (isDark) "Dark" else "Light"
        val uiTag = when (uiMode) {
            MainScreenUiMode.CLASSIC -> "Classic UI"
            MainScreenUiMode.MODERN_MINIMAL -> "Minimal UI"
            MainScreenUiMode.OPEN_UI_REMIX -> "Open UI Remix"
            MainScreenUiMode.REX_DESIGN -> "Rex Design"
        }
        val paletteName = when {
            style == AppThemeStyle.CLASSIC -> if (isDark) "Cocoa + Mango" else "Cream + Mango"
            isNeonLuxePalette(grad.primaryArgb, grad.secondaryArgb, grad.useSecondColor) -> "Neon Luxe"
            else -> MinimalGradientPresets.firstOrNull {
                it.primaryArgb == grad.primaryArgb &&
                    it.useSecondColor == grad.useSecondColor &&
                    (!it.useSecondColor || it.secondaryArgb == grad.secondaryArgb)
            }?.name ?: "Custom Gradient"
        }
        return "$paletteName · $modeSuffix ($uiTag)"
    }

    private fun snapshotCurrentState(context: Context): ThemeRollbackBackup {
        UiExperimentManager.init(context)
        val uiMode = UiExperimentManager.config.value.uiMode
        val style = _themeStyle.value
        val dark = _isDarkTheme.value
        val grad = _customGradientConfig.value
        return ThemeRollbackBackup(
            label = describeThemeLabel(style, dark, grad, uiMode),
            themeStyle = style,
            isDark = dark,
            gradientConfig = grad,
            uiMode = uiMode
        )
    }

    private fun persistBackupToPrefs(prefs: android.content.SharedPreferences, backup: ThemeRollbackBackup) {
        prefs.edit()
            .putBoolean(KEY_BACKUP_EXISTS, true)
            .putString(KEY_BACKUP_LABEL, backup.label)
            .putString(KEY_BACKUP_STYLE, backup.themeStyle.name)
            .putBoolean(KEY_BACKUP_DARK, backup.isDark)
            .putInt(KEY_BACKUP_PRIMARY_ARGB, backup.gradientConfig.primaryArgb)
            .putInt(KEY_BACKUP_SECONDARY_ARGB, backup.gradientConfig.secondaryArgb)
            .putBoolean(KEY_BACKUP_USE_SECOND, backup.gradientConfig.useSecondColor)
            .putString(KEY_BACKUP_FLOW_STYLE, backup.gradientConfig.flowStyle.name)
            .putFloat(KEY_BACKUP_GLOW, backup.gradientConfig.glowIntensity)
            .putString(KEY_BACKUP_SURFACE, backup.gradientConfig.surfaceStyle.name)
            .putString(KEY_BACKUP_UI_MODE, backup.uiMode.name)
            .apply()
    }

    private fun readBackupFromPrefs(prefs: android.content.SharedPreferences): ThemeRollbackBackup? {
        if (!prefs.getBoolean(KEY_BACKUP_EXISTS, false)) return null
        val style = runCatching {
            AppThemeStyle.valueOf(prefs.getString(KEY_BACKUP_STYLE, AppThemeStyle.CLASSIC.name) ?: AppThemeStyle.CLASSIC.name)
        }.getOrDefault(AppThemeStyle.CLASSIC)
        val dark = prefs.getBoolean(KEY_BACKUP_DARK, false)
        val uiMode = runCatching {
            MainScreenUiMode.valueOf(prefs.getString(KEY_BACKUP_UI_MODE, MainScreenUiMode.CLASSIC.name) ?: MainScreenUiMode.CLASSIC.name)
        }.getOrDefault(MainScreenUiMode.CLASSIC)
        val grad = CustomGradientThemeConfig(
            primaryArgb = prefs.getInt(KEY_BACKUP_PRIMARY_ARGB, DEFAULT_GRADIENT_PRIMARY_ARGB),
            secondaryArgb = prefs.getInt(KEY_BACKUP_SECONDARY_ARGB, DEFAULT_GRADIENT_SECONDARY_ARGB),
            useSecondColor = prefs.getBoolean(KEY_BACKUP_USE_SECOND, true),
            flowStyle = runCatching {
                GradientFlowStyle.valueOf(prefs.getString(KEY_BACKUP_FLOW_STYLE, GradientFlowStyle.AURORA_GLOW.name) ?: GradientFlowStyle.AURORA_GLOW.name)
            }.getOrDefault(GradientFlowStyle.AURORA_GLOW),
            glowIntensity = prefs.getFloat(KEY_BACKUP_GLOW, DEFAULT_GRADIENT_GLOW_INTENSITY).coerceIn(0.25f, 1.0f),
            surfaceStyle = runCatching {
                MinimalSurfaceStyle.valueOf(prefs.getString(KEY_BACKUP_SURFACE, MinimalSurfaceStyle.FROSTED_GLASS.name) ?: MinimalSurfaceStyle.FROSTED_GLASS.name)
            }.getOrDefault(MinimalSurfaceStyle.FROSTED_GLASS)
        )
        val label = prefs.getString(KEY_BACKUP_LABEL, null)
            ?: describeThemeLabel(style, dark, grad, uiMode)
        return ThemeRollbackBackup(
            label = label,
            themeStyle = style,
            isDark = dark,
            gradientConfig = grad,
            uiMode = uiMode
        )
    }

    private fun saveBackupIfMeaningfullyDifferent(context: Context, candidate: ThemeRollbackBackup) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _rollbackBackup.value = candidate
        persistBackupToPrefs(prefs, candidate)
    }

    @Synchronized
    fun setDarkTheme(context: Context, isDark: Boolean) {
        init(context)
        _isDarkTheme.value = isDark
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NEON_LUXE_DEFAULT_APPLIED_V1, true)
            .putBoolean(KEY_APP_DARK_THEME, isDark)
            .commit()
    }

    fun toggleDarkTheme(context: Context) {
        setDarkTheme(context, !_isDarkTheme.value)
    }

    @Synchronized
    fun applyMinimalGradientTheme(
        context: Context,
        primaryColor: Color,
        secondaryColor: Color?,
        isDark: Boolean = _isDarkTheme.value,
        flowStyle: GradientFlowStyle = _customGradientConfig.value.flowStyle,
        glowIntensity: Float = _customGradientConfig.value.glowIntensity,
        surfaceStyle: MinimalSurfaceStyle = _customGradientConfig.value.surfaceStyle,
        saveRollbackSnapshot: Boolean = true
    ) {
        init(context)
        val previous = snapshotCurrentState(context)
        val pArgb = primaryColor.toArgb()
        val sArgb = (secondaryColor ?: primaryColor).toArgb()
        val useSecond = secondaryColor != null
        val clampedGlow = glowIntensity.coerceIn(0.25f, 1.0f)
        val nextConfig = CustomGradientThemeConfig(
            primaryArgb = pArgb,
            secondaryArgb = sArgb,
            useSecondColor = useSecond,
            flowStyle = flowStyle,
            glowIntensity = clampedGlow,
            surfaceStyle = surfaceStyle
        )
        if (saveRollbackSnapshot &&
            (previous.themeStyle != AppThemeStyle.MINIMAL_GRADIENT ||
                previous.isDark != isDark ||
                previous.gradientConfig.primaryArgb != nextConfig.primaryArgb ||
                previous.gradientConfig.secondaryArgb != nextConfig.secondaryArgb ||
                previous.gradientConfig.useSecondColor != nextConfig.useSecondColor)
        ) {
            saveBackupIfMeaningfullyDifferent(context, previous)
        }
        _customGradientConfig.value = nextConfig
        _themeStyle.value = AppThemeStyle.MINIMAL_GRADIENT
        _isDarkTheme.value = isDark
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NEON_LUXE_DEFAULT_APPLIED_V1, true)
            .putString(KEY_APP_THEME_STYLE, AppThemeStyle.MINIMAL_GRADIENT.name)
            .putBoolean(KEY_APP_DARK_THEME, isDark)
            .putInt(KEY_GRADIENT_PRIMARY_ARGB, pArgb)
            .putInt(KEY_GRADIENT_SECONDARY_ARGB, sArgb)
            .putBoolean(KEY_GRADIENT_USE_SECOND_COLOR, useSecond)
            .putString(KEY_GRADIENT_FLOW_STYLE, flowStyle.name)
            .putFloat(KEY_GRADIENT_GLOW_INTENSITY, clampedGlow)
            .putString(KEY_GRADIENT_SURFACE_STYLE, surfaceStyle.name)
            .commit()
    }

    @Synchronized
    fun applyNeonLuxeTheme(
        context: Context,
        isDark: Boolean = true,
        uiMode: MainScreenUiMode? = null
    ) {
        init(context)
        val previous = snapshotCurrentState(context)
        if (uiMode != null) {
            UiExperimentManager.setMasterUiMode(context, uiMode)
        }
        applyMinimalGradientTheme(
            context = context,
            primaryColor = NeonLuxeVoltLime,
            secondaryColor = NeonLuxeCrimson,
            isDark = isDark,
            flowStyle = GradientFlowStyle.AURORA_GLOW,
            glowIntensity = DEFAULT_GRADIENT_GLOW_INTENSITY,
            surfaceStyle = MinimalSurfaceStyle.FROSTED_GLASS,
            saveRollbackSnapshot = false
        )
        if (previous.themeStyle != AppThemeStyle.MINIMAL_GRADIENT ||
            previous.isDark != isDark ||
            !isNeonLuxePalette(
                previous.gradientConfig.primaryArgb,
                previous.gradientConfig.secondaryArgb,
                previous.gradientConfig.useSecondColor
            ) ||
            (uiMode != null && previous.uiMode != uiMode)
        ) {
            saveBackupIfMeaningfullyDifferent(context, previous)
        }
    }

    @Synchronized
    fun resetToClassicTheme(
        context: Context,
        isDark: Boolean = _isDarkTheme.value,
        saveRollbackSnapshot: Boolean = true
    ) {
        init(context)
        val previous = snapshotCurrentState(context)
        if (saveRollbackSnapshot && (previous.themeStyle != AppThemeStyle.CLASSIC || previous.isDark != isDark)) {
            saveBackupIfMeaningfullyDifferent(context, previous)
        }
        _themeStyle.value = AppThemeStyle.CLASSIC
        _isDarkTheme.value = isDark
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NEON_LUXE_DEFAULT_APPLIED_V1, true)
            .putString(KEY_APP_THEME_STYLE, AppThemeStyle.CLASSIC.name)
            .putBoolean(KEY_APP_DARK_THEME, isDark)
            .commit()
    }

    @Synchronized
    fun switchUiModeWithBackup(
        context: Context,
        targetMode: MainScreenUiMode
    ) {
        init(context)
        val previous = snapshotCurrentState(context)
        if (previous.uiMode != targetMode) {
            saveBackupIfMeaningfullyDifferent(context, previous)
        }
        UiExperimentManager.setMasterUiMode(context, targetMode)
    }

    @Synchronized
    fun rollbackToClassicOriginal(
        context: Context,
        isDark: Boolean = false
    ) {
        init(context)
        val previous = snapshotCurrentState(context)
        saveBackupIfMeaningfullyDifferent(context, previous)
        resetToClassicTheme(context, isDark = isDark, saveRollbackSnapshot = false)
        UiExperimentManager.setMasterUiMode(context, MainScreenUiMode.CLASSIC)
    }

    @Synchronized
    fun restoreThemeBackup(context: Context): Boolean {
        init(context)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val target = _rollbackBackup.value ?: readBackupFromPrefs(prefs) ?: return false
        val currentSnapshot = snapshotCurrentState(context)

        UiExperimentManager.setMasterUiMode(context, target.uiMode)
        if (target.themeStyle == AppThemeStyle.CLASSIC) {
            resetToClassicTheme(context, isDark = target.isDark, saveRollbackSnapshot = false)
        } else {
            applyMinimalGradientTheme(
                context = context,
                primaryColor = target.gradientConfig.primaryColor,
                secondaryColor = target.gradientConfig.secondaryColor,
                isDark = target.isDark,
                flowStyle = target.gradientConfig.flowStyle,
                glowIntensity = target.gradientConfig.glowIntensity,
                surfaceStyle = target.gradientConfig.surfaceStyle,
                saveRollbackSnapshot = false
            )
        }
        // Swap current into backup so user can toggle back cleanly if needed
        saveBackupIfMeaningfullyDifferent(context, currentSnapshot)
        return true
    }

    @androidx.annotation.VisibleForTesting
    internal fun resetForTesting(context: Context, clearPrefs: Boolean = true) {
        if (clearPrefs) {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
        initialized = false
        _isDarkTheme.value = true
        _themeStyle.value = AppThemeStyle.MINIMAL_GRADIENT
        _customGradientConfig.value = CustomGradientThemeConfig()
        _rollbackBackup.value = null
    }
}

/**
 * Controls Old (Classic) vs New (Modern Minimalist Gradient) UI across main screens,
 * managed live from the Experiments tab without app restart.
 */
object UiExperimentManager {
    private val _config = MutableStateFlow(UiExperimentConfig())
    val config: StateFlow<UiExperimentConfig> = _config.asStateFlow()

    @Volatile
    private var initialized = false

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hasMigratedOpenUi = prefs.getBoolean(KEY_OPEN_UI_DEFAULT_APPLIED_V1, false)
        val hasMigratedRex = prefs.getBoolean(KEY_REX_DESIGN_DEFAULT_APPLIED_V1, false)
        val rawMode = prefs.getString(KEY_EXPERIMENT_UI_MODE, MainScreenUiMode.REX_DESIGN.name)
        val storedMode = runCatching {
            MainScreenUiMode.valueOf(rawMode ?: MainScreenUiMode.REX_DESIGN.name)
        }.getOrDefault(MainScreenUiMode.REX_DESIGN)

        val baseConfig = UiExperimentConfig(
            uiMode = storedMode,
            redesignedHome = prefs.getBoolean(KEY_EXPERIMENT_HOME, true),
            floatingGlassBottomBar = prefs.getBoolean(KEY_EXPERIMENT_BOTTOM_BAR, true),
            redesignedDiscoverAndChats = prefs.getBoolean(KEY_EXPERIMENT_DISCOVER_CHATS, true),
            redesignedProfile = prefs.getBoolean(KEY_EXPERIMENT_PROFILE, true),
            openUiLivingIsland = prefs.getBoolean(KEY_EXPERIMENT_OPEN_UI_ISLAND, true),
            openUiRemixedHome = prefs.getBoolean(KEY_EXPERIMENT_OPEN_UI_HOME, true),
            openUiRemixedDock = prefs.getBoolean(KEY_EXPERIMENT_OPEN_UI_DOCK, true),
            openUiRemixedCards = prefs.getBoolean(KEY_EXPERIMENT_OPEN_UI_CARDS, true)
        )

        if (!hasMigratedOpenUi || !hasMigratedRex) {
            // Preserve the user's previous UI mode as a 1-tap rollback backup
            val priorMode = when {
                prefs.contains(KEY_EXPERIMENT_UI_MODE) -> storedMode
                else -> MainScreenUiMode.OPEN_UI_REMIX
            }
            val next = baseConfig.copy(
                uiMode = MainScreenUiMode.REX_DESIGN,
                redesignedHome = true,
                floatingGlassBottomBar = true,
                redesignedDiscoverAndChats = true,
                redesignedProfile = true,
                openUiLivingIsland = true,
                openUiRemixedHome = true,
                openUiRemixedDock = true,
                openUiRemixedCards = true
            )
            _config.value = next
            initialized = true
            prefs.edit()
                .putBoolean(KEY_OPEN_UI_DEFAULT_APPLIED_V1, true)
                .putBoolean(KEY_REX_DESIGN_DEFAULT_APPLIED_V1, true)
                .putString(KEY_EXPERIMENT_UI_MODE, next.uiMode.name)
                .putBoolean(KEY_EXPERIMENT_HOME, next.redesignedHome)
                .putBoolean(KEY_EXPERIMENT_BOTTOM_BAR, next.floatingGlassBottomBar)
                .putBoolean(KEY_EXPERIMENT_DISCOVER_CHATS, next.redesignedDiscoverAndChats)
                .putBoolean(KEY_EXPERIMENT_PROFILE, next.redesignedProfile)
                .putBoolean(KEY_EXPERIMENT_OPEN_UI_ISLAND, next.openUiLivingIsland)
                .putBoolean(KEY_EXPERIMENT_OPEN_UI_HOME, next.openUiRemixedHome)
                .putBoolean(KEY_EXPERIMENT_OPEN_UI_DOCK, next.openUiRemixedDock)
                .putBoolean(KEY_EXPERIMENT_OPEN_UI_CARDS, next.openUiRemixedCards)
                .putBoolean(KEY_BACKUP_EXISTS, true)
                .putString(KEY_BACKUP_UI_MODE, priorMode.name)
                .putString(
                    KEY_BACKUP_LABEL,
                    when (priorMode) {
                        MainScreenUiMode.CLASSIC -> "Previous Classic UI"
                        MainScreenUiMode.MODERN_MINIMAL -> "Previous Minimal UI"
                        MainScreenUiMode.OPEN_UI_REMIX -> "Previous Open UI Remix"
                        MainScreenUiMode.REX_DESIGN -> "Previous Rex Design"
                    }
                )
                .apply()
            return
        }

        _config.value = baseConfig
        initialized = true
    }

    @Synchronized
    fun setMasterUiMode(context: Context, mode: MainScreenUiMode) {
        val next = when (mode) {
            MainScreenUiMode.REX_DESIGN -> _config.value.copy(
                uiMode = MainScreenUiMode.REX_DESIGN,
                redesignedHome = true,
                floatingGlassBottomBar = true,
                redesignedDiscoverAndChats = true,
                redesignedProfile = true,
                openUiLivingIsland = true,
                openUiRemixedHome = true,
                openUiRemixedDock = true,
                openUiRemixedCards = true
            )
            MainScreenUiMode.OPEN_UI_REMIX -> _config.value.copy(
                uiMode = MainScreenUiMode.OPEN_UI_REMIX,
                redesignedHome = true,
                floatingGlassBottomBar = true,
                redesignedDiscoverAndChats = true,
                redesignedProfile = true,
                openUiLivingIsland = true,
                openUiRemixedHome = true,
                openUiRemixedDock = true,
                openUiRemixedCards = true
            )
            MainScreenUiMode.MODERN_MINIMAL -> _config.value.copy(
                uiMode = MainScreenUiMode.MODERN_MINIMAL,
                redesignedHome = true,
                floatingGlassBottomBar = true,
                redesignedDiscoverAndChats = true,
                redesignedProfile = true
            )
            MainScreenUiMode.CLASSIC -> _config.value.copy(uiMode = MainScreenUiMode.CLASSIC)
        }
        persist(context, next)
    }

    @Synchronized
    fun updateScreenExperiments(
        context: Context,
        redesignedHome: Boolean = _config.value.redesignedHome,
        floatingGlassBottomBar: Boolean = _config.value.floatingGlassBottomBar,
        redesignedDiscoverAndChats: Boolean = _config.value.redesignedDiscoverAndChats,
        redesignedProfile: Boolean = _config.value.redesignedProfile
    ) {
        val anyModern = redesignedHome || floatingGlassBottomBar || redesignedDiscoverAndChats || redesignedProfile
        val currentMode = _config.value.uiMode
        val nextMode = when {
            !anyModern -> MainScreenUiMode.CLASSIC
            currentMode == MainScreenUiMode.REX_DESIGN -> MainScreenUiMode.REX_DESIGN
            currentMode == MainScreenUiMode.OPEN_UI_REMIX -> MainScreenUiMode.OPEN_UI_REMIX
            else -> MainScreenUiMode.MODERN_MINIMAL
        }
        val next = _config.value.copy(
            uiMode = nextMode,
            redesignedHome = redesignedHome,
            floatingGlassBottomBar = floatingGlassBottomBar,
            redesignedDiscoverAndChats = redesignedDiscoverAndChats,
            redesignedProfile = redesignedProfile
        )
        persist(context, next)
    }

    @Synchronized
    fun updateOpenUiExperiments(
        context: Context,
        openUiLivingIsland: Boolean = _config.value.openUiLivingIsland,
        openUiRemixedHome: Boolean = _config.value.openUiRemixedHome,
        openUiRemixedDock: Boolean = _config.value.openUiRemixedDock,
        openUiRemixedCards: Boolean = _config.value.openUiRemixedCards
    ) {
        val anyOpenUi = openUiLivingIsland || openUiRemixedHome || openUiRemixedDock || openUiRemixedCards
        val nextMode = if (anyOpenUi) MainScreenUiMode.OPEN_UI_REMIX else MainScreenUiMode.MODERN_MINIMAL
        val next = _config.value.copy(
            uiMode = nextMode,
            openUiLivingIsland = openUiLivingIsland,
            openUiRemixedHome = openUiRemixedHome,
            openUiRemixedDock = openUiRemixedDock,
            openUiRemixedCards = openUiRemixedCards
        )
        persist(context, next)
    }

    private fun persist(context: Context, next: UiExperimentConfig) {
        _config.value = next
        initialized = true
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_OPEN_UI_DEFAULT_APPLIED_V1, true)
            .putBoolean(KEY_REX_DESIGN_DEFAULT_APPLIED_V1, true)
            .putString(KEY_EXPERIMENT_UI_MODE, next.uiMode.name)
            .putBoolean(KEY_EXPERIMENT_HOME, next.redesignedHome)
            .putBoolean(KEY_EXPERIMENT_BOTTOM_BAR, next.floatingGlassBottomBar)
            .putBoolean(KEY_EXPERIMENT_DISCOVER_CHATS, next.redesignedDiscoverAndChats)
            .putBoolean(KEY_EXPERIMENT_PROFILE, next.redesignedProfile)
            .putBoolean(KEY_EXPERIMENT_OPEN_UI_ISLAND, next.openUiLivingIsland)
            .putBoolean(KEY_EXPERIMENT_OPEN_UI_HOME, next.openUiRemixedHome)
            .putBoolean(KEY_EXPERIMENT_OPEN_UI_DOCK, next.openUiRemixedDock)
            .putBoolean(KEY_EXPERIMENT_OPEN_UI_CARDS, next.openUiRemixedCards)
            .commit()
    }

    @androidx.annotation.VisibleForTesting
    internal fun resetForTesting(context: Context, clearPrefs: Boolean = false) {
        if (clearPrefs) {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
        initialized = false
        _config.value = UiExperimentConfig()
    }
}

@Immutable
data class FunkyColors(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val soft: Color,
    val ink: Color,
    val mute: Color,
    val line: Color,
    val mango: Color,
    val onMango: Color,
    val ok: Color,
    val danger: Color,
    val isMinimalGradient: Boolean = false,
    val secondaryAccent: Color = mango,
    val accentGradient: List<Color> = listOf(mango, mango),
    val bgGradient: List<Color> = listOf(bg, bg),
    val flowStyle: GradientFlowStyle = GradientFlowStyle.AURORA_GLOW,
    val glowIntensity: Float = DEFAULT_GRADIENT_GLOW_INTENSITY,
    val surfaceStyle: MinimalSurfaceStyle = MinimalSurfaceStyle.FROSTED_GLASS,
    val isNeonLuxe: Boolean = false,
    val ctaGradient: List<Color> = accentGradient,
    val borderGradient: List<Color> = accentGradient,
    val inkAccent: Color = mango
) {
    fun accentBrush(): Brush = Brush.linearGradient(ctaGradient)

    fun softAccentBrush(alpha: Float = 0.18f): Brush =
        Brush.linearGradient(accentGradient.map { it.copy(alpha = alpha) })

    fun accentBorderBrush(alpha: Float = 0.36f): Brush =
        Brush.linearGradient(borderGradient.mapIndexed { idx, color ->
            val factor = if (borderGradient.size == 3 && idx == 1) 0.38f else 1f
            color.copy(alpha = (alpha * factor).coerceIn(0f, 1f))
        })

    fun glassSurfaceColor(alphaOverride: Float? = null): Color {
        if (!isMinimalGradient) return surface
        val baseAlpha = alphaOverride ?: if (isDark) surfaceStyle.darkAlpha else surfaceStyle.lightAlpha
        return surface.copy(alpha = baseAlpha)
    }

    fun ambientBgBrush(): Brush = when (flowStyle) {
        GradientFlowStyle.HORIZON -> Brush.verticalGradient(bgGradient)
        GradientFlowStyle.SILK_ANGLE -> Brush.linearGradient(
            colors = bgGradient,
            start = Offset(0f, 0f),
            end = Offset(1100f, 1700f)
        )
        GradientFlowStyle.DUAL_MESH -> Brush.linearGradient(
            colors = bgGradient,
            start = Offset(900f, 0f),
            end = Offset(120f, 1850f)
        )
        GradientFlowStyle.AURORA_GLOW -> Brush.linearGradient(
            colors = bgGradient,
            start = Offset(0f, 0f),
            end = Offset(420f, 1900f)
        )
    }
}

/**
 * Draws the restrained Yeetalk-style ambient canvas with diffused radial glow orbs
 * over a deep obsidian/ice canvas so frosted glass cards glow softly without over-saturation.
 */
fun Modifier.minimalAmbientBackground(funkyColors: FunkyColors): Modifier {
    if (!funkyColors.isMinimalGradient) {
        return this.drawBehind { drawRect(funkyColors.bg) }
    }
    return this.drawBehind {
        drawRect(brush = funkyColors.ambientBgBrush())

        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@drawBehind

        val glow = funkyColors.glowIntensity.coerceIn(0.25f, 1.0f)
        val topAlpha = if (funkyColors.isDark) {
            if (funkyColors.isNeonLuxe) 0.055f + (0.065f * glow) else 0.07f + (0.08f * glow)
        } else {
            if (funkyColors.isNeonLuxe) 0.075f + (0.065f * glow) else 0.06f + (0.06f * glow)
        }
        val bottomAlpha = if (funkyColors.isDark) {
            if (funkyColors.isNeonLuxe) 0.065f + (0.075f * glow) else 0.07f + (0.08f * glow)
        } else {
            if (funkyColors.isNeonLuxe) 0.045f + (0.045f * glow) else 0.045f + (0.055f * glow)
        }

        val topCenter = when (funkyColors.flowStyle) {
            GradientFlowStyle.AURORA_GLOW -> Offset(w * 0.14f, h * 0.07f)
            GradientFlowStyle.SILK_ANGLE -> Offset(w * 0.86f, h * 0.10f)
            GradientFlowStyle.HORIZON -> Offset(w * 0.50f, h * 0.04f)
            GradientFlowStyle.DUAL_MESH -> Offset(w * 0.85f, h * 0.08f)
        }
        val bottomCenter = when (funkyColors.flowStyle) {
            GradientFlowStyle.AURORA_GLOW -> Offset(w * 0.88f, h * 0.86f)
            GradientFlowStyle.SILK_ANGLE -> Offset(w * 0.14f, h * 0.84f)
            GradientFlowStyle.HORIZON -> Offset(w * 0.50f, h * 0.94f)
            GradientFlowStyle.DUAL_MESH -> Offset(w * 0.14f, h * 0.88f)
        }

        val topRadius = max(w, h) * 0.56f
        val bottomRadius = max(w, h) * 0.60f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    funkyColors.mango.copy(alpha = topAlpha),
                    funkyColors.mango.copy(alpha = topAlpha * 0.30f),
                    Color.Transparent
                ),
                center = topCenter,
                radius = topRadius
            ),
            center = topCenter,
            radius = topRadius
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    funkyColors.secondaryAccent.copy(alpha = bottomAlpha),
                    funkyColors.secondaryAccent.copy(alpha = bottomAlpha * 0.30f),
                    Color.Transparent
                ),
                center = bottomCenter,
                radius = bottomRadius
            ),
            center = bottomCenter,
            radius = bottomRadius
        )
    }
}

fun contrastInkFor(background: Color): Color {
    val luminance = 0.2126f * background.red + 0.7152f * background.green + 0.0722f * background.blue
    return if (luminance > 0.50f) Color(0xFF090D16) else Color(0xFFFFFFFF)
}

fun buildMinimalGradientFunkyColors(
    isDark: Boolean,
    primaryColor: Color,
    secondaryColor: Color?,
    flowStyle: GradientFlowStyle = GradientFlowStyle.AURORA_GLOW,
    glowIntensity: Float = DEFAULT_GRADIENT_GLOW_INTENSITY,
    surfaceStyle: MinimalSurfaceStyle = MinimalSurfaceStyle.FROSTED_GLASS
): FunkyColors {
    val glow = glowIntensity.coerceIn(0.25f, 1.0f)
    val resolvedSecondary = secondaryColor ?: lerp(
        primaryColor,
        if (isDark) Color(0xFF94A3B8) else Color(0xFF475569),
        0.38f
    )
    val neonLuxeActive = isNeonLuxePalette(primaryColor.toArgb(), resolvedSecondary.toArgb(), secondaryColor != null)

    if (neonLuxeActive) {
        val ctaPair = if (primaryColor == NeonLuxeVoltLime) {
            listOf(NeonLuxeVoltLime, Color(0xFFCEF746))
        } else {
            listOf(NeonLuxeCrimson, Color(0xFFFF4D88))
        }
        val borderStops = listOf(primaryColor, NeonLuxeIceMist, resolvedSecondary)
        return if (isDark) {
            val topTint = 0.025f + (0.025f * glow)
            val bottomTint = 0.03f + (0.035f * glow)
            FunkyColors(
                isDark = true,
                bg = NeonLuxeObsidian,
                surface = Color(0xFF131317),
                soft = Color(0xFF1C1D23),
                ink = NeonLuxeIceMist,
                mute = Color(0xFF98A4B3),
                line = NeonLuxeIceMist.copy(alpha = 0.10f),
                mango = primaryColor,
                onMango = if (primaryColor == NeonLuxeVoltLime) NeonLuxeObsidian else NeonLuxeIceMist,
                ok = Color(0xFF34D399),
                danger = NeonLuxeCrimson,
                isMinimalGradient = true,
                secondaryAccent = resolvedSecondary,
                accentGradient = listOf(primaryColor, resolvedSecondary),
                bgGradient = listOf(
                    lerp(Color(0xFF0A0A0D), primaryColor, topTint),
                    NeonLuxeObsidian,
                    lerp(Color(0xFF0B070A), resolvedSecondary, bottomTint)
                ),
                flowStyle = flowStyle,
                glowIntensity = glow,
                surfaceStyle = surfaceStyle,
                isNeonLuxe = true,
                ctaGradient = ctaPair,
                borderGradient = borderStops,
                inkAccent = primaryColor
            )
        } else {
            val topTint = 0.04f + (0.04f * glow)
            val bottomTint = 0.02f + (0.03f * glow)
            val lightInkAccent = if (primaryColor == NeonLuxeVoltLime) Color(0xFF5D8200) else NeonLuxeCrimson
            FunkyColors(
                isDark = false,
                bg = NeonLuxeIceMist,
                surface = Color(0xFFFFFFFF),
                soft = Color(0xFFE7F2FC),
                ink = NeonLuxeObsidian,
                mute = Color(0xFF5B6470),
                line = NeonLuxeObsidian.copy(alpha = 0.08f),
                mango = primaryColor,
                onMango = if (primaryColor == NeonLuxeVoltLime) NeonLuxeObsidian else NeonLuxeIceMist,
                ok = Color(0xFF16A34A),
                danger = NeonLuxeCrimson,
                isMinimalGradient = true,
                secondaryAccent = resolvedSecondary,
                accentGradient = listOf(primaryColor, resolvedSecondary),
                bgGradient = listOf(
                    lerp(NeonLuxeIceMist, primaryColor, topTint),
                    Color(0xFFF7FBFF),
                    lerp(NeonLuxeIceMist, resolvedSecondary, bottomTint)
                ),
                flowStyle = flowStyle,
                glowIntensity = glow,
                surfaceStyle = surfaceStyle,
                isNeonLuxe = true,
                ctaGradient = ctaPair,
                borderGradient = borderStops,
                inkAccent = lightInkAccent
            )
        }
    }

    val onPrimary = contrastInkFor(primaryColor)

    return if (isDark) {
        val baseObsidian = Color(0xFF070A11)
        val baseSurface = Color(0xFF101624)
        val baseSoft = Color(0xFF172034)
        val topTintStrength = 0.08f + (0.14f * glow)
        val midTintStrength = 0.04f + (0.09f * glow)
        val bottomColor = if (flowStyle == GradientFlowStyle.DUAL_MESH) {
            lerp(Color(0xFF06080F), resolvedSecondary, 0.08f * glow)
        } else {
            Color(0xFF05070D)
        }
        FunkyColors(
            isDark = true,
            bg = lerp(baseObsidian, primaryColor, 0.04f + 0.04f * glow),
            surface = lerp(baseSurface, primaryColor, 0.04f + 0.04f * glow),
            soft = lerp(baseSoft, primaryColor, 0.16f + 0.12f * glow),
            ink = Color(0xFFF8FAFC),
            mute = Color(0xFF94A3B8),
            line = lerp(Color(0xFF242E42), primaryColor, 0.14f + 0.10f * glow).copy(alpha = 0.78f),
            mango = primaryColor,
            onMango = onPrimary,
            ok = Color(0xFF22C55E),
            danger = Color(0xFFFB7185),
            isMinimalGradient = true,
            secondaryAccent = resolvedSecondary,
            accentGradient = listOf(primaryColor, resolvedSecondary),
            bgGradient = listOf(
                lerp(Color(0xFF080C16), primaryColor, topTintStrength),
                lerp(Color(0xFF0A0F1B), resolvedSecondary, midTintStrength),
                bottomColor
            ),
            flowStyle = flowStyle,
            glowIntensity = glow,
            surfaceStyle = surfaceStyle
        )
    } else {
        val baseMist = Color(0xFFF7F9FC)
        val topTintStrength = 0.07f + (0.11f * glow)
        val midTintStrength = 0.03f + (0.08f * glow)
        val bottomColor = if (flowStyle == GradientFlowStyle.DUAL_MESH) {
            lerp(Color(0xFFF4F7FB), resolvedSecondary, 0.07f * glow)
        } else {
            Color(0xFFF4F6FA)
        }
        FunkyColors(
            isDark = false,
            bg = lerp(baseMist, primaryColor, 0.03f + 0.03f * glow),
            surface = Color(0xFFFFFFFF),
            soft = lerp(Color(0xFFFFFFFF), primaryColor, 0.10f + 0.08f * glow),
            ink = Color(0xFF0F172A),
            mute = Color(0xFF64748B),
            line = lerp(Color(0xFFE2E8F0), primaryColor, 0.12f + 0.08f * glow),
            mango = primaryColor,
            onMango = onPrimary,
            ok = Color(0xFF10B981),
            danger = Color(0xFFEF4444),
            isMinimalGradient = true,
            secondaryAccent = resolvedSecondary,
            accentGradient = listOf(primaryColor, resolvedSecondary),
            bgGradient = listOf(
                lerp(Color(0xFFFFFFFF), primaryColor, topTintStrength),
                lerp(Color(0xFFF8FAFC), resolvedSecondary, midTintStrength),
                bottomColor
            ),
            flowStyle = flowStyle,
            glowIntensity = glow,
            surfaceStyle = surfaceStyle
        )
    }
}

val LightFunkyColors = FunkyColors(
    isDark = false,
    bg = Color(0xFFFFF8E7),
    surface = Color(0xFFFFFFFF),
    soft = Color(0xFFFFEFC2),
    ink = Color(0xFF2B2118),
    mute = Color(0xFF8A7B66),
    line = Color(0xFFF0E3C4),
    mango = Color(0xFFFFB627),
    onMango = Color(0xFF2B2118),
    ok = Color(0xFF22B573),
    danger = Color(0xFFEF4444)
)

val DarkFunkyColors = FunkyColors(
    isDark = true,
    bg = Color(0xFF16120D),
    surface = Color(0xFF231D15),
    soft = Color(0xFF3A2D12),
    ink = Color(0xFFFFF3DC),
    mute = Color(0xFFA89A82),
    line = Color(0xFF34291A),
    mango = Color(0xFFFFB627),
    onMango = Color(0xFF2B2118),
    ok = Color(0xFF22B573),
    danger = Color(0xFFFF5A4D)
)

val LocalAppDarkTheme = compositionLocalOf { false }
val LocalFunkyColors = compositionLocalOf { LightFunkyColors }
val LocalUiExperiments = compositionLocalOf { UiExperimentConfig() }

private val DarkColorScheme = darkColorScheme(
    primary = GoldPrimary,
    secondary = GoldSecondary,
    tertiary = Pink80,
    background = DarkBg,
    surface = DarkSurface,
    surfaceVariant = DarkSoft,
    outline = DarkLine,
    onPrimary = Color(0xFF2B2118),
    onSecondary = Color(0xFF2B2118),
    onBackground = DarkInk,
    onSurface = DarkInk,
    onSurfaceVariant = DarkMute
)

private val LightColorScheme = lightColorScheme(
    primary = GoldPrimary,
    secondary = GoldSecondary,
    tertiary = GoldContainer,
    background = Color(0xFFFFF8E7),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFFFEFC2),
    outline = Color(0xFFF0E3C4),
    onPrimary = Color(0xFF2B2118),
    onSecondary = Color(0xFF2B2118),
    onBackground = Color(0xFF2B2118),
    onSurface = Color(0xFF2B2118),
    onSurfaceVariant = Color(0xFF8A7B66)
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean? = null,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    AppThemeManager.init(context)
    UiExperimentManager.init(context)
    val storedDark by AppThemeManager.isDarkTheme.collectAsState()
    val themeStyle by AppThemeManager.themeStyle.collectAsState()
    val customGradient by AppThemeManager.customGradientConfig.collectAsState()
    val uiExperiments by UiExperimentManager.config.collectAsState()
    val effectiveDark = darkTheme ?: storedDark

    val funkyPalette = when (themeStyle) {
        AppThemeStyle.MINIMAL_GRADIENT -> buildMinimalGradientFunkyColors(
            isDark = effectiveDark,
            primaryColor = customGradient.primaryColor,
            secondaryColor = customGradient.secondaryColor,
            flowStyle = customGradient.flowStyle,
            glowIntensity = customGradient.glowIntensity,
            surfaceStyle = customGradient.surfaceStyle
        )
        AppThemeStyle.CLASSIC -> if (effectiveDark) DarkFunkyColors else LightFunkyColors
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !effectiveDark
                controller.isAppearanceLightNavigationBars = !effectiveDark
            }
        }
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (effectiveDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        themeStyle == AppThemeStyle.MINIMAL_GRADIENT && effectiveDark -> darkColorScheme(
            primary = funkyPalette.mango,
            secondary = funkyPalette.secondaryAccent,
            tertiary = funkyPalette.soft,
            background = funkyPalette.bg,
            surface = funkyPalette.surface,
            surfaceVariant = funkyPalette.soft,
            outline = funkyPalette.line,
            onPrimary = funkyPalette.onMango,
            onSecondary = contrastInkFor(funkyPalette.secondaryAccent),
            onBackground = funkyPalette.ink,
            onSurface = funkyPalette.ink,
            onSurfaceVariant = funkyPalette.mute
        )
        themeStyle == AppThemeStyle.MINIMAL_GRADIENT -> lightColorScheme(
            primary = funkyPalette.mango,
            secondary = funkyPalette.secondaryAccent,
            tertiary = funkyPalette.soft,
            background = funkyPalette.bg,
            surface = funkyPalette.surface,
            surfaceVariant = funkyPalette.soft,
            outline = funkyPalette.line,
            onPrimary = funkyPalette.onMango,
            onSecondary = contrastInkFor(funkyPalette.secondaryAccent),
            onBackground = funkyPalette.ink,
            onSurface = funkyPalette.ink,
            onSurfaceVariant = funkyPalette.mute
        )
        effectiveDark -> DarkColorScheme
        else -> LightColorScheme
    }

    CompositionLocalProvider(
        LocalAppDarkTheme provides effectiveDark,
        LocalFunkyColors provides funkyPalette,
        LocalUiExperiments provides uiExperiments
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
