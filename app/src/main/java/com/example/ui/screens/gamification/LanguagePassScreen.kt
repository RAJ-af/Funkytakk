package com.example.ui.screens.gamification

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import com.example.ui.theme.minimalAmbientBackground
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.repository.ClaimPassTierOutcome
import com.example.repository.LanguagePassState
import com.example.repository.LanguagePassTier
import com.example.repository.MissionsAndPassParser
import com.example.repository.MissionsAndPassRepository
import com.example.repository.PassTierStatus
import com.example.ui.components.FriendlyErrorRetryCard
import com.example.ui.components.ShimmerBox
import com.example.ui.components.SoftCoinIcon
import com.example.ui.components.SoftGiftBoxIcon
import com.example.ui.components.SoftSparkleIcon
import com.example.ui.components.SoftStarIcon
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.launch

@Composable
fun LanguagePassScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val scope = rememberCoroutineScope()

    val passState by MissionsAndPassRepository.passState.collectAsState()
    val isLoading by MissionsAndPassRepository.passLoading.collectAsState()
    val errorMsg by MissionsAndPassRepository.passError.collectAsState()
    val claimingTiers by MissionsAndPassRepository.claimingPassTiers.collectAsState()

    var celebratedOutcome by remember { mutableStateOf<ClaimPassTierOutcome?>(null) }
    var hasAutoScrolled by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    BackHandler { onBack() }

    LaunchedEffect(Unit) {
        com.example.data.AppBootstrapManager.runExtraBootstrap(
            context = context,
            sections = listOf(com.example.data.AppBootstrapHelper.SEC_LANGUAGE_PASS)
        )
    }

    // Auto-scroll to the first claimable tier when tiers load cleanly
    LaunchedEffect(passState?.tiers, hasAutoScrolled) {
        val tiers = passState?.tiers.orEmpty()
        if (!hasAutoScrolled && tiers.isNotEmpty()) {
            val firstClaimableIdx = tiers.indexOfFirst { it.status == PassTierStatus.CLAIMABLE }
            if (firstClaimableIdx >= 0) {
                hasAutoScrolled = true
                // Offset +1 for the hero summary item at index 0
                listState.animateScrollToItem((firstClaimableIdx + 1).coerceAtLeast(0))
            } else {
                hasAutoScrolled = true
            }
        }
    }

    fun handleClaimTier(tierItem: LanguagePassTier) {
        if (tierItem.status != PassTierStatus.CLAIMABLE) return
        if (claimingTiers.contains(tierItem.tier)) return
        scope.launch {
            val outcome = MissionsAndPassRepository.claimPassTier(context, tierItem.tier)
            if (outcome.ok) {
                celebratedOutcome = outcome
            } else {
                Toast.makeText(
                    context,
                    MissionsAndPassParser.genericClaimErrorMessage(),
                    Toast.LENGTH_SHORT
                ).show()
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
        ) {
            // Minimalist Top Bar
            val season = passState?.season
            val headerTitle = season?.language?.takeIf { it.isNotBlank() }?.let { "$it Season" }
                ?: season?.title?.takeIf { it.isNotBlank() }
                ?: stringResource(id = R.string.language_pass_title)
            val timePill = season?.let {
                MissionsAndPassParser.formatSecondsLeft(it.secondsLeft, passState?.live == true)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = funkyColors.surface,
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("language_pass_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_back),
                            contentDescription = stringResource(id = R.string.cd_back),
                            tint = funkyColors.ink,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                ) {
                    Text(
                        text = headerTitle,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        letterSpacing = (-0.3).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!timePill.isNullOrBlank()) {
                        Text(
                            text = timePill,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (passState?.live == true) funkyColors.mango else funkyColors.danger
                        )
                    }
                }

                Surface(
                    onClick = {
                        scope.launch { MissionsAndPassRepository.refreshLanguagePass(context) }
                    },
                    shape = CircleShape,
                    color = funkyColors.surface,
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("language_pass_refresh_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_refresh),
                            contentDescription = stringResource(id = R.string.cd_refresh),
                            tint = funkyColors.ink,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            when {
                isLoading && passState == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(148.dp),
                            shape = RoundedCornerShape(24.dp)
                        )
                        repeat(5) {
                            ShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(78.dp),
                                shape = RoundedCornerShape(20.dp)
                            )
                        }
                    }
                }

                passState == null && !errorMsg.isNullOrBlank() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        FriendlyErrorRetryCard(
                            message = errorMsg ?: stringResource(id = R.string.language_pass_load_error_sub),
                            onRetry = {
                                scope.launch { MissionsAndPassRepository.refreshLanguagePass(context) }
                            },
                            testTagPrefix = "language_pass"
                        )
                    }
                }

                passState?.active != true -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = funkyColors.surface,
                            border = BorderStroke(1.dp, funkyColors.line),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 420.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_pass_hero_emblem),
                                    contentDescription = stringResource(id = R.string.language_pass_title),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                )
                                Text(
                                    text = stringResource(id = R.string.language_pass_inactive_title),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = funkyColors.ink,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(id = R.string.language_pass_inactive_subtitle),
                                    fontSize = 13.sp,
                                    color = funkyColors.mute,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                else -> {
                    val activePass = passState!!
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("language_pass_tier_list"),
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "hero_summary") {
                            LanguagePassHeroCard(state = activePass)
                        }

                        itemsIndexed(
                            items = activePass.tiers,
                            key = { _, item -> item.tier }
                        ) { index, tierItem ->
                            LanguagePassTierTimelineRow(
                                tier = tierItem,
                                isCurrentTier = tierItem.tier == activePass.tier,
                                isFirst = index == 0,
                                isLast = index == activePass.tiers.lastIndex,
                                isClaiming = claimingTiers.contains(tierItem.tier),
                                onClaimClick = { handleClaimTier(tierItem) }
                            )
                        }
                    }
                }
            }
        }

        celebratedOutcome?.let { outcome ->
            PassRewardCelebrationDialog(
                outcome = outcome,
                onDismiss = { celebratedOutcome = null }
            )
        }
    }
}

