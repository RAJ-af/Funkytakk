package com.example.ui.screens.gamification

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.repository.DailyMissionItem
import com.example.repository.DailyMissionsState
import com.example.repository.LanguagePassState
import com.example.repository.MissionsAndPassParser
import com.example.ui.components.FunkyChevronRightIcon
import com.example.ui.components.ShimmerBox
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.LocalUiExperiments

@Composable
fun DailyMissionsCard(
    missionsState: DailyMissionsState?,
    isLoading: Boolean,
    errorMessage: String?,
    claimingCodes: Set<String>,
    onClaimMission: (DailyMissionItem) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    forceExpanded: Boolean = false
) {
    val funkyColors = LocalFunkyColors.current
    val isModern = LocalUiExperiments.current.useModernHome

    if (missionsState == null && !isLoading && errorMessage.isNullOrBlank()) {
        return
    }

    val hasClaimable = (missionsState?.claimableCount ?: 0) > 0
    var userToggledExpanded by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val isExpanded = if (forceExpanded || !isModern) true else (userToggledExpanded ?: hasClaimable)

    val cardBorderBrush = when {
        hasClaimable -> Brush.linearGradient(
            listOf(funkyColors.ok.copy(alpha = 0.65f), funkyColors.inkAccent.copy(alpha = 0.45f))
        )
        else -> Brush.linearGradient(listOf(funkyColors.line, funkyColors.line))
    }

    val cardBgColor = if (funkyColors.isMinimalGradient) {
        funkyColors.glassSurfaceColor()
    } else {
        funkyColors.surface
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = if (isModern) 4.dp else 6.dp)
            .testTag("daily_missions_card"),
        shape = RoundedCornerShape(if (isModern) 18.dp else 22.dp),
        color = cardBgColor,
        border = BorderStroke(1.dp, cardBorderBrush),
        shadowElevation = if (isModern) 0.dp else if (funkyColors.isDark) 2.dp else 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (isModern) 14.dp else 16.dp,
                    vertical = if (isModern) 10.dp else 14.dp
                ),
            verticalArrangement = Arrangement.spacedBy(if (isModern) 10.dp else 12.dp)
        ) {
            // Header row: badge + title + progress summary + collapse chevron in Modern mode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isModern && missionsState != null) {
                            Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { userToggledExpanded = !isExpanded }
                        } else {
                            Modifier
                        }
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_mission_badge),
                        contentDescription = stringResource(id = R.string.cd_daily_missions_badge),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(if (isModern) 34.dp else 38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, funkyColors.line.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(id = R.string.daily_missions_title),
                            fontSize = if (isModern) 14.sp else 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink,
                            letterSpacing = (-0.2).sp
                        )
                        if (isModern && !isExpanded && missionsState != null) {
                            val total = missionsState.missions.size.coerceAtLeast(1)
                            val done = missionsState.completedCount
                            val ratio = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.72f)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(funkyColors.line.copy(alpha = 0.45f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(ratio)
                                        .clip(CircleShape)
                                        .background(funkyColors.accentBrush())
                                )
                            }
                        } else {
                            Text(
                                text = stringResource(id = R.string.daily_missions_reset_hint),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = funkyColors.mute,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (missionsState != null) {
                    val total = missionsState.missions.size.coerceAtLeast(1)
                    val done = missionsState.completedCount
                    val allDone = done >= total
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = when {
                                hasClaimable -> funkyColors.ok.copy(alpha = 0.16f)
                                allDone -> funkyColors.ok.copy(alpha = 0.14f)
                                else -> funkyColors.soft
                            },
                            border = BorderStroke(
                                1.dp,
                                if (allDone || hasClaimable) funkyColors.ok.copy(alpha = 0.4f) else funkyColors.line
                            )
                        ) {
                            Text(
                                text = if (hasClaimable) "${missionsState.claimableCount} ready" else "$done/$total done",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (allDone || hasClaimable) funkyColors.ok else funkyColors.ink,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp)
                            )
                        }
                        if (isModern) {
                            val chevronDeg by animateFloatAsState(
                                targetValue = if (isExpanded) 90f else 0f,
                                animationSpec = tween(220),
                                label = "missionsChevron"
                            )
                            FunkyChevronRightIcon(
                                color = funkyColors.mute,
                                modifier = Modifier
                                    .size(14.dp)
                                    .rotate(chevronDeg)
                            )
                        }
                    }
                }
            }

            when {
                isLoading && missionsState == null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(3) {
                            ShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                                shape = RoundedCornerShape(14.dp)
                            )
                        }
                    }
                }
                missionsState == null && !errorMessage.isNullOrBlank() -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = errorMessage,
                            fontSize = 12.5.sp,
                            color = funkyColors.mute,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Button(
                            onClick = onRetry,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = funkyColors.mango,
                                contentColor = funkyColors.onMango
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("daily_missions_retry_button")
                        ) {
                            Text(
                                text = stringResource(id = R.string.retry),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                missionsState != null -> {
                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                        exit = shrinkVertically(tween(200)) + fadeOut(tween(140))
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            missionsState.missions.forEachIndexed { index, mission ->
                                DailyMissionRow(
                                    mission = mission,
                                    isClaiming = claimingCodes.contains(mission.code),
                                    onClaimClick = { onClaimMission(mission) }
                                )
                                if (index < missionsState.missions.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 0.75.dp,
                                        color = funkyColors.line.copy(alpha = 0.55f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyMissionRow(
    mission: DailyMissionItem,
    isClaiming: Boolean,
    onClaimClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val animatedFraction by animateFloatAsState(
        targetValue = mission.progressFraction,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "missionProgress"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .testTag("daily_mission_row_${mission.code}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = mission.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = funkyColors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${mission.progress}/${mission.target}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (mission.done || mission.claimed) funkyColors.ok else funkyColors.mute
                )
            }

            // Sleek thin progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(funkyColors.line.copy(alpha = 0.42f))
            ) {
                val fillBrush = if (mission.done || mission.claimed) {
                    Brush.horizontalGradient(listOf(funkyColors.ok, funkyColors.ok.copy(alpha = 0.8f)))
                } else {
                    funkyColors.accentBrush()
                }
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(animatedFraction)
                        .clip(CircleShape)
                        .background(fillBrush)
                )
            }

            // Minimal reward pills
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (mission.xp > 0) {
                    RewardChip(
                        text = "+${mission.xp} XP",
                        tint = funkyColors.inkAccent
                    )
                }
                if (mission.passXp > 0) {
                    RewardChip(
                        text = "+${mission.passXp} Pass XP",
                        tint = funkyColors.secondaryAccent
                    )
                }
            }
        }

        // Tactile 3-state action pill (>= 48dp touch target)
        when {
            mission.claimed -> {
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = funkyColors.ok.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, funkyColors.ok.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("mission_claimed_badge_${mission.code}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_check),
                            contentDescription = stringResource(id = R.string.cd_mission_claimed),
                            tint = funkyColors.ok,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(id = R.string.mission_claimed),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.ok
                        )
                    }
                }
            }
            mission.done -> {
                Button(
                    onClick = onClaimClick,
                    enabled = !isClaiming,
                    shape = RoundedCornerShape(100.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = funkyColors.ok,
                        contentColor = Color.White,
                        disabledContainerColor = funkyColors.ok.copy(alpha = 0.55f),
                        disabledContentColor = Color.White
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("mission_claim_button_${mission.code}")
                ) {
                    if (isClaiming) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text(
                            text = stringResource(id = R.string.claim),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
            else -> {
                Button(
                    onClick = {},
                    enabled = false,
                    shape = RoundedCornerShape(100.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        disabledContainerColor = funkyColors.soft,
                        disabledContentColor = funkyColors.mute
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("mission_claim_button_${mission.code}")
                ) {
                    Text(
                        text = stringResource(id = R.string.claim),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun RewardChip(
    text: String,
    tint: Color
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        shape = RoundedCornerShape(100.dp),
        color = tint.copy(alpha = if (funkyColors.isDark) 0.16f else 0.11f),
        border = BorderStroke(0.75.dp, tint.copy(alpha = 0.28f))
    ) {
        Text(
            text = text,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (funkyColors.isDark) tint else tint.copy(alpha = 0.92f),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
        )
    }
}

@Composable
fun LanguagePassEntryCard(
    passState: LanguagePassState?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Boolean = true
) {
    val state = passState ?: return
    if (!state.active) return

    val funkyColors = LocalFunkyColors.current
    val isModern = LocalUiExperiments.current.useModernHome
    val season = state.season
    val title = season?.title?.takeIf { it.isNotBlank() }
        ?: season?.language?.takeIf { it.isNotBlank() }?.let { "$it Season" }
        ?: stringResource(id = R.string.language_pass_title)
    val timeLabel = remember(season?.secondsLeft, state.live) {
        MissionsAndPassParser.formatSecondsLeft(season?.secondsLeft ?: 0L, state.live)
    }
    val progressAnim by animateFloatAsState(
        targetValue = state.tierProgressFraction,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "entryPassProgress"
    )

    val outerModifier = if (horizontalPadding) {
        modifier.padding(horizontal = 18.dp, vertical = if (isModern) 4.dp else 6.dp)
    } else {
        modifier
    }

    val borderBrush = if (state.claimableCount > 0) {
        Brush.linearGradient(listOf(funkyColors.ok.copy(alpha = 0.65f), funkyColors.inkAccent.copy(alpha = 0.50f)))
    } else {
        Brush.linearGradient(listOf(funkyColors.line, funkyColors.line))
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(if (isModern) 18.dp else 22.dp),
        color = if (funkyColors.isMinimalGradient) funkyColors.glassSurfaceColor() else funkyColors.surface,
        border = BorderStroke(1.dp, borderBrush),
        shadowElevation = if (isModern) 0.dp else if (funkyColors.isDark) 2.dp else 3.dp,
        modifier = outerModifier
            .fillMaxWidth()
            .heightIn(min = if (isModern) 62.dp else 68.dp)
            .testTag("language_pass_entry_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 14.dp,
                    vertical = if (isModern) 10.dp else 12.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Circular progress ring around generated Pass emblem
            Box(
                modifier = Modifier.size(if (isModern) 42.dp else 48.dp),
                contentAlignment = Alignment.Center
            ) {
                val trackColor = funkyColors.line.copy(alpha = 0.45f)
                val ringBrush = funkyColors.accentBrush()
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 2.6.dp.toPx()
                    drawCircle(
                        color = trackColor,
                        style = Stroke(width = strokePx)
                    )
                    drawArc(
                        brush = ringBrush,
                        startAngle = -90f,
                        sweepAngle = 360f * progressAnim,
                        useCenter = false,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }
                Image(
                    painter = painterResource(id = R.drawable.img_pass_hero_emblem),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(if (isModern) 32.dp else 36.dp)
                        .clip(CircleShape)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = if (isModern) 14.sp else 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = if (state.live) funkyColors.soft else funkyColors.danger.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = timeLabel,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (state.live) funkyColors.mute else funkyColors.danger,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                // Thin linear progress + Tier numeric counter
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(funkyColors.line.copy(alpha = 0.42f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progressAnim)
                                .clip(CircleShape)
                                .background(funkyColors.accentBrush())
                        )
                    }
                    Text(
                        text = "Tier ${state.tier}/${state.maxTier}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (state.claimableCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = funkyColors.ok
                    ) {
                        Text(
                            text = "${state.claimableCount} ready",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                FunkyChevronRightIcon(
                    color = funkyColors.mute,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
