package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalFunkyColors

enum class ProfileRestrictedMode {
    BLOCKED_BY_TARGET,
    YOU_BLOCKED_USER,
    ACCOUNT_BANNED,
    ACCOUNT_UNAVAILABLE
}

/**
 * Full-screen cohesive unavailable/blocked/banned profile screen styled with FunkyTalk's
 * default palette to match the redesigned Block bottom sheet.
 * Completely hides profile details, bio, Moments, and interactive actions.
 */
@Composable
fun BlockedProfileRibbonOverlay(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    mode: ProfileRestrictedMode = ProfileRestrictedMode.BLOCKED_BY_TARGET,
    displayName: String? = null,
    onUnblock: (() -> Unit)? = null
) {
    BackHandler { onBack() }

    val funkyColors = LocalFunkyColors.current
    val safeName = displayName?.trim()?.takeIf { it.isNotEmpty() }

    val isBannedMode = mode == ProfileRestrictedMode.ACCOUNT_BANNED
    val isUnavailableMode = mode == ProfileRestrictedMode.ACCOUNT_UNAVAILABLE
    val isYouBlockedMode = mode == ProfileRestrictedMode.YOU_BLOCKED_USER

    val title = when (mode) {
        ProfileRestrictedMode.ACCOUNT_BANNED -> "Account banned"
        ProfileRestrictedMode.ACCOUNT_UNAVAILABLE -> "Account unavailable"
        ProfileRestrictedMode.YOU_BLOCKED_USER -> if (safeName != null) "You blocked $safeName" else "User blocked"
        ProfileRestrictedMode.BLOCKED_BY_TARGET -> "Profile unavailable"
    }

    val subtitle = when (mode) {
        ProfileRestrictedMode.ACCOUNT_BANNED ->
            "This account has been banned from FunkyTalk and cannot be opened."
        ProfileRestrictedMode.ACCOUNT_UNAVAILABLE ->
            "This account is banned or no longer available on FunkyTalk."
        ProfileRestrictedMode.YOU_BLOCKED_USER ->
            "You stopped direct contact with this user."
        ProfileRestrictedMode.BLOCKED_BY_TARGET ->
            "You can't view this profile or interact with this user."
    }

    val rows = remember(mode) {
        when (mode) {
            ProfileRestrictedMode.ACCOUNT_BANNED,
            ProfileRestrictedMode.ACCOUNT_UNAVAILABLE -> listOf(
                "Profile & Moments hidden" to "Their bio, photos, and activity are not visible",
                "Direct messages & calls disabled" to "You can't send messages, gifts, or call requests",
                "Protected by FunkyTalk Safety" to "This account is currently restricted from the app"
            )
            ProfileRestrictedMode.YOU_BLOCKED_USER -> listOf(
                "Direct contact stopped" to "They can't send you DMs or call requests",
                "Profile & Moments hidden" to "They can't view your profile, Moments, or stories",
                "Shared voice rooms & groups" to "You may still see each other inside shared rooms"
            )
            ProfileRestrictedMode.BLOCKED_BY_TARGET -> listOf(
                "Profile & Moments hidden" to "You can't view this user's bio, posts, or stories",
                "Direct messages & calls disabled" to "You can't send messages, gifts, or call requests",
                "Shared voice rooms & groups" to "You may still see each other inside shared rooms"
            )
        }
    }

    val badgeLabel = when (mode) {
        ProfileRestrictedMode.ACCOUNT_BANNED -> "BANNED"
        ProfileRestrictedMode.ACCOUNT_UNAVAILABLE -> "UNAVAILABLE"
        ProfileRestrictedMode.YOU_BLOCKED_USER -> "BLOCKED"
        ProfileRestrictedMode.BLOCKED_BY_TARGET -> "RESTRICTED"
    }

    val dangerColor = funkyColors.danger
    val dangerDeep = if (funkyColors.isDark) Color(0xFF7F1D1D) else Color(0xFFB91C1C)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        funkyColors.bg,
                        dangerColor.copy(alpha = if (funkyColors.isDark) 0.08f else 0.05f),
                        funkyColors.bg
                    )
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { /* Consume all touches underneath */ }
            .testTag(
                when {
                    isBannedMode -> "banned_profile_screen"
                    isUnavailableMode -> "unavailable_profile_screen"
                    else -> "blocked_profile_overlay_card"
                }
            )
    ) {
        // Subtle radial ambient glow behind emblem
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        dangerColor.copy(alpha = if (funkyColors.isDark) 0.18f else 0.11f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.25f),
                    radius = size.width * 0.56f
                ),
                center = Offset(size.width * 0.5f, size.height * 0.25f),
                radius = size.width * 0.56f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(64.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Cohesive emblem (matches Block sheet & BannedScreen)
                Box(
                    modifier = Modifier.size(100.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(dangerColor, dangerDeep)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isBannedMode || isUnavailableMode) {
                            Canvas(modifier = Modifier.size(44.dp)) {
                                val w = size.width
                                val h = size.height
                                val shield = Path().apply {
                                    moveTo(w * 0.5f, h * 0.06f)
                                    lineTo(w * 0.88f, h * 0.22f)
                                    lineTo(w * 0.84f, h * 0.56f)
                                    cubicTo(w * 0.78f, h * 0.76f, w * 0.63f, h * 0.88f, w * 0.5f, h * 0.94f)
                                    cubicTo(w * 0.37f, h * 0.88f, w * 0.22f, h * 0.76f, w * 0.16f, h * 0.56f)
                                    lineTo(w * 0.12f, h * 0.22f)
                                    close()
                                }
                                drawPath(path = shield, color = Color.White.copy(alpha = 0.20f))
                                drawPath(path = shield, color = Color.White, style = Stroke(width = w * 0.08f))
                                drawLine(
                                    color = Color.White,
                                    start = Offset(w * 0.34f, h * 0.64f),
                                    end = Offset(w * 0.66f, h * 0.32f),
                                    strokeWidth = w * 0.09f,
                                    cap = StrokeCap.Round
                                )
                            }
                        } else {
                            CanvasSlashCircleIcon(
                                color = Color.White,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Crisp status pill
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = dangerColor.copy(alpha = if (funkyColors.isDark) 0.18f else 0.12f),
                    border = BorderStroke(1.dp, dangerColor.copy(alpha = 0.30f))
                ) {
                    Text(
                        text = badgeLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.2.sp,
                        color = dangerColor,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = title,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    color = funkyColors.ink,
                    textAlign = TextAlign.Center,
                    lineHeight = 30.sp,
                    modifier = Modifier.testTag("restricted_profile_title")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = subtitle,
                    fontSize = 14.sp,
                    color = funkyColors.mute,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(22.dp))

                // Grouped FunkyTalk info card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = funkyColors.surface,
                    border = BorderStroke(1.dp, funkyColors.line)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        rows.forEachIndexed { idx, (rowTitle, rowSub) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 3.dp)
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(
                                            dangerColor.copy(alpha = if (funkyColors.isDark) 0.16f else 0.10f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CanvasSlashCircleIcon(
                                        color = dangerColor,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rowTitle,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = funkyColors.ink,
                                        lineHeight = 19.sp
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = rowSub,
                                        fontSize = 12.5.sp,
                                        color = funkyColors.mute,
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                            if (idx < rows.lastIndex) {
                                HorizontalDivider(
                                    color = funkyColors.line.copy(alpha = 0.7f),
                                    thickness = 0.8.dp,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Actions
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isYouBlockedMode && onUnblock != null) {
                    Button(
                        onClick = onUnblock,
                        shape = RoundedCornerShape(100.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = funkyColors.mango,
                            contentColor = funkyColors.onMango
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("blocked_profile_unblock_button")
                    ) {
                        Text(
                            text = "Unblock",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    OutlinedButton(
                        onClick = onBack,
                        shape = RoundedCornerShape(100.dp),
                        border = BorderStroke(1.dp, funkyColors.line),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("blocked_profile_go_back_button")
                    ) {
                        Text(
                            text = "Go Back",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.ink
                        )
                    }
                } else {
                    Button(
                        onClick = onBack,
                        shape = RoundedCornerShape(100.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = dangerColor,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("blocked_profile_go_back_button")
                    ) {
                        Text(
                            text = "Go Back",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // Top-left floating Back button (48.dp touch target)
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .size(48.dp)
                .clip(CircleShape)
                .background(funkyColors.surface)
                .border(1.dp, funkyColors.line, CircleShape)
                .clickable { onBack() }
                .semantics { contentDescription = "Back" }
                .testTag("blocked_profile_top_back_button"),
            contentAlignment = Alignment.Center
        ) {
            SoftBackIcon(size = 18.dp, color = funkyColors.ink)
        }
    }
}
