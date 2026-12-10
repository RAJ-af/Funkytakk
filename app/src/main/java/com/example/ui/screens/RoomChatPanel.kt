package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.CloudAiManager
import com.example.R
import com.example.SpeakerRequestInsert
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.ui.components.SoftBellIcon
import com.example.ui.components.SoftGiftBoxIcon
import com.example.ui.components.SoftPlusIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val globalFluentEmojis = listOf(
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Smiling%20face%20with%20hearts/3D/smiling_face_with_hearts_3d.png" to "🥰",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Smiling%20face%20with%20sunglasses/3D/smiling_face_with_sunglasses_3d.png" to "😎",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Fire/3D/fire_3d.png" to "🔥",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Partying%20face/3D/partying_face_3d.png" to "🥳",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Red%20heart/3D/red_heart_3d.png" to "❤️",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Face%20with%20tears%20of%20joy/3D/face_with_tears_of_joy_3d.png" to "😂",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Sparkles/3D/sparkles_3d.png" to "✨",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Party%20popper/3D/party_popper_3d.png" to "🎉",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Star-struck/3D/star-struck_3d.png" to "🤩",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Ghost/3D/ghost_3d.png" to "👻"
)

private data class RoomMsgTranslationState(
    val isLoading: Boolean = false,
    val translatedText: String? = null,
    val showTranslated: Boolean = false
)

