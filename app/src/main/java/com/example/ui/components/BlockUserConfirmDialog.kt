package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalFunkyColors

/**
 * Redesigned FunkyTalk Block Confirmation Bottom Sheet.
 * Features centered avatar with slash-circle badge, concise FunkyTalk-specific impacts
 * in a grouped surface card, full-width red pill CTA, and clean cancel action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockUserConfirmDialog(
    displayName: String,
    isBlocking: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    avatarUrl: String? = null,
    confirmLabel: String = "Block",
    subtitleText: String = "Stop direct contact and limit what they can see"
) {
    val funkyColors = LocalFunkyColors.current
    val safeName = displayName.trim().ifBlank { "this user" }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetBg = funkyColors.surface
    val cardBg = if (funkyColors.isDark) {
        funkyColors.bg.copy(alpha = 0.72f)
    } else {
        funkyColors.bg
    }
    val initialChar = safeName.firstOrNull()?.uppercaseChar()?.toString() ?: "U"

    ModalBottomSheet(
        onDismissRequest = { if (!isBlocking) onDismiss() },
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = funkyColors.ink,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(funkyColors.line)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp)
                .widthIn(max = 500.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("block_user_bottom_sheet"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            // Centered Avatar + bottom-right slash-circle badge
            Box(
                modifier = Modifier.size(84.dp),
                contentAlignment = Alignment.Center
            ) {
                if (!avatarUrl.isNullOrBlank()) {
                    UserAvatarImage(
                        avatarUrl = avatarUrl,
                        contentDescription = "$safeName avatar",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(74.dp)
                            .clip(CircleShape)
                            .border(2.dp, funkyColors.line, CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(74.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        funkyColors.danger.copy(alpha = 0.22f),
                                        funkyColors.mango.copy(alpha = 0.22f)
                                    )
                                )
                            )
                            .border(2.dp, funkyColors.line, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = initialChar,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Black,
                            color = funkyColors.ink
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 2.dp, bottom = 2.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(sheetBg)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(funkyColors.danger)
                        .semantics { contentDescription = "Blocked badge" },
                    contentAlignment = Alignment.Center
                ) {
                    CanvasSlashCircleIcon(
                        color = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Block $safeName?",
                fontSize = 22.sp,
                fontWeight = FontWeight.Black,
                color = funkyColors.ink,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("block_user_sheet_title")
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = subtitleText,
                fontSize = 14.sp,
                color = funkyColors.mute,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Grouped rounded info card (strictly FunkyTalk copy)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = cardBg,
                border = BorderStroke(1.dp, funkyColors.line)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    BlockImpactRow(
                        iconType = BlockRowIcon.CHECK,
                        title = "Stop direct messages",
                        subtitle = "They won't be able to send you DMs or call requests"
                    )
                    HorizontalDivider(
                        color = funkyColors.line.copy(alpha = 0.7f),
                        thickness = 0.8.dp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    BlockImpactRow(
                        iconType = BlockRowIcon.CHECK,
                        title = "Limit profile & activity access",
                        subtitle = "They can't view your profile, Moments, or stories"
                    )
                    HorizontalDivider(
                        color = funkyColors.line.copy(alpha = 0.7f),
                        thickness = 0.8.dp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    BlockImpactRow(
                        iconType = BlockRowIcon.INFO,
                        title = "Shared voice rooms & groups",
                        subtitle = "You may still see each other inside shared rooms. Unblock anytime in Settings"
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Full-width pill red CTA
            Button(
                onClick = onConfirm,
                enabled = !isBlocking,
                shape = RoundedCornerShape(100.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = funkyColors.danger,
                    contentColor = Color.White,
                    disabledContainerColor = funkyColors.danger.copy(alpha = 0.55f),
                    disabledContentColor = Color.White.copy(alpha = 0.85f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("confirm_block_user_button")
            ) {
                if (isBlocking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Blocking...",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Text(
                        text = confirmLabel,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            TextButton(
                onClick = onDismiss,
                enabled = !isBlocking,
                shape = RoundedCornerShape(100.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("cancel_block_user_button")
            ) {
                Text(
                    text = "Cancel",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = funkyColors.mute
                )
            }
        }
    }
}

private enum class BlockRowIcon {
    CHECK,
    INFO
}

@Composable
private fun BlockImpactRow(
    iconType: BlockRowIcon,
    title: String,
    subtitle: String
) {
    val funkyColors = LocalFunkyColors.current
    val badgeBg = funkyColors.ink.copy(alpha = if (funkyColors.isDark) 0.14f else 0.08f)
    val iconColor = funkyColors.ink

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(badgeBg),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(14.dp)) {
                val w = size.width
                val h = size.height
                if (iconType == BlockRowIcon.CHECK) {
                    val path = Path().apply {
                        moveTo(w * 0.18f, h * 0.52f)
                        lineTo(w * 0.42f, h * 0.76f)
                        lineTo(w * 0.84f, h * 0.28f)
                    }
                    drawPath(
                        path = path,
                        color = iconColor,
                        style = Stroke(
                            width = w * 0.16f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                } else {
                    drawCircle(
                        color = iconColor,
                        radius = w * 0.09f,
                        center = Offset(w * 0.5f, h * 0.24f)
                    )
                    drawLine(
                        color = iconColor,
                        start = Offset(w * 0.5f, h * 0.44f),
                        end = Offset(w * 0.5f, h * 0.80f),
                        strokeWidth = w * 0.16f,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.ink,
                lineHeight = 19.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.5.sp,
                color = funkyColors.mute,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
internal fun CanvasSlashCircleIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokeW = size.minDimension * 0.13f
        val r = (size.minDimension - strokeW) * 0.48f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            color = color,
            radius = r,
            center = center,
            style = Stroke(width = strokeW)
        )
        val delta = r * 0.68f
        drawLine(
            color = color,
            start = Offset(center.x - delta, center.y + delta),
            end = Offset(center.x + delta, center.y - delta),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
    }
}
