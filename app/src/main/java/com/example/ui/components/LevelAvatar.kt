package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.SupabaseSessionManager
import com.example.repository.GamificationJsonParser
import com.example.repository.GamificationRepository
import com.example.repository.LevelRepository
import com.example.repository.UserLevelInfo
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.contrastInkFor

/**
 * Resolves cached/live [UserLevelInfo] for any userId and schedules a coalesced batch fetch if missing.
 */
@Composable
fun rememberUserLevelInfo(userId: String?): UserLevelInfo? {
    val context = LocalContext.current
    val cleanUid = remember(userId) { userId?.trim()?.takeIf { LevelRepository.isValidUuid(it) } }
    val selfUid = remember(context) { SupabaseSessionManager.getUserId(context)?.trim() }

    LaunchedEffect(cleanUid) {
        if (cleanUid != null) {
            LevelRepository.requestLevel(context, cleanUid)
        }
    }

    val levelsMap by LevelRepository.levelsByUserId.collectAsState()
    val myStatus by GamificationRepository.myStatus.collectAsState()

    return remember(cleanUid, selfUid, levelsMap, myStatus) {
        if (cleanUid == null) {
            null
        } else if (cleanUid == selfUid && myStatus != null) {
            val s = myStatus!!
            UserLevelInfo(
                level = s.level.coerceAtLeast(1),
                title = s.title,
                glowColorHex = s.glowColorHex,
                fetchedAtMs = System.currentTimeMillis()
            )
        } else {
            levelsMap[cleanUid]
        }
    }
}

/**
 * Reusable LevelAvatar wrapper around any avatar composable.
 * - Draws a soft radial glow ring in the server-specified `glow_color` (nothing when null).
 * - Draws a tiny round level badge in the bottom-right corner from level 2 upward.
 * - Never blocks rendering or delays layout waiting for network.
 */
@Composable
fun LevelAvatar(
    userId: String?,
    avatarSize: Dp,
    modifier: Modifier = Modifier,
    showGlow: Boolean = true,
    showLevelBadge: Boolean = true,
    badgeOffsetX: Dp = 2.dp,
    badgeOffsetY: Dp = 2.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val levelInfo = rememberUserLevelInfo(userId)

    val glowColor = remember(levelInfo?.glowColorHex, showGlow) {
        if (showGlow) GamificationJsonParser.parseServerGlowColor(levelInfo?.glowColorHex) else null
    }
    val level = levelInfo?.level ?: 1

    Box(
        modifier = modifier.size(avatarSize),
        contentAlignment = Alignment.Center
    ) {
        // Soft server-driven radial halo + perimeter ring (nothing drawn when glow_color is null)
        if (glowColor != null) {
            val haloSize = avatarSize + (avatarSize * 0.28f).coerceIn(8.dp, 18.dp)
            Canvas(
                modifier = Modifier
                    .requiredSize(haloSize)
                    .zIndex(0f)
            ) {
                val baseRadius = avatarSize.toPx() / 2f
                val outerRadius = this.size.minDimension / 2f
                val stopAtEdge = (baseRadius / outerRadius).coerceIn(0.4f, 0.92f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to glowColor.copy(alpha = 0.0f),
                        (stopAtEdge * 0.85f) to glowColor.copy(alpha = 0.36f),
                        stopAtEdge to glowColor.copy(alpha = 0.44f),
                        1.0f to Color.Transparent
                    ),
                    radius = outerRadius
                )
                drawCircle(
                    color = glowColor.copy(alpha = 0.82f),
                    radius = baseRadius + 1.2.dp.toPx(),
                    style = Stroke(width = (avatarSize.value * 0.045f).coerceIn(1.5f, 2.8f).dp.toPx())
                )
            }
        }

        content()

        // Tiny round level badge at bottom-right corner (Lv 2+)
        if (showLevelBadge && level >= 2) {
            val badgeDiameter = when {
                avatarSize <= 32.dp -> 14.dp
                avatarSize <= 48.dp -> 17.dp
                avatarSize <= 66.dp -> 19.dp
                else -> 21.dp
            }
            val fontSize = when {
                avatarSize <= 32.dp -> 8.sp
                avatarSize <= 48.dp -> 9.sp
                avatarSize <= 66.dp -> 10.sp
                else -> 11.sp
            }
            val badgeFill = glowColor ?: funkyColors.mango
            val badgeInk = contrastInkFor(badgeFill)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = badgeOffsetX, y = badgeOffsetY)
                    .zIndex(8f)
                    .size(badgeDiameter)
                    .clip(CircleShape)
                    .background(badgeFill)
                    .border(1.5.dp, funkyColors.surface, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$level",
                    fontSize = fontSize,
                    fontWeight = FontWeight.Black,
                    color = badgeInk,
                    lineHeight = fontSize,
                    maxLines = 1
                )
            }
        }
    }
}
