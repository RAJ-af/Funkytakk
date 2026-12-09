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

    // MODERN MINIMALIST GRADIENT VOICE ROOM CARD
    if (uiExperiments.useModernHome) {
        val cardBorder = if (funkyColors.isMinimalGradient) {
            funkyColors.accentBorderBrush(0.35f)
        } else {
            Brush.linearGradient(listOf(funkyColors.line, funkyColors.line))
        }
        val scrimTop = when {
            isDark && funkyColors.isNeonLuxe -> Color(0xFF0D0303).copy(alpha = 0.60f)
            isDark -> Color(0xFF0A0F1C).copy(alpha = 0.56f)
            else -> Color.White.copy(alpha = 0.72f)
        }
        val scrimBottom = when {
            isDark && funkyColors.isNeonLuxe -> Color(0xFF140709).copy(alpha = 0.92f)
            isDark -> Color(0xFF070B14).copy(alpha = 0.90f)
            else -> funkyColors.surface.copy(alpha = 0.94f)
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 7.dp)
                .height(198.dp)
                .clip(RoundedCornerShape(28.dp))
                .clickable { onJoin() }
                .testTag("voice_room_card_${room.id}"),
            shape = RoundedCornerShape(28.dp),
            color = funkyColors.glassSurfaceColor(),
            border = BorderStroke(1.dp, cardBorder),
            shadowElevation = if (isDark) 3.dp else 6.dp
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
                // Top-left soft accent glow
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    funkyColors.mango.copy(
                                        alpha = if (funkyColors.isNeonLuxe) {
                                            if (isDark) 0.14f else 0.11f
                                        } else {
                                            if (isDark) 0.22f else 0.14f
                                        }
                                    ),
                                    funkyColors.secondaryAccent.copy(
                                        alpha = if (funkyColors.isNeonLuxe) {
                                            if (isDark) 0.08f else 0.06f
                                        } else {
                                            if (isDark) 0.10f else 0.08f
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
                        .padding(16.dp),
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
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            CircleFlag(
                                countryCode = room.flagCode.ifBlank { room.language },
                                allowProgramming = false,
                                modifier = Modifier
                                    .size(15.dp)
                                    .clip(CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = room.language,
                                fontSize = 11.5.sp,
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
                                            isLiveBadge && funkyColors.isNeonLuxe -> funkyColors.secondaryAccent.copy(alpha = 0.94f)
                                            isLiveBadge -> room.badgeColor.copy(alpha = 0.92f)
                                            else -> funkyColors.mango.copy(alpha = 0.92f)
                                        }
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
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
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isLiveBadge) Color.White else funkyColors.onMango,
                                    letterSpacing = 0.4.sp
                                )
                            }
                        }
                    }

                    // Middle Row: Editorial Room Title, Subtitle, Minimal Topic Tag
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = room.title,
                            fontSize = 19.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink,
                            letterSpacing = (-0.3).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = room.subtitle,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = funkyColors.mute,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (room.tag.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(funkyColors.soft.copy(alpha = 0.75f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = room.tag,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = funkyColors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Bottom Row: Overlapping Mini Avatars + Stats + Smooth Gradient Join Pill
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
                                    modifier = Modifier.offset(x = (-(idx * 9)).dp)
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
                                    .offset(x = (-(room.avatars.take(3).size * 9)).dp)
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(funkyColors.surface.copy(alpha = if (isDark) 0.74f else 0.92f))
                                    .border(0.8.dp, funkyColors.line, RoundedCornerShape(100.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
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
                                        fontWeight = FontWeight.Bold,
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
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(funkyColors.accentBrush())
                                    .clickable { onJoin() }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Join",
                                    fontSize = 12.sp,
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
