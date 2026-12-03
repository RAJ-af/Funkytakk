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

private const val PREFS_NAME = "funky_talk_prefs"
private const val KEY_APP_DARK_THEME = "app_dark_theme"
private const val KEY_APP_THEME_STYLE = "app_theme_style"
private const val KEY_GRADIENT_PRIMARY_ARGB = "app_gradient_primary_argb"
private const val KEY_GRADIENT_SECONDARY_ARGB = "app_gradient_secondary_argb"
private const val KEY_GRADIENT_USE_SECOND_COLOR = "app_gradient_use_second_color"

private const val DEFAULT_YEETALK_PRIMARY_ARGB = 0xFF6366F1.toInt()
private const val DEFAULT_YEETALK_SECONDARY_ARGB = 0xFF22D3EE.toInt()

enum class AppThemeStyle {
    CLASSIC,
    YEETALK_GRADIENT
}

@Immutable
data class CustomGradientThemeConfig(
    val primaryArgb: Int = DEFAULT_YEETALK_PRIMARY_ARGB,
    val secondaryArgb: Int = DEFAULT_YEETALK_SECONDARY_ARGB,
    val useSecondColor: Boolean = true
) {
    val primaryColor: Color get() = Color(primaryArgb)
    val secondaryColor: Color? get() = if (useSecondColor) Color(secondaryArgb) else null
    val activeColorCount: Int get() = if (useSecondColor) 2 else 1
}

@Immutable
data class MinimalGradientPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val primaryArgb: Int,
    val secondaryArgb: Int,
    val useSecondColor: Boolean = true
)

val YeetalkMinimalGradientPresets: List<MinimalGradientPreset> = listOf(
    MinimalGradientPreset(
        id = "aurora_indigo",
        name = "Yeetalk Aurora",
        subtitle = "Indigo · Cyan",
        primaryArgb = 0xFF6366F1.toInt(),
        secondaryArgb = 0xFF22D3EE.toInt(),
        useSecondColor = true
    ),
    MinimalGradientPreset(
        id = "midnight_velvet",
        name = "Velvet Glow",
        subtitle = "Violet · Rose",
        primaryArgb = 0xFF8B5CF6.toInt(),
        secondaryArgb = 0xFFEC4899.toInt(),
        useSecondColor = true
    ),
    MinimalGradientPreset(
        id = "emerald_mist",
        name = "Nordic Mint",
        subtitle = "Emerald · Sky",
        primaryArgb = 0xFF10B981.toInt(),
        secondaryArgb = 0xFF0EA5E9.toInt(),
        useSecondColor = true
    ),
    MinimalGradientPreset(
        id = "amber_dusk",
        name = "Amber Dusk",
        subtitle = "Gold · Coral",
        primaryArgb = 0xFFF59E0B.toInt(),
        secondaryArgb = 0xFFFB7185.toInt(),
        useSecondColor = true
    ),
    MinimalGradientPreset(
        id = "glacier_cobalt",
        name = "Glacier Blue",
        subtitle = "Cobalt · Periwinkle",
        primaryArgb = 0xFF3B82F6.toInt(),
        secondaryArgb = 0xFF818CF8.toInt(),
        useSecondColor = true
    ),
    MinimalGradientPreset(
        id = "mono_minimal",
        name = "Mono Slate",
        subtitle = "1-Color Minimal",
        primaryArgb = 0xFF64748B.toInt(),
        secondaryArgb = 0xFF64748B.toInt(),
        useSecondColor = false
    )
)

/**
 * Global multi-theme controller:
 *  - CLASSIC: Default Cream White + Mango / Cocoa Dark + Mango
 *  - YEETALK_GRADIENT: Minimalist Yeetalk-style gradient theme with Dark/Light modes and
 *    up to 2 user-customizable colors (1 monochrome minimal or 2-color blend).
 */
object AppThemeManager {
    private val _isDarkTheme = MutableStateFlow(false)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    private val _themeStyle = MutableStateFlow(AppThemeStyle.CLASSIC)
    val themeStyle: StateFlow<AppThemeStyle> = _themeStyle.asStateFlow()

    private val _customGradientConfig = MutableStateFlow(CustomGradientThemeConfig())
    val customGradientConfig: StateFlow<CustomGradientThemeConfig> = _customGradientConfig.asStateFlow()

