package com.example.ui.screens.store

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.theme.AppThemeManager
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.FunkyColors
import com.example.ui.theme.GradientFlowStyle
import com.example.ui.theme.LocalAppDarkTheme
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.MinimalGradientPresets
import com.example.ui.theme.MinimalSurfaceStyle
import com.example.ui.theme.NeonLuxeCrimson
import com.example.ui.theme.NeonLuxeIceMist
import com.example.ui.theme.NeonLuxeObsidian
import com.example.ui.theme.NeonLuxeVoltLime
import com.example.ui.theme.buildMinimalGradientFunkyColors
import com.example.ui.theme.contrastInkFor
import com.example.ui.theme.isNeonLuxePalette
import com.example.ui.theme.minimalAmbientBackground
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private data class StudioSwatch(
    val name: String,
    val color: Color
)

private val MinimalStudioSwatches = listOf(
    StudioSwatch("Volt Lime", NeonLuxeVoltLime),
    StudioSwatch("Neon Rose", NeonLuxeCrimson),
    StudioSwatch("Ice Mist", NeonLuxeIceMist),
    StudioSwatch("Obsidian", NeonLuxeObsidian),
    StudioSwatch("Indigo", Color(0xFF6366F1)),
    StudioSwatch("Cyan", Color(0xFF22D3EE)),
    StudioSwatch("Violet", Color(0xFF8B5CF6)),
    StudioSwatch("Rose", Color(0xFFEC4899)),
    StudioSwatch("Emerald", Color(0xFF10B981)),
    StudioSwatch("Sky", Color(0xFF0EA5E9)),
    StudioSwatch("Cobalt", Color(0xFF3B82F6)),
    StudioSwatch("Coral", Color(0xFFFB7185)),
    StudioSwatch("Amber", Color(0xFFF59E0B)),
    StudioSwatch("Teal", Color(0xFF14B8A6)),
    StudioSwatch("Lavender", Color(0xFFA78BFA)),
    StudioSwatch("Slate", Color(0xFF64748B))
)

private fun colorToHslTriple(color: Color): Triple<Float, Float, Float> {
    val r = color.red
    val g = color.green
    val b = color.blue
    val maxVal = max(r, max(g, b))
    val minVal = min(r, min(g, b))
    val l = (maxVal + minVal) / 2f
    if (maxVal == minVal) {
        return Triple(0f, 0f, l)
    }
    val d = maxVal - minVal
    val s = if (l > 0.5f) d / (2f - maxVal - minVal) else d / (maxVal + minVal)
    val h = when (maxVal) {
        r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
        g -> ((b - r) / d + 2f) * 60f
        else -> ((r - g) / d + 4f) * 60f
    }
    return Triple(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
}

private fun hslToComposeColor(hue: Float, sat: Float, light: Float): Color {
    val h = ((hue % 360f) + 360f) % 360f
    val s = sat.coerceIn(0f, 1f)
    val l = light.coerceIn(0f, 1f)
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f
    )
}

private fun harmonizeSecondaryFrom(primary: Color): Color {
    val (h, s, l) = colorToHslTriple(primary)
    val shiftedHue = (h + 44f) % 360f
    return hslToComposeColor(
        hue = shiftedHue,
        sat = (s * 0.96f).coerceIn(0.45f, 0.92f),
        light = (l + 0.06f).coerceIn(0.40f, 0.68f)
    )
}

private fun colorToHexLabel(color: Color): String {
    val rgb = color.toArgb() and 0xFFFFFF
    return String.format("#%06X", rgb)
}