@Composable
private fun LanguagePassHeroCard(state: LanguagePassState) {
    val funkyColors = LocalFunkyColors.current
    val progressAnim by animateFloatAsState(
        targetValue = state.tierProgressFraction,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "heroPassProgress"
    )
    val borderBrush = if (funkyColors.isMinimalGradient) {
        funkyColors.accentBorderBrush(0.42f)
    } else {
        Brush.linearGradient(listOf(funkyColors.mango.copy(alpha = 0.45f), funkyColors.line))
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (funkyColors.isMinimalGradient) funkyColors.glassSurfaceColor() else funkyColors.surface,
        border = BorderStroke(1.dp, borderBrush),
        shadowElevation = if (funkyColors.isDark) 2.dp else 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .testTag("language_pass_hero_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_pass_hero_emblem),
                    contentDescription = state.season?.title ?: stringResource(id = R.string.language_pass_title),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.dp, funkyColors.line, RoundedCornerShape(18.dp))
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = state.season?.title?.takeIf { it.isNotBlank() }
                            ?: stringResource(id = R.string.language_pass_title),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.mango,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Tier ${state.tier}",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                            color = funkyColors.ink,
                            letterSpacing = (-0.5).sp
                        )
                        Text(
                            text = "/ ${state.maxTier}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.mute,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                    Text(
                        text = "${state.xpIntoTier} / ${state.tierXp} Pass XP to next tier",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = funkyColors.mute
                    )
                }

                if (state.claimableCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = funkyColors.ok.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, funkyColors.ok.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "${state.claimableCount} ready",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ok,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Sleek tier progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(CircleShape)
                    .background(funkyColors.line.copy(alpha = 0.45f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progressAnim)
                        .clip(CircleShape)
                        .background(funkyColors.accentBrush())
                )
            }

            if (state.live) {
                Text(
                    text = stringResource(id = R.string.language_pass_live_subtitle),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = funkyColors.mute,
                    lineHeight = 17.sp
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = funkyColors.danger.copy(alpha = 0.11f),
                    border = BorderStroke(1.dp, funkyColors.danger.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("language_pass_ended_banner")
                ) {
                    Text(
                        text = stringResource(id = R.string.language_pass_ended_grace_banner),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = funkyColors.danger,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguagePassTierTimelineRow(
    tier: LanguagePassTier,
    isCurrentTier: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    isClaiming: Boolean,
    onClaimClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val isLocked = tier.status == PassTierStatus.LOCKED
    val isClaimable = tier.status == PassTierStatus.CLAIMABLE
    val isClaimed = tier.status == PassTierStatus.CLAIMED

    val nodeColor = when (tier.status) {
        PassTierStatus.CLAIMABLE -> funkyColors.ok
        PassTierStatus.CLAIMED -> funkyColors.mango
        PassTierStatus.LOCKED -> funkyColors.soft
    }
    val cardBorder = when {
        isClaimable -> BorderStroke(1.5.dp, funkyColors.ok.copy(alpha = 0.72f))
        isClaimed -> BorderStroke(1.dp, funkyColors.mango.copy(alpha = 0.35f))
        else -> BorderStroke(1.dp, funkyColors.line.copy(alpha = 0.75f))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pass_tier_row_${tier.tier}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Minimalist vertical spine + tier node
        Column(
            modifier = Modifier.width(36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(14.dp)
                    .background(
                        if (isFirst) Color.Transparent
                        else if (isClaimed || isClaimable) funkyColors.mango.copy(alpha = 0.5f)
                        else funkyColors.line.copy(alpha = 0.6f)
                    )
            )
            Surface(
                shape = CircleShape,
                color = nodeColor,
                border = BorderStroke(
                    width = if (isCurrentTier || isClaimable) 2.dp else 1.dp,
                    color = if (isClaimable) funkyColors.ok.copy(alpha = 0.35f) else funkyColors.line
                ),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isClaimed) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_check),
                            contentDescription = stringResource(id = R.string.cd_tier_claimed),
                            tint = funkyColors.onMango,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text(
                            text = "${tier.tier}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = when (tier.status) {
                                PassTierStatus.CLAIMABLE -> Color.White
                                PassTierStatus.LOCKED -> funkyColors.mute
                                PassTierStatus.CLAIMED -> funkyColors.onMango
                            }
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(14.dp)
                    .background(
                        if (isLast) Color.Transparent
                        else if (isClaimed) funkyColors.mango.copy(alpha = 0.5f)
                        else funkyColors.line.copy(alpha = 0.6f)
                    )
            )
        }

        // Reward Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (funkyColors.isMinimalGradient) {
                funkyColors.glassSurfaceColor(if (isLocked) 0.62f else null)
            } else {
                if (isLocked) funkyColors.surface.copy(alpha = 0.78f) else funkyColors.surface
            },
            border = cardBorder,
            shadowElevation = if (isClaimable) 3.dp else 0.dp,
            modifier = Modifier
                .weight(1f)
                .alpha(if (isLocked) 0.72f else 1f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TierRewardArtwork(
                    rewardType = tier.rewardType,
                    contentDescription = tier.rewardLabel
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Tier ${tier.tier}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isClaimable) funkyColors.ok else funkyColors.mute
                    )
                    Text(
                        text = tier.rewardLabel,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when (tier.status) {
                    PassTierStatus.LOCKED -> {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = funkyColors.soft,
                            border = BorderStroke(1.dp, funkyColors.line)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_lock),
                                    contentDescription = stringResource(id = R.string.cd_tier_locked),
                                    tint = funkyColors.mute,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = stringResource(id = R.string.tier_locked),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = funkyColors.mute
                                )
                            }
                        }
                    }

                    PassTierStatus.CLAIMABLE -> {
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
                                .testTag("pass_tier_claim_button_${tier.tier}")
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

                    PassTierStatus.CLAIMED -> {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = funkyColors.mango.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, funkyColors.mango.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_check),
                                    contentDescription = stringResource(id = R.string.cd_tier_claimed),
                                    tint = funkyColors.mango,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = stringResource(id = R.string.mission_claimed),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = funkyColors.mango
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TierRewardArtwork(
    rewardType: String,
    contentDescription: String,
    sizeDp: Int = 44
) {
    val funkyColors = LocalFunkyColors.current
    val normalized = rewardType.trim().lowercase()
    when (normalized) {
        "chest" -> {
            Image(
                painter = painterResource(id = R.drawable.img_reward_chest_premium),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .border(1.dp, funkyColors.line, RoundedCornerShape(13.dp))
            )
        }
        "badge" -> {
            Image(
                painter = painterResource(id = R.drawable.img_reward_trophy_badge),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .border(1.dp, funkyColors.line, RoundedCornerShape(13.dp))
            )
        }
        "coins" -> {
            Box(
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(funkyColors.mango.copy(alpha = 0.15f))
                    .border(1.dp, funkyColors.mango.copy(alpha = 0.3f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center
            ) {
                SoftCoinIcon(
                    size = (sizeDp * 0.54f).dp,
                    color = funkyColors.mango
                )
            }
        }
        else -> {
            Box(
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(funkyColors.secondaryAccent.copy(alpha = 0.14f))
                    .border(1.dp, funkyColors.secondaryAccent.copy(alpha = 0.3f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center
            ) {
                SoftStarIcon(
                    size = (sizeDp * 0.52f).dp,
                    color = funkyColors.secondaryAccent
                )
            }
        }
    }
}

@Composable
private fun PassRewardCelebrationDialog(
    outcome: ClaimPassTierOutcome,
    onDismiss: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val reward = outcome.reward
    Dialog(onDismissRequest = onDismiss) {
        AnimatedContent(
            targetState = outcome,
            transitionSpec = {
                (fadeIn(tween(240)) + scaleIn(initialScale = 0.9f)) togetherWith
                    (fadeOut(tween(160)) + scaleOut(targetScale = 0.94f))
            },
            label = "passRewardDialog"
        ) { current ->
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = funkyColors.surface,
                border = BorderStroke(1.dp, funkyColors.accentBorderBrush(0.55f)),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pass_reward_celebration_dialog")
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        TierRewardArtwork(
                            rewardType = current.reward?.type.orEmpty(),
                            contentDescription = current.reward?.label ?: "Reward",
                            sizeDp = 76
                        )
                        SoftSparkleIcon(
                            size = 20.dp,
                            color = funkyColors.mango,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(2.dp)
                        )
                    }

                    Text(
                        text = "Tier ${current.tier} Reward",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.mango
                    )

                    Text(
                        text = current.reward?.label ?: "Reward unlocked!",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        color = funkyColors.ink,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = stringResource(id = R.string.language_pass_reward_added),
                        fontSize = 13.sp,
                        color = funkyColors.mute,
                        textAlign = TextAlign.Center
                    )

                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(100.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = funkyColors.mango,
                            contentColor = funkyColors.onMango
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("pass_reward_collect_button")
                    ) {
                        Text(
                            text = stringResource(id = R.string.collect),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}