    @Volatile
    private var initialized = false

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _isDarkTheme.value = prefs.getBoolean(KEY_APP_DARK_THEME, false)
        val rawStyle = prefs.getString(KEY_APP_THEME_STYLE, AppThemeStyle.CLASSIC.name)
        _themeStyle.value = runCatching { AppThemeStyle.valueOf(rawStyle ?: AppThemeStyle.CLASSIC.name) }
            .getOrDefault(AppThemeStyle.CLASSIC)
        val pArgb = prefs.getInt(KEY_GRADIENT_PRIMARY_ARGB, DEFAULT_YEETALK_PRIMARY_ARGB)
        val sArgb = prefs.getInt(KEY_GRADIENT_SECONDARY_ARGB, DEFAULT_YEETALK_SECONDARY_ARGB)
        val useSecond = prefs.getBoolean(KEY_GRADIENT_USE_SECOND_COLOR, true)
        _customGradientConfig.value = CustomGradientThemeConfig(
            primaryArgb = pArgb,
            secondaryArgb = sArgb,
            useSecondColor = useSecond
        )
        initialized = true
    }

    @Synchronized
    fun setDarkTheme(context: Context, isDark: Boolean) {
        _isDarkTheme.value = isDark
        initialized = true
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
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
        isDark: Boolean = _isDarkTheme.value
    ) {
        val pArgb = primaryColor.toArgb()
        val sArgb = (secondaryColor ?: primaryColor).toArgb()
        val useSecond = secondaryColor != null
        val nextConfig = CustomGradientThemeConfig(
            primaryArgb = pArgb,
            secondaryArgb = sArgb,
            useSecondColor = useSecond
        )
        _customGradientConfig.value = nextConfig
        _themeStyle.value = AppThemeStyle.YEETALK_GRADIENT
        _isDarkTheme.value = isDark
        initialized = true
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APP_THEME_STYLE, AppThemeStyle.YEETALK_GRADIENT.name)
            .putBoolean(KEY_APP_DARK_THEME, isDark)
            .putInt(KEY_GRADIENT_PRIMARY_ARGB, pArgb)
            .putInt(KEY_GRADIENT_SECONDARY_ARGB, sArgb)
            .putBoolean(KEY_GRADIENT_USE_SECOND_COLOR, useSecond)
            .commit()
    }

    @Synchronized
    fun resetToClassicTheme(
        context: Context,
        isDark: Boolean = _isDarkTheme.value
    ) {
        _themeStyle.value = AppThemeStyle.CLASSIC
        _isDarkTheme.value = isDark
        initialized = true
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APP_THEME_STYLE, AppThemeStyle.CLASSIC.name)
            .putBoolean(KEY_APP_DARK_THEME, isDark)
            .commit()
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
    val bgGradient: List<Color> = listOf(bg, bg)
) {
    fun accentBrush(): Brush = Brush.linearGradient(accentGradient)

    fun softAccentBrush(alpha: Float = 0.18f): Brush =
        Brush.linearGradient(accentGradient.map { it.copy(alpha = alpha) })

    fun ambientBgBrush(): Brush = Brush.verticalGradient(bgGradient)
}

fun contrastInkFor(background: Color): Color {
    val luminance = 0.2126f * background.red + 0.7152f * background.green + 0.0722f * background.blue
    return if (luminance > 0.50f) Color(0xFF090D16) else Color(0xFFFFFFFF)
}

fun buildMinimalGradientFunkyColors(
    isDark: Boolean,
    primaryColor: Color,
    secondaryColor: Color?
): FunkyColors {
    val resolvedSecondary = secondaryColor ?: lerp(
        primaryColor,
        if (isDark) Color(0xFF94A3B8) else Color(0xFF475569),
        0.38f
    )
    val onPrimary = contrastInkFor(primaryColor)

    return if (isDark) {
        val baseObsidian = Color(0xFF080B12)
        val baseSurface = Color(0xFF101521)
        val baseSoft = Color(0xFF171F31)
        FunkyColors(
            isDark = true,
            bg = lerp(baseObsidian, primaryColor, 0.05f),
            surface = lerp(baseSurface, primaryColor, 0.045f),
            soft = lerp(baseSoft, primaryColor, 0.22f),
            ink = Color(0xFFF8FAFC),
            mute = Color(0xFF94A3B8),
            line = lerp(Color(0xFF232B3D), primaryColor, 0.16f).copy(alpha = 0.76f),
            mango = primaryColor,
            onMango = onPrimary,
            ok = Color(0xFF22C55E),
            danger = Color(0xFFFB7185),
            isMinimalGradient = true,
            secondaryAccent = resolvedSecondary,
            accentGradient = listOf(primaryColor, resolvedSecondary),
            bgGradient = listOf(
                lerp(Color(0xFF090D16), primaryColor, 0.19f),
                lerp(Color(0xFF0A0F1A), resolvedSecondary, 0.10f),
                Color(0xFF06080E)
            )
        )
    } else {
        val baseMist = Color(0xFFF7F9FC)
        FunkyColors(
            isDark = false,
            bg = lerp(baseMist, primaryColor, 0.04f),
            surface = Color(0xFFFFFFFF),
            soft = lerp(Color(0xFFFFFFFF), primaryColor, 0.13f),
            ink = Color(0xFF0F172A),
            mute = Color(0xFF64748B),
            line = lerp(Color(0xFFE2E8F0), primaryColor, 0.14f),
            mango = primaryColor,
            onMango = onPrimary,
            ok = Color(0xFF10B981),
            danger = Color(0xFFEF4444),
            isMinimalGradient = true,
            secondaryAccent = resolvedSecondary,
            accentGradient = listOf(primaryColor, resolvedSecondary),
            bgGradient = listOf(
                lerp(Color(0xFFFFFFFF), primaryColor, 0.14f),
                lerp(Color(0xFFF8FAFC), resolvedSecondary, 0.08f),
                Color(0xFFF5F7FB)
            )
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
    val storedDark by AppThemeManager.isDarkTheme.collectAsState()
    val themeStyle by AppThemeManager.themeStyle.collectAsState()
    val customGradient by AppThemeManager.customGradientConfig.collectAsState()
    val effectiveDark = darkTheme ?: storedDark

    val funkyPalette = when (themeStyle) {
        AppThemeStyle.YEETALK_GRADIENT -> buildMinimalGradientFunkyColors(
            isDark = effectiveDark,
            primaryColor = customGradient.primaryColor,
            secondaryColor = customGradient.secondaryColor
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
        themeStyle == AppThemeStyle.YEETALK_GRADIENT && effectiveDark -> darkColorScheme(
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
        themeStyle == AppThemeStyle.YEETALK_GRADIENT -> lightColorScheme(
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
        LocalFunkyColors provides funkyPalette
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}