@Composable
fun MinimalGradientThemeStoreBanner(
    onOpenStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalAppDarkTheme.current
    val funkyColors = LocalFunkyColors.current
    val themeStyle by AppThemeManager.themeStyle.collectAsState()
    val customConfig by AppThemeManager.customGradientConfig.collectAsState()

    val isGradientActive = themeStyle == AppThemeStyle.MINIMAL_GRADIENT
    val c1 = customConfig.primaryColor
    val c2 = customConfig.secondaryColor ?: c1

    val previewPalette = remember(isDark, c1, customConfig) {
        buildMinimalGradientFunkyColors(
            isDark = isDark,
            primaryColor = c1,
            secondaryColor = customConfig.secondaryColor,
            flowStyle = customConfig.flowStyle,
            glowIntensity = customConfig.glowIntensity,
            surfaceStyle = customConfig.surfaceStyle
        )
    }

    val cardBgBrush = if (isDark) {
        Brush.linearGradient(
            listOf(
                Color(0xFF0C111E),
                c1.copy(alpha = 0.24f),
                c2.copy(alpha = 0.14f)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                Color(0xFFFFFFFF),
                c1.copy(alpha = 0.12f),
                c2.copy(alpha = 0.10f)
            )
        )
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent,
        border = BorderStroke(
            width = if (isGradientActive) 1.6.dp else 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    c1.copy(alpha = if (isGradientActive) 0.92f else 0.45f),
                    c2.copy(alpha = if (isGradientActive) 0.86f else 0.35f)
                )
            )
        ),
        shadowElevation = if (isDark) 2.dp else 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("store_minimal_gradient_theme_card")
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onOpenStudio)
    ) {
        Row(
            modifier = Modifier
                .background(cardBgBrush)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(c1, c2)))
                    .border(1.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_palette),
                    contentDescription = "Minimal Gradient Theme",
                    tint = contrastInkFor(c1),
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val isNeonLuxe = isNeonLuxePalette(
                        customConfig.primaryArgb,
                        customConfig.secondaryArgb,
                        customConfig.useSecondColor
                    )
                    Text(
                        text = if (isNeonLuxe) "Neon Luxe" else "Minimal Gradient",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = if (isGradientActive) {
                            previewPalette.ok.copy(alpha = 0.16f)
                        } else {
                            c1.copy(alpha = 0.14f)
                        }
                    ) {
                        Text(
                            text = if (isGradientActive) "ACTIVE" else "MAX 2 COLORS",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Black,
                            color = if (isGradientActive) previewPalette.ok else c1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "${customConfig.flowStyle.label} · ${if (isDark) "Dark" else "Light"} · ${customConfig.activeColorCount}/2 custom colors",
                    fontSize = 12.sp,
                    color = funkyColors.mute,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(Brush.linearGradient(listOf(c1, c2)))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isGradientActive) "Edit" else "Studio",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = contrastInkFor(c1)
                )
            }
        }
    }
}

