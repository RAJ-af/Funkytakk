package com.example.ui.screens.chat

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.ChatPreferencesManager
import com.example.CloudAiManager
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.crypto.ChatTimingTracker
import com.example.db.LocalDmConversation
import com.example.db.LocalDmMessage
import com.example.db.LocalDmMessageReaction
import com.example.db.LocalMessageStatus
import com.example.moderation.ReportUserDialog
import com.example.repository.BlockRepository
import com.example.repository.EncryptedChatRepository
import com.example.repository.USER_BLOCKED_ERROR_MESSAGE
import com.example.repository.UserBlockedException
import com.example.ui.chat.*
import com.example.ui.components.BlockUserConfirmDialog
import com.example.ui.components.CircleFlag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.*

private fun mapDmStatus(msg: LocalDmMessage, readReceiptsEnabled: Boolean): MessageStatus? {
    if (!msg.isOutgoing) return null
    val effectiveStatus = com.example.realtime.AblyProtocolHelper.effectiveOutgoingDisplayStatus(
        rawStatus = msg.status,
        readReceiptsEnabled = readReceiptsEnabled
    )
    return when (effectiveStatus) {
        LocalMessageStatus.SENDING -> MessageStatus.Sending
        LocalMessageStatus.DELIVERED -> MessageStatus.Delivered
        LocalMessageStatus.READ -> MessageStatus.Read
        LocalMessageStatus.FAILED -> MessageStatus.Failed
        else -> MessageStatus.Sent
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.partnerHeaderClickable(
    partnerUserId: String,
    onOpenProfile: () -> Unit,
    onOpenDebugDiagnostics: () -> Unit
): Modifier = if (BuildConfig.DEBUG) {
    this.combinedClickable(
        onClick = { if (partnerUserId.isNotBlank()) onOpenProfile() },
        onLongClick = onOpenDebugDiagnostics
    )
} else {
    this.clickable(enabled = partnerUserId.isNotBlank(), onClick = onOpenProfile)
}

sealed interface DmTimelineItem {
    val id: String

    data class DateHeader(
        val label: String,
        val uniqueId: String = "date_$label"
    ) : DmTimelineItem {
        override val id: String = uniqueId
    }

    data class SecurityHeader(
        val text: String,
        val uniqueId: String = "sec_header"
    ) : DmTimelineItem {
        override val id: String = uniqueId
    }

    data class MessageItem(
        val message: LocalDmMessage,
        val position: GroupPosition,
        val reactions: List<ReactionUi>,
        val isFirstInGroup: Boolean,
        val isLastInGroup: Boolean,
        val uniqueId: String = message.clientId?.takeIf { it.isNotBlank() } ?: message.id
    ) : DmTimelineItem {
        override val id: String = uniqueId
    }

    data class MediaAlbumItem(
        val messages: List<LocalDmMessage>,
        val photos: List<ChatPhotoNode>,
        val position: GroupPosition,
        val reactions: List<ReactionUi>,
        val isFirstInGroup: Boolean,
        val isLastInGroup: Boolean,
        val uniqueId: String = "album_${messages.first().clientId?.takeIf { it.isNotBlank() } ?: messages.first().id}"
    ) : DmTimelineItem {
        override val id: String = uniqueId
    }
}

data class WordLookupState(
    val word: String,
    val fullSentence: String,
    val translation: String? = null,
    val isLoading: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DirectChatScreen(
    partnerUserId: String,
    partnerName: String,
    partnerAvatarUrl: String? = null,
    partnerCountry: String? = null,
    partnerCountryCode: String? = null,
    embeddedInSheet: Boolean = false,
    initialStoryQuote: com.example.stories.StoryReplyQuote? = null,
    onBack: () -> Unit
) {
    com.example.ui.components.SecureWindow(enabled = true)
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current

    LaunchedEffect(context) {
        ChatPreferencesManager.init(context)
        CloudAiManager.init(context)
    }

    val darkTheme = rememberEffectiveChatDarkTheme()
    val chatPreset by ChatPreferencesManager.chatPreset.collectAsState()
    val chatTextScale by ChatPreferencesManager.chatTextScale.collectAsState()
    val isAiConsentGranted by CloudAiManager.isCloudAiEnabled.collectAsState()

    var conversationId by remember(partnerUserId) {
        mutableStateOf(
            EncryptedChatRepository.conversations.value
                .firstOrNull { it.otherUserId.equals(partnerUserId, ignoreCase = true) }
                ?.id
                .orEmpty()
        )
    }
    var rawMessages by remember { mutableStateOf<List<LocalDmMessage>>(emptyList()) }
    val optimisticMessagesAll by EncryptedChatRepository.optimisticMessages.collectAsState()
    val conversationAliases by EncryptedChatRepository.conversationIdAliases.collectAsState()
    var rawReactions by remember { mutableStateOf<List<LocalDmMessageReaction>>(emptyList()) }
    var currentUserId by remember { mutableStateOf("") }

    var inputText by remember { mutableStateOf("") }
    var isEmojiPickerOpen by remember { mutableStateOf(false) }
    var replyingToMessage by remember { mutableStateOf<LocalDmMessage?>(null) }
    var pendingStoryQuote by remember(partnerUserId, initialStoryQuote) { mutableStateOf(initialStoryQuote) }
    var selectedMessageForMenu by remember { mutableStateOf<LocalDmMessage?>(null) }
    var failedMessageForSheet by remember { mutableStateOf<LocalDmMessage?>(null) }
    var isSelectionMode by remember { mutableStateOf(false) }
    val selectedMessageIds = remember { mutableStateListOf<String>() }

    var activeWordLookup by remember { mutableStateOf<WordLookupState?>(null) }
    var showAiAssistSheet by remember { mutableStateOf(false) }
    var activeMediaViewerIndex by remember { mutableStateOf<Int?>(null) }
    var pendingPhotoUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showAttachmentChooser by remember { mutableStateOf(false) }
    var isPreparingMediaLabel by remember { mutableStateOf<String?>(null) }
    var showReportUserDialog by remember { mutableStateOf(false) }
    var showPartnerProfile by remember(partnerUserId) { mutableStateOf(false) }
    var showAblyDiagnostics by remember { mutableStateOf(false) }
    val appFlags by com.example.AppFlagsRepository.flags.collectAsState()
    var showTopMenu by remember { mutableStateOf(false) }
    var showBlockConfirmDialog by remember { mutableStateOf(false) }
    var isBlockingUser by remember { mutableStateOf(false) }
    var isChatBlocked by remember { mutableStateOf(false) }
    val blockedUserIds by BlockRepository.blockedUserIds.collectAsState()
    val isPartnerBlockedLocally = partnerUserId.isNotBlank() && blockedUserIds.contains(partnerUserId)
    val readReceiptsEnabled by ChatPreferencesManager.readReceiptsEnabled.collectAsState()
    val typingPeers by com.example.realtime.AblyManager.typingPeers.collectAsState()
    val normalizedPartnerUid = remember(partnerUserId) {
        com.example.realtime.AblyProtocolHelper.normalizeUid(partnerUserId)
    }
    val isPartnerTyping = appFlags.chatAblyEnabled &&
        normalizedPartnerUid.isNotBlank() &&
        !isChatBlocked &&
        !isPartnerBlockedLocally &&
        typingPeers.containsKey(normalizedPartnerUid)
    LaunchedEffect(
        appFlags.chatAblyEnabled,
        normalizedPartnerUid,
        isChatBlocked,
        isPartnerBlockedLocally,
        typingPeers,
        isPartnerTyping
    ) {
        android.util.Log.i(
            "FT_TRACE",
            "typing[3/4] ui_state ably=${appFlags.chatAblyEnabled} peer=${normalizedPartnerUid.take(8)} blocked=${isChatBlocked || isPartnerBlockedLocally} mapSize=${typingPeers.size} contains=${typingPeers.containsKey(normalizedPartnerUid)} show=$isPartnerTyping"
        )
    }

    val callAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (partnerUserId.isNotBlank() && appFlags.callsEnabled) {
                com.example.call.DirectCallManager.startOutgoingCall(
                    context = context,
                    peerUserId = partnerUserId,
                    peerName = partnerName,
                    peerAvatarUrl = partnerAvatarUrl,
                    peerCountryCode = partnerCountryCode
                )
            }
        } else {
            Toast.makeText(context, "Microphone permission is needed for voice calls", Toast.LENGTH_SHORT).show()
        }
    }

    val vaultStatus by com.example.crypto.VaultSecurityManager.vaultStatus.collectAsState()

    fun ensureVaultUnlocked(action: () -> Unit) {
        com.example.crypto.VaultSecurityManager.ensureAutoUnlocked(context)
        action()
    }

    val listState = rememberLazyListState()
    val voicePlayer = rememberVoicePlaybackController()
    val voiceRecorder = rememberLiveVoiceRecorder()

    // TTS engine
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        val tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsEngine?.language = Locale.getDefault()
            }
        }
        ttsEngine = tts
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    // Flashing animation state for jump-to-message
    val flashAnimatables = remember { mutableStateMapOf<String, Animatable<Float, *>>() }
    fun flashMessage(msgId: String) {
        coroutineScope.launch {
            val anim = flashAnimatables.getOrPut(msgId) { Animatable(0f) }
            anim.snapTo(1f)
            anim.animateTo(0f, animationSpec = tween(1200))
        }
    }

    // Audio record permission launcher
    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            voiceRecorder.start()
        } else {
            Toast.makeText(context, "Microphone permission is required to record voice notes", Toast.LENGTH_SHORT).show()
        }
    }

    // Photo picker launcher -> opens Telegram-style review & caption sheet before sending
    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            val merged = (pendingPhotoUris + uris).distinct().take(10)
            pendingPhotoUris = merged
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                isPreparingMediaLabel = "Compressing video..."
                val res = ChatVideoHelper.compressAndPrepareVideo(context, uri)
                isPreparingMediaLabel = null
                res.onSuccess { prep ->
                    val replySnapshot = replyingToMessage
                    val tapMs = ChatTimingTracker.nowMs()
                    replyingToMessage = null
                    ensureVaultUnlocked {
                        val activeConvId = conversationId.ifBlank { "dm_pending_$partnerUserId" }
                        EncryptedChatRepository.enqueueSendMediaMessage(
                            context = context,
                            conversationId = activeConvId,
                            recipientUserId = partnerUserId,
                            recipientName = partnerName,
                            recipientAvatar = partnerAvatarUrl,
                            rawBytes = prep.bytes,
                            messageType = "video",
                            mimeType = prep.mimeType,
                            durationSeconds = prep.durationSeconds,
                            replyToText = replySnapshot?.text,
                            replyToSender = if (replySnapshot != null) {
                                if (replySnapshot.isOutgoing) "You" else partnerName
                            } else null,
                            tapElapsedMs = tapMs
                        )
                    }
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "Could not prepare video", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                isPreparingMediaLabel = "Preparing audio..."
                val res = ChatVideoHelper.prepareAudioFile(context, uri)
                isPreparingMediaLabel = null
                res.onSuccess { prep ->
                    val replySnapshot = replyingToMessage
                    val tapMs = ChatTimingTracker.nowMs()
                    replyingToMessage = null
                    ensureVaultUnlocked {
                        val activeConvId = conversationId.ifBlank { "dm_pending_$partnerUserId" }
                        EncryptedChatRepository.enqueueSendMediaMessage(
                            context = context,
                            conversationId = activeConvId,
                            recipientUserId = partnerUserId,
                            recipientName = partnerName,
                            recipientAvatar = partnerAvatarUrl,
                            rawBytes = prep.bytes,
                            messageType = "audio",
                            mimeType = prep.mimeType,
                            durationSeconds = prep.durationSeconds,
                            replyToText = replySnapshot?.text,
                            replyToSender = if (replySnapshot != null) {
                                if (replySnapshot.isOutgoing) "You" else partnerName
                            } else null,
                            caption = prep.displayName,
                            tapElapsedMs = tapMs
                        )
                    }
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "Could not prepare audio file", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    var resolvedAvatarUrl by remember(partnerAvatarUrl) { mutableStateOf(partnerAvatarUrl.orEmpty()) }
    var resolvedCountryCode by remember(partnerCountryCode) { mutableStateOf(partnerCountryCode.orEmpty()) }
    var resolvedCountryName by remember(partnerCountry) { mutableStateOf(partnerCountry.orEmpty()) }
    var resolvedIsOnline by remember { mutableStateOf(true) }

    LaunchedEffect(partnerUserId) {
        if (partnerUserId.isNotBlank()) {
            try {
                SupabaseSessionManager.ensureActiveSession(context)
                val authedToken = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                val discAuth = authedToken ?: "Bearer ${BuildConfig.SUPABASE_ANON_KEY}"

                if (SupabaseSessionManager.isValidUuid(partnerUserId)) {
                    val discResp = SupabaseClient.api.getDiscoverableProfiles(
                        apiKey = BuildConfig.SUPABASE_ANON_KEY,
                        auth = discAuth,
                        options = mapOf("auth_user_id" to "eq.$partnerUserId")
                    )
                    if (discResp.isSuccessful) {
                        val dp = discResp.body()?.firstOrNull { it.auth_user_id.equals(partnerUserId, ignoreCase = true) }
                        if (dp != null) {
                            if (!dp.avatar_url.isNullOrBlank()) resolvedAvatarUrl = dp.avatar_url
                            if (!dp.country_code.isNullOrBlank()) resolvedCountryCode = dp.country_code
                            if (!dp.country.isNullOrBlank()) resolvedCountryName = dp.country
                            resolvedIsOnline = dp.is_online == true
                        }
                    }

                    if (!authedToken.isNullOrBlank()) {
                        val profileRes = SupabaseClient.api.getProfile(
                            apiKey = BuildConfig.SUPABASE_ANON_KEY,
                            auth = authedToken,
                            authUserIdEq = "eq.$partnerUserId"
                        )
                        if (profileRes.isSuccessful) {
                            val p = profileRes.body()?.firstOrNull()
                            if (p != null) {
                                if (!p.avatar_url.isNullOrBlank()) resolvedAvatarUrl = p.avatar_url
                                if (!p.country_code.isNullOrBlank()) resolvedCountryCode = p.country_code
                                if (!p.country.isNullOrBlank()) resolvedCountryName = p.country
                            }
                        }
                    }
                    // Fetch partner's equipped cosmetics for real-time display
                    com.example.store.CosmeticsManager.batchFetchUserCosmetics(context, listOf(partnerUserId))
                }
            } catch (e: Exception) {
                android.util.Log.e("DirectChatScreen", "Error resolving partner profile", e)
            }
        }
    }

    // Setup DM conversation and observers
    DisposableEffect(partnerUserId, conversationId) {
        com.example.service.PushNotificationManager.setActiveOpenDm(
            conversationId = conversationId,
            partnerUserId = partnerUserId
        )
        com.example.service.PushNotificationManager.cancelNotificationForChat(
            context = context,
            conversationId = conversationId,
            partnerUserId = partnerUserId
        )
        onDispose {
            com.example.service.PushNotificationManager.setActiveOpenDm(null, null)
        }
    }

    LaunchedEffect(partnerUserId) {
        com.example.crypto.VaultSecurityManager.ensureAutoUnlocked(context)
        try {
            EncryptedChatRepository.init(context)
            currentUserId = SupabaseSessionManager.getUserId(context) ?: ""
            val conv = EncryptedChatRepository.getOrCreateLocalConversation(context, partnerUserId, partnerName, partnerAvatarUrl)
            conversationId = conv.id
            EncryptedChatRepository.markConversationRead(conv.id)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: UserBlockedException) {
            isChatBlocked = true
            Toast.makeText(context, USER_BLOCKED_ERROR_MESSAGE, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            android.util.Log.e("DirectChatScreen", "Error resolving conversation", e)
        }
    }

    LaunchedEffect(conversationAliases, conversationId) {
        val mapped = conversationAliases[conversationId]
        if (!mapped.isNullOrBlank() && mapped != conversationId) {
            conversationId = mapped
        }
    }

    LaunchedEffect(conversationId, vaultStatus) {
        com.example.crypto.VaultSecurityManager.ensureAutoUnlocked(context)
        if (conversationId.isNotBlank()) {
            launch {
                var lastTraceSig = ""
                EncryptedChatRepository.getMessagesFlow(conversationId).collect { msgs ->
                    rawMessages = msgs
                    var sending = 0
                    var sent = 0
                    var delivered = 0
                    var read = 0
                    var failed = 0
                    msgs.forEach { m ->
                        if (m.isOutgoing) {
                            when (m.status) {
                                LocalMessageStatus.SENDING -> sending++
                                LocalMessageStatus.SENT -> sent++
                                LocalMessageStatus.DELIVERED -> delivered++
                                LocalMessageStatus.READ -> read++
                                LocalMessageStatus.FAILED -> failed++
                            }
                        }
                    }
                    val sig = "$sending/$sent/$delivered/$read/$failed/${msgs.size}"
                    if (sig != lastTraceSig) {
                        lastTraceSig = sig
                        android.util.Log.i(
                            "FT_TRACE",
                            "delivered[3/4] ui_state conv=${conversationId.take(8)} total=${msgs.size} out(SENDING=$sending SENT=$sent DELIVERED=$delivered READ=$read FAILED=$failed)"
                        )
                    }
                }
            }
            launch {
                EncryptedChatRepository.getDmReactionsFlow(conversationId).collect { reacts ->
                    rawReactions = reacts
                }
            }
        }
    }

    val mergedMessages = remember(rawMessages, optimisticMessagesAll, conversationId, partnerUserId, conversationAliases) {
        val matchingOptimistic = optimisticMessagesAll.filter { opt ->
            (conversationId.isNotBlank() && (opt.conversationId == conversationId || conversationAliases[opt.conversationId] == conversationId)) ||
                (partnerUserId.isNotBlank() && opt.recipientId.equals(partnerUserId, ignoreCase = true))
        }
        ChatTimelineSafetyHelper.mergeAndDeduplicateMessages(
            primary = rawMessages,
            secondary = matchingOptimistic,
            idSelector = { it.id },
            clientIdSelector = { it.clientId },
            timestampSelector = { it.timestamp }
        )
    }

    val seenBubbleKeys = remember(partnerUserId) { HashSet<String>() }
    var hasInitialHistoryLoaded by remember(partnerUserId) { mutableStateOf(false) }
    LaunchedEffect(mergedMessages.size) {
        if (!hasInitialHistoryLoaded && mergedMessages.isNotEmpty()) {
            mergedMessages.forEach { m ->
                seenBubbleKeys.add(m.clientId?.takeIf { it.isNotBlank() } ?: m.id)
            }
            hasInitialHistoryLoaded = true
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var isScreenResumed by remember {
        mutableStateOf(
            lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        )
    }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> isScreenResumed = true
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE,
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> isScreenResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val ghostState by com.example.GhostModeRepository.state.collectAsState()

    LaunchedEffect(
        mergedMessages,
        isScreenResumed,
        readReceiptsEnabled,
        ghostState.active,
        appFlags.chatAblyEnabled,
        partnerUserId,
        conversationId,
        isChatBlocked,
        isPartnerBlockedLocally
    ) {
        if (!isScreenResumed || partnerUserId.isBlank() || isChatBlocked || isPartnerBlockedLocally) {
            return@LaunchedEffect
        }
        ChatPreferencesManager.init(context)
        if (conversationId.isNotBlank()) {
            EncryptedChatRepository.markConversationRead(conversationId)
        }
        if (!appFlags.chatAblyEnabled || !readReceiptsEnabled || com.example.GhostModeRepository.shouldSuppressReadReceipts(ghostState.active)) {
            return@LaunchedEffect
        }
        val watermark = ChatPreferencesManager.getReadSentWatermark(partnerUserId)
        val unseenIncoming = mergedMessages
            .filter { !it.isOutgoing && it.timestamp > watermark }
            .sortedBy { it.timestamp }
        if (unseenIncoming.isNotEmpty()) {
            val cids = unseenIncoming
                .mapNotNull { m -> m.clientId?.takeIf { it.isNotBlank() } ?: m.id.takeIf { it.isNotBlank() } }
                .distinct()
                .takeLast(com.example.realtime.AblyProtocolHelper.MAX_READ_BATCH_CIDS)
            val newestMsg = unseenIncoming.last()
            val upToCid = newestMsg.clientId?.takeIf { it.isNotBlank() } ?: newestMsg.id
            if (upToCid.isNotBlank() || cids.isNotEmpty()) {
                ChatPreferencesManager.updateReadSentWatermark(context, partnerUserId, newestMsg.timestamp)
                com.example.realtime.AblyManager.publishReadAsync(
                    context = context,
                    peerUserId = partnerUserId,
                    upToCid = upToCid,
                    cids = cids
                )
            }
        }
    }

    ProvideChatTheme(
        preset = chatPreset,
        darkTheme = com.example.ui.theme.LocalAppDarkTheme.current,
        textScale = chatTextScale
    ) {
        val colors = LocalChatColors.current

        val timelineItems = remember(mergedMessages, rawReactions, currentUserId) {
            val sorted = mergedMessages.sortedBy { it.timestamp }
            val items = mutableListOf<DmTimelineItem>()
            val seenKeys = HashSet<String>(sorted.size * 2 + 8)
            items.add(
                DmTimelineItem.SecurityHeader(
                    text = "Messages are end-to-end encrypted. No one outside of this chat can read them.",
                    uniqueId = ChatTimelineSafetyHelper.uniqueTimelineKey("sec_header", seenKeys)
                )
            )

            var prevDateLabel = ""
            var i = 0
            while (i < sorted.size) {
                val msg = sorted[i]
                val dateLabel = formatChatDateChip(msg.timestamp)
                if (dateLabel != prevDateLabel) {
                    items.add(
                        DmTimelineItem.DateHeader(
                            label = dateLabel,
                            uniqueId = ChatTimelineSafetyHelper.uniqueTimelineKey("date_$dateLabel", seenKeys)
                        )
                    )
                    prevDateLabel = dateLabel
                }

                // Group consecutive same-sender images (within 60s, max 10) into a Telegram album collage
                if (isDmImageText(msg.text)) {
                    val albumMsgs = mutableListOf(msg)
                    var j = i + 1
                    while (j < sorted.size && albumMsgs.size < 10) {
                        val next = sorted[j]
                        if (isDmImageText(next.text) &&
                            next.isOutgoing == msg.isOutgoing &&
                            formatChatDateChip(next.timestamp) == dateLabel &&
                            (next.timestamp - albumMsgs.last().timestamp) <= 60_000L
                        ) {
                            albumMsgs.add(next)
                            j++
                        } else {
                            break
                        }
                    }

                    val lastInAlbum = albumMsgs.last()
                    val isOlderSameSender = i > 0 &&
                        sorted[i - 1].isOutgoing == msg.isOutgoing &&
                        (msg.timestamp - sorted[i - 1].timestamp) <= 2 * 60 * 1000L &&
                        formatChatDateChip(sorted[i - 1].timestamp) == dateLabel

                    val isNewerSameSender = j < sorted.size &&
                        sorted[j].isOutgoing == lastInAlbum.isOutgoing &&
                        (sorted[j].timestamp - lastInAlbum.timestamp) <= 2 * 60 * 1000L &&
                        formatChatDateChip(sorted[j].timestamp) == dateLabel

                    val position = computeGroupPosition(isOlderSameSender, isNewerSameSender)
                    val firstReactions = rawReactions.filter { it.targetMessageId == msg.id }
                        .groupBy { it.emoji }
                        .map { (emoji, list) ->
                            ReactionUi(
                                emoji = emoji,
                                count = list.size,
                                mine = list.any { it.senderId == currentUserId }
                            )
                        }
                    val photoNodes = albumMsgs.map { m ->
                        parseDmPhotoNode(
                            id = m.id,
                            rawText = m.text,
                            timestamp = m.timestamp,
                            isOutgoing = m.isOutgoing,
                            downloadState = m.mediaDownloadState,
                            failReason = m.mediaFailReason,
                            thumbnailBase64 = m.mediaThumbnail
                        )
                    }
                    val albumBaseKey = "album_${msg.clientId?.takeIf { it.isNotBlank() } ?: msg.id}"
                    items.add(
                        DmTimelineItem.MediaAlbumItem(
                            messages = albumMsgs,
                            photos = photoNodes,
                            position = position,
                            reactions = firstReactions,
                            isFirstInGroup = !isOlderSameSender,
                            isLastInGroup = !isNewerSameSender,
                            uniqueId = ChatTimelineSafetyHelper.uniqueTimelineKey(albumBaseKey, seenKeys)
                        )
                    )
                    i = j
                    continue
                }

                val isOlderSameSender = i > 0 &&
                    sorted[i - 1].isOutgoing == msg.isOutgoing &&
                    (msg.timestamp - sorted[i - 1].timestamp) <= 2 * 60 * 1000L &&
                    formatChatDateChip(sorted[i - 1].timestamp) == dateLabel

                val isNewerSameSender = i < sorted.size - 1 &&
                    sorted[i + 1].isOutgoing == msg.isOutgoing &&
                    (sorted[i + 1].timestamp - msg.timestamp) <= 2 * 60 * 1000L &&
                    formatChatDateChip(sorted[i + 1].timestamp) == dateLabel

                val position = computeGroupPosition(isOlderSameSender, isNewerSameSender)
                val msgReactions = rawReactions.filter { it.targetMessageId == msg.id }
                val reactionUis = msgReactions.groupBy { it.emoji }.map { (emoji, list) ->
                    ReactionUi(
                        emoji = emoji,
                        count = list.size,
                        mine = list.any { it.senderId == currentUserId }
                    )
                }

                val msgBaseKey = msg.clientId?.takeIf { it.isNotBlank() } ?: msg.id
                items.add(
                    DmTimelineItem.MessageItem(
                        message = msg,
                        position = position,
                        reactions = reactionUis,
                        isFirstInGroup = !isOlderSameSender,
                        isLastInGroup = !isNewerSameSender,
                        uniqueId = ChatTimelineSafetyHelper.uniqueTimelineKey(msgBaseKey, seenKeys)
                    )
                )
                i++
            }
            items
        }

        LaunchedEffect(timelineItems.size) {
            if (timelineItems.isNotEmpty()) {
                listState.scrollToItem(timelineItems.size - 1)
            }
        }

        val allMediaItems = remember(mergedMessages, partnerName) {
            mergedMessages.sortedBy { it.timestamp }
                .mapNotNull { msg ->
                    when {
                        isDmImageText(msg.text) -> {
                            val node = parseDmPhotoNode(
                                id = msg.id,
                                rawText = msg.text,
                                timestamp = msg.timestamp,
                                isOutgoing = msg.isOutgoing,
                                downloadState = msg.mediaDownloadState,
                                failReason = msg.mediaFailReason
                            )
                            if (node.source.isBlank()) null else ChatViewerMediaItem(
                                id = msg.id,
                                url = node.source,
                                senderName = if (msg.isOutgoing) "You" else partnerName,
                                dateText = node.timeText,
                                caption = node.caption,
                                isVideo = false
                            )
                        }
                        msg.messageType == "video" || msg.text.startsWith("[vid]") -> {
                            val spec = parseDmVideoSpec(msg)
                            val path = spec.localPath
                            if (path.isNullOrBlank()) null else ChatViewerMediaItem(
                                id = msg.id,
                                url = path,
                                senderName = if (msg.isOutgoing) "You" else partnerName,
                                dateText = formatChatTime(msg.timestamp),
                                caption = spec.caption,
                                isVideo = true
                            )
                        }
                        else -> null
                    }
                }
        }

        val unreadCount = remember(mergedMessages) {
            mergedMessages.count { !it.isOutgoing }
        }

        BackHandler {
            if (showAttachmentChooser) {
                showAttachmentChooser = false
            } else if (showPartnerProfile) {
                showPartnerProfile = false
            } else if (isEmojiPickerOpen) {
                isEmojiPickerOpen = false
            } else if (failedMessageForSheet != null) {
                failedMessageForSheet = null
            } else if (isSelectionMode) {
                isSelectionMode = false
                selectedMessageIds.clear()
            } else if (selectedMessageForMenu != null) {
                selectedMessageForMenu = null
            } else {
                onBack()
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (isSelectionMode) {
                    SelectionTopBar(
                        selectedCount = selectedMessageIds.size,
                        actions = listOf(
                            MessageAction("copy", "Copy", { ChatIconCopy(tint = colors.text) }),
                            MessageAction("forward", "Forward", { ChatIconForward(tint = colors.text) }),
                            MessageAction("delete", "Delete", { ChatIconTrash(tint = colors.danger) }, destructive = true)
                        ),
                        onAction = { actionId ->
                            when (actionId) {
                                "copy" -> {
                                    val joined = mergedMessages.filter { it.id in selectedMessageIds }.joinToString("\n") { it.text }
                                    clipboardManager.setText(AnnotatedString(joined))
                                    Toast.makeText(context, "Copied ${selectedMessageIds.size} messages", Toast.LENGTH_SHORT).show()
                                }
                                "forward" -> {
                                    Toast.makeText(context, "Forward ${selectedMessageIds.size} messages", Toast.LENGTH_SHORT).show()
                                }
                                "delete" -> {
                                    val toDelete = selectedMessageIds.toList()
                                    coroutineScope.launch {
                                        toDelete.forEach { id ->
                                            EncryptedChatRepository.deleteDmMessage(context, id)
                                        }
                                        Toast.makeText(context, "Deleted messages", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            isSelectionMode = false
                            selectedMessageIds.clear()
                        },
                        onClose = {
                            isSelectionMode = false
                            selectedMessageIds.clear()
                        },
                        applyStatusBarPadding = !embeddedInSheet
                    )
                } else {
                    Surface(
                        color = colors.surface.copy(alpha = 0.96f),
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (embeddedInSheet) Modifier else Modifier.statusBarsPadding())
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("direct_chat_back_button")
                                ) {
                                    ChatIconBack(tint = colors.text, modifier = Modifier.size(22.dp))
                                }

                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .partnerHeaderClickable(
                                            partnerUserId = partnerUserId,
                                            onOpenProfile = { showPartnerProfile = true },
                                            onOpenDebugDiagnostics = { showAblyDiagnostics = true }
                                        )
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                        .testTag("direct_chat_partner_header"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    com.example.ui.components.PresenceAvatar(
                                        avatarUrl = resolvedAvatarUrl.ifBlank { null },
                                        size = 42.dp,
                                        userId = partnerUserId,
                                        enableFrameAnimation = true,
                                        countryCode = resolvedCountryCode.takeIf { it.isNotBlank() },
                                        isOnline = resolvedIsOnline
                                    )

                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            com.example.store.DecoratedUserName(
                                                userId = partnerUserId,
                                                name = partnerName,
                                                fontSize = 16f.chatSp(),
                                                fontWeight = FontWeight.Bold,
                                                defaultColor = colors.text,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(99.dp),
                                                color = colors.accentIn.copy(alpha = 0.12f)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    ChatIconLock(tint = colors.accentIn, modifier = Modifier.size(10.dp))
                                                    Text(
                                                        text = "E2EE",
                                                        color = colors.accentIn,
                                                        fontSize = 9.5.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                        AnimatedContent(
                                            targetState = isPartnerTyping,
                                            transitionSpec = {
                                                fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                                                    fadeOut(tween(140, easing = FastOutSlowInEasing))
                                            },
                                            label = "partnerHeaderStatus"
                                        ) { typingNow ->
                                            LaunchedEffect(typingNow) {
                                                if (typingNow) {
                                                    android.util.Log.i("FT_TRACE", "typing[4/4] header_render visible=true peer=${normalizedPartnerUid.take(8)}")
                                                }
                                            }
                                            if (typingNow) {
                                                val reduceMotion = LocalReduceMotion.current
                                                val infinite = rememberInfiniteTransition(label = "tgTypingDots")
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.testTag("direct_chat_typing_indicator")
                                                ) {
                                                    Text(
                                                        text = "typing",
                                                        color = colors.accentIn,
                                                        fontSize = 11.5f.chatSp(),
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Spacer(modifier = Modifier.width(3.dp))
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier.padding(top = 1.dp)
                                                    ) {
                                                        repeat(3) { idx ->
                                                            val phase = if (reduceMotion) {
                                                                1f
                                                            } else {
                                                                val p by infinite.animateFloat(
                                                                    initialValue = 0.28f,
                                                                    targetValue = 1f,
                                                                    animationSpec = infiniteRepeatable(
                                                                        animation = tween(
                                                                            durationMillis = 520,
                                                                            delayMillis = idx * 140,
                                                                            easing = FastOutSlowInEasing
                                                                        ),
                                                                        repeatMode = RepeatMode.Reverse
                                                                    ),
                                                                    label = "tgDot_$idx"
                                                                )
                                                                p
                                                            }
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(3.5.dp)
                                                                    .graphicsLayer {
                                                                        alpha = phase
                                                                        scaleX = 0.72f + 0.28f * phase
                                                                        scaleY = 0.72f + 0.28f * phase
                                                                        translationY = -(phase - 0.5f) * 2.2f
                                                                    }
                                                                    .clip(CircleShape)
                                                                    .background(colors.accentIn)
                                                            )
                                                        }
                                                    }
                                                }
                                            } else {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(7.dp)
                                                            .clip(CircleShape)
                                                            .background(if (resolvedIsOnline) Color(0xFF22C55E) else Color(0xFF94A3B8))
                                                    )
                                                    Spacer(modifier = Modifier.width(5.dp))
                                                    val statusTxt = if (resolvedIsOnline) "Active now" else "Offline"
                                                    val displayLocation = if (resolvedCountryName.isNotBlank()) "$statusTxt · $resolvedCountryName" else statusTxt
                                                    Text(
                                                        text = displayLocation,
                                                        color = if (resolvedIsOnline) Color(0xFF16A34A) else colors.textSecondary,
                                                        fontSize = 11.5f.chatSp(),
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (appFlags.callsEnabled && partnerUserId.isNotBlank() && !isChatBlocked && !isPartnerBlockedLocally) {
                                    IconButton(
                                        onClick = {
                                            val hasMic = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (hasMic) {
                                                com.example.call.DirectCallManager.startOutgoingCall(
                                                    context = context,
                                                    peerUserId = partnerUserId,
                                                    peerName = partnerName,
                                                    peerAvatarUrl = resolvedAvatarUrl.ifBlank { partnerAvatarUrl },
                                                    peerCountryCode = resolvedCountryCode.ifBlank { partnerCountryCode }
                                                )
                                            } else {
                                                callAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("direct_chat_voice_call_button")
                                            .semantics { contentDescription = "Voice call" }
                                    ) {
                                        com.example.ui.components.SoftPhoneCallIcon(
                                            size = 21.dp,
                                            color = colors.text
                                        )
                                    }
                                }

                                Box {
                                    IconButton(
                                        onClick = { showTopMenu = true },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        com.example.ui.components.SoftThreeDotsIcon(size = 18.dp, color = colors.text)
                                    }
                                DropdownMenu(
                                    expanded = showTopMenu,
                                    onDismissRequest = { showTopMenu = false },
                                    shape = RoundedCornerShape(20.dp),
                                    containerColor = colors.surface,
                                    shadowElevation = 10.dp,
                                    modifier = Modifier
                                        .widthIn(min = 200.dp)
                                        .border(1.dp, colors.hairline, RoundedCornerShape(20.dp))
                                ) {
                                    if (partnerUserId.isNotBlank()) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (isPartnerBlockedLocally) "Unblock user" else "Block user",
                                                    color = Color(0xFFEF4444),
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            },
                                            leadingIcon = {
                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(Color(0xFFEF4444).copy(alpha = 0.12f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    com.example.ui.components.SoftBlockIcon(size = 17.dp, color = Color(0xFFEF4444))
                                                }
                                            },
                                            onClick = {
                                                showTopMenu = false
                                                if (isPartnerBlockedLocally) {
                                                    coroutineScope.launch {
                                                        val res = BlockRepository.unblockUser(context, partnerUserId)
                                                        res.onSuccess {
                                                            isChatBlocked = false
                                                            Toast.makeText(context, "$partnerName unblocked", Toast.LENGTH_SHORT).show()
                                                        }.onFailure { err ->
                                                            Toast.makeText(context, err.message ?: "Could not unblock user.", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                } else {
                                                    showBlockConfirmDialog = true
                                                }
                                            }
                                        )
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                            thickness = 0.6.dp,
                                            color = colors.hairline
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Report",
                                                color = Color(0xFFEF4444),
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        },
                                        leadingIcon = {
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color(0xFFEF4444).copy(alpha = 0.12f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                com.example.ui.components.SoftShieldIcon(size = 17.dp, color = Color(0xFFEF4444))
                                            }
                                        },
                                        onClick = {
                                            showTopMenu = false
                                            showReportUserDialog = true
                                        }
                                    )
                                }
                            }
                            }
                            Box(Modifier.fillMaxWidth().height(0.6.dp).background(colors.hairline))
                        }
                    }
                }
            },
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface)
                        .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                ) {
                    if (isChatBlocked || isPartnerBlockedLocally) {
                        Surface(
                            color = colors.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Text(
                                text = USER_BLOCKED_ERROR_MESSAGE,
                                color = colors.textSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    } else {
                    ChatInputBar(
                        text = inputText,
                        onTextChange = {
                            inputText = it
                            if (isEmojiPickerOpen && it.isNotEmpty()) {
                                isEmojiPickerOpen = false
                            }
                            if (it.isNotEmpty() && appFlags.chatAblyEnabled && !isChatBlocked && !isPartnerBlockedLocally && !ghostState.active) {
                                com.example.realtime.AblyManager.sendTyping(context, partnerUserId)
                            }
                        },
                        onSend = {
                            if (inputText.isNotBlank()) {
                                val reply = replyingToMessage
                                val storyQuote = pendingStoryQuote
                                val rawTextToSend = inputText
                                val quotedPayload = if (storyQuote != null && reply == null) {
                                    val storyPrefix = context.getString(com.example.R.string.story_reply_prefix)
                                    "[$storyPrefix: ${storyQuote.preview.take(48)}]\n$rawTextToSend"
                                } else {
                                    rawTextToSend
                                }
                                val tapMs = ChatTimingTracker.nowMs()
                                ensureVaultUnlocked {
                                    inputText = ""
                                    replyingToMessage = null
                                    pendingStoryQuote = null
                                    isEmojiPickerOpen = false
                                    val activeConvId = conversationId.ifBlank { "dm_pending_$partnerUserId" }
                                    EncryptedChatRepository.enqueueSendMessage(
                                        context = context,
                                        conversationId = activeConvId,
                                        recipientUserId = partnerUserId,
                                        recipientName = partnerName,
                                        recipientAvatar = partnerAvatarUrl,
                                        text = quotedPayload,
                                        replyToText = reply?.text ?: storyQuote?.preview?.take(60),
                                        replyToSender = when {
                                            reply != null -> if (reply.isOutgoing) "You" else partnerName
                                            storyQuote != null -> "${storyQuote.authorName}'s Story"
                                            else -> null
                                        },
                                        tapElapsedMs = tapMs
                                    )
                                    if (timelineItems.isNotEmpty()) {
                                        coroutineScope.launch {
                                            listState.animateScrollToItem(timelineItems.size - 1)
                                        }
                                    }
                                }
                            }
                        },
                        onAttach = {
                            isEmojiPickerOpen = false
                            showAttachmentChooser = true
                        },
                        onEmojiToggle = {
                            isEmojiPickerOpen = !isEmojiPickerOpen
                        },
                        isEmojiOpen = isEmojiPickerOpen,
                        showAiButton = isAiConsentGranted,
                        onAi = { showAiAssistSheet = true },
                        topSlot = if (replyingToMessage != null || pendingStoryQuote != null || isPreparingMediaLabel != null) {
                            {
                                Column {
                                    if (isPreparingMediaLabel != null) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = colors.accentIn
                                            )
                                            Text(
                                                text = isPreparingMediaLabel ?: "",
                                                color = colors.textSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                    if (replyingToMessage != null) {
                                        ReplyPreviewStrip(
                                            title = if (replyingToMessage!!.isOutgoing) "You" else partnerName,
                                            preview = ChatAnimatedStickers.readableLabel(replyingToMessage!!.text).take(60),
                                            onClose = { replyingToMessage = null }
                                        )
                                    } else if (pendingStoryQuote != null) {
                                        ReplyPreviewStrip(
                                            title = "${pendingStoryQuote!!.authorName}'s Story",
                                            preview = pendingStoryQuote!!.preview.take(60),
                                            onClose = { pendingStoryQuote = null }
                                        )
                                    }
                                }
                            }
                        } else null,
                        recording = if (voiceRecorder.isRecording) {
                            {
                                RecordingBar(
                                    elapsedMs = voiceRecorder.elapsedMs,
                                    amplitudes = voiceRecorder.liveAmplitudes.toList(),
                                    slideProgress = 0f,
                                    locked = false,
                                    onCancel = { voiceRecorder.cancel() },
                                    onSend = {
                                        val result = voiceRecorder.stop()
                                        if (result != null && result.bytes.isNotEmpty()) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val tapMs = ChatTimingTracker.nowMs()
                                            ensureVaultUnlocked {
                                                val activeConvId = conversationId.ifBlank { "dm_pending_$partnerUserId" }
                                                EncryptedChatRepository.enqueueSendMediaMessage(
                                                    context = context,
                                                    conversationId = activeConvId,
                                                    recipientUserId = partnerUserId,
                                                    recipientName = partnerName,
                                                    recipientAvatar = partnerAvatarUrl,
                                                    rawBytes = result.bytes,
                                                    messageType = "voice",
                                                    mimeType = "audio/mp4",
                                                    durationSeconds = (result.durationMs / 1000).toInt().coerceAtLeast(1),
                                                    tapElapsedMs = tapMs
                                                )
                                                if (timelineItems.isNotEmpty()) {
                                                    coroutineScope.launch {
                                                        listState.animateScrollToItem(timelineItems.size - 1)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                        } else null,
                        micButton = {
                            MicHoldButton(
                                isRecording = voiceRecorder.isRecording,
                                onClick = {
                                    val hasPermission = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!voiceRecorder.isRecording) {
                                        if (hasPermission) {
                                            voiceRecorder.start()
                                        } else {
                                            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    } else {
                                        val result = voiceRecorder.stop()
                                        if (result != null && result.bytes.isNotEmpty()) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val tapMs = ChatTimingTracker.nowMs()
                                            ensureVaultUnlocked {
                                                val activeConvId = conversationId.ifBlank { "dm_pending_$partnerUserId" }
                                                EncryptedChatRepository.enqueueSendMediaMessage(
                                                    context = context,
                                                    conversationId = activeConvId,
                                                    recipientUserId = partnerUserId,
                                                    recipientName = partnerName,
                                                    recipientAvatar = partnerAvatarUrl,
                                                    rawBytes = result.bytes,
                                                    messageType = "voice",
                                                    mimeType = "audio/mp4",
                                                    durationSeconds = (result.durationMs / 1000).toInt().coerceAtLeast(1),
                                                    tapElapsedMs = tapMs
                                                )
                                                if (timelineItems.isNotEmpty()) {
                                                    coroutineScope.launch {
                                                        listState.animateScrollToItem(timelineItems.size - 1)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    )

                    // Fluent Emoji Picker Drawer
                    AnimatedVisibility(
                        visible = isEmojiPickerOpen,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        FluentEmojiPicker(
                            onEmojiSelect = { emoji ->
                                inputText += emoji
                                if (appFlags.chatAblyEnabled && !isChatBlocked && !isPartnerBlockedLocally && !ghostState.active) {
                                    com.example.realtime.AblyManager.sendTyping(context, partnerUserId)
                                }
                            },
                            onBackspace = {
                                if (inputText.isNotEmpty()) {
                                    val lastCharCount = Character.charCount(inputText.codePointBefore(inputText.length))
                                    inputText = inputText.dropLast(lastCharCount)
                                }
                            },
                            onAnimatedStickerSelect = { sticker ->
                                val reply = replyingToMessage
                                val tapMs = ChatTimingTracker.nowMs()
                                ensureVaultUnlocked {
                                    replyingToMessage = null
                                    isEmojiPickerOpen = false
                                    val activeConvId = conversationId.ifBlank { "dm_pending_$partnerUserId" }
                                    EncryptedChatRepository.enqueueSendMessage(
                                        context = context,
                                        conversationId = activeConvId,
                                        recipientUserId = partnerUserId,
                                        recipientName = partnerName,
                                        recipientAvatar = partnerAvatarUrl,
                                        text = ChatAnimatedStickers.encode(sticker),
                                        replyToText = reply?.text,
                                        replyToSender = if (reply != null) {
                                            if (reply.isOutgoing) "You" else partnerName
                                        } else null,
                                        tapElapsedMs = tapMs
                                    )
                                    if (timelineItems.isNotEmpty()) {
                                        coroutineScope.launch {
                                            listState.animateScrollToItem(timelineItems.size - 1)
                                        }
                                    }
                                }
                            }
                        )
                    }
                    }
                }
            },
            containerColor = colors.wallpaper
        ) { paddingValues ->
            val myCosmetics by com.example.store.CosmeticsManager.myCosmetics.collectAsState()
            val myChatBgConfig = remember(myCosmetics) {
                myCosmetics?.chat_bg?.config?.let {
                    runCatching { com.example.store.CosmeticsConfigParser.parseChatBg(it) }.getOrNull()
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                if (myChatBgConfig != null) {
                    com.example.store.ChatBackground(config = myChatBgConfig, isDark = colors.isDark, modifier = Modifier.fillMaxSize())
                } else {
                    TelegramAmbientWallpaper(colors = colors, modifier = Modifier.fillMaxSize())
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    itemsIndexed(
                        items = timelineItems,
                        key = { _, item -> item.id }
                    ) { _, item ->
                        when (item) {
                            is DmTimelineItem.DateHeader -> {
                                DateChip(text = item.label)
                            }
                            is DmTimelineItem.SecurityHeader -> {
                                SecurityNotice(text = item.text)
                            }
                            is DmTimelineItem.MediaAlbumItem -> {
                                val firstMsg = item.messages.first()
                                val isOutgoing = firstMsg.isOutgoing
                                val flashAlpha = flashAnimatables[firstMsg.id]?.value ?: 0f
                                val isSelected = item.messages.any { selectedMessageIds.contains(it.id) }
                                val failedMsgInAlbum = item.messages.firstOrNull { it.status == LocalMessageStatus.FAILED }
                                val status = if (!isOutgoing) {
                                    null
                                } else {
                                    when {
                                        failedMsgInAlbum != null -> MessageStatus.Failed
                                        item.messages.any { it.status == LocalMessageStatus.SENDING } -> MessageStatus.Sending
                                        readReceiptsEnabled && item.messages.all { it.status == LocalMessageStatus.READ } -> MessageStatus.Read
                                        item.messages.all {
                                            it.status == LocalMessageStatus.DELIVERED || it.status == LocalMessageStatus.READ
                                        } -> MessageStatus.Delivered
                                        else -> MessageStatus.Sent
                                    }
                                }
                                val itemKey = firstMsg.clientId?.takeIf { it.isNotBlank() } ?: firstMsg.id
                                val isNewItem = remember(itemKey) { hasInitialHistoryLoaded && seenBubbleKeys.add(itemKey) }
                                SideEffect {
                                    if (BuildConfig.DEBUG && isOutgoing) {
                                        item.messages.forEach { m ->
                                            ChatTimingTracker.markBubbleShown("DM", m.clientId ?: m.id)
                                        }
                                    }
                                }

                                AnimatedBubbleEntrance(animateEntrance = isNewItem, outgoing = isOutgoing) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (isSelectionMode) {
                                                Modifier.clickable {
                                                    val albumIds = item.messages.map { it.id }
                                                    if (isSelected) selectedMessageIds.removeAll(albumIds)
                                                    else albumIds.forEach { if (!selectedMessageIds.contains(it)) selectedMessageIds.add(it) }
                                                }
                                            } else Modifier
                                        )
                                        .padding(
                                            start = if (isSelectionMode) 10.dp else if (isOutgoing) 48.dp else 12.dp,
                                            end = if (isOutgoing) 12.dp else 48.dp,
                                            top = if (item.position == GroupPosition.First || item.position == GroupPosition.Single) 6.dp else 2.dp,
                                            bottom = 2.dp
                                        ),
                                    horizontalArrangement = if (isSelectionMode) Arrangement.Start else if (isOutgoing) Arrangement.End else Arrangement.Start,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    if (isSelectionMode) {
                                        SelectionCheckBadge(
                                            selected = isSelected,
                                            modifier = Modifier
                                                .align(Alignment.CenterVertically)
                                                .padding(end = 8.dp)
                                        )
                                        if (isOutgoing) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                    val displayPartnerAvatar = resolvedAvatarUrl.ifBlank { partnerAvatarUrl }
                                    if (!isOutgoing) {
                                        if (item.isLastInGroup) {
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(colors.accentIn.copy(alpha = 0.2f))
                                                    .clickable(enabled = partnerUserId.isNotBlank()) { showPartnerProfile = true },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (!displayPartnerAvatar.isNullOrBlank()) {
                                                    AsyncImage(
                                                        model = displayPartnerAvatar,
                                                        contentDescription = "View $partnerName profile",
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentScale = ContentScale.Crop
                                                    )
                                                } else {
                                                    Text(
                                                        text = partnerName.take(1).uppercase(),
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = colors.accentIn
                                                    )
                                                }
                                            }
                                        } else {
                                            Spacer(modifier = Modifier.size(28.dp))
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }

                                    Column(
                                        horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start
                                    ) {
                                        if (!isOutgoing && (item.position == GroupPosition.Single || item.position == GroupPosition.First)) {
                                            SenderName(
                                                name = partnerName,
                                                userId = partnerUserId,
                                                modifier = Modifier
                                                    .padding(start = 4.dp, bottom = 2.dp)
                                                    .clickable(enabled = partnerUserId.isNotBlank()) { showPartnerProfile = true }
                                            )
                                        }

                                        MessageBubble(
                                            outgoing = isOutgoing,
                                            position = item.position,
                                            highlighted = flashAlpha > 0f,
                                            selected = isSelected,
                                            contentPadding = PaddingValues(2.dp)
                                        ) {
                                            TelegramMediaAlbumContent(
                                                photos = item.photos,
                                                outgoing = isOutgoing,
                                                position = item.position,
                                                status = status,
                                                replyQuote = if (!firstMsg.replyToText.isNullOrBlank()) {
                                                    {
                                                        ReplyQuote(
                                                            sender = firstMsg.replyToSender ?: "Reply",
                                                            preview = firstMsg.replyToText,
                                                            outgoing = isOutgoing,
                                                            onClick = {
                                                                val replyKey = firstMsg.replyToText.orEmpty()
                                                                val targetIdx = timelineItems.indexOfFirst { tl ->
                                                                    when (tl) {
                                                                        is DmTimelineItem.MessageItem -> tl.message.text == replyKey
                                                                        is DmTimelineItem.MediaAlbumItem -> tl.messages.any { m ->
                                                                            m.text == replyKey ||
                                                                                (replyKey == "📷 Photo" && isDmImageText(m.text)) ||
                                                                                (replyKey.startsWith("📷 ") && parseDmPhotoNode(m.id, m.text, m.timestamp, isOutgoing).caption == replyKey.removePrefix("📷 ").trim())
                                                                        }
                                                                        else -> false
                                                                    }
                                                                }
                                                                if (targetIdx != -1) {
                                                                    val flashTargetId = when (val found = timelineItems[targetIdx]) {
                                                                        is DmTimelineItem.MessageItem -> found.message.id
                                                                        is DmTimelineItem.MediaAlbumItem -> found.messages.first().id
                                                                        else -> null
                                                                    }
                                                                    coroutineScope.launch {
                                                                        listState.animateScrollToItem(targetIdx)
                                                                        if (flashTargetId != null) flashMessage(flashTargetId)
                                                                    }
                                                                }
                                                            }
                                                        )
                                                    }
                                                } else null,
                                                onPhotoClick = { _, photo ->
                                                    val clickedMsg = item.messages.find { it.id == photo.id } ?: firstMsg
                                                    if (isSelectionMode) {
                                                        val clickedId = photo.id
                                                        if (selectedMessageIds.contains(clickedId)) selectedMessageIds.remove(clickedId)
                                                        else selectedMessageIds.add(clickedId)
                                                    } else if (clickedMsg.status == LocalMessageStatus.FAILED) {
                                                        failedMessageForSheet = clickedMsg
                                                    } else if (failedMsgInAlbum != null) {
                                                        failedMessageForSheet = failedMsgInAlbum
                                                    } else {
                                                        val idx = allMediaItems.indexOfFirst { it.id == photo.id }
                                                        if (idx >= 0) activeMediaViewerIndex = idx
                                                    }
                                                },
                                                onPhotoLongPress = { photo ->
                                                    if (!isSelectionMode) {
                                                        selectedMessageForMenu = item.messages.find { it.id == photo.id } ?: firstMsg
                                                    }
                                                },
                                                onDownloadClick = { photo ->
                                                    coroutineScope.launch {
                                                        val res = EncryptedChatRepository.downloadDmMediaOnDemand(context, photo.id)
                                                        if (res.isFailure) {
                                                            Toast.makeText(context, res.exceptionOrNull()?.message ?: "Photo still unavailable", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                }
                                            )
                                        }

                                        if (item.reactions.isNotEmpty()) {
                                            ReactionRow(
                                                reactions = item.reactions,
                                                onClick = { emoji ->
                                                    val isMine = item.reactions.any { it.emoji == emoji && it.mine }
                                                    coroutineScope.launch {
                                                        val res = EncryptedChatRepository.sendDmReaction(
                                                            context = context,
                                                            conversationId = conversationId,
                                                            recipientUserId = partnerUserId,
                                                            targetMessageId = firstMsg.id,
                                                            emoji = emoji,
                                                            op = if (isMine) "remove" else "set"
                                                        )
                                                        if (res.isFailure) {
                                                            Toast.makeText(context, res.exceptionOrNull()?.message ?: "Could not update reaction", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.padding(top = 2.dp)
                                            )
                                        }
                                    }
                                }
                                }
                            }
                            is DmTimelineItem.MessageItem -> {
                                val msg = item.message
                                val isOutgoing = msg.isOutgoing
                                val flashAlpha = flashAnimatables[msg.id]?.value ?: 0f
                                val isSelected = selectedMessageIds.contains(msg.id)
                                val status = mapDmStatus(msg, readReceiptsEnabled)
                                val itemKey = msg.clientId?.takeIf { it.isNotBlank() } ?: msg.id
                                val isNewItem = remember(itemKey) { hasInitialHistoryLoaded && seenBubbleKeys.add(itemKey) }
                                SideEffect {
                                    if (BuildConfig.DEBUG && isOutgoing) {
                                        ChatTimingTracker.markBubbleShown("DM", msg.clientId ?: msg.id)
                                    }
                                }

                                val isOnlyEmojis = emojiOnlyCount(msg.text.trim())
                                val parsedSticker = ChatAnimatedStickers.parse(msg.text)
                                val displayPartnerAvatar = resolvedAvatarUrl.ifBlank { partnerAvatarUrl }

                                AnimatedBubbleEntrance(animateEntrance = isNewItem, outgoing = isOutgoing) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (isSelectionMode) {
                                                Modifier.clickable {
                                                    if (isSelected) selectedMessageIds.remove(msg.id)
                                                    else selectedMessageIds.add(msg.id)
                                                }
                                            } else Modifier
                                        )
                                        .padding(
                                            start = if (isSelectionMode) 10.dp else if (isOutgoing) 48.dp else 12.dp,
                                            end = if (isOutgoing) 12.dp else 48.dp,
                                            top = if (item.position == GroupPosition.First || item.position == GroupPosition.Single) 6.dp else 2.dp,
                                            bottom = 2.dp
                                        ),
                                    horizontalArrangement = if (isSelectionMode) Arrangement.Start else if (isOutgoing) Arrangement.End else Arrangement.Start,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    if (isSelectionMode) {
                                        SelectionCheckBadge(
                                            selected = isSelected,
                                            modifier = Modifier
                                                .align(Alignment.CenterVertically)
                                                .padding(end = 8.dp)
                                        )
                                        if (isOutgoing) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                    // 28dp Avatar only beside last message of group
                                    if (!isOutgoing) {
                                        if (item.isLastInGroup) {
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(colors.accentIn.copy(alpha = 0.2f))
                                                    .clickable(enabled = partnerUserId.isNotBlank()) { showPartnerProfile = true },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (!displayPartnerAvatar.isNullOrBlank()) {
                                                    AsyncImage(
                                                        model = displayPartnerAvatar,
                                                        contentDescription = "View $partnerName profile",
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentScale = ContentScale.Crop
                                                    )
                                                } else {
                                                    Text(
                                                        text = partnerName.take(1).uppercase(),
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = colors.accentIn
                                                    )
                                                }
                                            }
                                        } else {
                                            Spacer(modifier = Modifier.size(28.dp))
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }

                                    Column(
                                        horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start
                                    ) {
                                        // Sender name on first incoming message of group
                                        if (!isOutgoing && (item.position == GroupPosition.Single || item.position == GroupPosition.First)) {
                                            SenderName(
                                                name = partnerName,
                                                userId = partnerUserId,
                                                modifier = Modifier
                                                    .padding(start = 4.dp, bottom = 2.dp)
                                                    .clickable(enabled = partnerUserId.isNotBlank()) { showPartnerProfile = true }
                                            )
                                        }

                                        val bubbleModifier = Modifier
                                            .pointerInput(msg.id, msg.status, isSelectionMode) {
                                                detectTapGestures(
                                                    onLongPress = {
                                                        if (!isSelectionMode) {
                                                            selectedMessageForMenu = msg
                                                        }
                                                    },
                                                    onTap = {
                                                        if (isSelectionMode) {
                                                            if (isSelected) selectedMessageIds.remove(msg.id)
                                                            else selectedMessageIds.add(msg.id)
                                                        } else if (msg.status == LocalMessageStatus.FAILED) {
                                                            failedMessageForSheet = msg
                                                        }
                                                    }
                                                )
                                            }

                                        if (isOnlyEmojis in 1..3) {
                                            EmojiOnlyMessage(
                                                emoji = msg.text.trim(),
                                                count = isOnlyEmojis,
                                                time = formatChatTime(msg.timestamp),
                                                outgoing = isOutgoing,
                                                status = status,
                                                modifier = bubbleModifier
                                            )
                                        } else if (parsedSticker != null) {
                                            Column(
                                                modifier = bubbleModifier.padding(vertical = 2.dp),
                                                horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start
                                            ) {
                                                AnimatedStickerGraphic(
                                                    sticker = parsedSticker.sticker,
                                                    size = 124.dp,
                                                    emojiFontSizeSp = 52
                                                )
                                                MessageMeta(
                                                    time = formatChatTime(msg.timestamp),
                                                    outgoing = isOutgoing,
                                                    status = status,
                                                    modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp)
                                                )
                                            }
                                        } else {
                                            MessageBubble(
                                                outgoing = isOutgoing,
                                                position = item.position,
                                                highlighted = flashAlpha > 0f,
                                                selected = isSelected,
                                                modifier = bubbleModifier
                                            ) {
                                                // Reply quote
                                                if (!msg.replyToText.isNullOrBlank()) {
                                                    ReplyQuote(
                                                        sender = msg.replyToSender ?: "Reply",
                                                        preview = ChatAnimatedStickers.readableLabel(msg.replyToText),
                                                        outgoing = isOutgoing,
                                                        onClick = {
                                                            val replyKey = msg.replyToText.orEmpty()
                                                            val targetIdx = timelineItems.indexOfFirst { tl ->
                                                                when (tl) {
                                                                    is DmTimelineItem.MessageItem -> tl.message.text == replyKey
                                                                    is DmTimelineItem.MediaAlbumItem -> tl.messages.any { m ->
                                                                        m.text == replyKey ||
                                                                            (replyKey == "📷 Photo" && isDmImageText(m.text)) ||
                                                                            (replyKey.startsWith("📷 ") && parseDmPhotoNode(m.id, m.text, m.timestamp, isOutgoing).caption == replyKey.removePrefix("📷 ").trim())
                                                                    }
                                                                    else -> false
                                                                }
                                                            }
                                                            if (targetIdx != -1) {
                                                                val flashTargetId = when (val found = timelineItems[targetIdx]) {
                                                                    is DmTimelineItem.MessageItem -> found.message.id
                                                                    is DmTimelineItem.MediaAlbumItem -> found.messages.first().id
                                                                    else -> null
                                                                }
                                                                coroutineScope.launch {
                                                                    listState.animateScrollToItem(targetIdx)
                                                                    if (flashTargetId != null) flashMessage(flashTargetId)
                                                                }
                                                            }
                                                        }
                                                    )
                                                }

                                                val rawText = msg.text
                                                when {
                                                    msg.messageType == "voice" || rawText.startsWith("[voice]") -> {
                                                        val path = msg.localMediaPath?.takeIf { it.isNotBlank() }
                                                            ?: rawText.removePrefix("[voice]").substringBefore("|")
                                                        val durationSec = rawText.substringAfter("|", "0").toIntOrNull()
                                                            ?: (msg.mediaDurationSec ?: 0)
                                                        val dlState = msg.mediaDownloadState
                                                        val hasValidLocal = path.isNotBlank() && path != "downloading..." && !path.startsWith("⚠️") &&
                                                            File(path.removePrefix("file://")).let { it.exists() && it.length() > 0L }
                                                        val isExpiredVoice = !hasValidLocal && dlState == com.example.db.DmMediaDownloadState.EXPIRED
                                                        val isFailedVoice = !hasValidLocal && dlState == com.example.db.DmMediaDownloadState.FAILED
                                                        val isDownloadingState = !hasValidLocal && dlState == com.example.db.DmMediaDownloadState.DOWNLOADING
                                                        val isPlayingThis = voicePlayer.currentPlayingId == msg.id && voicePlayer.isPlaying
                                                        var isDownloadingVoice by remember(msg.id) { mutableStateOf(false) }

                                                        fun playOrFetchVoice(seekFrac: Float? = null) {
                                                            if (isExpiredVoice) {
                                                                Toast.makeText(
                                                                    context,
                                                                    msg.mediaFailReason ?: "Media expired. Ask them to send it again.",
                                                                    Toast.LENGTH_SHORT
                                                                ).show()
                                                                return
                                                            }
                                                            if (!hasValidLocal) {
                                                                if (isDownloadingVoice) return
                                                                isDownloadingVoice = true
                                                                coroutineScope.launch {
                                                                    val dl = EncryptedChatRepository.downloadDmMediaOnDemand(context, msg.id)
                                                                    isDownloadingVoice = false
                                                                    dl.onSuccess { localUri ->
                                                                        voicePlayer.playOrPause(
                                                                            messageId = msg.id,
                                                                            audioSource = localUri,
                                                                            fallbackDurationMs = durationSec * 1000L,
                                                                            seekFraction = seekFrac,
                                                                            onError = { err -> Toast.makeText(context, err, Toast.LENGTH_SHORT).show() }
                                                                        )
                                                                    }.onFailure { err ->
                                                                        Toast.makeText(context, err.message ?: "Audio still downloading", Toast.LENGTH_SHORT).show()
                                                                    }
                                                                }
                                                            } else {
                                                                voicePlayer.playOrPause(
                                                                    messageId = msg.id,
                                                                    audioSource = path,
                                                                    fallbackDurationMs = durationSec * 1000L,
                                                                    seekFraction = seekFrac,
                                                                    onError = { err ->
                                                                        coroutineScope.launch {
                                                                            val dl = EncryptedChatRepository.downloadDmMediaOnDemand(context, msg.id)
                                                                            dl.onSuccess { localUri ->
                                                                                voicePlayer.playOrPause(
                                                                                    messageId = msg.id,
                                                                                    audioSource = localUri,
                                                                                    fallbackDurationMs = durationSec * 1000L,
                                                                                    seekFraction = seekFrac,
                                                                                    onError = { e2 -> Toast.makeText(context, e2, Toast.LENGTH_SHORT).show() }
                                                                                )
                                                                            }.onFailure {
                                                                                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                                                            }
                                                                        }
                                                                    }
                                                                )
                                                            }
                                                        }

                                                        Column {
                                                            VoiceNoteContent(
                                                                outgoing = isOutgoing,
                                                                amplitudes = remember(msg.id) { List(48) { (40 + (it * 7) % 180) } },
                                                                durationMs = durationSec * 1000L,
                                                                positionMs = if (voicePlayer.currentPlayingId == msg.id) voicePlayer.positionMs else 0L,
                                                                isPlaying = isPlayingThis,
                                                                isLoading = isDownloadingVoice || isDownloadingState || (voicePlayer.currentPlayingId == msg.id && voicePlayer.isLoading),
                                                                isUnread = !isOutgoing && !voicePlayer.hasPlayed(msg.id),
                                                                speed = voicePlayer.speed,
                                                                onPlayPause = { playOrFetchVoice(null) },
                                                                onSeek = { seekFrac -> playOrFetchVoice(seekFrac) },
                                                                onSpeedClick = { voicePlayer.cycleSpeed() }
                                                            )
                                                            if (!hasValidLocal && (isExpiredVoice || isFailedVoice || isDownloadingState)) {
                                                                Text(
                                                                    text = when {
                                                                        isExpiredVoice -> msg.mediaFailReason ?: "Media expired. Ask them to send it again."
                                                                        isFailedVoice -> "Failed. Tap to retry"
                                                                        else -> "Downloading..."
                                                                    },
                                                                    color = if (isFailedVoice) colors.danger else if (isOutgoing) colors.textSecondaryOut else colors.textSecondary,
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.Medium,
                                                                    modifier = Modifier.padding(top = 3.dp, start = 52.dp)
                                                                )
                                                            }
                                                        }
                                                    }

                                                    msg.messageType == "video" || rawText.startsWith("[vid]") -> {
                                                        val videoSpec = parseDmVideoSpec(msg)
                                                        VideoAttachmentBubble(
                                                            localPath = videoSpec.localPath,
                                                            durationSec = videoSpec.durationSec,
                                                            caption = videoSpec.caption,
                                                            timeText = formatChatTime(msg.timestamp),
                                                            outgoing = isOutgoing,
                                                            status = status,
                                                            downloadState = videoSpec.downloadState,
                                                            failReason = videoSpec.failReason,
                                                            onPlayClick = {
                                                                if (isSelectionMode) {
                                                                    if (isSelected) selectedMessageIds.remove(msg.id)
                                                                    else selectedMessageIds.add(msg.id)
                                                                } else {
                                                                    val idx = allMediaItems.indexOfFirst { it.id == msg.id }
                                                                    if (idx >= 0) {
                                                                        activeMediaViewerIndex = idx
                                                                    }
                                                                }
                                                            },
                                                            onDownloadClick = {
                                                                coroutineScope.launch {
                                                                    val dl = EncryptedChatRepository.downloadDmMediaOnDemand(context, msg.id)
                                                                    if (dl.isFailure) {
                                                                        Toast.makeText(context, dl.exceptionOrNull()?.message ?: "Could not load video", Toast.LENGTH_SHORT).show()
                                                                    }
                                                                }
                                                            },
                                                            onLongPress = {
                                                                if (!isSelectionMode) {
                                                                    selectedMessageForMenu = msg
                                                                }
                                                            }
                                                        )
                                                    }

                                                    msg.messageType == "audio" || rawText.startsWith("[audio]") -> {
                                                        val audioSpec = parseDmAudioSpec(msg)
                                                        val isPlayingThis = voicePlayer.currentPlayingId == msg.id && voicePlayer.isPlaying
                                                        var isDownloadingAudio by remember(msg.id) { mutableStateOf(false) }
                                                        AudioAttachmentBubble(
                                                            title = audioSpec.title,
                                                            durationMs = audioSpec.durationSec * 1000L,
                                                            positionMs = if (voicePlayer.currentPlayingId == msg.id) voicePlayer.positionMs else 0L,
                                                            isPlaying = isPlayingThis,
                                                            isLoading = isDownloadingAudio || (voicePlayer.currentPlayingId == msg.id && voicePlayer.isLoading),
                                                            speed = voicePlayer.speed,
                                                            outgoing = isOutgoing,
                                                            downloadState = audioSpec.downloadState,
                                                            failReason = audioSpec.failReason,
                                                            hasLocalFile = !audioSpec.localPath.isNullOrBlank(),
                                                            onPlayPause = {
                                                                val src = audioSpec.localPath ?: return@AudioAttachmentBubble
                                                                voicePlayer.playOrPause(
                                                                    messageId = msg.id,
                                                                    audioSource = src,
                                                                    fallbackDurationMs = audioSpec.durationSec * 1000L,
                                                                    onError = { err -> Toast.makeText(context, err, Toast.LENGTH_SHORT).show() }
                                                                )
                                                            },
                                                            onDownloadClick = {
                                                                if (isDownloadingAudio) return@AudioAttachmentBubble
                                                                isDownloadingAudio = true
                                                                coroutineScope.launch {
                                                                    val dl = EncryptedChatRepository.downloadDmMediaOnDemand(context, msg.id)
                                                                    isDownloadingAudio = false
                                                                    dl.onFailure { err ->
                                                                        Toast.makeText(context, err.message ?: "Could not load audio", Toast.LENGTH_SHORT).show()
                                                                    }
                                                                }
                                                            },
                                                            onSpeedClick = { voicePlayer.cycleSpeed() }
                                                        )
                                                    }

                                                    rawText.startsWith("[img]") || rawText.startsWith("[imgs]") -> {
                                                        val singleNode = parseDmPhotoNode(
                                                            id = msg.id,
                                                            rawText = msg.text,
                                                            timestamp = msg.timestamp,
                                                            isOutgoing = isOutgoing,
                                                            downloadState = msg.mediaDownloadState,
                                                            failReason = msg.mediaFailReason
                                                        )
                                                        TelegramMediaAlbumContent(
                                                            photos = listOf(singleNode),
                                                            outgoing = isOutgoing,
                                                            position = item.position,
                                                            status = status,
                                                            onPhotoClick = { _, _ ->
                                                                if (isSelectionMode) {
                                                                    if (isSelected) selectedMessageIds.remove(msg.id)
                                                                    else selectedMessageIds.add(msg.id)
                                                                } else {
                                                                    val idx = allMediaItems.indexOfFirst { it.id == msg.id }
                                                                    if (idx >= 0) activeMediaViewerIndex = idx
                                                                }
                                                            },
                                                            onPhotoLongPress = {
                                                                if (!isSelectionMode) selectedMessageForMenu = msg
                                                            },
                                                            onDownloadClick = {
                                                                coroutineScope.launch {
                                                                    val dl = EncryptedChatRepository.downloadDmMediaOnDemand(context, msg.id)
                                                                    if (dl.isFailure) {
                                                                        Toast.makeText(context, dl.exceptionOrNull()?.message ?: "Photo still unavailable", Toast.LENGTH_SHORT).show()
                                                                    }
                                                                }
                                                            }
                                                        )
                                                    }

                                                    else -> {
                                                        val annotated = buildMessageText(
                                                            raw = rawText,
                                                            mentionNames = listOf(partnerName),
                                                            accent = colors.accentIn
                                                        )
                                                        MessageText(
                                                            text = annotated,
                                                            time = formatChatTime(msg.timestamp),
                                                            outgoing = isOutgoing,
                                                            status = status,
                                                    onLongPress = {
                                                        if (!isSelectionMode) {
                                                            selectedMessageForMenu = msg
                                                        }
                                                    },
                                                    onWordClick = { word ->
                                                        if (isSelectionMode) {
                                                            if (isSelected) selectedMessageIds.remove(msg.id)
                                                            else selectedMessageIds.add(msg.id)
                                                            return@MessageText
                                                        }
                                                        if (msg.status == LocalMessageStatus.FAILED) {
                                                            failedMessageForSheet = msg
                                                            return@MessageText
                                                        }
                                                        activeWordLookup = WordLookupState(
                                                            word = word,
                                                            fullSentence = rawText,
                                                            isLoading = true
                                                        )
                                                        coroutineScope.launch {
                                                            val res = CloudAiManager.translateMessage(context, "word_${word.hashCode()}", word, "English")
                                                            res.onSuccess { aiResult ->
                                                                activeWordLookup = activeWordLookup?.copy(
                                                                    translation = aiResult.text,
                                                                    isLoading = false
                                                                )
                                                            }.onFailure {
                                                                activeWordLookup = activeWordLookup?.copy(
                                                                    translation = "Could not translate word",
                                                                    isLoading = false
                                                                )
                                                            }
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }

                                // Reaction Row
                                if (item.reactions.isNotEmpty()) {
                                    ReactionRow(
                                        reactions = item.reactions,
                                        onClick = { emoji ->
                                            val isMine = item.reactions.any { it.emoji == emoji && it.mine }
                                            coroutineScope.launch {
                                                val res = EncryptedChatRepository.sendDmReaction(
                                                    context = context,
                                                    conversationId = conversationId,
                                                    recipientUserId = partnerUserId,
                                                    targetMessageId = msg.id,
                                                    emoji = emoji,
                                                    op = if (isMine) "remove" else "set"
                                                )
                                                if (res.isFailure) {
                                                    Toast.makeText(context, res.exceptionOrNull()?.message ?: "Could not update reaction", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                        }
                        }
                    }
                            }
                        }
                    }

                // Scroll to bottom button
                if (listState.canScrollForward) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 16.dp)
                    ) {
                        ScrollToBottomFab(
                            unread = unreadCount,
                            onClick = {
                                coroutineScope.launch {
                                    if (timelineItems.isNotEmpty()) {
                                        listState.animateScrollToItem(timelineItems.size - 1)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // Long-Press Action Overlay Menu
        if (selectedMessageForMenu != null) {
            val selectedMsg = selectedMessageForMenu!!
            val currentMyReaction = rawReactions.find { it.targetMessageId == selectedMsg.id && it.senderId == currentUserId }?.emoji
            val isImageMsg = isDmImageText(selectedMsg.text)
            val isVideoMsg = selectedMsg.messageType == "video" || selectedMsg.text.startsWith("[vid]")
            val isAudioMsg = selectedMsg.messageType == "audio" || selectedMsg.text.startsWith("[audio]")
            val isVoiceMsg = selectedMsg.messageType == "voice" || selectedMsg.text.startsWith("[voice]")
            val imageNodeForMenu = if (isImageMsg) {
                parseDmPhotoNode(
                    id = selectedMsg.id,
                    rawText = selectedMsg.text,
                    timestamp = selectedMsg.timestamp,
                    isOutgoing = selectedMsg.isOutgoing,
                    downloadState = selectedMsg.mediaDownloadState,
                    failReason = selectedMsg.mediaFailReason
                )
            } else null
            val videoSpecForMenu = if (isVideoMsg) parseDmVideoSpec(selectedMsg) else null
            val audioSpecForMenu = if (isAudioMsg) parseDmAudioSpec(selectedMsg) else null
            val voicePathForMenu = if (isVoiceMsg) {
                (selectedMsg.localMediaPath?.takeIf { it.isNotBlank() }
                    ?: selectedMsg.text.removePrefix("[voice]").substringBefore("|"))
                    .removePrefix("file://")
                    .takeIf { it.isNotBlank() && it != "downloading..." && File(it).exists() }
            } else null

            val canSaveGallery = (imageNodeForMenu != null && imageNodeForMenu.source.isNotBlank()) ||
                (videoSpecForMenu?.localPath != null)
            val isMediaOrVoice = isImageMsg || isVideoMsg || isAudioMsg || isVoiceMsg

            val actionItems = buildList {
                if (canSaveGallery) {
                    add(MessageAction("save_gallery", "Save to Gallery", { ChatIconDownload(tint = colors.text) }))
                }
                add(MessageAction("reply", "Reply", { ChatIconReply(tint = colors.text) }))
                if (!isMediaOrVoice) {
                    add(MessageAction("copy", "Copy Text", { ChatIconCopy(tint = colors.text) }))
                    add(MessageAction("translate", "Translate", { ChatIconTranslate(tint = colors.text) }))
                    add(MessageAction("listen", "Listen", { ChatIconVolume(tint = colors.text) }))
                }
                add(MessageAction("share", "Share", { ChatIconShare(tint = colors.text) }))
                add(MessageAction("select", "Select", { ChatIconCheck(tint = colors.text) }))
                add(MessageAction("delete", "Delete", { ChatIconTrash(tint = colors.danger) }, destructive = true))
            }
            MessageLongPressOverlay(
                myReaction = currentMyReaction,
                actions = actionItems,
                onPickEmoji = { emoji ->
                    val op = if (emoji == currentMyReaction) "remove" else "set"
                    coroutineScope.launch {
                        val res = EncryptedChatRepository.sendDmReaction(
                            context = context,
                            conversationId = conversationId,
                            recipientUserId = partnerUserId,
                            targetMessageId = selectedMsg.id,
                            emoji = emoji,
                            op = op
                        )
                        if (res.isFailure) {
                            Toast.makeText(context, res.exceptionOrNull()?.message ?: "Could not send reaction", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onMoreEmoji = {
                    isEmojiPickerOpen = true
                },
                onAction = { actionId ->
                    when (actionId) {
                        "save_gallery" -> {
                            coroutineScope.launch {
                                val res = if (videoSpecForMenu?.localPath != null) {
                                    ChatMediaSaver.saveVideoToGallery(context, videoSpecForMenu.localPath)
                                } else if (imageNodeForMenu != null && imageNodeForMenu.source.isNotBlank()) {
                                    ChatMediaSaver.saveImageToGallery(context, imageNodeForMenu.source)
                                } else {
                                    Result.failure(IllegalStateException("Media file not downloaded yet"))
                                }
                                Toast.makeText(
                                    context,
                                    res.fold(
                                        onSuccess = { "Saved" },
                                        onFailure = { it.message ?: "Could not save media" }
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        "reply" -> replyingToMessage = selectedMsg
                        "copy" -> {
                            clipboardManager.setText(AnnotatedString(ChatAnimatedStickers.readableLabel(selectedMsg.text)))
                            Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                        }
                        "translate" -> {
                            coroutineScope.launch {
                                val res = CloudAiManager.translateMessage(context, selectedMsg.id, selectedMsg.text, "English")
                                res.onSuccess {
                                    Toast.makeText(context, "Translation: ${it.text}", Toast.LENGTH_LONG).show()
                                }.onFailure {
                                    Toast.makeText(context, "Translation failed: ${it.message}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        "listen" -> {
                            ttsEngine?.speak(selectedMsg.text, TextToSpeech.QUEUE_FLUSH, null, "msg_${selectedMsg.id}")
                        }
                        "share" -> {
                            coroutineScope.launch {
                                when {
                                    imageNodeForMenu != null && imageNodeForMenu.source.isNotBlank() ->
                                        ChatMediaSaver.shareImage(context, imageNodeForMenu.source)
                                    videoSpecForMenu?.localPath != null ->
                                        ChatMediaSaver.shareMediaFile(context, videoSpecForMenu.localPath, "video/mp4", "Share video")
                                    audioSpecForMenu?.localPath != null ->
                                        ChatMediaSaver.shareMediaFile(context, audioSpecForMenu.localPath, selectedMsg.mediaMimeType ?: "audio/mp4", "Share audio")
                                    voicePathForMenu != null ->
                                        ChatMediaSaver.shareMediaFile(context, voicePathForMenu, "audio/mp4", "Share voice note")
                                    else -> {
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, ChatAnimatedStickers.readableLabel(selectedMsg.text))
                                        }
                                        context.startActivity(Intent.createChooser(sendIntent, "Share message"))
                                    }
                                }
                            }
                        }
                        "select" -> {
                            isSelectionMode = true
                            selectedMessageIds.add(selectedMsg.id)
                        }
                        "delete" -> {
                            coroutineScope.launch {
                                EncryptedChatRepository.deleteDmMessage(context, selectedMsg.id)
                                Toast.makeText(context, "Message deleted", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    selectedMessageForMenu = null
                },
                onDismiss = { selectedMessageForMenu = null }
            )
        }

        // Failed message Retry / Delete sheet
        if (failedMessageForSheet != null) {
            val failedTarget = failedMessageForSheet!!
            FailedMessageActionSheet(
                failReason = failedTarget.failReason,
                onRetry = {
                    failedMessageForSheet = null
                    EncryptedChatRepository.retryDmMessage(context, failedTarget.id)
                },
                onDelete = {
                    failedMessageForSheet = null
                    coroutineScope.launch {
                        EncryptedChatRepository.deleteDmMessage(context, failedTarget.id)
                        Toast.makeText(context, "Message deleted", Toast.LENGTH_SHORT).show()
                    }
                },
                onDismiss = { failedMessageForSheet = null }
            )
        }

        // Telegram Pre-Send Photo Review & Caption Sheet
        if (pendingPhotoUris.isNotEmpty()) {
            TelegramPendingMediaDialog(
                uris = pendingPhotoUris,
                recipientLabel = partnerName,
                onDismiss = { pendingPhotoUris = emptyList() },
                onRemoveAt = { removeIdx ->
                    if (removeIdx in pendingPhotoUris.indices) {
                        pendingPhotoUris = pendingPhotoUris.toMutableList().apply { removeAt(removeIdx) }
                    }
                },
                onAddMore = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onSendWithOptions = { urisToSend, captionText, rotations, isHd ->
                    val replySnapshot = replyingToMessage
                    val tapMs = ChatTimingTracker.nowMs()
                    pendingPhotoUris = emptyList()
                    replyingToMessage = null
                    ensureVaultUnlocked {
                        val activeConvId = conversationId.ifBlank { "dm_pending_$partnerUserId" }
                        coroutineScope.launch(Dispatchers.IO) {
                            urisToSend.forEachIndexed { idx, uri ->
                                try {
                                    val bytes = ChatMediaSaver.prepareOutgoingImageBytes(
                                        context = context,
                                        uri = uri,
                                        extraRotationDegrees = rotations[idx] ?: 0,
                                        highQuality = isHd
                                    )
                                    if (bytes != null && bytes.isNotEmpty()) {
                                        EncryptedChatRepository.enqueueSendMediaMessage(
                                            context = context,
                                            conversationId = activeConvId,
                                            recipientUserId = partnerUserId,
                                            recipientName = partnerName,
                                            recipientAvatar = partnerAvatarUrl,
                                            rawBytes = bytes,
                                            messageType = "image",
                                            mimeType = "image/jpeg",
                                            replyToText = if (idx == 0) replySnapshot?.text else null,
                                            replyToSender = if (idx == 0 && replySnapshot != null) {
                                                if (replySnapshot.isOutgoing) "You" else partnerName
                                            } else null,
                                            caption = if (idx == 0) captionText.takeIf { it.isNotBlank() } else null,
                                            tapElapsedMs = tapMs
                                        )
                                    }
                                } catch (e: Exception) {
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(context, "Error preparing photo: ${e.message}", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }
                    }
                }
            )
        }

        if (showAttachmentChooser) {
            ChatAttachmentChooserSheet(
                onPickPhotos = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onPickVideo = {
                    videoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                    )
                },
                onPickAudio = {
                    audioPickerLauncher.launch(arrayOf("audio/*"))
                },
                onDismiss = { showAttachmentChooser = false }
            )
        }

        // Telephoto Full-Screen Media Viewer
        if (activeMediaViewerIndex != null && allMediaItems.isNotEmpty()) {
            TelephotoMediaViewerDialog(
                mediaItems = allMediaItems,
                initialIndex = activeMediaViewerIndex!!.coerceIn(0, allMediaItems.size - 1),
                onDismiss = { activeMediaViewerIndex = null },
                onSave = { item ->
                    coroutineScope.launch {
                        val res = if (item.isVideo) {
                            ChatMediaSaver.saveVideoToGallery(context, item.url)
                        } else {
                            ChatMediaSaver.saveImageToGallery(context, item.url)
                        }
                        Toast.makeText(
                            context,
                            res.fold(
                                onSuccess = { "Saved" },
                                onFailure = { it.message ?: "Could not save media" }
                            ),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onShare = { item ->
                    coroutineScope.launch {
                        if (item.isVideo) {
                            ChatMediaSaver.shareMediaFile(context, item.url, "video/mp4", "Share video")
                        } else {
                            ChatMediaSaver.shareImage(context, item.url)
                        }
                    }
                },
                onDelete = { item ->
                    coroutineScope.launch {
                        EncryptedChatRepository.deleteDmMessage(context, item.id)
                        Toast.makeText(context, if (item.isVideo) "Video deleted" else "Photo deleted", Toast.LENGTH_SHORT).show()
                        if (allMediaItems.size <= 1) {
                            activeMediaViewerIndex = null
                        }
                    }
                }
            )
        }

        // Word Lookup Bottom Sheet
        if (activeWordLookup != null) {
            val lookup = activeWordLookup!!
            ModalBottomSheet(
                onDismissRequest = { activeWordLookup = null },
                containerColor = colors.surface,
                contentColor = colors.text,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChatIconTranslate(tint = colors.accentIn, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(lookup.word, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.text)
                    }

                    if (lookup.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = colors.accentIn)
                    } else if (lookup.translation != null) {
                        Text(lookup.translation, fontSize = 16.sp, color = colors.text)
                    }

                    Button(
                        onClick = {
                            Toast.makeText(context, "Saved '${lookup.word}' to vocabulary", Toast.LENGTH_SHORT).show()
                            activeWordLookup = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.brand, contentColor = colors.onBrand),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save to Vocabulary", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // AI Writing Assist Sheet
        if (showAiAssistSheet) {
            AiWritingAssistBottomSheet(
                initialText = inputText,
                onReplaceText = { enhanced ->
                    inputText = enhanced
                    showAiAssistSheet = false
                },
                onDismiss = { showAiAssistSheet = false }
            )
        }

        // Report User Dialog
        if (showReportUserDialog) {
            val last20ProofMessages = remember(mergedMessages) {
                mergedMessages.takeLast(20).map { msg ->
                    val type = when {
                        msg.text.startsWith("[img]") || msg.text.startsWith("[imgs]") -> "image"
                        msg.text.startsWith("[vid]") || msg.messageType == "video" -> "video"
                        msg.text.startsWith("[audio]") || msg.messageType == "audio" -> "audio"
                        msg.text.startsWith("[voice]") || msg.messageType == "voice" -> "voice"
                        else -> "text"
                    }
                    val textVal = if (type == "text") msg.text else null
                    val isoTime = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                    }.format(java.util.Date(msg.timestamp))
                    mapOf<String, Any?>(
                        "sender" to if (msg.isOutgoing) "me" else "them",
                        "type" to type,
                        "text" to textVal,
                        "sent_at" to isoTime
                    )
                }
            }

            ReportUserDialog(
                reportedUserId = partnerUserId,
                reportedUserName = partnerName,
                contextType = "dm",
                contextId = conversationId.ifBlank { partnerUserId },
                dmProofMessages = last20ProofMessages,
                existingScreenshotUrl = null,
                onDismiss = { showReportUserDialog = false },
                onReportSubmitted = { showReportUserDialog = false }
            )
        }


        if (showBlockConfirmDialog) {
            BlockUserConfirmDialog(
                displayName = partnerName,
                avatarUrl = resolvedAvatarUrl.ifBlank { partnerAvatarUrl },
                isBlocking = isBlockingUser,
                onDismiss = { if (!isBlockingUser) showBlockConfirmDialog = false },
                onConfirm = {
                    isBlockingUser = true
                    coroutineScope.launch {
                        val res = BlockRepository.blockUser(context, partnerUserId)
                        isBlockingUser = false
                        showBlockConfirmDialog = false
                        res.onSuccess {
                            Toast.makeText(context, "$partnerName blocked", Toast.LENGTH_SHORT).show()
                            onBack()
                        }.onFailure { err ->
                            Toast.makeText(context, err.message ?: "Could not block user.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        }
        if (showPartnerProfile && partnerUserId.isNotBlank()) {
            Dialog(
                onDismissRequest = { showPartnerProfile = false },
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false
                )
            ) {
                BackHandler { showPartnerProfile = false }
                com.example.ui.screens.UserProfileFeedScreen(
                    userId = partnerUserId,
                    username = partnerName,
                    profileName = partnerName,
                    avatarUrl = resolvedAvatarUrl.ifBlank { partnerAvatarUrl.orEmpty() },
                    countryCode = resolvedCountryCode.ifBlank { partnerCountryCode.orEmpty() },
                    onBack = { showPartnerProfile = false },
                    onStartChat = { showPartnerProfile = false }
                )
            }
        }
        if (BuildConfig.DEBUG && showAblyDiagnostics) {
            AblyDiagnosticsDialog(
                onDismiss = { showAblyDiagnostics = false }
            )
        }
        }
    }
}
