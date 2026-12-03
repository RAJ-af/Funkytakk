package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.SpeakerRequestInsert
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.ui.components.SoftCrownIcon
import com.example.ui.components.SoftPersonIcon
import com.example.ui.components.SoftPlusIcon
import com.example.ui.screens.voiceroom.SeatPositionRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun SpeakerSeatsGrid(
    hostSeat: ChillRoomSpeaker,
    speakerSeats: List<ChillRoomSpeaker>,
    speakerReactions: MutableMap<String, List<FloatingEmojiId>>,
    currentTheme: RoomTheme,
    isRoomDarkMode: Boolean,
    activeRoomId: String,
    currentUserId: String,
    scope: CoroutineScope,
    onHostClick: () -> Unit,
    onSpeakerClick: (Int, ChillRoomSpeaker) -> Unit,
    isSpeakerRequestPending: Boolean = false,
    isCurrentUserSpeakerOrHost: Boolean = false,
    isCurrentUserHostOrModerator: Boolean = false,
    onHostInviteSeatClick: () -> Unit = {},
    onRequestSpeakerSeat: () -> Unit = {},
    compactForKeyboard: Boolean = false
) {
    val context = LocalContext.current
    val speakerIdsKey = remember(hostSeat.userId, speakerSeats) {
        (listOf(hostSeat.userId) + speakerSeats.map { it.userId })
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }
    val fetchedCosmeticUids = remember { mutableSetOf<String>() }

    LaunchedEffect(speakerIdsKey) {
        val missing = speakerIdsKey.filter { it !in fetchedCosmeticUids }
        if (missing.isNotEmpty()) {
            fetchedCosmeticUids.addAll(missing)
            com.example.store.CosmeticsManager.batchFetchUserCosmetics(context, missing)
        }
    }

    val handleSlotRequest = {
        if (onRequestSpeakerSeat != {}) {
            onRequestSpeakerSeat()
        } else {
            scope.launch(Dispatchers.IO) {
                try {
                    val token = SupabaseSessionManager.getBearerToken(context)
                    val uid = SupabaseSessionManager.getUserId(context) ?: currentUserId
                    SupabaseClient.api.createSpeakerRequest(
                        auth = token,
                        body = SpeakerRequestInsert(
                            room_id = activeRoomId,
                            user_id = uid,
                            status = "pending"
                        )
                    )
                } catch (_: Exception) {}
            }
            Toast.makeText(context, "Requested to join as speaker!", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // First Row - Seat 1 (Host), Seat 2 (Speaker 1), Seat 3 (Speaker 2)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            // Seat 1: Host
            VoiceSpeakerItem(
                speaker = hostSeat,
                reactions = speakerReactions[hostSeat.name] ?: emptyList(),
                theme = currentTheme,
                isDarkMode = isRoomDarkMode,
                modifier = Modifier.weight(1f),
                onReactionComplete = { rid ->
                    speakerReactions[hostSeat.name] = (speakerReactions[hostSeat.name] ?: emptyList()).filter { it.id != rid }
                },
                onClick = onHostClick
            )

            // Seat 2: Speaker 1 or Empty / Request
            val sp1 = speakerSeats.getOrNull(0)
            if (sp1 != null) {
                VoiceSpeakerItem(
                    speaker = sp1,
                    reactions = speakerReactions[sp1.name] ?: emptyList(),
                    theme = currentTheme,
                    isDarkMode = isRoomDarkMode,
                    modifier = Modifier.weight(1f),
                    onReactionComplete = { rid ->
                        speakerReactions[sp1.name] = (speakerReactions[sp1.name] ?: emptyList()).filter { it.id != rid }
                    },
                    onClick = { onSpeakerClick(0, sp1) }
                )
            } else {
                EmptySpeakerSeatItem(
                    theme = currentTheme,
                    isDarkMode = isRoomDarkMode,
                    isSpeakerRequestPending = isSpeakerRequestPending,
                    isCurrentUserSpeakerOrHost = isCurrentUserSpeakerOrHost,
                    isCurrentUserHostOrModerator = isCurrentUserHostOrModerator,
                    modifier = Modifier.weight(1f),
                    onHostInviteSeatClick = onHostInviteSeatClick,
                    onRequestSlot = handleSlotRequest
                )
            }

            // Seat 3: Speaker 2 or Empty / Request
            val sp2 = speakerSeats.getOrNull(1)
            if (sp2 != null) {
                VoiceSpeakerItem(
                    speaker = sp2,
                    reactions = speakerReactions[sp2.name] ?: emptyList(),
                    theme = currentTheme,
                    isDarkMode = isRoomDarkMode,
                    modifier = Modifier.weight(1f),
                    onReactionComplete = { rid ->
                        speakerReactions[sp2.name] = (speakerReactions[sp2.name] ?: emptyList()).filter { it.id != rid }
                    },
                    onClick = { onSpeakerClick(1, sp2) }
                )
            } else {
                EmptySpeakerSeatItem(
                    theme = currentTheme,
                    isDarkMode = isRoomDarkMode,
                    isSpeakerRequestPending = isSpeakerRequestPending,
                    isCurrentUserSpeakerOrHost = isCurrentUserSpeakerOrHost,
                    isCurrentUserHostOrModerator = isCurrentUserHostOrModerator,
                    modifier = Modifier.weight(1f),
                    onHostInviteSeatClick = onHostInviteSeatClick,
                    onRequestSlot = handleSlotRequest
                )
            }
        }

        if (!compactForKeyboard) {
            // Second Row - Seat 4 (Speaker 3), Seat 5 (Speaker 4)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                val sp3 = speakerSeats.getOrNull(2)
                if (sp3 != null) {
                    VoiceSpeakerItem(
                        speaker = sp3,
                        reactions = speakerReactions[sp3.name] ?: emptyList(),
                        theme = currentTheme,
                        isDarkMode = isRoomDarkMode,
                        modifier = Modifier.weight(1f),
                        onReactionComplete = { rid ->
                            speakerReactions[sp3.name] = (speakerReactions[sp3.name] ?: emptyList()).filter { it.id != rid }
                        },
                        onClick = { onSpeakerClick(2, sp3) }
                    )
                } else {
                    EmptySpeakerSeatItem(
                        theme = currentTheme,
                        isDarkMode = isRoomDarkMode,
                        isSpeakerRequestPending = isSpeakerRequestPending,
                        isCurrentUserSpeakerOrHost = isCurrentUserSpeakerOrHost,
                        isCurrentUserHostOrModerator = isCurrentUserHostOrModerator,
                        modifier = Modifier.weight(1f),
                        onHostInviteSeatClick = onHostInviteSeatClick,
                        onRequestSlot = handleSlotRequest
                    )
                }

                val sp4 = speakerSeats.getOrNull(3)
                if (sp4 != null) {
                    VoiceSpeakerItem(
                        speaker = sp4,
                        reactions = speakerReactions[sp4.name] ?: emptyList(),
                        theme = currentTheme,
                        isDarkMode = isRoomDarkMode,
                        modifier = Modifier.weight(1f),
                        onReactionComplete = { rid ->
                            speakerReactions[sp4.name] = (speakerReactions[sp4.name] ?: emptyList()).filter { it.id != rid }
                        },
                        onClick = { onSpeakerClick(3, sp4) }
                    )
                } else {
                    EmptySpeakerSeatItem(
                        theme = currentTheme,
                        isDarkMode = isRoomDarkMode,
                        isSpeakerRequestPending = isSpeakerRequestPending,
                        isCurrentUserSpeakerOrHost = isCurrentUserSpeakerOrHost,
                        isCurrentUserHostOrModerator = isCurrentUserHostOrModerator,
                        modifier = Modifier.weight(1f),
                        onHostInviteSeatClick = onHostInviteSeatClick,
                        onRequestSlot = handleSlotRequest
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptySpeakerSeatItem(
    theme: RoomTheme,
    isDarkMode: Boolean = theme.isDark,
    isSpeakerRequestPending: Boolean,
    isCurrentUserSpeakerOrHost: Boolean,
    isCurrentUserHostOrModerator: Boolean = false,
    modifier: Modifier = Modifier,
    onHostInviteSeatClick: () -> Unit = {},
    onRequestSlot: () -> Unit = {}
) {
    val context = LocalContext.current
    val accentColor = theme.accentColor
    val secondaryText = theme.secondaryTextColor

    val podFillBrush = remember(isDarkMode, isSpeakerRequestPending, isCurrentUserSpeakerOrHost, accentColor) {
        val coreColor = when {
            isSpeakerRequestPending -> ChillGoldIcon.copy(alpha = if (isDarkMode) 0.16f else 0.18f)
            isCurrentUserSpeakerOrHost -> if (isDarkMode) Color.White.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.45f)
            else -> accentColor.copy(alpha = if (isDarkMode) 0.14f else 0.12f)
        }
        val edgeColor = if (isDarkMode) Color(0xFF0F172A).copy(alpha = 0.48f) else Color.White.copy(alpha = 0.65f)
        Brush.radialGradient(colors = listOf(coreColor, edgeColor))
    }

    val ringColor = when {
        isSpeakerRequestPending -> ChillGoldIcon.copy(alpha = 0.85f)
        isCurrentUserSpeakerOrHost -> secondaryText.copy(alpha = 0.24f)
        else -> accentColor.copy(alpha = 0.55f)
    }

    val pillBg = if (isDarkMode) Color(0xFF0F172A).copy(alpha = 0.58f) else Color.White.copy(alpha = 0.72f)
    val pillBorder = when {
        isSpeakerRequestPending -> ChillGoldIcon.copy(alpha = 0.4f)
        isDarkMode -> Color.White.copy(alpha = 0.12f)
        else -> Color.White.copy(alpha = 0.9f)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.widthIn(min = 84.dp)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(podFillBrush)
                .drawBehind {
                    drawCircle(
                        color = ringColor,
                        style = Stroke(
                            width = 1.4.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(11f, 9f), 0f)
                        )
                    )
                }
                .clickable {
                    when {
                        isCurrentUserHostOrModerator -> {
                            onHostInviteSeatClick()
                        }
                        isCurrentUserSpeakerOrHost -> {
                            Toast.makeText(context, "You are already a speaker in this room.", Toast.LENGTH_SHORT).show()
                        }
                        isSpeakerRequestPending -> {
                            Toast.makeText(context, "Your request to speak is pending host approval", Toast.LENGTH_SHORT).show()
                        }
                        else -> {
                            onRequestSlot()
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isSpeakerRequestPending -> ChillGoldIcon.copy(alpha = 0.18f)
                            isCurrentUserSpeakerOrHost -> secondaryText.copy(alpha = 0.10f)
                            else -> accentColor.copy(alpha = 0.16f)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isSpeakerRequestPending -> {
                        CustomPendingHourglassIcon(
                            tint = ChillGoldIcon,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    isCurrentUserSpeakerOrHost -> {
                        SoftPersonIcon(
                            size = 18.dp,
                            color = secondaryText.copy(alpha = 0.45f)
                        )
                    }
                    else -> {
                        SoftPlusIcon(
                            size = 19.dp,
                            color = accentColor
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(pillBg)
                .border(0.8.dp, pillBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when {
                    isCurrentUserHostOrModerator -> "Invite"
                    isCurrentUserSpeakerOrHost -> "Available"
                    isSpeakerRequestPending -> "Requested"
                    else -> "Join Mic"
                },
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    isSpeakerRequestPending -> ChillGoldIcon
                    isCurrentUserSpeakerOrHost -> secondaryText.copy(alpha = 0.72f)
                    else -> accentColor
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun VoiceSpeakerItem(
    speaker: ChillRoomSpeaker,
    reactions: List<FloatingEmojiId> = emptyList(),
    theme: RoomTheme? = null,
    isDarkMode: Boolean = false,
    modifier: Modifier = Modifier,
    onReactionComplete: (Long) -> Unit = {},
    onClick: () -> Unit = {}
) {
    val size = if (speaker.isCenter) 74.dp else 66.dp
    val effectiveDark = theme?.isDark ?: isDarkMode
    val primaryTextColor = theme?.primaryTextColor ?: (if (effectiveDark) Color.White else Color(0xFF0F172A))
    val micIconTint = theme?.accentColor ?: ChillPurpleAccent

    val infiniteTransition = rememberInfiniteTransition(label = "speakerWave")
    val speakPulse by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.13f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "speakPulse"
    )
    val haloAlpha by infiniteTransition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "haloAlpha"
    )

    val plateBg = if (effectiveDark) {
        Color(0xFF0F172A).copy(alpha = 0.62f)
    } else {
        Color.White.copy(alpha = 0.84f)
    }
    val plateBorder = when {
        speaker.isSpeaking -> micIconTint.copy(alpha = 0.55f)
        speaker.isHost -> ChillGoldIcon.copy(alpha = 0.48f)
        effectiveDark -> Color.White.copy(alpha = 0.14f)
        else -> Color.White.copy(alpha = 0.95f)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .widthIn(min = if (speaker.isCenter) 94.dp else 84.dp)
            .clip(RoundedCornerShape(18.dp))
            .onGloballyPositioned { coords ->
                if (speaker.userId.isNotBlank()) {
                    SeatPositionRegistry.updatePosition(speaker.userId, coords)
                }
                if (speaker.name.isNotBlank()) {
                    SeatPositionRegistry.updatePosition(speaker.name, coords)
                }
            }
            .clickable { onClick() }
            .padding(vertical = 4.dp, horizontal = 2.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (speaker.isSpeaking && !speaker.isMuted && !speaker.isHostAway) {
                Box(
                    modifier = Modifier
                        .size(size + 14.dp)
                        .scale(speakPulse)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    micIconTint.copy(alpha = haloAlpha),
                                    Color.Transparent
                                )
                            )
                        )
                )
            } else if (speaker.isHost) {
                Box(
                    modifier = Modifier
                        .size(size + 10.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    ChillGoldIcon.copy(alpha = 0.24f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            com.example.ui.components.PresenceAvatar(
                avatarUrl = speaker.imageUrl,
                size = size,
                isSpeaking = speaker.isSpeaking,
                isOnline = !speaker.isHostAway,
                countryCode = speaker.flagCode.ifBlank { null },
                userId = speaker.userId,
                enableFrameAnimation = true
            )

            // Host Crown Badge
            if (speaker.isHost) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = (-3).dp, y = (-3).dp)
                        .shadow(3.dp, RoundedCornerShape(10.dp))
                        .background(
                            Brush.linearGradient(listOf(Color(0xFFFFE066), Color(0xFFFFB300))),
                            RoundedCornerShape(10.dp)
                        )
                        .border(0.8.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 6.dp, vertical = 2.5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        SoftCrownIcon(size = 10.dp, color = Color(0xFF1E1B18))
                        Text(
                            text = "HOST",
                            color = Color(0xFF1E1B18),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.4.sp
                        )
                    }
                }
            }

            // Host Away badge
            if (speaker.isHost && speaker.isHostAway) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                        .shadow(2.dp, RoundedCornerShape(10.dp))
                        .background(Color(0xFFF59E0B), RoundedCornerShape(10.dp))
                        .border(0.8.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "AWAY",
                        color = Color(0xFF1E1B18),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Speaker floating reactions overlay starting from avatar center
            reactions.forEach { reaction ->
                key(reaction.id) {
                    FloatingSpeakerEmoji(url = reaction.url, onComplete = { onReactionComplete(reaction.id) })
                }
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        // Compact Frosted Name + Mic Plate
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .widthIn(max = 104.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(plateBg)
                .border(0.8.dp, plateBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp, vertical = 3.5.dp)
        ) {
            if (speaker.isSpeaking && !speaker.isMuted && !speaker.isHostAway) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(LiveGreen)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Box(modifier = Modifier.weight(1f, fill = false)) {
                com.example.store.DecoratedUserName(
                    userId = speaker.userId,
                    name = speaker.name,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    defaultColor = primaryTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            CustomMicIcon(
                tint = if (speaker.isMuted || speaker.isHostAway) Color(0xFF94A3B8) else micIconTint,
                isMuted = speaker.isMuted || speaker.isHostAway,
                modifier = Modifier.size(11.dp)
            )
        }

        if (speaker.isHost && speaker.isHostAway) {
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "Host Away",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFF59E0B)
            )
        }
    }
}

@Composable
fun FloatingSpeakerEmoji(url: String, onComplete: () -> Unit) {
    var isStarted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isStarted = true
        kotlinx.coroutines.delay(1800)
        onComplete()
    }

    val offsetY by animateFloatAsState(
        targetValue = if (isStarted) -180f else 0f,
        animationSpec = tween(durationMillis = 1800, easing = LinearOutSlowInEasing),
        label = "offsetY"
    )
    val alpha by animateFloatAsState(
        targetValue = if (isStarted) 0f else 1f,
        animationSpec = tween(durationMillis = 1800, easing = LinearEasing),
        label = "alpha"
    )
    val scale by animateFloatAsState(
        targetValue = if (isStarted) 1.5f else 0.5f,
        animationSpec = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
        label = "scale"
    )

    val wobbleX = remember { (-25..25).random().dp }

    AsyncImage(
        model = url,
        contentDescription = null,
        modifier = Modifier
            .offset(x = wobbleX, y = offsetY.dp)
            .size(40.dp)
            .scale(scale)
            .alpha(alpha)
    )
}
