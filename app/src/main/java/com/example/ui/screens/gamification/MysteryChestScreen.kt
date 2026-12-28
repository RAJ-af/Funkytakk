package com.example.ui.screens.gamification

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import com.example.ui.theme.minimalAmbientBackground
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.repository.AchievementsChestReferralRepository
import com.example.repository.ChestReward
import com.example.repository.OpenChestOutcome
import com.example.repository.Step2GamificationParser
import com.example.ui.components.SoftCoinIcon
import com.example.ui.components.SoftCrownIcon
import com.example.ui.components.SoftGiftBoxIcon
import com.example.ui.components.SoftHeartIcon
import com.example.ui.components.SoftSparkleIcon
import com.example.ui.components.SoftStarIcon
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MysteryChestScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val scope = rememberCoroutineScope()
    val chestsState by AchievementsChestReferralRepository.chestsState.collectAsState()

    var isOpening by remember { mutableStateOf(false) }
    var lastOutcome by remember { mutableStateOf<OpenChestOutcome?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val shakeAnim = remember { Animatable(0f) }
    val scaleAnim = remember { Animatable(1f) }

    BackHandler { if (!isOpening) onBack() }

    LaunchedEffect(Unit) {
        com.example.data.AppBootstrapManager.runExtraBootstrap(
            context = context,
            sections = listOf(com.example.data.AppBootstrapHelper.SEC_CHESTS)
        )
    }

    val currentChest = chestsState.chests.firstOrNull()
    val unopenedDisplayCount = if (lastOutcome?.ok == true) {
        lastOutcome!!.unopenedLeft
    } else {
        chestsState.unopenedCount
    }

    fun handleOpenNext() {
        val chest = currentChest ?: return
        if (isOpening) return
        isOpening = true
        errorMessage = null
        lastOutcome = null

        scope.launch {
            val rpcDeferred = async {
                AchievementsChestReferralRepository.openChest(context, chest.id)
            }
            // Play short tactile shake + pop animation while server determines reward
            repeat(4) { idx ->
                shakeAnim.animateTo(
                    targetValue = if (idx % 2 == 0) 8f else -8f,
                    animationSpec = tween(75, easing = FastOutSlowInEasing)
                )
            }
            shakeAnim.animateTo(0f, tween(80))
            scaleAnim.animateTo(1.12f, tween(160, easing = FastOutSlowInEasing))
            scaleAnim.animateTo(1f, tween(180, easing = FastOutSlowInEasing))

            val outcome = rpcDeferred.await()
            isOpening = false
            if (outcome.ok) {
                lastOutcome = outcome
            } else {
                errorMessage = Step2GamificationParser.chestErrorMessage(outcome.errorCode)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (funkyColors.isMinimalGradient) Modifier.minimalAmbientBackground(funkyColors)
                else Modifier.background(funkyColors.bg)
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            // Minimalist Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = { if (!isOpening) onBack() },
                    shape = CircleShape,
                    color = funkyColors.surface,
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("chest_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_back),
                            contentDescription = "Back",
                            tint = funkyColors.ink,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Mystery Chest",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        letterSpacing = (-0.3).sp
                    )
                    Text(
                        text = "$unopenedDisplayCount unopened left",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = funkyColors.mute
                    )
                }

                Spacer(modifier = Modifier.size(48.dp))
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    AnimatedContent(
                        targetState = lastOutcome?.reward,
                        transitionSpec = {
                            (fadeIn(tween(240)) + scaleIn(initialScale = 0.88f)) togetherWith
                                (fadeOut(tween(180)) + scaleOut(targetScale = 0.92f))
                        },
                        label = "chestRewardTransition"
                    ) { reward ->
                        if (reward != null) {
                            ChestRewardCard(reward = reward)
                        } else if (currentChest != null) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                BigClosedChestView(
                                    modifier = Modifier
                                        .rotate(shakeAnim.value)
                                        .scale(scaleAnim.value)
                                        .clickable(enabled = !isOpening) { handleOpenNext() }
                                        .testTag("big_mystery_chest_button")
                                )

                                Text(
                                    text = Step2GamificationParser.chestSourceLabel(currentChest.source),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = funkyColors.mute,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(26.dp),
                                color = funkyColors.surface,
                                border = BorderStroke(1.dp, funkyColors.line),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    SoftGiftBoxIcon(size = 44.dp, color = funkyColors.mute)
                                    Text(
                                        text = "No unopened chests right now",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = funkyColors.ink,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "Level up, hit a 7-day streak, or invite friends to earn more chests.",
                                        fontSize = 13.sp,
                                        color = funkyColors.mute,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 19.sp
                                    )
                                }
                            }
                        }
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = funkyColors.danger.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, funkyColors.danger.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = errorMessage!!,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = funkyColors.danger,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    if (lastOutcome?.reward != null) {
                        if (unopenedDisplayCount > 0 && currentChest != null) {
                            Button(
                                onClick = { handleOpenNext() },
                                enabled = !isOpening,
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = funkyColors.mango,
                                    contentColor = funkyColors.onMango
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("chest_open_next_button")
                            ) {
                                Text(
                                    text = "Open next ($unopenedDisplayCount left)",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        } else {
                            Button(
                                onClick = onBack,
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = funkyColors.mango,
                                    contentColor = funkyColors.onMango
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("chest_done_button")
                            ) {
                                Text(
                                    text = "Done",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    } else if (currentChest != null) {
                        Button(
                            onClick = { handleOpenNext() },
                            enabled = !isOpening,
                            shape = RoundedCornerShape(100.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = funkyColors.mango,
                                contentColor = funkyColors.onMango,
                                disabledContainerColor = funkyColors.soft,
                                disabledContentColor = funkyColors.mute
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("chest_open_button")
                        ) {
                            if (isOpening) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = funkyColors.onMango
                                )
                            } else {
                                Text(
                                    text = "Tap to Open Chest",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    } else {
                        Button(
                            onClick = onBack,
                            shape = RoundedCornerShape(100.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = funkyColors.surface,
                                contentColor = funkyColors.ink
                            ),
                            border = BorderStroke(1.dp, funkyColors.line),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                        ) {
                            Text("Back", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BigClosedChestView(
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    val pulse by rememberInfiniteTransition(label = "chestHalo").animateFloat(
        initialValue = 0.25f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "haloAlpha"
    )

    Box(
        modifier = modifier.size(188.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        funkyColors.mango.copy(alpha = pulse),
                        Color.Transparent
                    ),
                    center = center,
                    radius = size.minDimension * 0.5f
                ),
                radius = size.minDimension * 0.5f
            )

            val boxW = size.width * 0.62f
            val boxH = size.height * 0.48f
            val left = (size.width - boxW) / 2f
            val top = (size.height - boxH) / 2f + 10.dp.toPx()

            // Chest base body
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0xFFB45309), Color(0xFF78350F))
                ),
                topLeft = Offset(left, top + boxH * 0.28f),
                size = Size(boxW, boxH * 0.72f),
                cornerRadius = CornerRadius(14.dp.toPx())
            )
            // Chest lid
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0xFFF59E0B), Color(0xFFD97706))
                ),
                topLeft = Offset(left - 2.dp.toPx(), top),
                size = Size(boxW + 4.dp.toPx(), boxH * 0.36f),
                cornerRadius = CornerRadius(16.dp.toPx())
            )
            // Gold center clasp
            val claspW = boxW * 0.22f
            val claspH = boxH * 0.32f
            drawRoundRect(
                color = Color(0xFFFDE047),
                topLeft = Offset((size.width - claspW) / 2f, top + boxH * 0.20f),
                size = Size(claspW, claspH),
                cornerRadius = CornerRadius(6.dp.toPx())
            )
            drawRoundRect(
                color = Color(0xFFFEF08A),
                topLeft = Offset(left, top + boxH * 0.32f),
                size = Size(boxW, 3.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
            drawCircle(
                color = Color(0xFF78350F),
                radius = 3.2.dp.toPx(),
                center = Offset(size.width / 2f, top + boxH * 0.36f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.25f),
                radius = size.minDimension * 0.42f,
                style = Stroke(width = 1.dp.toPx())
            )
        }
    }
}

@Composable
private fun ChestRewardCard(
    reward: ChestReward
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = funkyColors.surface,
        border = BorderStroke(
            width = 1.5.dp,
            brush = funkyColors.accentBorderBrush(0.65f)
        ),
        shadowElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chest_reward_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(funkyColors.mango.copy(alpha = 0.14f))
                    .border(1.5.dp, funkyColors.mango.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                ChestRewardIcon(iconKey = reward.icon, size = 38.dp, tint = funkyColors.mango)
            }

            Text(
                text = "Chest Opened!",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = funkyColors.mango,
                letterSpacing = 0.6.sp
            )

            Text(
                text = reward.label,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                color = funkyColors.ink,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ChestRewardIcon(
    iconKey: String,
    size: Dp,
    tint: Color
) {
    when (iconKey.trim().lowercase()) {
        "coin", "coins" -> SoftCoinIcon(size = size, color = tint)
        "star" -> SoftStarIcon(size = size, color = tint)
        "fire" -> Text(text = "🔥", fontSize = (size.value * 0.72f).sp)
        "sparkle" -> SoftSparkleIcon(size = size, color = tint)
        "crown" -> SoftCrownIcon(size = size, color = tint)
        "heart" -> SoftHeartIcon(size = size, color = tint)
        "bolt" -> Text(text = "⚡", fontSize = (size.value * 0.72f).sp)
        else -> SoftGiftBoxIcon(size = size, color = tint)
    }
}
