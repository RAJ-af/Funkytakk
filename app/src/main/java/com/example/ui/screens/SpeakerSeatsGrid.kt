package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.SpeakerRequestInsert
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.ui.screens.voiceroom.SeatPositionRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface YeetalkStageSlot {
    data class Occupied(val seatNumber: Int, val speaker: ChillRoomSpeaker) : YeetalkStageSlot
    data class EmptyNumbered(val seatNumber: Int) : YeetalkStageSlot
    data object ApplyMic : YeetalkStageSlot
}

object YeetalkStageSizing {
    /**
     * Computes stable speaker avatar size in dp.
     * Opening chat / IME MUST NOT shrink speaker PFPs; only active video screen-share compacts seats.
     */
    fun computeAvatarSizeDp(
        speakerCount: Int,
        isWatchingScreenShare: Boolean,
        @Suppress("UNUSED_PARAMETER") isImeVisible: Boolean = false
    ): Int = when {
        isWatchingScreenShare -> 54
        speakerCount <= 1 -> 104
        speakerCount <= 4 -> 76
        else -> 64
    }
}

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
    compactForKeyboard: Boolean = false,
    isEightSeatLayout: Boolean = false
) {
    val context = LocalContext.current

    val allSpeakers = remember(hostSeat, speakerSeats) {
        val uniqueOthers = speakerSeats.filter { sp ->
            sp.userId.isBlank() || sp.userId != hostSeat.userId
        }
        listOf(hostSeat) + uniqueOthers
    }

    val speakerIdsKey = remember(allSpeakers) {
        allSpeakers.map { it.userId }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }
    val fetchedCosmeticUids = remember { mutableSetOf<String>() }

    LaunchedEffect(speakerIdsKey) {
        if (speakerIdsKey.isNotEmpty()) {
            com.example.repository.LevelRepository.prefetchLevels(context, speakerIdsKey)
        }
        val missing = speakerIdsKey.filter { it !in fetchedCosmeticUids }
        if (missing.isNotEmpty()) {
            fetchedCosmeticUids.addAll(missing)
            com.example.store.CosmeticsManager.batchFetchUserCosmetics(context, missing)
        }
    }

    val handleSlotRequest: () -> Unit = {
        if (onRequestSpeakerSeat != {}) {
            onRequestSpeakerSeat()
        } else {
            scope.launch(Dispatchers.IO) {
                var success = false
                var toastMsg = "Could not submit speaker request."
                try {
                    SupabaseSessionManager.ensureActiveSession(context)
                    val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                    val uid = SupabaseSessionManager.getUserId(context) ?: currentUserId
                    if (token.isNullOrBlank() ||
                        !SupabaseSessionManager.isValidUuid(uid) ||
                        !SupabaseSessionManager.isValidUuid(activeRoomId)
                    ) {
                        toastMsg = "Please sign in to request a speaker seat."
                    } else {
                        var rpcHandledError = false
                        try {
                            val rpcRes = SupabaseClient.api.requestSpeakerSeat(
                                auth = token,
                                body = mapOf("p_room_id" to activeRoomId)
                            )
                            if (rpcRes.isSuccessful || rpcRes.code() == 409) {
                                success = true
                            } else if (rpcRes.code() != 404 && rpcRes.code() < 500) {
                                rpcHandledError = true
                                val errStr = rpcRes.errorBody()?.string().orEmpty()
                                toastMsg = com.example.util.ErrorMapper.mapHttp(rpcRes.code(), errStr)
                            }
                        } catch (_: Exception) {}

                        if (!success && !rpcHandledError) {
                            val res = SupabaseClient.api.createSpeakerRequest(
                                auth = token,
                                body = SpeakerRequestInsert(
                                    room_id = activeRoomId,
                                    user_id = uid,
                                    status = "pending"
                                )
                            )
                            if (res.isSuccessful || res.code() == 409) {
                                success = true
                            }
                        }
                        if (success) {
                            toastMsg = "Requested to join as speaker!"
                        }
                    }
                } catch (_: Exception) {
                    toastMsg = "Error sending request to speak"
                }
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val stageSlots = remember(allSpeakers, isEightSeatLayout) {
        val occupied = allSpeakers.mapIndexed { idx, speaker ->
            YeetalkStageSlot.Occupied(seatNumber = idx + 1, speaker = speaker)
        }
        if (isEightSeatLayout && occupied.size < 8) {
            val emptySeats = (occupied.size + 1..8).map { seatNum ->
                YeetalkStageSlot.EmptyNumbered(seatNumber = seatNum)
            }
            occupied + emptySeats
        } else {
            occupied
        }
    }

    val isSoloStage = !isEightSeatLayout && allSpeakers.size == 1 && stageSlots.size == 1
    val avatarSize = YeetalkStageSizing.computeAvatarSizeDp(
        speakerCount = if (isEightSeatLayout) maxOf(allSpeakers.size, 8) else allSpeakers.size,
        isWatchingScreenShare = compactForKeyboard,
        isImeVisible = false
    ).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                vertical = if (compactForKeyboard) 4.dp else if (isSoloStage) 18.dp else 10.dp,
                horizontal = 12.dp
            )
            .testTag("room_speaker_stage"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compactForKeyboard) 8.dp else 14.dp)
    ) {
        if (isSoloStage) {
            val solo = allSpeakers.first()
            VoiceSpeakerItem(
                speaker = solo,
                seatNumber = 1,
                avatarSize = avatarSize,
                reactions = speakerReactions[solo.name] ?: emptyList(),
                theme = currentTheme,
                isDarkMode = isRoomDarkMode,
                isSoloSpotlight = true,
                onReactionComplete = { rid ->
                    speakerReactions[solo.name] = (speakerReactions[solo.name] ?: emptyList()).filter { it.id != rid }
                },
                onClick = onHostClick
            )
        } else {
            val rows = remember(stageSlots, compactForKeyboard) {
                val chunked = stageSlots.chunked(4)
                if (compactForKeyboard) listOfNotNull(chunked.firstOrNull()) else chunked
            }
            rows.forEach { rowSlots ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.Top
                ) {
                    rowSlots.forEach { slot ->
                        when (slot) {
                            is YeetalkStageSlot.Occupied -> {
                                val sp = slot.speaker
                                VoiceSpeakerItem(
                                    speaker = sp,
                                    seatNumber = slot.seatNumber,
                                    avatarSize = avatarSize,
                                    reactions = speakerReactions[sp.name] ?: emptyList(),
                                    theme = currentTheme,
                                    isDarkMode = isRoomDarkMode,
                                    modifier = Modifier.widthIn(min = 74.dp, max = 88.dp),
                                    onReactionComplete = { rid ->
                                        speakerReactions[sp.name] = (speakerReactions[sp.name] ?: emptyList()).filter { it.id != rid }
                                    },
                                    onClick = {
                                        if (sp.isHost) onHostClick()
                                        else onSpeakerClick((slot.seatNumber - 2).coerceAtLeast(0), sp)
                                    }
                                )
                            }
                            is YeetalkStageSlot.EmptyNumbered -> {
                                YeetalkEmptyNumberedSeatItem(
                                    seatNumber = slot.seatNumber,
                                    avatarSize = avatarSize,
                                    theme = currentTheme,
                                    isDarkMode = isRoomDarkMode,
                                    isHostOrModerator = isCurrentUserHostOrModerator,
                                    isSpeakerRequestPending = isSpeakerRequestPending,
                                    modifier = Modifier.widthIn(min = 74.dp, max = 88.dp),
                                    onClick = {
                                        when {
                                            isCurrentUserHostOrModerator -> onHostInviteSeatClick()
                                            isCurrentUserSpeakerOrHost -> Toast.makeText(
                                                context,
                                                "You are already on a speaker seat",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            isSpeakerRequestPending -> Toast.makeText(
                                                context,
                                                "Your request to speak is pending host approval",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            else -> handleSlotRequest()
                                        }
                                    }
                                )
                            }
                            YeetalkStageSlot.ApplyMic -> {
                                YeetalkApplySeatItem(
                                    avatarSize = avatarSize,
                                    theme = currentTheme,
                                    isDarkMode = isRoomDarkMode,
                                    isSpeakerRequestPending = isSpeakerRequestPending,
                                    modifier = Modifier.widthIn(min = 74.dp, max = 88.dp),
                                    onClick = {
                                        if (isSpeakerRequestPending) {
                                            Toast.makeText(
                                                context,
                                                "Your request to speak is pending host approval",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            handleSlotRequest()
                                        }
                                    }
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
private fun YeetalkEmptyNumberedSeatItem(
    seatNumber: Int,
    avatarSize: Dp,
    theme: RoomTheme,
    isDarkMode: Boolean,
    isHostOrModerator: Boolean,
    isSpeakerRequestPending: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val circleBg = when {
        isSpeakerRequestPending && !isHostOrModerator -> Color(0xFFF59E0B).copy(alpha = if (isDarkMode) 0.22f else 0.16f)
        isDarkMode -> Color(0x4D090E1A)
        else -> Color.White.copy(alpha = 0.62f)
    }
    val circleBorder = when {
        isSpeakerRequestPending && !isHostOrModerator -> Color(0xFFFBBF24).copy(alpha = 0.68f)
        isDarkMode -> Color.White.copy(alpha = 0.18f)
        else -> Color(0xFFCBD5E1)
    }
    val iconTint = when {
        isSpeakerRequestPending && !isHostOrModerator -> Color(0xFFFBBF24)
        isDarkMode -> Color.White.copy(alpha = 0.85f)
        else -> theme.primaryTextColor.copy(alpha = 0.78f)
    }
    val textColor = if (isDarkMode) Color.White.copy(alpha = 0.90f) else theme.primaryTextColor

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .testTag("room_empty_seat_$seatNumber")
    ) {
        Box(
            modifier = Modifier
                .size(avatarSize)
                .clip(CircleShape)
                .background(circleBg)
                .border(0.9.dp, circleBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (isSpeakerRequestPending && !isHostOrModerator) {
                CustomPendingHourglassIcon(
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                CustomMicIcon(
                    tint = iconTint,
                    isMuted = false,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "$seatNumber",
            style = TextStyle(
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                shadow = if (isDarkMode) Shadow(Color(0xB3000000), Offset(0f, 1.5f), 3f) else null
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun YeetalkApplySeatItem(
    avatarSize: Dp,
    theme: RoomTheme,
    isDarkMode: Boolean,
    isSpeakerRequestPending: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val circleBg = when {
        isSpeakerRequestPending -> Color(0xFFF59E0B).copy(alpha = if (isDarkMode) 0.24f else 0.16f)
        isDarkMode -> Color(0x990A101E)
        else -> Color.White.copy(alpha = 0.72f)
    }
    val circleBorder = when {
        isSpeakerRequestPending -> Color(0xFFFBBF24).copy(alpha = 0.70f)
        isDarkMode -> Color.White.copy(alpha = 0.20f)
        else -> Color(0xFFCBD5E1)
    }
    val iconTint = when {
        isSpeakerRequestPending -> Color(0xFFFBBF24)
        isDarkMode -> Color.White.copy(alpha = 0.90f)
        else -> theme.primaryTextColor.copy(alpha = 0.80f)
    }
    val labelText = stringResource(
        if (isSpeakerRequestPending) R.string.room_requested_seat else R.string.room_apply_seat
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .testTag("room_apply_seat_button")
    ) {
        Box(
            modifier = Modifier
                .size(avatarSize)
                .clip(CircleShape)
                .background(circleBg)
                .border(1.dp, circleBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (isSpeakerRequestPending) {
                CustomPendingHourglassIcon(
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                CustomMicIcon(
                    tint = iconTint,
                    isMuted = false,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isDarkMode) Color(0x9E090E18) else Color.White.copy(alpha = 0.86f),
            border = BorderStroke(0.6.dp, circleBorder)
        ) {
            Text(
                text = labelText,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isSpeakerRequestPending) Color(0xFFFBBF24) else theme.secondaryTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

/**
 * Centered Yeetalk-style frosted circular Apply-to-Speak control rendered in the open middle stage
 * when the current user is a Listener.
 */
@Composable
fun YeetalkListenerApplyCenterButton(
    theme: RoomTheme,
    isDarkMode: Boolean,
    isSpeakerRequestPending: Boolean,
    isSubmitting: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val circleBg = when {
        isSpeakerRequestPending -> Color(0xFFF59E0B).copy(alpha = if (isDarkMode) 0.24f else 0.18f)
        isDarkMode -> Color(0x47090E1A)
        else -> Color.White.copy(alpha = 0.56f)
    }
    val circleBorder = when {
        isSpeakerRequestPending -> Color(0xFFFBBF24).copy(alpha = 0.72f)
        isDarkMode -> Color.White.copy(alpha = 0.22f)
        else -> Color(0xFFCBD5E1)
    }
    val iconTint = when {
        isSpeakerRequestPending -> Color(0xFFFBBF24)
        isDarkMode -> Color.White.copy(alpha = 0.94f)
        else -> theme.primaryTextColor.copy(alpha = 0.85f)
    }
    val labelText = stringResource(
        if (isSpeakerRequestPending) R.string.room_requested_seat else R.string.room_apply_seat
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = !isSubmitting) { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("room_apply_seat_button")
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(circleBg)
                .border(1.dp, circleBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (isSpeakerRequestPending) {
                CustomPendingHourglassIcon(
                    tint = iconTint,
                    modifier = Modifier.size(24.dp)
                )
            } else {
                CustomMicIcon(
                    tint = iconTint,
                    isMuted = false,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isDarkMode) Color(0x47090E1A) else Color.White.copy(alpha = 0.64f),
            border = BorderStroke(0.65.dp, circleBorder)
        ) {
            Text(
                text = labelText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isSpeakerRequestPending) Color(0xFFFBBF24) else theme.primaryTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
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
    seatNumber: Int = 1,
    avatarSize: Dp = if (speaker.isCenter) 76.dp else 62.dp,
    isSoloSpotlight: Boolean = false,
    modifier: Modifier = Modifier,
    onReactionComplete: (Long) -> Unit = {},
    onClick: () -> Unit = {}
) {
    val effectiveDark = theme?.isDark ?: isDarkMode
    val primaryTextColor = theme?.primaryTextColor ?: (if (effectiveDark) Color.White else Color(0xFF0F172A))
    val micIconTint = theme?.accentColor ?: ChillPurpleAccent

    val infiniteTransition = rememberInfiniteTransition(label = "speakerWave")
    val speakPulse by infiniteTransition.animateFloat(
        initialValue = 0.98f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 860, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "speakPulse"
    )
    val haloAlpha by infiniteTransition.animateFloat(
        initialValue = 0.48f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 860, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "haloAlpha"
    )

    val isSpeakingLive = speaker.isSpeaking && !speaker.isMuted && !speaker.isHostAway
    val pillBg = if (effectiveDark) Color(0xB3090E1A) else Color.White.copy(alpha = 0.90f)
    val pillBorder = when {
        isSpeakingLive -> Color(0xFF34D399).copy(alpha = 0.72f)
        effectiveDark -> Color.White.copy(alpha = 0.14f)
        else -> Color(0xFFE2E8F0)
    }

    val seatBadgeBg = when {
        isSpeakingLive -> Color(0xFFBBEF1F)
        speaker.isHost -> ChillGoldIcon
        effectiveDark -> Color.White.copy(alpha = 0.18f)
        else -> Color(0xFF0F172A).copy(alpha = 0.10f)
    }
    val seatBadgeText = when {
        isSpeakingLive || speaker.isHost -> Color(0xFF1E1B18)
        effectiveDark -> Color.White
        else -> Color(0xFF0F172A)
    }
    val speakerLevel = remember(speaker.userId) {
        if (speaker.userId.isNotBlank()) com.example.repository.LevelRepository.getCachedLevel(speaker.userId)?.level else null
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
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
            .testTag("room_speaker_seat_${seatNumber}")
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isSoloSpotlight) {
                Box(
                    modifier = Modifier
                        .size(avatarSize + 36.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    micIconTint.copy(alpha = if (effectiveDark) 0.18f else 0.12f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            val seatRingColor = theme?.secondaryGlowColor ?: micIconTint
            if (isSpeakingLive) {
                Box(
                    modifier = Modifier
                        .size(avatarSize + 14.dp)
                        .scale(speakPulse)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    seatRingColor.copy(alpha = haloAlpha),
                                    micIconTint.copy(alpha = haloAlpha * 0.45f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            } else if (theme != null && !theme.isStarryNight) {
                Box(
                    modifier = Modifier
                        .size(avatarSize + 4.dp)
                        .clip(CircleShape)
                        .border(1.4.dp, seatRingColor.copy(alpha = 0.52f), CircleShape)
                )
            }

            com.example.ui.components.PresenceAvatar(
                avatarUrl = speaker.imageUrl,
                size = avatarSize,
                isSpeaking = isSpeakingLive,
                isOnline = !speaker.isHostAway,
                countryCode = speaker.flagCode.ifBlank { null },
                userId = speaker.userId,
                showFlagBadge = true,
                enableFrameAnimation = true
            )

            if (speaker.isHost && speaker.isHostAway) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFF59E0B))
                        .border(0.8.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "AWAY",
                        color = Color(0xFF1E1B18),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            reactions.forEach { reaction ->
                key(reaction.id) {
                    FloatingSpeakerEmoji(url = reaction.url, onComplete = { onReactionComplete(reaction.id) })
                }
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        // Yeetalk-exact transparent nameplate directly on backdrop:
        // Seat 1 (host) -> solid gold circle "1"
        // Seats 2..8 -> crisp white/tinted number on transparent background (NO opaque pill)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .widthIn(max = if (isSoloSpotlight) 180.dp else 118.dp)
                .padding(horizontal = 3.dp, vertical = 1.dp)
        ) {
            val isGoldFirstSeat = seatNumber == 1 || speaker.isHost
            if (isGoldFirstSeat) {
                Box(
                    modifier = Modifier
                        .size(17.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSpeakingLive) Color(0xFFBBEF1F) else Color(0xFFF5C518)
                        )
                        .testTag("seat_badge_number_1"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "1",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF1E1B18),
                        lineHeight = 11.sp
                    )
                }
            } else {
                Text(
                    text = "$seatNumber",
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isSpeakingLive) Color(0xFFBBEF1F) else primaryTextColor.copy(alpha = 0.92f),
                        shadow = if (effectiveDark) Shadow(Color(0xB3000000), Offset(0f, 1.5f), 3f) else null
                    ),
                    modifier = Modifier.testTag("seat_badge_number_$seatNumber")
                )
            }
            Spacer(modifier = Modifier.width(5.dp))
            Box(modifier = Modifier.weight(1f, fill = false)) {
                com.example.store.DecoratedUserName(
                    userId = speaker.userId,
                    name = speaker.name,
                    fontSize = if (isSoloSpotlight) 13.5.sp else 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    defaultColor = if (effectiveDark) Color.White else primaryTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (speaker.isMuted || speaker.isHostAway) {
                Spacer(modifier = Modifier.width(4.dp))
                CustomMicIcon(
                    tint = if (effectiveDark) Color.White.copy(alpha = 0.85f) else Color(0xFFF87171),
                    isMuted = true,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

@Composable
fun FloatingSpeakerEmoji(url: String, onComplete: () -> Unit) {
    var phase by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        phase = 1
        kotlinx.coroutines.delay(950)
        phase = 2
        kotlinx.coroutines.delay(850)
        onComplete()
    }

    val offsetY by animateFloatAsState(
        targetValue = when (phase) {
            0 -> 6f
            1 -> -4f
            else -> -86f
        },
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "offsetY"
    )
    val alpha by animateFloatAsState(
        targetValue = if (phase == 2) 0f else 1f,
        animationSpec = tween(durationMillis = if (phase == 2) 780 else 180, easing = LinearEasing),
        label = "alpha"
    )
    val scale by animateFloatAsState(
        targetValue = when (phase) {
            0 -> 0.55f
            1 -> 1.12f
            else -> 1.25f
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "scale"
    )

    AsyncImage(
        model = url,
        contentDescription = null,
        modifier = Modifier
            .offset(y = offsetY.dp)
            .size(54.dp)
            .scale(scale)
            .alpha(alpha)
    )
}
