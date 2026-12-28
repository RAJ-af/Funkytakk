package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.security.DeviceBanManager
import com.example.security.DeviceBanState
import com.example.ui.theme.LocalFunkyColors

@Composable
fun BannedScreen(
    banState: DeviceBanState
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val funkyColors = LocalFunkyColors.current

    // Strictly block back navigation while banned/restricted
    BackHandler(enabled = true) { }

    val isEnvironmentBlock = banState.isEmulatorBlock || banState.isClonedBlock

    val titleText = when {
        banState.isEmulatorBlock -> stringResource(id = R.string.ban_title_emulator)
        banState.isClonedBlock -> stringResource(id = R.string.ban_title_cloned)
        banState.isDeviceBan -> stringResource(id = R.string.ban_title_device)
        !banState.isPermanent -> stringResource(id = R.string.ban_title_account_suspended)
        else -> stringResource(id = R.string.ban_title_account_banned)
    }

    val subtitleText = when {
        banState.isEmulatorBlock -> "For community safety, FunkyTalk must be run on a physical Android device."
        banState.isClonedBlock -> "Please install the official FunkyTalk app to keep your account safe."
        banState.isDeviceBan -> "Access from this phone has been restricted."
        !banState.isPermanent -> "Your account is temporarily restricted from FunkyTalk."
        else -> "Your account can no longer access FunkyTalk."
    }

    val durationText = remember(banState.expiresAt, banState.scope) {
        when {
            banState.isEmulatorBlock || banState.isClonedBlock -> null
            !banState.expiresAt.isNullOrBlank() -> context.getString(
                R.string.ban_until_format,
                DeviceBanManager.formatBanTimestamp(banState.expiresAt)
            )
            else -> context.getString(R.string.ban_permanent_notice)
        }
    }

    val cleanReason = remember(banState.reason) {
        banState.reason?.trim()?.takeIf { it.isNotEmpty() }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "ban_shield_motion")
    val floatOffset by infiniteTransition.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ban_shield_float"
    )

    val dangerColor = funkyColors.danger
    val dangerDeep = if (funkyColors.isDark) Color(0xFF7F1D1D) else Color(0xFFB91C1C)
    val dangerSoft = dangerColor.copy(alpha = if (funkyColors.isDark) 0.16f else 0.10f)
    val surfaceBg = funkyColors.surface
    val cardBg = funkyColors.bg
    val onSurface = funkyColors.ink
    val onMuted = funkyColors.mute

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        cardBg,
                        dangerColor.copy(alpha = if (funkyColors.isDark) 0.10f else 0.06f),
                        cardBg
                    )
                )
            )
            .testTag("banned_screen_root")
    ) {
        // Subtle ambient glow behind the emblem
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        dangerColor.copy(alpha = if (funkyColors.isDark) 0.22f else 0.14f),
                        dangerColor.copy(alpha = 0.04f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.24f),
                    radius = size.width * 0.58f
                ),
                center = Offset(size.width * 0.5f, size.height * 0.24f),
                radius = size.width * 0.58f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(52.dp))

                // Custom drawn emblem (zero Material icons)
                Box(
                    modifier = Modifier
                        .size(116.dp)
                        .offset(y = floatOffset.dp)
                        .shadow(
                            elevation = 18.dp,
                            shape = CircleShape,
                            spotColor = dangerColor.copy(alpha = 0.42f),
                            ambientColor = dangerColor.copy(alpha = 0.20f)
                        )
                        .clip(CircleShape)
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(dangerColor, dangerDeep)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(56.dp)) {
                        val w = size.width
                        val h = size.height
                        if (banState.isDeviceBan || banState.isEmulatorBlock || banState.isClonedBlock) {
                            // Stylized device outline with diagonal slash
                            drawRoundRect(
                                color = Color.White,
                                topLeft = Offset(w * 0.24f, h * 0.08f),
                                size = Size(w * 0.52f, h * 0.84f),
                                cornerRadius = CornerRadius(w * 0.1f, w * 0.1f),
                                style = Stroke(width = w * 0.08f)
                            )
                            drawCircle(
                                color = Color.White,
                                radius = w * 0.04f,
                                center = Offset(w * 0.5f, h * 0.81f)
                            )
                            drawLine(
                                color = Color.White,
                                start = Offset(w * 0.14f, h * 0.84f),
                                end = Offset(w * 0.86f, h * 0.16f),
                                strokeWidth = w * 0.09f,
                                cap = StrokeCap.Round
                            )
                        } else {
                            // Shield with block slash
                            val shield = Path().apply {
                                moveTo(w * 0.5f, h * 0.06f)
                                lineTo(w * 0.88f, h * 0.22f)
                                lineTo(w * 0.84f, h * 0.56f)
                                cubicTo(w * 0.78f, h * 0.76f, w * 0.63f, h * 0.88f, w * 0.5f, h * 0.94f)
                                cubicTo(w * 0.37f, h * 0.88f, w * 0.22f, h * 0.76f, w * 0.16f, h * 0.56f)
                                lineTo(w * 0.12f, h * 0.22f)
                                close()
                            }
                            drawPath(
                                path = shield,
                                color = Color.White.copy(alpha = 0.22f)
                            )
                            drawPath(
                                path = shield,
                                color = Color.White,
                                style = Stroke(width = w * 0.075f)
                            )
                            drawLine(
                                color = Color.White,
                                start = Offset(w * 0.34f, h * 0.64f),
                                end = Offset(w * 0.66f, h * 0.32f),
                                strokeWidth = w * 0.085f,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = surfaceBg,
                    tonalElevation = 2.dp,
                    border = BorderStroke(1.dp, funkyColors.line)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = titleText,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                            color = onSurface,
                            textAlign = TextAlign.Center,
                            lineHeight = 30.sp,
                            modifier = Modifier.testTag("banned_screen_title")
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = subtitleText,
                            fontSize = 14.sp,
                            color = onMuted,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )

                        if (!durationText.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(16.dp))

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = dangerSoft,
                                border = BorderStroke(1.dp, dangerColor.copy(alpha = 0.26f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = durationText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = dangerColor,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .padding(horizontal = 16.dp, vertical = 14.dp)
                                        .testTag("banned_screen_duration")
                                )
                            }
                        }

                        if (!cleanReason.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = funkyColors.soft,
                                border = BorderStroke(1.dp, funkyColors.line),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp)
                                ) {
                                    Text(
                                        text = "Reason",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = onMuted
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = cleanReason,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = onSurface,
                                        lineHeight = 21.sp,
                                        modifier = Modifier.testTag("banned_screen_reason")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!isEnvironmentBlock) {
                    Button(
                        onClick = {
                            val subject = Uri.encode(
                                if (banState.isDeviceBan) "Device ban appeal" else "Account ban appeal"
                            )
                            val body = Uri.encode(
                                buildString {
                                    append("Hello Support,\n\n")
                                    append("I would like to appeal a ban.\n")
                                    append("Type: ${if (banState.isDeviceBan) "Device ban" else "Account ban"}\n")
                                    if (!banState.expiresAt.isNullOrBlank()) {
                                        append("Until: ${banState.expiresAt}\n")
                                    }
                                    if (!cleanReason.isNullOrBlank()) {
                                        append("Reason shown: $cleanReason\n")
                                    }
                                }
                            )
                            val mailUri = Uri.parse("mailto:${DeviceBanManager.SUPPORT_EMAIL}?subject=$subject&body=$body")
                            val intent = Intent(Intent.ACTION_SENDTO, mailUri).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            try {
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.ban_no_email_app_toast, DeviceBanManager.SUPPORT_EMAIL),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        shape = RoundedCornerShape(100.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = dangerColor,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("banned_contact_support_button")
                    ) {
                        Text(
                            text = stringResource(id = R.string.ban_contact_support),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                OutlinedButton(
                    onClick = { activity?.finishAffinity() },
                    shape = RoundedCornerShape(100.dp),
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("banned_close_app_button")
                ) {
                    Text(
                        text = stringResource(id = R.string.ban_close_app),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = onSurface
                    )
                }
            }
        }
    }
}
