package com.example.ui.screens.voiceroom

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.voiceroom.RoomThemeAccess
import com.example.voiceroom.RoomThemesRepository
import com.example.voiceroom.ServerRoomTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomThemePickerSheet(
    roomId: String,
    themes: List<ServerRoomTheme>,
    activeRoomThemeKey: String,
    previewThemeKey: String?,
    onPreviewThemeChange: (String?) -> Unit,
    onAppliedTheme: (String) -> Unit,
    onDismiss: () -> Unit,
    onOpenVip: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var access by remember { mutableStateOf(RoomThemeAccess()) }
    var isApplying by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        access = RoomThemesRepository.fetchRoomThemeAccess(context)
    }

    ModalBottomSheet(
        onDismissRequest = {
            onPreviewThemeChange(null)
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = Color(0xFF0C142B),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.28f)) },
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        RoomThemePickerSheetContent(
            themes = themes,
            activeRoomThemeKey = activeRoomThemeKey,
            selectedPreviewKey = previewThemeKey ?: activeRoomThemeKey,
            access = access,
            isApplying = isApplying,
            onCardClick = { key ->
                onPreviewThemeChange(key)
            },
            onApplyClick = { targetTheme ->
                if (targetTheme.isPremium && access.shouldLockPremium) {
                    if (onOpenVip != null) {
                        onOpenVip()
                    } else {
                        Toast.makeText(
                            context,
                            context.getString(R.string.room_theme_vip_required_toast),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    return@RoomThemePickerSheetContent
                }
                if (isApplying) return@RoomThemePickerSheetContent
                isApplying = true
                scope.launch {
                    val result = RoomThemesRepository.setRoomTheme(
                        context = context,
                        roomId = roomId,
                        themeKey = targetTheme.key
                    )
                    isApplying = false
                    when (result) {
                        is RoomThemesRepository.SetThemeResult.Success -> {
                            onAppliedTheme(result.themeKey)
                            onPreviewThemeChange(null)
                            onDismiss()
                        }
                        is RoomThemesRepository.SetThemeResult.Failure -> {
                            if (result.error.shouldCloseSheet) {
                                onPreviewThemeChange(null)
                                onDismiss()
                            } else {
                                result.error.toastMessage?.let { msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                }
            }
        )
    }
}

@Composable
fun RoomThemePickerSheetContent(
    themes: List<ServerRoomTheme>,
    activeRoomThemeKey: String,
    selectedPreviewKey: String,
    access: RoomThemeAccess,
    isApplying: Boolean = false,
    onCardClick: (String) -> Unit,
    onApplyClick: (ServerRoomTheme) -> Unit
) {
    val selectedTheme = remember(themes, selectedPreviewKey) {
        themes.firstOrNull { it.key.equals(selectedPreviewKey, ignoreCase = true) }
            ?: themes.firstOrNull()
            ?: RoomThemesRepository.DEFAULT_THEME
    }
    val isCurrentActive = selectedTheme.key.equals(activeRoomThemeKey, ignoreCase = true)
    val isLockedForHost = selectedTheme.isPremium && access.shouldLockPremium

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .padding(bottom = 14.dp)
            .testTag("room_theme_picker_sheet"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.room_theme_picker_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.room_theme_picker_subtitle),
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            themes.forEach { theme ->
                val isSelected = theme.key.equals(selectedTheme.key, ignoreCase = true)
                val isLiveOnRoom = theme.key.equals(activeRoomThemeKey, ignoreCase = true)
                val showVipLock = theme.isPremium && access.shouldLockPremium
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(86.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .testTag("room_theme_card_${theme.key}")
                        .clickable { onCardClick(theme.key) }
                        .padding(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 82.dp, height = 104.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .border(
                                width = if (isSelected) 2.5.dp else if (isLiveOnRoom) 1.5.dp else 1.dp,
                                color = when {
                                    isSelected -> theme.config.accentColor
                                    isLiveOnRoom -> Color.White.copy(alpha = 0.72f)
                                    else -> Color.White.copy(alpha = 0.16f)
                                },
                                shape = RoundedCornerShape(15.dp)
                            )
                    ) {
                        RoomThemeGradientLayer(
                            config = theme.config,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (theme.isPremium) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.56f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                                    .testTag("room_theme_premium_badge_${theme.key}")
                            ) {
                                TinyCrownCanvasIcon(
                                    color = Color(0xFFFBBF24),
                                    modifier = Modifier.size(10.dp)
                                )
                                if (showVipLock) {
                                    Text(
                                        text = stringResource(R.string.room_theme_vip_badge),
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFFFDE68A)
                                    )
                                }
                            }
                        }
                        if (isLiveOnRoom) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.room_theme_live_badge),
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = theme.name,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected || isLiveOnRoom) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Button(
            onClick = { onApplyClick(selectedTheme) },
            enabled = !isApplying && (!isCurrentActive || isLockedForHost),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isLockedForHost) Color(0xFFD97706) else selectedTheme.config.accentColor,
                contentColor = Color.White,
                disabledContainerColor = Color.White.copy(alpha = 0.14f),
                disabledContentColor = Color.White.copy(alpha = 0.5f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag(if (isLockedForHost) "room_theme_get_vip_button" else "room_theme_apply_button")
        ) {
            if (isApplying) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                val buttonLabel = when {
                    isLockedForHost -> stringResource(R.string.room_theme_get_vip)
                    isCurrentActive -> stringResource(R.string.room_theme_applied)
                    else -> stringResource(R.string.room_theme_apply_everyone)
                }
                Text(
                    text = buttonLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun TinyCrownCanvasIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.10f, h * 0.80f)
            lineTo(w * 0.08f, h * 0.30f)
            lineTo(w * 0.34f, h * 0.54f)
            lineTo(w * 0.50f, h * 0.18f)
            lineTo(w * 0.66f, h * 0.54f)
            lineTo(w * 0.92f, h * 0.30f)
            lineTo(w * 0.90f, h * 0.80f)
            close()
        }
        drawPath(path = path, color = color)
    }
}