@Composable
fun RoomChatPanel(
    chatListState: LazyListState,
    renderedMessages: List<ChillRoomMessage>,
    messages: List<ChillRoomMessage>,
    renderedMessageCount: Int,
    onRenderedCountChange: (Int) -> Unit,
    currentTheme: RoomTheme,
    currentUserId: String,
    currentUserName: String,
    isSpeakerRequestSubmitting: Boolean,
    onSpeakerRequestSubmittingChange: (Boolean) -> Unit,
    isSpeakerRequestPending: Boolean,
    onSpeakerRequestPendingChange: (Boolean) -> Unit,
    activeRoomId: String,
    scope: CoroutineScope,
    modifier: Modifier = Modifier,
    isOverLiveVideo: Boolean = false,
    isCurrentUserSpeakerOrHost: Boolean = false,
    isCurrentUserHost: Boolean = false,
    speakerUserIds: Set<String> = emptySet(),
    onInviteUserToMic: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val blockedUserIds by com.example.repository.BlockRepository.blockedUserIds.collectAsState()
    val visibleMessages = remember(renderedMessages, blockedUserIds) {
        renderedMessages.filterNot { msg ->
            !msg.userId.isNullOrBlank() &&
                !msg.userId.equals("System", ignoreCase = true) &&
                msg.messageType?.equals("system", ignoreCase = true) != true &&
                blockedUserIds.contains(msg.userId)
        }
    }

    val translationStates = remember(activeRoomId) {
        mutableStateMapOf<String, RoomMsgTranslationState>()
    }

    val inlineContentMap = remember {
        globalFluentEmojis.associate { (url, unicode) ->
            unicode to androidx.compose.foundation.text.InlineTextContent(
                androidx.compose.ui.text.Placeholder(
                    width = 20.sp,
                    height = 20.sp,
                    placeholderVerticalAlign = androidx.compose.ui.text.PlaceholderVerticalAlign.Center
                )
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = unicode,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    LaunchedEffect(visibleMessages.size) {
        if (visibleMessages.isNotEmpty()) {
            try {
                chatListState.animateScrollToItem(0)
            } catch (_: Exception) {}
        }
    }

    val bubbleBg = when {
        isOverLiveVideo -> Color(0xFF090D16).copy(alpha = 0.60f)
        currentTheme.isNeonLuxe && currentTheme.isDark -> Color(0xFF0A0F1D).copy(alpha = 0.44f)
        currentTheme.isDark -> Color(0xFF090D16).copy(alpha = 0.36f)
        else -> Color.White.copy(alpha = 0.80f)
    }
    val bubbleBorder = when {
        isOverLiveVideo -> Color.White.copy(alpha = 0.16f)
        currentTheme.isNeonLuxe && currentTheme.isDark -> Color.White.copy(alpha = 0.12f)
        currentTheme.isDark -> Color.White.copy(alpha = 0.11f)
        else -> Color.White.copy(alpha = 0.92f)
    }
    val primaryText = if (isOverLiveVideo || currentTheme.isDark) Color.White else currentTheme.primaryTextColor
    val secondaryText = if (isOverLiveVideo || currentTheme.isDark) Color.White.copy(alpha = 0.72f) else currentTheme.secondaryTextColor

    val requestMicAction: () -> Unit = {
        if (isSpeakerRequestPending) {
            Toast.makeText(context, "Your request to speak is pending host approval", Toast.LENGTH_SHORT).show()
        } else {
            onSpeakerRequestSubmittingChange(true)
            scope.launch(Dispatchers.IO) {
                try {
                    SupabaseSessionManager.ensureActiveSession(context)
                    val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                    val uid = SupabaseSessionManager.getUserId(context) ?: currentUserId
                    if (token.isNullOrBlank() ||
                        !SupabaseSessionManager.isValidUuid(uid) ||
                        !SupabaseSessionManager.isValidUuid(activeRoomId)
                    ) {
                        withContext(Dispatchers.Main) {
                            onSpeakerRequestSubmittingChange(false)
                            Toast.makeText(context, "Please sign in to request a speaker seat.", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        var isOk = false
                        var rpcHandledError = false
                        var errorMsg: String? = null
                        try {
                            val rpcRes = SupabaseClient.api.requestSpeakerSeat(
                                auth = token,
                                body = mapOf("p_room_id" to activeRoomId)
                            )
                            if (rpcRes.isSuccessful || rpcRes.code() == 409) {
                                isOk = true
                            } else if (rpcRes.code() != 404 && rpcRes.code() < 500) {
                                rpcHandledError = true
                                errorMsg = com.example.util.ErrorMapper.mapHttp(
                                    rpcRes.code(),
                                    rpcRes.errorBody()?.string().orEmpty()
                                )
                            }
                        } catch (_: Exception) {}

                        if (!isOk && !rpcHandledError) {
                            val res = SupabaseClient.api.createSpeakerRequest(
                                auth = token,
                                body = SpeakerRequestInsert(
                                    room_id = activeRoomId,
                                    user_id = uid,
                                    status = "pending"
                                )
                            )
                            isOk = res.isSuccessful || res.code() == 409
                        }

                        withContext(Dispatchers.Main) {
                            onSpeakerRequestSubmittingChange(false)
                            if (isOk) {
                                onSpeakerRequestPendingChange(true)
                                Toast.makeText(context, "Request to speak sent to host!", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, errorMsg ?: "Could not submit speaker request.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                } catch (_: Exception) {
                    withContext(Dispatchers.Main) {
                        onSpeakerRequestSubmittingChange(false)
                        Toast.makeText(context, "Error sending request to speak", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .heightIn(min = 96.dp)
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .testTag("room_chat_panel")
    ) {
        LazyColumn(
            state = chatListState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 6.dp),
            reverseLayout = true
        ) {
            items(
                items = visibleMessages,
                key = { it.id?.takeIf { k -> k.isNotBlank() } ?: "${it.userId}_${it.text}_${it.createdAt}_${it.messageType}_${it.hashCode()}" }
            ) { msg ->
                val isSystem = msg.messageType?.equals("system", ignoreCase = true) == true
                val isGift = msg.messageType?.equals("gift", ignoreCase = true) == true
                val isUserJoinToast = isSystem && (
                    (!msg.userId.isNullOrBlank() && !msg.userId.equals("System", ignoreCase = true)) ||
                        msg.text.contains("joined", ignoreCase = true) ||
                        msg.text.contains("joining", ignoreCase = true)
                    )

                when {
                    isGift -> {
                        // YeeTalk-style compact gift row: sender avatar + name, frosted pill "to Recipient [icon] x1"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            com.example.ui.components.PresenceAvatar(
                                avatarUrl = msg.senderImageUrl,
                                size = 30.dp,
                                userId = msg.userId,
                                showFlagBadge = false,
                                enableFrameAnimation = false
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    com.example.store.DecoratedUserName(
                                        userId = msg.userId,
                                        name = msg.senderName.ifBlank { msg.senderNameBold ?: "Member" },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        defaultColor = Color(0xFFFDE047),
                                        animate = !chatListState.isScrollInProgress
                                    )
                                    if (msg.badge != null) {
                                        YeetalkChatBadgePill(text = msg.badge, color = msg.badgeColor)
                                    }
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(bubbleBg)
                                        .border(0.7.dp, bubbleBorder, RoundedCornerShape(14.dp))
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val boldColor = if (currentTheme.isDark || isOverLiveVideo) Color(0xFF7DD3FC) else Color(0xFF0284C7)
                                    val recipient = msg.recipientNameBold
                                    val annotatedGift = buildAnnotatedString {
                                        val full = msg.text
                                        if (!recipient.isNullOrBlank() && full.contains(recipient)) {
                                            val rIdx = full.indexOf(recipient)
                                            withStyle(SpanStyle(color = primaryText, fontSize = 12.5.sp)) {
                                                append("to ")
                                            }
                                            withStyle(SpanStyle(color = boldColor, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)) {
                                                append(recipient)
                                            }
                                        } else {
                                            withStyle(SpanStyle(color = primaryText, fontSize = 12.5.sp)) {
                                                append(full)
                                            }
                                        }
                                    }
                                    Text(text = annotatedGift, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (!msg.iconUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = msg.iconUrl,
                                            contentDescription = "Gift",
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                        )
                                    } else {
                                        SoftGiftBoxIcon(
                                            size = 16.dp,
                                            color = Color(0xFFFBBF24)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    isUserJoinToast -> {
                        // YeeTalk join toast: avatar + name + frosted pill + quick mic-plus button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            com.example.ui.components.PresenceAvatar(
                                avatarUrl = msg.senderImageUrl,
                                size = 30.dp,
                                userId = msg.userId,
                                showFlagBadge = false,
                                enableFrameAnimation = false
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    com.example.store.DecoratedUserName(
                                        userId = msg.userId,
                                        name = msg.senderName.ifBlank { "Member" },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        defaultColor = primaryText,
                                        animate = !chatListState.isScrollInProgress
                                    )
                                    if (msg.badge != null) {
                                        YeetalkChatBadgePill(text = msg.badge, color = msg.badgeColor)
                                    }
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(bubbleBg)
                                            .border(0.7.dp, bubbleBorder, RoundedCornerShape(14.dp))
                                            .padding(horizontal = 11.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = msg.text,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Normal,
                                            color = primaryText
                                        )
                                    }

                                    val canHostInviteThisSender = isCurrentUserHost &&
                                        !msg.userId.isNullOrBlank() &&
                                        msg.userId != currentUserId &&
                                        !speakerUserIds.contains(msg.userId)
                                    if (canHostInviteThisSender) {
                                        YeetalkChatMicPlusButton(
                                            bgColor = bubbleBg,
                                            borderColor = bubbleBorder,
                                            tint = primaryText,
                                            onClick = {
                                                onInviteUserToMic(
                                                    msg.userId.orEmpty(),
                                                    msg.senderName.ifBlank { "Member" }
                                                )
                                            },
                                            modifier = Modifier.testTag("room_chat_invite_mic_join")
                                        )
                                    } else if (msg.userId == currentUserId && !isCurrentUserSpeakerOrHost) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(if (isSpeakerRequestPending) Color(0xFF3F3F46).copy(alpha = 0.85f) else bubbleBg)
                                                .border(0.7.dp, bubbleBorder, CircleShape)
                                                .clickable(enabled = !isSpeakerRequestSubmitting) { requestMicAction() }
                                                .testTag("room_join_quick_mic_button"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSpeakerRequestPending) {
                                                CustomPendingHourglassIcon(
                                                    tint = Color(0xFFFBBF24),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            } else {
                                                SoftPlusIcon(
                                                    size = 15.dp,
                                                    color = primaryText
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    isSystem -> {
                        // YeeTalk System Notification: yellow circular bell + "System Notification" + dark translucent bubble
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFACC15)),
                                contentAlignment = Alignment.Center
                            ) {
                                SoftBellIcon(
                                    size = 15.dp,
                                    color = Color.White
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = stringResource(R.string.room_system_notification),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = 270.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(bubbleBg)
                                        .border(0.7.dp, bubbleBorder, RoundedCornerShape(14.dp))
                                        .padding(horizontal = 11.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = msg.text,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = primaryText.copy(alpha = 0.92f),
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        // YeeTalk Chat Message with inline A<->文 translate button
                        val msgKey = msg.id?.takeIf { it.isNotBlank() } ?: "${msg.userId}_${msg.text}_${msg.createdAt}"
                        val tState = translationStates[msgKey]
                        val canTranslate = msg.text.trim().length > 1

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            com.example.ui.components.PresenceAvatar(
                                avatarUrl = msg.senderImageUrl,
                                size = 30.dp,
                                userId = msg.userId,
                                showFlagBadge = false,
                                enableFrameAnimation = false
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    com.example.store.DecoratedUserName(
                                        userId = msg.userId,
                                        name = msg.senderName,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        defaultColor = primaryText.copy(alpha = 0.88f),
                                        animate = !chatListState.isScrollInProgress
                                    )
                                    if (msg.badge != null) {
                                        YeetalkChatBadgePill(text = msg.badge, color = msg.badgeColor)
                                    }
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val chatBubbleShape = RoundedCornerShape(
                                        topStart = 6.dp,
                                        topEnd = 16.dp,
                                        bottomStart = 16.dp,
                                        bottomEnd = 16.dp
                                    )
                                    Column(
                                        modifier = Modifier
                                            .widthIn(max = 264.dp)
                                            .clip(chatBubbleShape)
                                            .background(bubbleBg)
                                            .border(0.8.dp, bubbleBorder, chatBubbleShape)
                                            .padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = msg.text.toLocalFluentAnnotatedString(globalFluentEmojis),
                                            inlineContent = inlineContentMap,
                                            fontSize = 13.5.sp,
                                            color = primaryText,
                                            lineHeight = 19.sp
                                        )
                                        if (tState?.showTranslated == true && !tState.translatedText.isNullOrBlank()) {
                                            Spacer(modifier = Modifier.height(5.dp))
                                            HorizontalDivider(
                                                thickness = 0.6.dp,
                                                color = primaryText.copy(alpha = 0.14f)
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = tState.translatedText,
                                                fontSize = 12.5.sp,
                                                color = if (currentTheme.isDark || isOverLiveVideo) Color(0xFF93C5FD) else currentTheme.accentColor,
                                                lineHeight = 17.sp
                                            )
                                        }
                                    }

                                    if (canTranslate) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (tState?.showTranslated == true) currentTheme.accentColor.copy(alpha = 0.28f)
                                                    else bubbleBg
                                                )
                                                .border(0.7.dp, bubbleBorder, CircleShape)
                                                .clickable(enabled = tState?.isLoading != true) {
                                                    val existing = translationStates[msgKey]
                                                    if (existing?.translatedText != null) {
                                                        translationStates[msgKey] = existing.copy(showTranslated = !existing.showTranslated)
                                                    } else {
                                                        translationStates[msgKey] = RoomMsgTranslationState(isLoading = true)
                                                        scope.launch {
                                                            val res = CloudAiManager.translateMessage(
                                                                context = context,
                                                                messageId = msgKey,
                                                                text = msg.text
                                                            )
                                                            res.onSuccess { aiRes ->
                                                                translationStates[msgKey] = RoomMsgTranslationState(
                                                                    isLoading = false,
                                                                    translatedText = aiRes.text,
                                                                    showTranslated = true
                                                                )
                                                            }.onFailure { err ->
                                                                translationStates.remove(msgKey)
                                                                Toast.makeText(
                                                                    context,
                                                                    err.message ?: "Translation unavailable",
                                                                    Toast.LENGTH_SHORT
                                                                ).show()
                                                            }
                                                        }
                                                    }
                                                }
                                                .testTag("room_msg_translate_button"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (tState?.isLoading == true) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(13.dp),
                                                    strokeWidth = 1.6.dp,
                                                    color = primaryText
                                                )
                                            } else {
                                                YeetalkTranslateGlyph(
                                                    tint = if (tState?.showTranslated == true) currentTheme.accentColor else primaryText.copy(alpha = 0.88f),
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                    }

                                    val canHostInviteThisSender = isCurrentUserHost &&
                                        !msg.userId.isNullOrBlank() &&
                                        msg.userId != currentUserId &&
                                        !speakerUserIds.contains(msg.userId)
                                    if (canHostInviteThisSender) {
                                        YeetalkChatMicPlusButton(
                                            bgColor = bubbleBg,
                                            borderColor = bubbleBorder,
                                            tint = primaryText,
                                            onClick = {
                                                onInviteUserToMic(
                                                    msg.userId.orEmpty(),
                                                    msg.senderName.ifBlank { "Member" }
                                                )
                                            },
                                            modifier = Modifier.testTag("room_chat_invite_mic_msg")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (renderedMessageCount < messages.size) {
                item(key = "load_older_cache_trigger") {
                    LaunchedEffect(Unit) {
                        if (renderedMessageCount < messages.size) {
                            onRenderedCountChange((renderedMessageCount + 6).coerceAtMost(messages.size))
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (renderedMessageCount < messages.size) {
                                    onRenderedCountChange((renderedMessageCount + 6).coerceAtMost(messages.size))
                                }
                            }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val remaining = messages.size - renderedMessageCount
                        Text(
                            text = "↑ Older messages ($remaining)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun YeetalkChatMicPlusButton(
    bgColor: Color,
    borderColor: Color,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(bgColor)
            .border(0.7.dp, borderColor, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(16.dp)) {
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            // Mic capsule slightly shifted left to leave clean room for '+'
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.24f, h * 0.12f),
                size = androidx.compose.ui.geometry.Size(w * 0.28f, h * 0.44f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.14f, w * 0.14f),
                style = stroke
            )
            // Mic arc & stem
            val arcPath = Path().apply {
                moveTo(w * 0.16f, h * 0.44f)
                cubicTo(w * 0.16f, h * 0.72f, w * 0.60f, h * 0.72f, w * 0.60f, h * 0.44f)
            }
            drawPath(path = arcPath, color = tint, style = stroke)
            drawLine(tint, Offset(w * 0.38f, h * 0.66f), Offset(w * 0.38f, h * 0.86f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.24f, h * 0.86f), Offset(w * 0.52f, h * 0.86f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            // '+' badge on top-right
            drawLine(tint, Offset(w * 0.64f, h * 0.28f), Offset(w * 0.90f, h * 0.28f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.77f, h * 0.15f), Offset(w * 0.77f, h * 0.41f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun YeetalkChatBadgePill(
    text: String,
    color: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.22f))
            .border(0.6.dp, color.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(
            text = text,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun YeetalkTranslateGlyph(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Left stylized 'A'
        val aPath = Path().apply {
            moveTo(w * 0.10f, h * 0.62f)
            lineTo(w * 0.26f, h * 0.16f)
            lineTo(w * 0.42f, h * 0.62f)
            moveTo(w * 0.15f, h * 0.47f)
            lineTo(w * 0.37f, h * 0.47f)
        }
        drawPath(path = aPath, color = tint, style = stroke)

        // Right stylized '文'
        drawLine(tint, Offset(w * 0.58f, h * 0.34f), Offset(w * 0.90f, h * 0.34f), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.74f, h * 0.22f), Offset(w * 0.74f, h * 0.34f), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
        val wenCross = Path().apply {
            moveTo(w * 0.62f, h * 0.38f)
            quadraticTo(w * 0.72f, h * 0.66f, w * 0.90f, h * 0.80f)
            moveTo(w * 0.85f, h * 0.38f)
            quadraticTo(w * 0.74f, h * 0.66f, w * 0.56f, h * 0.80f)
        }
        drawPath(path = wenCross, color = tint, style = stroke)
    }
}

fun String.toLocalFluentAnnotatedString(fluentEmojis: List<Pair<String, String>>): androidx.compose.ui.text.AnnotatedString {
    return androidx.compose.ui.text.buildAnnotatedString {
        var currentIndex = 0
        while (currentIndex < this@toLocalFluentAnnotatedString.length) {
            var matched = false
            for ((_, unicode) in fluentEmojis) {
                if (this@toLocalFluentAnnotatedString.startsWith(unicode, currentIndex)) {
                    appendInlineContent(unicode, unicode)
                    currentIndex += unicode.length
                    matched = true
                    break
                }
            }
            if (!matched) {
                val char = this@toLocalFluentAnnotatedString[currentIndex]
                if (char.isHighSurrogate() && currentIndex + 1 < this@toLocalFluentAnnotatedString.length) {
                    append(this@toLocalFluentAnnotatedString.substring(currentIndex, currentIndex + 2))
                    currentIndex += 2
                } else {
                    append(char)
                    currentIndex++
                }
            }
        }
    }
}
