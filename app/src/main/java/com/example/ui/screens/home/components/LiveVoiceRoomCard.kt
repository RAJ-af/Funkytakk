package com.example.ui.screens.home.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.example.R
import com.example.ui.components.CircleFlag
import com.example.ui.components.LevelAvatar
import com.example.ui.components.SoftHeadsetIcon
import com.example.ui.components.openUiPressScale
import com.example.ui.screens.home.models.CustomRoom
import com.example.ui.theme.LocalAppDarkTheme
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.LocalUiExperiments

@Composable
fun LiveVoiceRoomCard(
    room: CustomRoom,
    index: Int,
    onJoin: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    val uiExperiments = LocalUiExperiments.current
    val infiniteTransition = rememberInfiniteTransition(label = "liveDot")
    val livePulseAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "liveDotAlpha"
    )

    // OPEN UI REMIX VOICE ROOM CARD (Bevel depth + spring press + live waveform bars)
    if (uiExperiments.useRemixedHome) {
        val isLive = room.badgeText.equals("LIVE", ignoreCase = true)
        val interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val cardShape = RoundedCornerShape(24.dp)
        val cardBorder = if (isLive && uiExperiments.useRemixedCards) {
            funkyColors.accentBorderBrush(if (isDark) 0.50f else 0.36f)
        } else {
            Brush.linearGradient(listOf(funkyColors.line, funkyColors.line))
        }
        val scrimTop = if (isDark) funkyColors.bg.copy(alpha = 0.54f) else Color.White.copy(alpha = 0.72f)
        val scrimBottom = if (isDark) funkyColors.bg.copy(alpha = 0.94f) else funkyColors.surface.copy(alpha = 0.97f)

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .heightIn(min = 166.dp)
                .then(
                    if (uiExperiments.useRemixedCards) {
                        Modifier.openUiPressScale(interactionSource, pressedScale = 0.975f)
                    } else Modifier
                )
                .clip(cardShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onJoin
                )
                .testTag("voice_room_card_${room.id}"),
            shape = cardShape,
            color = funkyColors.glassSurfaceColor(),
            border = BorderStroke(if (isLive && uiExperiments.useRemixedCards) 1.2.dp else 1.dp, cardBorder),
            shadowElevation = if (isDark) 3.dp else 5.dp
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                AnimatedRoomBanner(
                    styleIndex = index,
                    imageUrl = room.imageUrl,
                    overlayColor = room.overlayColor,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Brush.verticalGradient(listOf(scrimTop, scrimBottom)))
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Top Row: Language Chip + Live Waveform Badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(end = 8.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(funkyColors.surface.copy(alpha = if (isDark) 0.78f else 0.94f))
                                .border(0.8.dp, funkyColors.line, RoundedCornerShape(999.dp))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            CircleFlag(
                                countryCode = room.flagCode.ifBlank { room.language },
                                allowProgramming = false,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = room.language,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val appFlags by com.example.AppFlagsRepository.flags.collectAsState()
                        if (appFlags.vipEnabled || !room.badgeText.equals("VIP", ignoreCase = true)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        when {
                                            isLive && funkyColors.isNeonLuxe -> funkyColors.secondaryAccent
                                            isLive -> room.badgeColor
                                            else -> funkyColors.mango
                                        }
                                    )
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                if (isLive) {
                                    com.example.ui.components.OpenUiAudioBarsIcon(
                                        color = Color.White,
                                        isAnimating = true,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                                Text(
                                    text = room.badgeText,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isLive) Color.White else funkyColors.onMango,
                                    letterSpacing = 0.4.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Middle Row: Editorial Hierarchy
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = room.title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = funkyColors.ink,
                            letterSpacing = (-0.3).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = room.subtitle,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = funkyColors.mute,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (room.tag.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(funkyColors.soft.copy(alpha = 0.78f))
                                    .padding(horizontal = 8.dp, vertical = 2.5.dp)
                            ) {
                                Text(
                                    text = room.tag,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = funkyColors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Bottom Row: Safe avatars + counters + right-anchored tactile Join CTA
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val avatarContext = LocalContext.current
                                val avatarSizePx = with(LocalDensity.current) { 24.dp.roundToPx() }.coerceIn(48, 128)
                                room.avatars.take(3).forEachIndexed { idx, url ->
                                    val avatarUid = room.avatarUserIds.getOrNull(idx)
                                        ?: if (idx == 0) room.hostId.takeIf { it.isNotBlank() } else null
                                    val req = androidx.compose.runtime.remember(url, avatarSizePx) {
                                        ImageRequest.Builder(avatarContext)
                                            .data(url)
                                            .size(avatarSizePx, avatarSizePx)
                                            .scale(Scale.FILL)
                                            .memoryCacheKey("room_avatar_${url}_$avatarSizePx")
                                            .diskCacheKey(url)
                                            .placeholder(R.drawable.male_avatar_1781324792347)
                                            .error(R.drawable.male_avatar_1781324792347)
                                            .build()
                                    }
                                    LevelAvatar(
                                        userId = avatarUid,
                                        avatarSize = 24.dp,
                                        modifier = Modifier.offset(x = (-(idx * 8)).dp)
                                    ) {
                                        AsyncImage(
                                            model = req,
                                            contentDescription = "Participant avatar",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(24.dp)
                                                .border(1.2.dp, funkyColors.surface, CircleShape)
                                                .clip(CircleShape)
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .offset(x = (-(room.avatars.take(3).size * 8)).dp)
                                        .size(24.dp)
                                        .border(1.2.dp, funkyColors.surface, CircleShape)
                                        .clip(CircleShape)
                                        .background(funkyColors.soft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "+${room.speakingCount + room.listeningCount}",
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = funkyColors.ink,
                                        maxLines = 1
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(funkyColors.surface.copy(alpha = if (isDark) 0.72f else 0.92f))
                                    .border(0.8.dp, funkyColors.line, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_mic),
                                    contentDescription = null,
                                    modifier = Modifier.size(11.dp),
                                    tint = funkyColors.inkAccent
                                )
                                Text(
                                    text = "${room.speakingCount}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = funkyColors.ink,
                                    maxLines = 1
                                )
                                SoftHeadsetIcon(
                                    size = 11.dp,
                                    color = funkyColors.mute
                                )
                                Text(
                                    text = "${room.listeningCount}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = funkyColors.ink,
                                    maxLines = 1
                                )
                            }
                        }

                        com.example.ui.components.OpenUiTactileButton(
                            text = "Join",
                            onClick = onJoin,
                            compact = true,
                            modifier = Modifier.testTag("voice_room_join_${room.id}")
                        )
                    }
                }
            }
        }
        return
    }

    // MODERN MINIMALIST GRADIENT VOICE ROOM CARD
    if (uiExperiments.useModernHome) {
        val cardBorder = Brush.linearGradient(listOf(funkyColors.line, funkyColors.line))
        val scrimTop = when {
            isDark && funkyColors.isNeonLuxe -> Color(0xFF0A0A0E).copy(alpha = 0.52f)
            isDark -> Color(0xFF0A0F1C).copy(alpha = 0.56f)
            else -> Color.White.copy(alpha = 0.74f)
        }
        val scrimBottom = when {
            isDark && funkyColors.isNeonLuxe -> Color(0xFF0D0303).copy(alpha = 0.92f)
            isDark -> Color(0xFF070B14).copy(alpha = 0.90f)
            else -> funkyColors.surface.copy(alpha = 0.96f)
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 5.dp)
                .height(164.dp)
                .clip(RoundedCornerShape(22.dp))
                .clickable { onJoin() }
                .testTag("voice_room_card_${room.id}"),
            shape = RoundedCornerShape(22.dp),
            color = funkyColors.glassSurfaceColor(),
            border = BorderStroke(1.dp, cardBorder),
            shadowElevation = if (isDark) 2.dp else 3.dp
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedRoomBanner(
                    styleIndex = index,
                    imageUrl = room.imageUrl,
                    overlayColor = room.overlayColor,
                    modifier = Modifier.fillMaxSize()
                )
                // Clean minimalist ambient gradient veil ensuring high-contrast legibility
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(scrimTop, scrimBottom)
                            )
                        )
                )
                // Ultra-subtle top-left ambient tint (luxury restraint, no heavy neon strip)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    funkyColors.mango.copy(
                                        alpha = if (funkyColors.isNeonLuxe) {
                                            if (isDark) 0.06f else 0.05f
                                        } else {
                                            if (isDark) 0.12f else 0.08f
                                        }
                                    ),
                                    funkyColors.secondaryAccent.copy(
                                        alpha = if (funkyColors.isNeonLuxe) {
                                            if (isDark) 0.04f else 0.03f
                                        } else {
                                            if (isDark) 0.07f else 0.05f
                                        }
                                    ),
                                    Color.Transparent
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Top Row: Glass Language Pill + Pulsing LIVE Badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(100.dp))
                                .background(funkyColors.surface.copy(alpha = if (isDark) 0.72f else 0.92f))
                                .border(0.8.dp, funkyColors.line, RoundedCornerShape(100.dp))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            CircleFlag(
                                countryCode = room.flagCode.ifBlank { room.language },
                                allowProgramming = false,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = room.language,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.ink
                            )
                        }

                        val appFlags by com.example.AppFlagsRepository.flags.collectAsState()
                        if (appFlags.vipEnabled || !room.badgeText.equals("VIP", ignoreCase = true)) {
                            val isLiveBadge = room.badgeText.equals("LIVE", ignoreCase = true)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(
                                        when {
                                            isLiveBadge && funkyColors.isNeonLuxe -> funkyColors.secondaryAccent.copy(alpha = 0.92f)
                                            isLiveBadge -> room.badgeColor.copy(alpha = 0.90f)
                                            else -> funkyColors.mango.copy(alpha = 0.92f)
                                        }
                                    )
                                    .padding(horizontal = 9.dp, vertical = 3.5.dp)
                            ) {
                                if (isLiveBadge) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.5.dp)
                                            .alpha(livePulseAlpha)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                    )
                                }
                                Text(
                                    text = room.badgeText,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isLiveBadge) Color.White else funkyColors.onMango,
                                    letterSpacing = 0.4.sp
                                )
                            }
                        }
                    }

                    // Middle Row: Editorial Room Title, Subtitle, Minimal Topic Tag
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = room.title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink,
                            letterSpacing = (-0.2).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = room.subtitle,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = funkyColors.mute,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (room.tag.isNotBlank()) {
                            Spacer(modifier = Modifier.height(1.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(funkyColors.soft.copy(alpha = 0.72f))
                                    .padding(horizontal = 7.dp, vertical = 2.5.dp)
                            ) {
                                Text(
                                    text = room.tag,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = funkyColors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Bottom Row: Overlapping Mini Avatars + Stats + Sleek Join Pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val avatarContext = LocalContext.current
                            val avatarSizePx = with(LocalDensity.current) { 24.dp.roundToPx() }.coerceIn(48, 128)
                            room.avatars.take(3).forEachIndexed { idx, url ->
                                val avatarUid = room.avatarUserIds.getOrNull(idx)
                                    ?: if (idx == 0) room.hostId.takeIf { it.isNotBlank() } else null
                                val req = androidx.compose.runtime.remember(url, avatarSizePx) {
                                    ImageRequest.Builder(avatarContext)
                                        .data(url)
                                        .size(avatarSizePx, avatarSizePx)
                                        .scale(Scale.FILL)
                                        .memoryCacheKey("room_avatar_${url}_$avatarSizePx")
                                        .diskCacheKey(url)
                                        .placeholder(R.drawable.male_avatar_1781324792347)
                                        .error(R.drawable.male_avatar_1781324792347)
                                        .build()
                                }
                                LevelAvatar(
                                    userId = avatarUid,
                                    avatarSize = 24.dp,
                                    modifier = Modifier.offset(x = (-(idx * 8)).dp)
                                ) {
                                    AsyncImage(
                                        model = req,
                                        contentDescription = "Participant avatar",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(24.dp)
                                            .border(1.2.dp, funkyColors.surface, CircleShape)
                                            .clip(CircleShape)
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .offset(x = (-(room.avatars.take(3).size * 8)).dp)
                                    .size(24.dp)
                                    .border(1.2.dp, funkyColors.surface, CircleShape)
                                    .clip(CircleShape)
                                    .background(funkyColors.soft),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "+${room.speakingCount + room.listeningCount}",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = funkyColors.ink
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(funkyColors.surface.copy(alpha = if (isDark) 0.72f else 0.92f))
                                    .border(0.8.dp, funkyColors.line, RoundedCornerShape(100.dp))
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_mic),
                                        contentDescription = null,
                                        modifier = Modifier.size(11.dp),
                                        tint = funkyColors.inkAccent
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "${room.speakingCount}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = funkyColors.ink
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SoftHeadsetIcon(
                                        size = 11.dp,
                                        color = funkyColors.mute
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "${room.listeningCount}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = funkyColors.ink
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(funkyColors.accentBrush())
                                    .clickable { onJoin() }
                                    .padding(horizontal = 14.dp, vertical = 6.5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Join",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = funkyColors.onMango,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // CLASSIC (OLD) VOICE ROOM CARD
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .height(214.dp)
            .shadow(6.dp, RoundedCornerShape(26.dp))
            .clickable { onJoin() }
            .testTag("voice_room_card_${room.id}"),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = funkyColors.surface),
        border = BorderStroke(1.dp, funkyColors.line)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedRoomBanner(
                styleIndex = index,
                imageUrl = room.imageUrl,
                overlayColor = room.overlayColor,
                modifier = Modifier.fillMaxSize()
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(100.dp))
                            .background(funkyColors.surface.copy(alpha = 0.90f))
                            .border(0.8.dp, funkyColors.line, RoundedCornerShape(100.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        CircleFlag(
                            countryCode = room.flagCode.ifBlank { room.language },
                            allowProgramming = false,
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = room.language,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink
                        )
                    }

                    val appFlags by com.example.AppFlagsRepository.flags.collectAsState()
                    if (appFlags.vipEnabled || !room.badgeText.equals("VIP", ignoreCase = true)) {
                        val isLiveBadge = room.badgeText.equals("LIVE", ignoreCase = true)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .shadow(3.dp, RoundedCornerShape(100.dp))
                                .clip(RoundedCornerShape(100.dp))
                                .background(room.badgeColor)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            if (isLiveBadge) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .alpha(livePulseAlpha)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                            Text(
                                text = room.badgeText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                letterSpacing = 0.4.sp
                            )
                        }
                    }
                }

                Column {
                    Text(
                        text = room.title,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = room.subtitle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = funkyColors.mute,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(7.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(funkyColors.surface.copy(alpha = 0.90f))
                            .border(0.8.dp, funkyColors.line, RoundedCornerShape(10.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = room.tag,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val avatarContext = LocalContext.current
                        val avatarSizePx = with(LocalDensity.current) { 28.dp.roundToPx() }.coerceIn(48, 128)
                        room.avatars.take(3).forEachIndexed { idx, url ->
                            val avatarUid = room.avatarUserIds.getOrNull(idx)
                                ?: if (idx == 0) room.hostId.takeIf { it.isNotBlank() } else null
                            val req = androidx.compose.runtime.remember(url, avatarSizePx) {
                                ImageRequest.Builder(avatarContext)
                                    .data(url)
                                    .size(avatarSizePx, avatarSizePx)
                                    .scale(Scale.FILL)
                                    .memoryCacheKey("room_avatar_${url}_$avatarSizePx")
                                    .diskCacheKey(url)
                                    .placeholder(R.drawable.male_avatar_1781324792347)
                                    .error(R.drawable.male_avatar_1781324792347)
                                    .build()
                            }
                            LevelAvatar(
                                userId = avatarUid,
                                avatarSize = 28.dp,
                                modifier = Modifier.offset(x = (-(idx * 10)).dp)
                            ) {
                                AsyncImage(
                                    model = req,
                                    contentDescription = "Participant avatar",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .border(1.5.dp, funkyColors.surface, CircleShape)
                                        .clip(CircleShape)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .offset(x = (-(room.avatars.take(3).size * 10)).dp)
                                .size(28.dp)
                                .border(1.5.dp, funkyColors.surface, CircleShape)
                                .clip(CircleShape)
                                .background(funkyColors.soft),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "+${room.speakingCount + room.listeningCount}",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = funkyColors.ink
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(100.dp))
                            .background(funkyColors.surface.copy(alpha = 0.94f))
                            .border(0.8.dp, funkyColors.line, RoundedCornerShape(100.dp))
                            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_mic),
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = funkyColors.mango
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "${room.speakingCount}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = funkyColors.ink
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SoftHeadsetIcon(
                                size = 12.dp,
                                color = funkyColors.mute
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "${room.listeningCount}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.ink
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(100.dp))
                                .background(
                                    if (funkyColors.isMinimalGradient) funkyColors.accentBrush()
                                    else Brush.horizontalGradient(
                                        colors = listOf(Color(0xFFFFD54F), funkyColors.mango)
                                    )
                                )
                                .clickable { onJoin() }
                                .padding(horizontal = 13.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Join",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                color = funkyColors.onMango,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
