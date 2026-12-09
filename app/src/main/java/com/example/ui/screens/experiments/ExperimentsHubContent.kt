package com.example.ui.screens.experiments

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AppThemeManager
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.GradientFlowStyle
import com.example.ui.theme.LocalAppDarkTheme
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.LocalUiExperiments
import com.example.ui.theme.MainScreenUiMode
import com.example.ui.theme.MinimalGradientPresets
import com.example.ui.theme.MinimalSurfaceStyle
import com.example.ui.theme.NeonLuxeCrimson
import com.example.ui.theme.NeonLuxeIceMist
import com.example.ui.theme.NeonLuxeObsidian
import com.example.ui.theme.NeonLuxeVoltLime
import com.example.ui.theme.UiExperimentManager
import com.example.ui.theme.isNeonLuxePalette

@Composable
fun ExperimentsHubContent(
    onOpenMinimalGradientStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    val themeStyle by AppThemeManager.themeStyle.collectAsState()
    val customGradient by AppThemeManager.customGradientConfig.collectAsState()
    val rollbackBackup by AppThemeManager.rollbackBackup.collectAsState()
    val uiExperiments = LocalUiExperiments.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Main Screen Design Chooser (Minimalist New vs Classic Old)
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = funkyColors.glassSurfaceColor(),
                border = BorderStroke(
                    width = 1.dp,
                    brush = if (funkyColors.isMinimalGradient) funkyColors.accentBorderBrush(0.38f)
                    else Brush.linearGradient(listOf(funkyColors.line, funkyColors.line))
                ),
                shadowElevation = if (isDark) 2.dp else 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Main Screen Design",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = funkyColors.ink
                            )
                            Text(
                                text = "Switch live between Minimalist and Classic layouts",
                                fontSize = 12.sp,
                                color = funkyColors.mute
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(100.dp))
                                .background(funkyColors.soft)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (uiExperiments.isModernMinimalActive) "New UI" else "Classic",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.mango
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        UiModePreviewCard(
                            title = "Minimalist (New)",
                            subtitle = "Floating dock & glass cards",
                            isSelected = uiExperiments.isModernMinimalActive,
                            isModernPreview = true,
                            onClick = {
                                UiExperimentManager.setMasterUiMode(context, MainScreenUiMode.MODERN_MINIMAL)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("experiment_mode_modern")
                        )
                        UiModePreviewCard(
                            title = "Classic (Old)",
                            subtitle = "Original layout (+ Neon option)",
                            isSelected = !uiExperiments.isModernMinimalActive,
                            isModernPreview = false,
                            onClick = {
                                UiExperimentManager.setMasterUiMode(context, MainScreenUiMode.CLASSIC)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("experiment_mode_classic")
                        )
                    }
                }
            }
        }

        // 2. Minimal Gradient Theme Card + Presets
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = funkyColors.glassSurfaceColor(),
                border = BorderStroke(
                    width = 1.dp,
                    brush = if (funkyColors.isMinimalGradient) funkyColors.accentBorderBrush(0.30f)
                    else Brush.linearGradient(listOf(funkyColors.line, funkyColors.line))
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Minimal Gradient Theme",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = funkyColors.ink
                            )
                            Text(
                                text = "Neon Luxe default · up to 2 colors, flow & frost",
                                fontSize = 12.sp,
                                color = funkyColors.mute
                            )
                        }
                        Surface(
                            onClick = { AppThemeManager.toggleDarkTheme(context) },
                            shape = RoundedCornerShape(100.dp),
                            color = funkyColors.soft,
                            border = BorderStroke(1.dp, funkyColors.line),
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .testTag("experiment_dark_toggle")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isDark) "Dark" else "Light",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = funkyColors.ink
                                )
                            }
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(MinimalGradientPresets, key = { it.id }) { preset ->
                            val isCurrent = themeStyle == AppThemeStyle.MINIMAL_GRADIENT &&
                                customGradient.primaryArgb == preset.primaryArgb &&
                                customGradient.secondaryArgb == preset.secondaryArgb &&
                                customGradient.useSecondColor == preset.useSecondColor
                            val pColor = Color(preset.primaryArgb)
                            val sColor = if (preset.useSecondColor) Color(preset.secondaryArgb) else pColor
                            val isNeonPreset = isNeonLuxePalette(
                                preset.primaryArgb,
                                preset.secondaryArgb,
                                preset.useSecondColor
                            )
                            Surface(
                                onClick = {
                                    AppThemeManager.applyMinimalGradientTheme(
                                        context = context,
                                        primaryColor = pColor,
                                        secondaryColor = if (preset.useSecondColor) sColor else null,
                                        isDark = if (isNeonPreset) true else isDark,
                                        flowStyle = preset.flowStyle,
                                        glowIntensity = customGradient.glowIntensity,
                                        surfaceStyle = customGradient.surfaceStyle
                                    )
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = if (isCurrent) funkyColors.soft else funkyColors.surface,
                                border = BorderStroke(
                                    width = if (isCurrent) 1.5.dp else 1.dp,
                                    color = if (isCurrent) pColor else funkyColors.line
                                ),
                                modifier = Modifier
                                    .width(130.dp)
                                    .testTag("experiment_preset_${preset.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (isNeonPreset) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(22.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    Brush.horizontalGradient(
                                                        listOf(NeonLuxeObsidian, NeonLuxeVoltLime, NeonLuxeCrimson)
                                                    )
                                                )
                                                .border(0.6.dp, NeonLuxeIceMist.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(22.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Brush.horizontalGradient(listOf(pColor, sColor)))
                                        )
                                    }
                                    Text(
                                        text = if (isNeonPreset) "${preset.name} ★" else preset.name,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = funkyColors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = preset.subtitle,
                                        fontSize = 10.sp,
                                        color = funkyColors.mute,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Button(
                        onClick = onOpenMinimalGradientStudio,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = funkyColors.mango,
                            contentColor = funkyColors.onMango
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("experiment_open_theme_studio")
                    ) {
                        Text(
                            text = "Open Theme Studio",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // 3. One-Tap Looks (Covers both New Minimalist & Classic Old UI + Neon Luxe)
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = funkyColors.glassSurfaceColor(),
                border = BorderStroke(1.dp, funkyColors.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "One-Tap Looks (New & Old UI)",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickLookChip(
                            label = "Neon Luxe ★",
                            colors = listOf(NeonLuxeObsidian, NeonLuxeVoltLime, NeonLuxeCrimson),
                            onClick = {
                                AppThemeManager.applyNeonLuxeTheme(
                                    context = context,
                                    isDark = true,
                                    uiMode = MainScreenUiMode.MODERN_MINIMAL
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("experiment_look_neon_new")
                        )
                        QuickLookChip(
                            label = "Neon · Old UI",
                            colors = listOf(NeonLuxeVoltLime, NeonLuxeCrimson),
                            onClick = {
                                AppThemeManager.applyNeonLuxeTheme(
                                    context = context,
                                    isDark = true,
                                    uiMode = MainScreenUiMode.CLASSIC
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("experiment_look_neon_old")
                        )
                        QuickLookChip(
                            label = "Neon Mist",
                            colors = listOf(NeonLuxeIceMist, NeonLuxeVoltLime, NeonLuxeCrimson),
                            onClick = {
                                AppThemeManager.applyNeonLuxeTheme(
                                    context = context,
                                    isDark = false,
                                    uiMode = MainScreenUiMode.MODERN_MINIMAL
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("experiment_look_neon_light")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickLookChip(
                            label = "Obsidian Glow",
                            colors = listOf(Color(0xFF6366F1), Color(0xFF22D3EE)),
                            onClick = {
                                AppThemeManager.applyMinimalGradientTheme(
                                    context = context,
                                    primaryColor = Color(0xFF6366F1),
                                    secondaryColor = Color(0xFF22D3EE),
                                    isDark = true,
                                    flowStyle = GradientFlowStyle.AURORA_GLOW,
                                    glowIntensity = 0.70f,
                                    surfaceStyle = MinimalSurfaceStyle.FROSTED_GLASS
                                )
                                UiExperimentManager.setMasterUiMode(context, MainScreenUiMode.MODERN_MINIMAL)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        QuickLookChip(
                            label = "Glass Daylight",
                            colors = listOf(Color(0xFF10B981), Color(0xFF0EA5E9)),
                            onClick = {
                                AppThemeManager.applyMinimalGradientTheme(
                                    context = context,
                                    primaryColor = Color(0xFF10B981),
                                    secondaryColor = Color(0xFF0EA5E9),
                                    isDark = false,
                                    flowStyle = GradientFlowStyle.SILK_ANGLE,
                                    glowIntensity = 0.52f,
                                    surfaceStyle = MinimalSurfaceStyle.CRISP_MINIMAL
                                )
                                UiExperimentManager.setMasterUiMode(context, MainScreenUiMode.MODERN_MINIMAL)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        QuickLookChip(
                            label = "Original Old",
                            colors = listOf(Color(0xFFFFB627), Color(0xFFF59E0B)),
                            onClick = {
                                AppThemeManager.rollbackToClassicOriginal(context, isDark = false)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("experiment_look_original_old")
                        )
                    }
                }
            }
        }

        // 4. Rollback & Theme Backup Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = funkyColors.glassSurfaceColor(),
                border = BorderStroke(
                    width = 1.dp,
                    brush = if (funkyColors.isMinimalGradient) funkyColors.accentBorderBrush(0.30f)
                    else Brush.linearGradient(listOf(funkyColors.line, funkyColors.line))
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Rollback & Backup",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink
                    )
                    Text(
                        text = rollbackBackup?.let { "Saved snapshot: ${it.label}" }
                            ?: "Changes save automatically so you can roll back anytime.",
                        fontSize = 12.sp,
                        color = funkyColors.mute
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val restored = AppThemeManager.restoreThemeBackup(context)
                                Toast.makeText(
                                    context,
                                    if (restored) "Restored previous theme backup" else "No prior backup saved yet",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            enabled = rollbackBackup != null,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, funkyColors.line),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("experiment_restore_backup_button")
                        ) {
                            Text(
                                text = "Restore Backup",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (rollbackBackup != null) funkyColors.ink else funkyColors.mute,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                AppThemeManager.rollbackToClassicOriginal(context, isDark = false)
                                Toast.makeText(
                                    context,
                                    "Rolled back to Classic Cream + Old UI",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, funkyColors.danger.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("experiment_rollback_classic_button")
                        ) {
                            Text(
                                text = "Rollback Classic",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.danger,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 5. Screen-by-Screen Toggles
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = funkyColors.glassSurfaceColor(),
                border = BorderStroke(1.dp, funkyColors.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Screen-by-Screen Controls",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink
                    )
                    ExperimentToggleRow(
                        title = "Home & Voice Room Cards",
                        subtitle = "Hero banner + sleek frosted room cards",
                        checked = uiExperiments.useModernHome,
                        onCheckedChange = { checked ->
                            UiExperimentManager.updateScreenExperiments(context, redesignedHome = checked)
                        }
                    )
                    ExperimentToggleRow(
                        title = "Floating Glass Dock",
                        subtitle = "Capsule bottom navigation bar",
                        checked = uiExperiments.useFloatingDock,
                        onCheckedChange = { checked ->
                            UiExperimentManager.updateScreenExperiments(context, floatingGlassBottomBar = checked)
                        }
                    )
                    ExperimentToggleRow(
                        title = "Discover & Messages Headers",
                        subtitle = "Clean typographic headers & glass filters",
                        checked = uiExperiments.useModernDiscoverAndChats,
                        onCheckedChange = { checked ->
                            UiExperimentManager.updateScreenExperiments(context, redesignedDiscoverAndChats = checked)
                        }
                    )
                    ExperimentToggleRow(
                        title = "Minimalist Profile Layout",
                        subtitle = "Labs shortcut & gradient CTAs",
                        checked = uiExperiments.useModernProfile,
                        onCheckedChange = { checked ->
                            UiExperimentManager.updateScreenExperiments(context, redesignedProfile = checked)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun UiModePreviewCard(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    isModernPreview: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) funkyColors.soft else funkyColors.surface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) funkyColors.mango else funkyColors.line
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isModernPreview) funkyColors.softAccentBrush(0.25f)
                        else Brush.linearGradient(listOf(funkyColors.bg, funkyColors.soft))
                    )
                    .border(0.8.dp, funkyColors.line, RoundedCornerShape(12.dp))
                    .padding(6.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (isModernPreview) 0.55f else 0.72f)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(funkyColors.mango.copy(alpha = 0.85f))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isModernPreview) 10.dp else 12.dp)
                            .clip(RoundedCornerShape(if (isModernPreview) 99.dp else 4.dp))
                            .background(funkyColors.surface)
                    )
                }
            }
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = funkyColors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 10.5.sp,
                color = funkyColors.mute,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExperimentToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.ink
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = funkyColors.mute
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = funkyColors.onMango,
                checkedTrackColor = funkyColors.mango,
                uncheckedThumbColor = funkyColors.mute,
                uncheckedTrackColor = funkyColors.soft
            )
        )
    }
}

@Composable
private fun QuickLookChip(
    label: String,
    colors: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = funkyColors.surface,
        border = BorderStroke(1.dp, funkyColors.line),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(colors))
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
