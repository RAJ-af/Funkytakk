package com.example.ui.screens.gamification

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.repository.AchievementBadgeItem
import com.example.repository.AchievementsChestReferralRepository
import com.example.ui.components.EmblemVectorBadge
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.minimalAmbientBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BadgesScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val badges by AchievementsChestReferralRepository.badges.collectAsState()
    val isLoading by AchievementsChestReferralRepository.badgesLoading.collectAsState()
    var selectedBadge by remember { mutableStateOf<AchievementBadgeItem?>(null) }

    BackHandler { onBack() }

    LaunchedEffect(Unit) {
        AchievementsChestReferralRepository.refreshMyBadges(context)
    }

    val earnedCount = remember(badges) { badges.count { it.earned } }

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
            // Minimalist Header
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
                        .testTag("badges_back_button")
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
                        text = "Badges",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        letterSpacing = (-0.3).sp
                    )
                    Text(
                        text = "$earnedCount of ${badges.size} unlocked",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = funkyColors.mute
                    )
                }

                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = funkyColors.mango.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, funkyColors.mango.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = "$earnedCount/${badges.size}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.mango,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            if (isLoading && badges.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = funkyColors.mango)
                }
            } else if (badges.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No badges available yet. Check back soon!",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = funkyColors.mute,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .align(Alignment.CenterHorizontally)
                ) {
                    items(badges, key = { it.code }) { badge ->
                        BadgeGridCard(
                            badge = badge,
                            onClick = { selectedBadge = badge }
                        )
                    }
                }
            }
        }

        selectedBadge?.let { badge ->
            ModalBottomSheet(
                onDismissRequest = { selectedBadge = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = funkyColors.surface,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                        .padding(bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BadgeArtCircle(badge = badge, size = 72.dp)

                    Text(
                        text = badge.name,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = badge.description.ifBlank { "Community milestone badge." },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = funkyColors.mute,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    if (badge.earned && !badge.awardedAt.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = funkyColors.ok.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, funkyColors.ok.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "Earned on ${badge.awardedAt.take(10)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.ok,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    } else if (badge.progressValue != null && badge.progressThreshold != null) {
                        val fraction = (badge.progressValue.toFloat() / badge.progressThreshold.toFloat())
                            .coerceIn(0f, 1f)
                        Column(
                            modifier = Modifier.fillMaxWidth(0.82f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(funkyColors.soft)
                            ) {
                                if (fraction > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(fraction.coerceAtLeast(0.04f))
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(100.dp))
                                            .background(funkyColors.accentBrush())
                                    )
                                }
                            }
                            Text(
                                text = "Progress: ${badge.progressValue} / ${badge.progressThreshold}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.mute
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Button(
                        onClick = { selectedBadge = null },
                        shape = RoundedCornerShape(100.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = funkyColors.mango,
                            contentColor = funkyColors.onMango
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Close", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgeGridCard(
    badge: AchievementBadgeItem,
    onClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val hasProgress = !badge.earned && badge.progressValue != null && badge.progressThreshold != null

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = if (badge.earned) funkyColors.surface else funkyColors.soft.copy(alpha = 0.65f),
        border = BorderStroke(
            width = 1.dp,
            color = if (badge.earned) funkyColors.mango.copy(alpha = 0.45f) else funkyColors.line
        ),
        shadowElevation = if (badge.earned) 2.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 140.dp)
            .testTag("badge_grid_item_${badge.code}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp)
                .alpha(if (badge.earned) 1f else 0.68f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BadgeArtCircle(badge = badge, size = 50.dp)

            Text(
                text = badge.name,
                fontSize = 12.5.sp,
                fontWeight = if (badge.earned) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = if (badge.earned) funkyColors.ink else funkyColors.mute,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 15.sp
            )

            if (hasProgress && badge.progressValue != null && badge.progressThreshold != null) {
                val fraction = (badge.progressValue.toFloat() / badge.progressThreshold.toFloat())
                    .coerceIn(0f, 1f)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.86f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(100.dp))
                            .background(funkyColors.line.copy(alpha = 0.55f))
                    ) {
                        if (fraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction.coerceAtLeast(0.06f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(funkyColors.mute.copy(alpha = 0.8f))
                            )
                        }
                    }
                    Text(
                        text = "${badge.progressValue} / ${badge.progressThreshold}",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.mute
                    )
                }
            }
        }
    }
}

@Composable
private fun BadgeArtCircle(
    badge: AchievementBadgeItem,
    size: androidx.compose.ui.unit.Dp
) {
    val funkyColors = LocalFunkyColors.current
    val grayscaleFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }

    val bgBrush = if (badge.earned) {
        Brush.linearGradient(
            listOf(
                funkyColors.mango.copy(alpha = 0.18f),
                funkyColors.secondaryAccent.copy(alpha = 0.12f)
            )
        )
    } else {
        Brush.linearGradient(listOf(funkyColors.soft, funkyColors.soft))
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bgBrush)
            .border(
                width = 1.2.dp,
                color = if (badge.earned) funkyColors.mango.copy(alpha = 0.55f) else funkyColors.line,
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!badge.iconUrl.isNullOrBlank() &&
            (badge.iconUrl.startsWith("http://") || badge.iconUrl.startsWith("https://"))
        ) {
            AsyncImage(
                model = badge.iconUrl,
                contentDescription = badge.name,
                contentScale = ContentScale.Crop,
                colorFilter = if (badge.earned) null else grayscaleFilter,
                modifier = Modifier
                    .size(size * 0.76f)
                    .clip(CircleShape)
            )
        } else {
            EmblemVectorBadge(
                badgeCode = badge.code,
                size = size * 0.56f,
                tint = if (badge.earned) funkyColors.mango else funkyColors.mute
            )
        }
    }
}