@Composable
fun MinimalGradientThemeStudioDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activeStyle by AppThemeManager.themeStyle.collectAsState()
    val storedDark by AppThemeManager.isDarkTheme.collectAsState()
    val storedConfig by AppThemeManager.customGradientConfig.collectAsState()

    var draftDark by remember { mutableStateOf(storedDark) }
    var draftPrimary by remember { mutableStateOf(storedConfig.primaryColor) }
    var draftSecondary by remember { mutableStateOf(Color(storedConfig.secondaryArgb)) }
    var draftUseSecondColor by remember { mutableStateOf(storedConfig.useSecondColor) }
    var draftFlowStyle by remember { mutableStateOf(storedConfig.flowStyle) }
    var draftGlowIntensity by remember { mutableFloatStateOf(storedConfig.glowIntensity) }
    var draftSurfaceStyle by remember { mutableStateOf(storedConfig.surfaceStyle) }
    var editingSlot by remember { mutableIntStateOf(0) } // 0 = Color 1, 1 = Color 2
    var previewScene by remember { mutableIntStateOf(0) } // 0 = Home, 1 = Room, 2 = Chats

    BackHandler { onDismiss() }

    val activeSlotColor = if (editingSlot == 0 || !draftUseSecondColor) draftPrimary else draftSecondary
    val (hslHue, hslSat, hslLight) = remember(activeSlotColor) { colorToHslTriple(activeSlotColor) }

    val previewColors = remember(
        draftDark,
        draftPrimary,
        draftSecondary,
        draftUseSecondColor,
        draftFlowStyle,
        draftGlowIntensity,
        draftSurfaceStyle
    ) {
        buildMinimalGradientFunkyColors(
            isDark = draftDark,
            primaryColor = draftPrimary,
            secondaryColor = if (draftUseSecondColor) draftSecondary else null,
            flowStyle = draftFlowStyle,
            glowIntensity = draftGlowIntensity,
            surfaceStyle = draftSurfaceStyle
        )
    }

    val animBgTop by animateColorAsState(previewColors.bgGradient.first(), tween(220), label = "bgTop")
    val animBgMid by animateColorAsState(previewColors.bgGradient[previewColors.bgGradient.size / 2], tween(220), label = "bgMid")
    val animBgBottom by animateColorAsState(previewColors.bgGradient.last(), tween(220), label = "bgBottom")

    fun updateActiveSlotColor(newColor: Color) {
        if (editingSlot == 1 && draftUseSecondColor) {
            draftSecondary = newColor
        } else {
            draftPrimary = newColor
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .minimalAmbientBackground(previewColors)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Clean Edge-to-Edge Studio Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(previewColors.glassSurfaceColor())
                                .border(1.dp, previewColors.line, CircleShape)
                                .testTag("theme_studio_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = previewColors.ink,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Gradient Studio",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = previewColors.ink
                            )
                            Text(
                                text = "${draftFlowStyle.label} · ${if (draftUseSecondColor) "2 / 2" else "1 / 2"} colors",
                                fontSize = 12.sp,
                                color = previewColors.mute
                            )
                        }
                    }

                    // Instant Dark / Light Switcher
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = previewColors.glassSurfaceColor(),
                        border = BorderStroke(1.dp, previewColors.line),
                        modifier = Modifier
                            .clip(RoundedCornerShape(100.dp))
                            .clickable { draftDark = !draftDark }
                            .testTag("theme_studio_dark_toggle")
                    ) {
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                painter = painterResource(
                                    id = if (draftDark) R.drawable.ic_moon else R.drawable.ic_sun
                                ),
                                contentDescription = if (draftDark) "Dark Mode" else "Light Mode",
                                tint = previewColors.mango,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (draftDark) "Dark" else "Light",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = previewColors.ink
                            )
                        }
                    }
                }

                // Main Scrollable Studio Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. LIVE INTERACTIVE MULTI-SCREEN PREVIEW
                    StudioLivePreviewCard(
                        previewColors = previewColors,
                        primaryColor = draftPrimary,
                        secondaryColor = if (draftUseSecondColor) draftSecondary else null,
                        isDark = draftDark,
                        previewScene = previewScene,
                        onSelectScene = { previewScene = it }
                    )

                    // 2. CURATED MINIMAL PRESETS
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Curated Gradient Presets",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = previewColors.ink
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(MinimalGradientPresets, key = { it.id }) { preset ->
                                val pColor = Color(preset.primaryArgb)
                                val sColor = Color(preset.secondaryArgb)
                                val isPresetSelected = draftPrimary.toArgb() == preset.primaryArgb &&
                                    draftUseSecondColor == preset.useSecondColor &&
                                    (!preset.useSecondColor || draftSecondary.toArgb() == preset.secondaryArgb)

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = previewColors.glassSurfaceColor(),
                                    border = BorderStroke(
                                        width = if (isPresetSelected) 1.8.dp else 1.dp,
                                        color = if (isPresetSelected) pColor else previewColors.line
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            draftPrimary = pColor
                                            draftSecondary = sColor
                                            draftUseSecondColor = preset.useSecondColor
                                            draftFlowStyle = preset.flowStyle
                                            if (!preset.useSecondColor) editingSlot = 0
                                        }
                                        .testTag("theme_preset_${preset.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (preset.useSecondColor) {
                                                        Brush.linearGradient(listOf(pColor, sColor))
                                                    } else {
                                                        Brush.linearGradient(listOf(pColor, pColor.copy(alpha = 0.65f)))
                                                    }
                                                )
                                                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                        )
                                        Column {
                                            Text(
                                                text = preset.name,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = previewColors.ink
                                            )
                                            Text(
                                                text = preset.subtitle,
                                                fontSize = 10.5.sp,
                                                color = previewColors.mute
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. CUSTOM COLORS CARD (MAX 2 COLORS ENFORCED)
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = previewColors.glassSurfaceColor(),
                        border = BorderStroke(1.dp, previewColors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Custom Gradient Palette",
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = previewColors.ink
                                    )
                                    Text(
                                        text = "Pick 1 monochrome or 2-color blend (max 2)",
                                        fontSize = 11.5.sp,
                                        color = previewColors.mute
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(100.dp),
                                    color = previewColors.soft
                                ) {
                                    Text(
                                        text = if (draftUseSecondColor) "2 / 2 Colors" else "1 / 2 Color",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = previewColors.mango,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            // Slot 1 & Slot 2 Cards + Swap + Harmonize
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ColorSlotSelectorCard(
                                    label = "Color 1",
                                    hex = colorToHexLabel(draftPrimary),
                                    color = draftPrimary,
                                    isSelected = editingSlot == 0 || !draftUseSecondColor,
                                    previewColors = previewColors,
                                    onClick = { editingSlot = 0 },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("theme_slot_primary")
                                )

                                IconButton(
                                    onClick = {
                                        if (draftUseSecondColor) {
                                            val tmp = draftPrimary
                                            draftPrimary = draftSecondary
                                            draftSecondary = tmp
                                        }
                                    },
                                    enabled = draftUseSecondColor,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(previewColors.soft.copy(alpha = if (draftUseSecondColor) 1f else 0.4f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.SwapHoriz,
                                        contentDescription = "Swap Colors",
                                        tint = if (draftUseSecondColor) previewColors.ink else previewColors.mute,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                ColorSlotSelectorCard(
                                    label = if (draftUseSecondColor) "Color 2" else "Color 2 (Off)",
                                    hex = if (draftUseSecondColor) colorToHexLabel(draftSecondary) else "Mono",
                                    color = if (draftUseSecondColor) draftSecondary else previewColors.mute.copy(alpha = 0.25f),
                                    isSelected = draftUseSecondColor && editingSlot == 1,
                                    previewColors = previewColors,
                                    onClick = {
                                        if (!draftUseSecondColor) {
                                            draftUseSecondColor = true
                                        }
                                        editingSlot = 1
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("theme_slot_secondary")
                                )
                            }

                            // 2nd color toggle + Auto Harmonize button
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(previewColors.bg.copy(alpha = 0.65f))
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "2nd blend color",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = previewColors.ink
                                    )
                                    Switch(
                                        checked = draftUseSecondColor,
                                        onCheckedChange = { enabled ->
                                            draftUseSecondColor = enabled
                                            if (!enabled) editingSlot = 0
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = previewColors.onMango,
                                            checkedTrackColor = previewColors.mango,
                                            uncheckedThumbColor = previewColors.mute,
                                            uncheckedTrackColor = previewColors.line
                                        ),
                                        modifier = Modifier.testTag("theme_second_color_switch")
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = previewColors.soft,
                                    border = BorderStroke(1.dp, previewColors.line),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            draftUseSecondColor = true
                                            draftSecondary = harmonizeSecondaryFrom(draftPrimary)
                                            editingSlot = 1
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AutoAwesome,
                                            contentDescription = "Auto match second color",
                                            tint = previewColors.mango,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Match",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = previewColors.ink
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "Quick swatches for ${if (editingSlot == 1 && draftUseSecondColor) "Color 2" else "Color 1"}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = previewColors.mute
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MinimalStudioSwatches.forEach { swatch ->
                                    val isChosen = activeSlotColor.toArgb() == swatch.color.toArgb()
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(swatch.color)
                                            .border(
                                                width = if (isChosen) 2.5.dp else 1.dp,
                                                color = if (isChosen) previewColors.ink else Color.White.copy(alpha = 0.28f),
                                                shape = CircleShape
                                            )
                                            .clickable { updateActiveSlotColor(swatch.color) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isChosen) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(contrastInkFor(swatch.color))
                                            )
                                        }
                                    }
                                }
                            }

                            // HSL Fine-tune Sliders (natural height so thumb is never clipped)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                StudioSliderRow(
                                    label = "Hue",
                                    valueText = "${hslHue.toInt()}°",
                                    value = hslHue,
                                    valueRange = 0f..360f,
                                    accentColor = activeSlotColor,
                                    previewColors = previewColors,
                                    onValueChange = { nextHue ->
                                        updateActiveSlotColor(
                                            hslToComposeColor(nextHue, hslSat.coerceAtLeast(0.18f), hslLight)
                                        )
                                    }
                                )
                                StudioSliderRow(
                                    label = "Saturation",
                                    valueText = "${(hslSat * 100).toInt()}%",
                                    value = hslSat,
                                    valueRange = 0.05f..1f,
                                    accentColor = activeSlotColor,
                                    previewColors = previewColors,
                                    onValueChange = { nextSat ->
                                        updateActiveSlotColor(hslToComposeColor(hslHue, nextSat, hslLight))
                                    }
                                )
                                StudioSliderRow(
                                    label = "Brightness",
                                    valueText = "${(hslLight * 100).toInt()}%",
                                    value = hslLight,
                                    valueRange = 0.24f..0.78f,
                                    accentColor = activeSlotColor,
                                    previewColors = previewColors,
                                    onValueChange = { nextLight ->
                                        updateActiveSlotColor(hslToComposeColor(hslHue, hslSat, nextLight))
                                    }
                                )
                            }
                        }
                    }

                    // 4. ADVANCED ATMOSPHERE & SURFACE ENGINE
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = previewColors.glassSurfaceColor(),
                        border = BorderStroke(1.dp, previewColors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Atmosphere & Surface Engine",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = previewColors.ink
                            )

                            Text(
                                text = "Gradient Flow",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = previewColors.mute
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GradientFlowStyle.entries.forEach { flow ->
                                    val selected = draftFlowStyle == flow
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color.Transparent,
                                        border = BorderStroke(
                                            width = if (selected) 1.6.dp else 1.dp,
                                            color = if (selected) previewColors.mango else previewColors.line
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { draftFlowStyle = flow }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .then(
                                                    if (selected) Modifier.background(previewColors.accentBrush())
                                                    else Modifier.background(previewColors.bg.copy(alpha = 0.6f))
                                                )
                                                .padding(horizontal = 14.dp, vertical = 9.dp)
                                        ) {
                                            Column {
                                                Text(
                                                    text = flow.label,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (selected) previewColors.onMango else previewColors.ink
                                                )
                                                Text(
                                                    text = flow.subtitle,
                                                    fontSize = 10.sp,
                                                    color = if (selected) previewColors.onMango.copy(alpha = 0.85f) else previewColors.mute
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            StudioSliderRow(
                                label = "Ambient Glow Intensity",
                                valueText = "${(draftGlowIntensity * 100).toInt()}%",
                                value = draftGlowIntensity,
                                valueRange = 0.25f..1.0f,
                                accentColor = previewColors.mango,
                                previewColors = previewColors,
                                onValueChange = { draftGlowIntensity = it }
                            )

                            Text(
                                text = "Card Surface Style",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = previewColors.mute
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MinimalSurfaceStyle.entries.forEach { surfaceMode ->
                                    val selected = draftSurfaceStyle == surfaceMode
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) previewColors.soft else previewColors.bg.copy(alpha = 0.6f),
                                        border = BorderStroke(
                                            width = if (selected) 1.6.dp else 1.dp,
                                            color = if (selected) previewColors.mango else previewColors.line
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { draftSurfaceStyle = surfaceMode }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 42.dp)
                                                .padding(horizontal = 6.dp, vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = surfaceMode.label,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) previewColors.mango else previewColors.ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }

                // Bottom Action Bar (with explicit navigationBarsPadding)
                Surface(
                    color = previewColors.glassSurfaceColor(0.95f),
                    border = BorderStroke(1.dp, previewColors.line),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (activeStyle == AppThemeStyle.MINIMAL_GRADIENT) {
                            OutlinedButton(
                                onClick = {
                                    AppThemeManager.resetToClassicTheme(context, isDark = draftDark)
                                    Toast.makeText(context, "Restored Classic theme", Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                },
                                border = BorderStroke(1.dp, previewColors.line),
                                shape = RoundedCornerShape(100.dp),
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("theme_studio_reset_button")
                            ) {
                                Text(
                                    text = "Classic",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = previewColors.ink
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .clip(RoundedCornerShape(100.dp))
                                .background(previewColors.accentBrush())
                                .clickable {
                                    AppThemeManager.applyMinimalGradientTheme(
                                        context = context,
                                        primaryColor = draftPrimary,
                                        secondaryColor = if (draftUseSecondColor) draftSecondary else null,
                                        isDark = draftDark,
                                        flowStyle = draftFlowStyle,
                                        glowIntensity = draftGlowIntensity,
                                        surfaceStyle = draftSurfaceStyle
                                    )
                                    Toast.makeText(
                                        context,
                                        "Minimal Gradient theme applied!",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    onDismiss()
                                }
                                .testTag("theme_studio_apply_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Apply Theme",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = previewColors.onMango
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioLivePreviewCard(
    previewColors: FunkyColors,
    primaryColor: Color,
    secondaryColor: Color?,
    isDark: Boolean,
    previewScene: Int,
    onSelectScene: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, previewColors.line),
        shadowElevation = if (isDark) 4.dp else 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .minimalAmbientBackground(previewColors)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar + Interactive Scene Switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Funky",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = previewColors.ink
                    )
                    Text(
                        text = "Talk",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = previewColors.mango
                    )
                    Box(
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(primaryColor)
                    )
                    if (secondaryColor != null) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(secondaryColor)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(previewColors.glassSurfaceColor())
                        .border(1.dp, previewColors.line, RoundedCornerShape(100.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf("Home", "Room", "Chat").forEachIndexed { idx, title ->
                        val active = previewScene == idx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(100.dp))
                                .then(
                                    if (active) Modifier.background(previewColors.accentBrush())
                                    else Modifier
                                )
                                .clickable { onSelectScene(idx) }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = title,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) previewColors.onMango else previewColors.mute
                            )
                        }
                    }
                }
            }

            // Dynamic Mini Scene Preview
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = previewColors.glassSurfaceColor(),
                border = BorderStroke(1.dp, previewColors.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                when (previewScene) {
                    0 -> {
                        // Home Mini Card
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Good Evening, Alex",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = previewColors.ink
                                    )
                                    Text(
                                        text = "12 live language circles · 4 friends online",
                                        fontSize = 11.sp,
                                        color = previewColors.mute
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(100.dp))
                                        .background(previewColors.accentBrush())
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "LIVE",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        color = previewColors.onMango
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("English", "Japanese", "Korean").forEachIndexed { idx, lang ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(100.dp))
                                            .then(
                                                if (idx == 0) Modifier.background(previewColors.accentBrush())
                                                else Modifier
                                                    .background(previewColors.soft)
                                                    .border(0.8.dp, previewColors.line, RoundedCornerShape(100.dp))
                                            )
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = lang,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (idx == 0) previewColors.onMango else previewColors.ink
                                        )
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        // Voice Room Mini Card
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Late Night Chill Lounge",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = previewColors.ink
                                )
                                Text(
                                    text = "English · Japanese · 8 listening",
                                    fontSize = 11.sp,
                                    color = previewColors.mute
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(previewColors.accentBrush())
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "Join",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = previewColors.onMango
                                )
                            }
                        }
                    }
                    else -> {
                        // Chat Bubbles Mini Preview
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = previewColors.soft
                            ) {
                                Text(
                                    text = "Clean gradient vibe ✨",
                                    fontSize = 11.sp,
                                    color = previewColors.ink,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(previewColors.accentBrush())
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "Looks super modern!",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = previewColors.onMango
                                )
                            }
                        }
                    }
                }
            }

            // Floating Minimal Dock Preview
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = previewColors.glassSurfaceColor(),
                border = BorderStroke(1.dp, previewColors.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(previewColors.accentBrush())
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "Home",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = previewColors.onMango
                        )
                    }
                    Text("Discover", fontSize = 11.sp, color = previewColors.mute, fontWeight = FontWeight.Medium)
                    Text("Moments", fontSize = 11.sp, color = previewColors.mute, fontWeight = FontWeight.Medium)
                    Text("Chats", fontSize = 11.sp, color = previewColors.mute, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun ColorSlotSelectorCard(
    label: String,
    hex: String,
    color: Color,
    isSelected: Boolean,
    previewColors: FunkyColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) previewColors.soft else previewColors.bg.copy(alpha = 0.65f),
        border = BorderStroke(
            width = if (isSelected) 1.8.dp else 1.dp,
            color = if (isSelected) previewColors.mango else previewColors.line
        ),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            )
            Column {
                Text(
                    text = label,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = previewColors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = hex,
                    fontSize = 10.5.sp,
                    color = previewColors.mute,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun StudioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    previewColors: FunkyColors,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = previewColors.ink
            )
            Text(
                text = valueText,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = previewColors.mute
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = previewColors.line
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
