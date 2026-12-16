package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.AppFlagsRepository
import com.example.BuildConfig
import com.example.realtime.RoomScreenShareManager
import com.example.realtime.ScreenShareNotice
import com.example.realtime.ScreenShareRole
import com.example.games.NumberGuessManager
import com.example.games.RoomGameNotice
import com.example.games.RoomGamePhase
import com.example.games.RoomGameRegistry
import com.example.games.RoomGamesManager
import com.example.ui.components.HostGamesHeaderButton
import com.example.ui.components.HostScreenShareActiveBanner
import com.example.ui.components.HostScreenShareHeaderButton
import com.example.ui.components.NumberGuessGameOverlay
import com.example.ui.components.NumberGuessResultSheet
import com.example.ui.components.NumberGuessRoomBanner
import com.example.ui.components.RoomGameInviteBanner
import com.example.ui.components.RoomGameResultSheet
import com.example.ui.components.RoomGameWaitingCard
import com.example.ui.components.RoomGamesPickerSheet
import com.example.ui.components.SafeShareCountdownDialog
import com.example.ui.components.ViewerBackgroundScreenShareLayer
import com.example.ui.components.ViewerScreenShareBanner
import com.example.ui.components.ViewerScreenShareCleanOverlay
import com.example.ui.components.ViewerScreenShareLiveBar
import com.example.util.RoomShareHelper
import com.example.UpdateVoiceRoomRequest
import com.example.SpeakerRequestInsert
import com.example.SupabaseRoomParticipant
import com.example.ModeratorActionRequest
import com.example.UpdateParticipantMicRequest
import com.example.ReportUserRequest
import com.example.ModerationManager
import com.example.MyModerationStatus
import com.example.ReportMessageSnapshot
import com.example.ReportSpeakerLogItem
import com.example.RoomEndSummaryResponse
import com.example.repository.EncryptedChatRepository
import com.example.repository.GroupChatRepository
import com.example.db.LocalGroupConversation
import com.example.ui.screens.chat.DirectChatScreen
import com.example.ui.screens.chat.GroupFlowContainer
import com.example.ui.screens.home.dialogs.CreateGroupBottomSheet
import com.example.hub.GameHubRepository
import com.example.hub.HubAck
import com.example.hub.HubAvailability
import com.example.hub.HubEmoteEvent
import com.example.hub.HubErrorMapper
import com.example.hub.HubParsers
import com.example.hub.HubProtocolLogic
import com.example.hub.HubState
import com.example.hub.VroomGamePlayer
import com.example.hub.VroomGameState
import com.example.ui.screens.voiceroom.CompactGameChatOverlay
import com.example.ui.screens.voiceroom.EntryAnimationData
import com.example.ui.screens.voiceroom.EntryAnimationManager
import com.example.ui.screens.voiceroom.EntryAnimationOverlay
import com.example.ui.screens.voiceroom.GiftAnimationData
import com.example.ui.screens.voiceroom.GiftAnimationManager
import com.example.ui.screens.voiceroom.GiftAnimationOverlay
import com.example.ui.screens.voiceroom.GiftReceiverUser
import com.example.ui.screens.voiceroom.InRoomFullScreenGameBackdrop
import com.example.ui.screens.voiceroom.InRoomGameBanner
import com.example.ui.screens.voiceroom.InRoomGameMiniBar
import com.example.ui.screens.voiceroom.InRoomGameStage
import com.example.ui.screens.voiceroom.InRoomGameStatusPill
import com.example.ui.screens.voiceroom.InRoomInlinePillState
import com.example.ui.screens.voiceroom.RoomGiftBottomSheet
import com.example.ui.screens.voiceroom.RoomGroupPickerSheet
import com.example.ui.screens.voiceroom.VoiceRoomAttachedGroup
import com.example.ui.screens.voiceroom.YeetalkBottomBar
import com.example.ui.screens.voiceroom.YeetalkCompactSpeakerStrip
import com.example.ui.screens.voiceroom.YeetalkDrawerParticipant
import com.example.ui.screens.voiceroom.YeetalkMoreBottomSheetContent
import com.example.ui.screens.voiceroom.YeetalkParticipantsSideDrawer
import com.example.ui.screens.voiceroom.YeetalkReactionPickerGrid
import com.example.ui.screens.voiceroom.YeetalkRoomTopHeader
import com.example.ui.screens.voiceroom.parseEntryAnimationConfig
import com.google.firebase.auth.FirebaseAuth
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import android.net.Uri
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.*
import com.example.ui.components.FunkyChatIcon
import com.example.ui.components.FunkyDoubleCheckIcon
import com.example.ui.components.FunkyLockIcon
import com.example.ui.components.FunkyPlayIcon
import com.example.ui.components.FunkySendIcon
import com.example.ui.components.FunkyVerticalMoreIcon
import com.example.ui.components.SoftBackIcon
import com.example.ui.components.SoftBellIcon
import com.example.ui.components.SoftCheckIcon
import com.example.ui.components.SoftCloseIcon
import com.example.ui.components.SoftExitIcon
import com.example.ui.components.SoftEyeIcon
import com.example.ui.components.SoftFaceIcon
import com.example.ui.components.SoftForwardArrowIcon
import com.example.ui.components.SoftHeartIcon
import com.example.ui.components.SoftHourglassIcon
import com.example.ui.components.SoftImageIcon
import com.example.ui.components.SoftMicIcon
import com.example.ui.components.SoftMoonIcon
import com.example.ui.components.SoftMusicNoteIcon
import com.example.ui.components.SoftPersonIcon
import com.example.ui.components.SoftPlusIcon
import com.example.ui.components.SoftSearchIcon
import com.example.ui.components.SoftSettingsGearIcon
import com.example.ui.components.SoftShareIcon
import com.example.ui.components.SoftSparkleIcon
import com.example.ui.components.SoftSunIcon
import com.example.ui.components.SoftWarningIcon
import com.example.ui.theme.LocalFunkyColors
import androidx.compose.runtime.*
import com.example.ui.components.Soft3DFloatingBubble
import com.example.ui.components.Soft3DReportShield
import com.example.ui.components.Soft3DLeaveDoor
import com.example.ui.components.Soft3DHarassmentIcon
import com.example.ui.components.Soft3DSpamIcon
import com.example.ui.components.Soft3DHateIcon
import com.example.ui.components.Soft3DSexualContentIcon
import com.example.ui.components.Soft3DDangerousIcon
import com.example.ui.components.Soft3DOtherIcon
import com.example.ui.components.Soft3DMicrophoneIcon
import com.example.ui.components.Soft3DMessageStackIcon
import com.example.ui.components.Soft3DUsersGroupIcon
import com.example.ui.components.Soft3DScreenshotIcon
import com.example.ui.components.Soft3DVideoCamIcon
import com.example.ui.components.Soft3DSuccessBadge
import com.example.ui.components.Soft3DSearchAuditIcon
import com.example.ui.components.Soft3DRulesActionIcon
import com.example.ui.components.Soft3DPrivacyLockIcon
import com.example.ui.components.Soft3DBellNotificationIcon
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.AuthViewModel
import com.example.UserProfile
import com.example.SupabaseClient
import com.example.SendRoomMessageRequest
import com.example.SupabaseRoomMessage
import com.example.realtime.VoiceRoomRealtimeManager
import com.example.realtime.RealtimeTableEvent
import android.util.Log
import com.example.SupabaseSessionManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import com.example.ui.components.CircleFlag
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath

// Maps country flag emoji to standard ISO country code used by Hatscripts Circle Flags
fun mapFlagEmojiToCode(emoji: String): String {
    return when (emoji) {
        "🇮🇳" -> "in"
        "🇵🇰" -> "pk"
        "🇯🇵" -> "jp"
        "🇺🇸" -> "us"
        "🇬🇧" -> "gb"
        "🇦🇪" -> "ae"
        "🇨🇳" -> "cn"
        "🇪🇸" -> "es"
        "🇫🇷" -> "fr"
        "🇩🇪" -> "de"
        "🇮🇹" -> "it"
        "🇷🇺" -> "ru"
        "🇰🇷" -> "kr"
        else -> {
            if (emoji.length == 2) emoji.lowercase() else "in"
        }
    }
}

fun mapCountryCodeToFlagEmoji(countryCode: String): String {
    return when (countryCode.lowercase()) {
        "in" -> "🇮🇳"
        "pk" -> "🇵🇰"
        "jp" -> "🇯🇵"
        "us" -> "🇺🇸"
        "gb" -> "🇬🇧"
        "ae" -> "🇦🇪"
        "cn" -> "🇨🇳"
        "es" -> "🇪🇸"
        "fr" -> "🇫🇷"
        "de" -> "🇩🇪"
        "it" -> "🇮🇹"
        "ru" -> "🇷🇺"
        "kr" -> "🇰🇷"
        else -> "🇮🇳"
    }
}

// High-fidelity Color Accents
val ChillPurpleAccent = Color(0xFF8B5CF6)
val ChillGoldIcon = Color(0xFFFFB800)
val LiveGreen = Color(0xFF22C55E)

data class RoomTheme(
    val name: String,
    val description: String,
    val isDark: Boolean,
    val startColor: Color,
    val endColor: Color,
    val themeColor: Color,
    val bgImageResId: Int? = null,
    val accentColor: Color = themeColor,
    val cardBgColor: Color = if (isDark) Color(0xFF1E293B).copy(alpha = 0.65f) else Color.White.copy(alpha = 0.85f),
    val cardBorderColor: Color = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFF3F4F6),
    val primaryTextColor: Color = if (isDark) Color.White else Color(0xFF1F2937),
    val secondaryTextColor: Color = if (isDark) Color.White.copy(alpha = 0.65f) else Color.Gray,
    val chatBubbleBg: Color = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F4F6),
    val chatBubbleText: Color = if (isDark) Color.White else Color(0xFF1F2937),
    val secondaryGlowColor: Color = accentColor,
    val isNeonLuxe: Boolean = false
)

val roomThemes = listOf(
    // PREMIUM WALLPAPER THEMES (New stunning aesthetic themes based on user's uploaded art)
    RoomTheme(
        name = "🌸 Cherry Blossom", 
        description = "Romantic sunset with warm streetlamp glow", 
        isDark = false, 
        startColor = Color(0xFFFDF2F8), 
        endColor = Color(0xFFE0F2FE), 
        themeColor = Color(0xFFEC4899),
        bgImageResId = R.drawable.img_wallpaper_cherry_blossom_1781625392725,
        accentColor = Color(0xFFEC4899),
        cardBgColor = Color.White.copy(alpha = 0.82f),
        cardBorderColor = Color(0xFFFBCFE8),
        primaryTextColor = Color(0xFF4C0519),
        secondaryTextColor = Color(0xFFBE185D),
        chatBubbleBg = Color(0xFFFCE7F3),
        chatBubbleText = Color(0xFF831843)
    ),
    RoomTheme(
        name = "🌌 Lofi Balcony", 
        description = "Cozy apartment balcony over starry neon city", 
        isDark = true, 
        startColor = Color(0xFF1E1B4B), 
        endColor = Color(0xFF0F172A), 
        themeColor = Color(0xFFFBBF24),
        bgImageResId = R.drawable.img_wallpaper_balcony_night_1781625409367, // Using correct resource suffix
        accentColor = Color(0xFFFBBF24),
        cardBgColor = Color(0xFF0F172A).copy(alpha = 0.65f),
        cardBorderColor = Color(0xFF312E81),
        primaryTextColor = Color.White,
        secondaryTextColor = Color(0xFF94A3B8),
        chatBubbleBg = Color(0xFF1E1B4B).copy(alpha = 0.7f),
        chatBubbleText = Color(0xFFF1F5F9)
    ),
    RoomTheme(
        name = "🌕 Midnight Moon", 
        description = "Luminous full moon night over calm valley hills", 
        isDark = true, 
        startColor = Color(0xFF022C22), 
        endColor = Color(0xFF0A192F), 
        themeColor = Color(0xFF34D399),
        bgImageResId = R.drawable.img_wallpaper_moonlight_valley_1781625422948,
        accentColor = Color(0xFF10B981),
        cardBgColor = Color(0xFF022C22).copy(alpha = 0.65f),
        cardBorderColor = Color(0xFF065F46),
        primaryTextColor = Color(0xFFECFDF5),
        secondaryTextColor = Color(0xFFA7F3D0).copy(alpha = 0.7f),
        chatBubbleBg = Color(0xFF064E3B).copy(alpha = 0.65f),
        chatBubbleText = Color(0xFFECFDF5)
    ),
    RoomTheme(
        name = "🏡 Sunny Japan", 
        description = "Sun-dappled residential road with leafy trees", 
        isDark = false, 
        startColor = Color(0xFFECFDF5), 
        endColor = Color(0xFFEFF6FF), 
        themeColor = Color(0xFF059669),
        bgImageResId = R.drawable.img_wallpaper_day_street_1781625437347,
        accentColor = Color(0xFF10B981),
        cardBgColor = Color.White.copy(alpha = 0.88f),
        cardBorderColor = Color(0xFFA7F3D0),
        primaryTextColor = Color(0xFF064E3B),
        secondaryTextColor = Color(0xFF374151),
        chatBubbleBg = Color(0xFFD1FAE5),
        chatBubbleText = Color(0xFF064E3B)
    ),
    RoomTheme(
        name = "🌅 Ocean Lighthouse", 
        description = "Beautiful marine sunset near beach lighthouse", 
        isDark = false, 
        startColor = Color(0xFFFFF7ED), 
        endColor = Color(0xFFFAF5FF), 
        themeColor = Color(0xFFEA580C),
        bgImageResId = R.drawable.img_wallpaper_lighthouse_sunset_1781625450547,
        accentColor = Color(0xFFF97316),
        cardBgColor = Color.White.copy(alpha = 0.82f),
        cardBorderColor = Color(0xFFFDBA74),
        primaryTextColor = Color(0xFF4C1D95),
        secondaryTextColor = Color(0xFF7C3AED),
        chatBubbleBg = Color(0xFFFFEDD5),
        chatBubbleText = Color(0xFF7C2D12)
    ),
    
    // 5 ORIGINAL LIGHT PALETTES (Stylishly customized)
    RoomTheme("Golden Glow", "Warm, bright and energetic yellow", false, Color(0xFFFFFBEB), Color(0xFFFEF3C7), Color(0xFFFFB800), null, Color(0xFFD97706), Color(0xFFFFFBEB).copy(alpha = 0.8f), Color(0xFFFFF7ED), Color(0xFF78350F), Color(0xFFB45309)),
    RoomTheme("Sunset Orange", "Vibrant and playful peach", false, Color(0xFFFEF2F2), Color(0xFFFFE4E6), Color(0xFFF97316), null, Color(0xFFEA580C), Color(0xFFFEF2F2).copy(alpha = 0.8f), Color(0xFFFFE4E6), Color(0xFF7F1D1D), Color(0xFF9F1239)),
    RoomTheme("Royal Purple", "Rich, royal and classy violet", false, Color(0xFFF5F3FF), Color(0xFFEDE9FE), Color(0xFF8B5CF6), null, Color(0xFF6D28D9), Color(0xFFF5F3FF).copy(alpha = 0.8f), Color(0xFFEDE9FE), Color(0xFF4C1D95), Color(0xFF5B21B6)),
    RoomTheme("Ocean Blue", "Calm, cool and relaxing waters", false, Color(0xFFF0F9FF), Color(0xFFE0F2FE), Color(0xFF0284C7), null, Color(0xFF0369A1), Color(0xFFF0F9FF).copy(alpha = 0.8f), Color(0xFFE0F2FE), Color(0xFF0F172A), Color(0xFF0369A1)),
    RoomTheme("Forest Green", "Fresh, natural and soothing mint", false, Color(0xFFF0FDF4), Color(0xFFDCFCE7), Color(0xFF22C55E), null, Color(0xFF15803D), Color(0xFFF0FDF4).copy(alpha = 0.8f), Color(0xFFDCFCE7), Color(0xFF065F46), Color(0xFF166534)),
    
    // 10 ORIGINAL DARK/AMBIENT THEMES (Fully rich, distinct backgrounds)
    RoomTheme("Midnight Dark", "Sleek, deep and modern slate", true, Color(0xFF0F172A), Color(0xFF020617), Color(0xFF38BDF8), null, Color(0xFF0EA5E9), Color(0xFF1E293B).copy(alpha = 0.65f), Color(0xFF334155), Color(0xFFF8FAFC), Color(0xFF94A3B8)),
    RoomTheme("Cosmic Eclipse", "Stars and planets deep indigo", true, Color(0xFF1E1B4B), Color(0xFF030712), Color(0xFF818CF8), null, Color(0xFF6366F1), Color(0xFF1E1B4B).copy(alpha = 0.6f), Color(0xFF312E81), Color(0xFFEEF2F6), Color(0xFF818CF8)),
    RoomTheme("Cyber Violet", "Luminescent vibrant cyberpunk style", true, Color(0xFF2E1065), Color(0xFF020205), Color(0xFFF472B6), null, Color(0xFFEC4899), Color(0xFF2E1065).copy(alpha = 0.65f), Color(0xFF5B21B6), Color(0xFFFDF2F8), Color(0xFFE9D5FF)),
    RoomTheme("Velvet Forest", "Midnight green woods mystique", true, Color(0xFF064E3B), Color(0xFF020617), Color(0xFF34D399), null, Color(0xFF10B981), Color(0xFF064E3B).copy(alpha = 0.6f), Color(0xFF065F46), Color(0xFFECFDF5), Color(0xFFA7F3D0)),
    RoomTheme("Obsid Shadow", "Deep dark charcoal and ash", true, Color(0xFF1E293B), Color(0xFF0B1329), Color(0xFF94A3B8), null, Color(0xFF64748B), Color(0xFF1E293B).copy(alpha = 0.65f), Color(0xFF334155), Color(0xFFF1F5F9), Color(0xFF94A3B8)),
    RoomTheme("Deep Sea Tint", "Underwater twilight explore theme", true, Color(0xFF0369A1), Color(0xFF021526), Color(0xFF38BDF8), null, Color(0xFF0284C7), Color(0xFF0284C7).copy(alpha = 0.6f), Color(0xFF0369A1), Color(0xFFF0F9FF), Color(0xFFD0EFFF)),
    RoomTheme("Crimson Eclipse", "Blood red stellar twilight shadow", true, Color(0xFF7F1D1D), Color(0xFF020205), Color(0xFFF87171), null, Color(0xFFEF4444), Color(0xFF7F1D1D).copy(alpha = 0.65f), Color(0xFF991B1B), Color(0xFFFEF2F2), Color(0xFFFCA5A5)),
    RoomTheme("Emerald Velvet", "Luxurious rich green royalty shade", true, Color(0xFF14532D), Color(0xFF022C22), Color(0xFF4ADE80), null, Color(0xFF22C55E), Color(0xFF14532D).copy(alpha = 0.65f), Color(0xFF15803D), Color(0xFFF0FDF4), Color(0xFF86EFAC)),
    RoomTheme("Rose Dust", "Elegant sweet romantic rose shade", true, Color(0xFF4C0519), Color(0xFF030005), Color(0xFFF472B6), null, Color(0xFFF43F5E), Color(0xFF4C0519).copy(alpha = 0.65f), Color(0xFF881337), Color(0xFFFFF1F2), Color(0xFFFBCFE8)),
    RoomTheme("Satin Charcoal", "Soft satin slate aesthetic space", true, Color(0xFF374151), Color(0xFF111827), Color(0xFF9CA3AF), null, Color(0xFF9CA3AF), Color(0xFF374151).copy(alpha = 0.65f), Color(0xFF4B5563), Color(0xFFF9FAFB), Color(0xFFD1D5DB)),

    // YEETALK NEON LUXE MINIMALIST THEMES (Appended at end so existing saved indices stay intact)
    RoomTheme(
        name = "⚡ Neon Luxe",
        description = "Obsidian minimalism with restrained volt lime & crimson glow",
        isDark = true,
        startColor = Color(0xFF0A0A0D),
        endColor = Color(0xFF0D0303),
        themeColor = Color(0xFFBBEF1F),
        bgImageResId = null,
        accentColor = Color(0xFFBBEF1F),
        cardBgColor = Color(0xFF141418).copy(alpha = 0.80f),
        cardBorderColor = Color(0xFFEFF8FF).copy(alpha = 0.10f),
        primaryTextColor = Color(0xFFEFF8FF),
        secondaryTextColor = Color(0xFF98A4B3),
        chatBubbleBg = Color(0xFF141418).copy(alpha = 0.76f),
        chatBubbleText = Color(0xFFEFF8FF),
        secondaryGlowColor = Color(0xFFFF0055),
        isNeonLuxe = true
    ),
    RoomTheme(
        name = "❄️ Neon Mist",
        description = "Ice mist minimal canvas with subtle volt lime & crimson glow",
        isDark = false,
        startColor = Color(0xFFEFF8FF),
        endColor = Color(0xFFF7FBFF),
        themeColor = Color(0xFF5D8200),
        bgImageResId = null,
        accentColor = Color(0xFF5D8200),
        cardBgColor = Color.White.copy(alpha = 0.88f),
        cardBorderColor = Color(0xFF0D0303).copy(alpha = 0.08f),
        primaryTextColor = Color(0xFF0D0303),
        secondaryTextColor = Color(0xFF5B6470),
        chatBubbleBg = Color.White.copy(alpha = 0.88f),
        chatBubbleText = Color(0xFF0D0303),
        secondaryGlowColor = Color(0xFFFF0055),
        isNeonLuxe = true
    )
)

val NEON_LUXE_DARK_ROOM_THEME_INDEX = roomThemes.indexOfFirst { it.isNeonLuxe && it.isDark }.coerceAtLeast(1)
val NEON_LUXE_LIGHT_ROOM_THEME_INDEX = roomThemes.indexOfFirst { it.isNeonLuxe && !it.isDark }.coerceAtLeast(0)

val roomGradients = listOf(
    // Name, GradStart, GradEnd
    Triple("Midnight Ocean", Color(0xFF0F172A), Color(0xFF1E1B4B)),
    Triple("Cosmic Eclipse", Color(0xFF1E1B4B), Color(0xFF030712)),
    Triple("Cyber Violet", Color(0xFF2E1065), Color(0xFF020205)),
    Triple("Velvet Forest", Color(0xFF064E3B), Color(0xFF020617)),
    Triple("Obsid Shadow", Color(0xFF1E293B), Color(0xFF0B1329)),
    Triple("Deep Sea", Color(0xFF0369A1), Color(0xFF021526)),
    Triple("Crimson Eclipse", Color(0xFF7F1D1D), Color(0xFF020205)),
    Triple("Emerald Velvet", Color(0xFF14532D), Color(0xFF022C22)),
    Triple("Rose Dust", Color(0xFF4C0519), Color(0xFF030005)),
    Triple("Satin Charcoal", Color(0xFF374151), Color(0xFF111827))
)

data class ChillRoomSpeaker(
    val name: String,
    val imageUrl: String,
    val flagCode: String,
    val isMuted: Boolean = false,
    val isCenter: Boolean = false,
    val gradientColors: List<Color>,
    val isHost: Boolean = false,
    val userId: String = "",
    val isHostAway: Boolean = false,
    val isSpeaking: Boolean = false
)

data class ChillRoomMessage(
    val senderName: String,
    val senderImageUrl: String,
    val badge: String? = null,
    val badgeColor: Color = ChillPurpleAccent,
    val text: String,
    val id: String? = null,
    val userId: String? = null,
    val createdAt: String? = null,
    val messageType: String? = "chat",
    val iconUrl: String? = null,
    val senderNameBold: String? = null,
    val recipientNameBold: String? = null
)

fun parseGiftDetails(
    rawMessage: String,
    payloadObj: org.json.JSONObject? = null,
    payloadMap: Map<*, *>? = null
): Triple<String?, String?, String?> {
    val iconUrl = payloadObj?.optString("icon_url")?.ifBlank { null }
        ?: payloadMap?.get("icon_url")?.toString()?.ifBlank { null }

    var sender = payloadObj?.optString("sender_name")?.ifBlank { null }
        ?: payloadMap?.get("sender_name")?.toString()?.ifBlank { null }

    var recipient = payloadObj?.optString("recipient_name")?.ifBlank { null }
        ?: payloadMap?.get("recipient_name")?.toString()?.ifBlank { null }

    if (sender == null && rawMessage.contains(" sent ", ignoreCase = true)) {
        sender = rawMessage.substringBefore(" sent ").trim().ifBlank { null }
    }
    if (recipient == null && rawMessage.contains(" to ", ignoreCase = true)) {
        recipient = rawMessage.substringAfterLast(" to ").trim().ifBlank { null }
    }

    return Triple(iconUrl, sender, recipient)
}

data class PrivateChatItem(
    val id: String,
    val name: String,
    val imageUrl: String,
    val flagCode: String,
    val lastMessage: String,
    val time: String,
    val unreadCount: Int = 0,
    val isOnline: Boolean = false,
    val isTyping: Boolean = false
)

data class FloatingEmojiId(val url: String, val id: Long = System.currentTimeMillis())

data class GiftItem(
    val name: String,
    val cost: Int,
    val emoji: String
)

val giftItemsList = listOf(
    GiftItem("Rose", 10, ""),
    GiftItem("Heart", 25, ""),
    GiftItem("Cake", 50, ""),
    GiftItem("Coffee", 75, ""),
    GiftItem("Mic", 100, ""),
    GiftItem("Crown", 250, ""),
    GiftItem("Rocket", 300, ""),
    GiftItem("Diamond", 500, ""),
    GiftItem("Trophy", 1000, "")
)

data class DirectMessage(
    val id: String,
    val senderName: String,
    val text: String,
    val time: String,
    val isSentByMe: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceRoomScreen(
    viewModel: AuthViewModel? = null,
    onBack: () -> Unit,
    onRoomEnded: ((peopleJoinedCount: Int, durationMinutes: Int) -> Unit)? = null
) {
    val context = LocalContext.current

    val supabaseProfiles = if (viewModel != null) {
        viewModel.supabaseProfiles.collectAsState().value
    } else {
        emptyList()
    }

    val voiceProfilesState by com.example.realtime.VoiceRoomProfileManager.profilesFlow.collectAsState()

    val activeRoomId = viewModel?.activeRoomId?.collectAsState()?.value ?: ""
    val activeRoomTitle = viewModel?.activeRoomTitle?.collectAsState()?.value ?: "Voice Circle"

    val roomEnteredAt = remember { System.currentTimeMillis() }
    var isRoomEnded by remember { mutableStateOf(false) }
    var roomEndSummary by remember { mutableStateOf<RoomEndSummaryResponse?>(null) }
    var hasShownRoomEnded by remember { mutableStateOf(false) }
    var cachedRoomId by remember { mutableStateOf(activeRoomId) }
    var cachedRoomTitle by remember { mutableStateOf(activeRoomTitle) }

    LaunchedEffect(activeRoomId) {
        if (activeRoomId.isNotBlank()) {
            cachedRoomId = activeRoomId
            cachedRoomTitle = activeRoomTitle
        }
    }

    LaunchedEffect(activeRoomId, isRoomEnded) {
        if (activeRoomId.isBlank() && !isRoomEnded) {
            onBack()
        }
    }

    // Room Config States (edited by user)
    var roomTitle by remember { mutableStateOf("Let's chat and play games") }
    var roomTags by remember { mutableStateOf("Chill") } // default tag chip from mockup
    var roomDescription by remember { mutableStateOf("A friendly chat room to share good vibes and play music.") }
    var roomLanguage by remember { mutableStateOf("Hindi + English") } // default from mockup
    var roomCountryCode by remember { mutableStateOf("in") }
    var isPrivateRoomState by remember { mutableStateOf(false) }
    var joinCodeState by remember { mutableStateOf("") }

    var myModerationStatus by remember { mutableStateOf<MyModerationStatus?>(null) }
    var showHostLeaveDialog by remember { mutableStateOf(false) }

    val voiceSession by viewModel?.roomVoiceSession?.collectAsState() ?: remember { mutableStateOf(null) }
    val voiceConnectionState by (voiceSession?.connectionState?.collectAsState() ?: remember { mutableStateOf(com.example.voice.VoiceConnectionState.Idle) })
    val speakingUserIds by (voiceSession?.speakingUserIds?.collectAsState() ?: remember { mutableStateOf(emptySet()) })

    val appFlags by AppFlagsRepository.flags.collectAsState()
    val screenShareState by RoomScreenShareManager.state.collectAsState()
    val roomGameState by RoomGamesManager.state.collectAsState()
    val numberGuessState by NumberGuessManager.state.collectAsState()
    var showSafeShareDialog by remember { mutableStateOf(false) }
    var isScreenShareUiCleared by remember(activeRoomId) { mutableStateOf(false) }
    var screenShareUseFillMode by remember(activeRoomId) { mutableStateOf(false) }

    LaunchedEffect(screenShareState.role, screenShareState.isConnecting) {
        if (screenShareState.role == ScreenShareRole.NONE && !screenShareState.isConnecting) {
            isScreenShareUiCleared = false
        }
    }

    LaunchedEffect(roomGameState.phase, numberGuessState.isOverlayOpen) {
        if (roomGameState.phase == RoomGamePhase.PLAYING || numberGuessState.isOverlayOpen) {
            isScreenShareUiCleared = false
        }
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val projectionData = result.data
        if (result.resultCode == Activity.RESULT_OK && projectionData != null && activeRoomId.isNotBlank()) {
            if (!AppFlagsRepository.flags.value.screenShareEnabled) return@rememberLauncherForActivityResult
            val resolvedRoomTitle = cachedRoomTitle.ifBlank { activeRoomTitle }
            val fgsStarted = com.example.service.ScreenShareForegroundService.startImmediate(
                context = context,
                roomTitle = resolvedRoomTitle
            )
            if (!fgsStarted) {
                logVoiceRoomDiagnostic(true, "VoiceRoomScreen.mediaProjection", "Screen share foreground service failed to start", "roomId=$activeRoomId")
                com.example.util.ToastDeduper.showOnce(context, "Couldn't start. Try again")
                return@rememberLauncherForActivityResult
            }
            RoomScreenShareManager.startHostScreenShare(
                context = context,
                roomId = activeRoomId,
                roomTitle = resolvedRoomTitle,
                projectionIntent = projectionData,
                fgsPreStarted = true
            )
        } else if (result.resultCode != Activity.RESULT_CANCELED) {
            logVoiceRoomDiagnostic(false, "VoiceRoomScreen.mediaProjection", "Screen capture permission denied", "roomId=$activeRoomId, code=${result.resultCode}")
            com.example.util.ToastDeduper.showOnce(context, "Screen capture permission was not granted.")
        }
    }

    LaunchedEffect(activeRoomId) {
        if (activeRoomId.isNotBlank()) {
            AppFlagsRepository.refreshAsync(context)
            RoomScreenShareManager.onRoomEntered(context, activeRoomId)
            RoomGamesManager.onRoomEntered(context, activeRoomId)
        }
    }

    LaunchedEffect(Unit) {
        RoomScreenShareManager.notices.collect { notice ->
            when (notice) {
                is ScreenShareNotice.ToastMessage -> {
                    com.example.util.ToastDeduper.showOnce(context, notice.message)
                }
                is ScreenShareNotice.ReauthRequired -> {
                    com.example.util.ToastDeduper.showOnce(context, notice.message, Toast.LENGTH_LONG)
                    SupabaseSessionManager.forceRefreshSession(context)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        RoomGamesManager.notices.collect { notice ->
            when (notice) {
                is RoomGameNotice.ToastMessage -> {
                    com.example.util.ToastDeduper.showOnce(context, notice.message)
                }
                is RoomGameNotice.ReauthRequired -> {
                    com.example.util.ToastDeduper.showOnce(context, notice.message, Toast.LENGTH_LONG)
                    SupabaseSessionManager.forceRefreshSession(context)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        NumberGuessManager.notices.collect { notice ->
            when (notice) {
                is RoomGameNotice.ToastMessage -> {
                    com.example.util.ToastDeduper.showOnce(context, notice.message)
                }
                is RoomGameNotice.ReauthRequired -> {
                    com.example.util.ToastDeduper.showOnce(context, notice.message, Toast.LENGTH_LONG)
                    SupabaseSessionManager.forceRefreshSession(context)
                }
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel?.setMicEnabled(true, context)
            if (com.example.service.OverlayPermissionHelper.canDrawOverlays(context)) {
                com.example.service.VoiceRoomOverlayManager.startServiceIfPermitted(context)
            }
        } else {
            Toast.makeText(context, "Microphone permission is required to speak on stage. You can continue listening.", Toast.LENGTH_LONG).show()
        }
    }

    var currentUserId by remember {
        mutableStateOf(SupabaseSessionManager.getUserId(context) ?: "")
    }
    val currentUserProfile = remember(supabaseProfiles, currentUserId) {
        supabaseProfiles.find { it.uid == currentUserId }
    }
    val currentUserName = remember(supabaseProfiles, currentUserId) {
        currentUserProfile?.displayName 
            ?: currentUserProfile?.username 
            ?: "User"
    }
    var participantsData by remember { mutableStateOf<List<SupabaseRoomParticipant>>(emptyList()) }
    var roomHostId by remember { mutableStateOf<String?>("") }
    val roomHostProfile = remember(supabaseProfiles, roomHostId) {
        supabaseProfiles.find { it.uid == roomHostId }
    }

    LaunchedEffect(participantsData, roomHostId) {
        val uids = (participantsData.map { it.user_id } + listOfNotNull(roomHostId)).filter { it.isNotBlank() }.distinct()
        if (uids.isNotEmpty()) {
            com.example.realtime.VoiceRoomProfileManager.loadParticipants(context, uids, viewModel)
        }
    }

    var hostAwaySecondsLeft by remember { mutableStateOf<Int?>(null) }
    var openDirectChatPartner by remember { mutableStateOf<PrivateChatItem?>(null) }
    var openedDmFromChatList by remember { mutableStateOf(false) }
    var showChatSheet by remember { mutableStateOf(false) }
    var showPeopleSheet by remember { mutableStateOf(false) }
    var showOneToOneChatSheet by remember { mutableStateOf(false) }
    var oneToOneChatUser by remember { mutableStateOf<PrivateChatItem?>(null) }
    val blockedUserIds by com.example.repository.BlockRepository.blockedUserIds.collectAsState()
    var selectedPersonTarget by remember { mutableStateOf<ModerationTargetUser?>(null) }
    var pendingBlockTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var isBlockingUser by remember { mutableStateOf(false) }

    // Voice Room Held Group Chat states
    var attachedRoomGroup by remember(activeRoomId) { mutableStateOf<VoiceRoomAttachedGroup?>(null) }
    var showRoomGroupPickerSheet by remember { mutableStateOf(false) }
    var showCreateRoomGroupSheet by remember { mutableStateOf(false) }
    var isJoiningAttachedGroup by remember { mutableStateOf(false) }
    var attachedGroupJoinStatus by remember(activeRoomId) { mutableStateOf<String?>(null) }
    var activeOpenedGroup by remember { mutableStateOf<LocalGroupConversation?>(null) }
    val joinedRoomUserGroups by GroupChatRepository.joinedGroups.collectAsState()
    val allMyUserGroups by GroupChatRepository.allMyGroups.collectAsState()
    val combinedMyGroups = remember(joinedRoomUserGroups, allMyUserGroups) {
        (joinedRoomUserGroups + allMyUserGroups).distinctBy { it.id }
    }

    LaunchedEffect(context) {
        EncryptedChatRepository.init(context)
        GroupChatRepository.syncUserGroups(context)
    }

    if (isRoomEnded) {
        RoomEndedScreen(
            roomTitle = roomEndSummary?.title ?: cachedRoomTitle,
            hostName = roomEndSummary?.host_username ?: "Host",
            hostAvatarUrl = roomEndSummary?.host_avatar_url,
            hostUserId = roomEndSummary?.host_id ?: roomHostId,
            currentUserId = currentUserId,
            endedReason = roomEndSummary?.ended_reason ?: "host_ended",
            durationSeconds = roomEndSummary?.duration_seconds ?: 0,
            totalJoins = roomEndSummary?.total_joins ?: participantsData.size.coerceAtLeast(1),
            peakParticipants = roomEndSummary?.peak_participants ?: participantsData.size.coerceAtLeast(1),
            onCreateAnotherRoom = {
                onBack()
            },
            onClose = {
                onBack()
            },
            onBackToHome = {
                onBack()
            }
        )
        return
    }

    val pendingSpeakerRequests by viewModel?.pendingSpeakerRequests?.collectAsState() ?: remember { mutableStateOf(emptyList()) }
    val mySpeakerRequestStatus by viewModel?.mySpeakerRequestStatus?.collectAsState() ?: remember { mutableStateOf<String?>(null) }
    var isSpeakerRequestPending by remember { mutableStateOf(false) }
    var isSpeakerRequestSubmitting by remember { mutableStateOf(false) }

    LaunchedEffect(mySpeakerRequestStatus) {
        isSpeakerRequestPending = (mySpeakerRequestStatus == "pending")
    }

    val isSpeaker = remember(participantsData, currentUserId, roomHostId) {
        (currentUserId.isNotBlank() && currentUserId.equals(roomHostId, ignoreCase = true)) ||
        participantsData.any { it.user_id == currentUserId && (it.role == "speaker" || it.role == "host") }
    }

    val isCurrentUserHost = remember(currentUserId, roomHostId) {
        currentUserId.isNotBlank() && !roomHostId.isNullOrBlank() && currentUserId.equals(roomHostId, ignoreCase = true)
    }

    val isWatchingScreenShare = appFlags.screenShareEnabled &&
        !isCurrentUserHost &&
        (screenShareState.role == ScreenShareRole.WATCHING || screenShareState.isConnecting)

    // In-room Hub board games state & VoiceRoom-to-Hub pass lifecycle
    val hubVroomState by GameHubRepository.vroomState.collectAsState()
    val hubRoomState by GameHubRepository.roomState.collectAsState()
    val hubGameStateJson by GameHubRepository.gameStateJson.collectAsState()
    val hubGameOver by GameHubRepository.gameOver.collectAsState()
    val hubState by GameHubRepository.hubState.collectAsState()
    val hubAvailability by GameHubRepository.availability.collectAsState()

    var isInRoomStageExpanded by remember(activeRoomId) { mutableStateOf(false) }
    var isInRoomStageMinimized by remember(activeRoomId) { mutableStateOf(false) }
    var inRoomGamePill by remember(activeRoomId) { mutableStateOf<InRoomInlinePillState?>(null) }
    val inRoomGamePrefs = remember(context) {
        context.getSharedPreferences("room_games_prefs", Context.MODE_PRIVATE)
    }
    var inRoomBoardSoundEnabled by remember {
        mutableStateOf(inRoomGamePrefs.getBoolean("in_room_board_sound_enabled", true))
    }
    var inRoomRecentEmote by remember { mutableStateOf<HubEmoteEvent?>(null) }

    val hubBoardGamesEnabled = appFlags.roomGamesEnabled && appFlags.gamesHubEnabled
    val hubBoardGamesAvailable = hubBoardGamesEnabled &&
        hubState is HubState.Ready &&
        GameHubRepository.hasFeature("vroom")
    val hubHasBots = hubBoardGamesAvailable && HubProtocolLogic.hasFeature(hubState, "bots")

    LaunchedEffect(inRoomGamePill) {
        if (inRoomGamePill is InRoomInlinePillState.OnlyHost) {
            delay(3000L)
            if (inRoomGamePill is InRoomInlinePillState.OnlyHost) {
                inRoomGamePill = null
            }
        }
    }

    LaunchedEffect(hubState) {
        if (hubState is HubState.Ready &&
            GameHubRepository.hasFeature("vroom") &&
            inRoomGamePill is InRoomInlinePillState.WakingUp
        ) {
            inRoomGamePill = null
        }
    }

    val vroomRole = when {
        isCurrentUserHost -> "host"
        isSpeaker -> "speaker"
        else -> "listener"
    }

    LaunchedEffect(activeRoomId, appFlags.gamesHubEnabled) {
        if (activeRoomId.isNotBlank() && appFlags.gamesHubEnabled) {
            GameHubRepository.watchVoiceRoom(context, activeRoomId, vroomRole)
        }
    }

    LaunchedEffect(vroomRole) {
        if (activeRoomId.isNotBlank() && appFlags.gamesHubEnabled) {
            GameHubRepository.onVoiceRoleChanged(vroomRole)
        }
    }

    DisposableEffect(activeRoomId) {
        onDispose {
            if (activeRoomId.isNotBlank()) {
                GameHubRepository.unwatchVoiceRoom(activeRoomId)
            }
        }
    }

    LaunchedEffect(Unit) {
        GameHubRepository.recentEmote.collect { ev ->
            inRoomRecentEmote = ev
            delay(2200L)
            if (inRoomRecentEmote == ev) {
                inRoomRecentEmote = null
            }
        }
    }

    LaunchedEffect(Unit) {
        GameHubRepository.notices.collect { notice ->
            if (isInRoomStageExpanded || isInRoomStageMinimized) {
                com.example.util.ToastDeduper.showOnce(context, notice)
            }
        }
    }

    val linkedHubRoom = remember(hubRoomState, hubVroomState, activeRoomId) {
        hubRoomState?.takeIf { r ->
            r.voiceRoomId == activeRoomId || (hubVroomState != null && r.code == hubVroomState?.code)
        }
    }
    val activeBoardVroom = remember(hubVroomState, linkedHubRoom, activeRoomId) {
        hubVroomState ?: linkedHubRoom?.let { r ->
            VroomGameState(
                roomId = activeRoomId,
                code = r.code,
                game = r.game,
                max = r.max,
                hostUid = r.hostUid,
                status = r.status,
                players = r.players.map { p ->
                    VroomGamePlayer(
                        uid = p.uid,
                        name = p.name,
                        avatar = p.avatar,
                        level = p.level,
                        seat = p.seat,
                        isHost = p.isHost,
                        isBot = p.isBot
                    )
                },
                spectators = r.spectators
            )
        }
    }
    val hasInRoomBoardGame = hubBoardGamesEnabled &&
        activeBoardVroom != null &&
        !activeBoardVroom.status.equals("closed", ignoreCase = true) &&
        !activeBoardVroom.status.equals("none", ignoreCase = true)

    val isSeatedInBoard = remember(linkedHubRoom, activeBoardVroom, currentUserId) {
        val uids = linkedHubRoom?.players?.map { it.uid }
            ?: activeBoardVroom?.players?.map { it.uid }.orEmpty()
        uids.any { it.equals(currentUserId, ignoreCase = true) }
    }
    val isHostInBoard = remember(linkedHubRoom, activeBoardVroom, currentUserId) {
        val hUid = linkedHubRoom?.hostUid?.ifBlank { activeBoardVroom?.hostUid.orEmpty() }
            ?: activeBoardVroom?.hostUid.orEmpty()
        currentUserId.isNotBlank() && hUid.equals(currentUserId, ignoreCase = true)
    }
    val isMyTurnInBoard = remember(linkedHubRoom, activeBoardVroom, hubGameStateJson, hubGameOver, currentUserId) {
        val gId = linkedHubRoom?.game ?: activeBoardVroom?.game ?: return@remember false
        val status = linkedHubRoom?.status ?: activeBoardVroom?.status ?: "waiting"
        if (!status.equals("playing", ignoreCase = true) || hubGameOver != null) return@remember false
        val mySeat = linkedHubRoom?.players?.firstOrNull { it.uid.equals(currentUserId, ignoreCase = true) }?.seat
            ?: activeBoardVroom?.players?.firstOrNull { it.uid.equals(currentUserId, ignoreCase = true) }?.seat
            ?: -1
        val stateJson = if (mySeat >= 0) hubGameStateJson else null
        if (stateJson == null) return@remember false
        val turn = when (gId) {
            "xo" -> HubParsers.parseXoState(stateJson)?.takeIf { !it.over }?.turn
            "snakes" -> HubParsers.parseSnakesState(stateJson)?.takeIf { !it.over }?.turn
            "ludo" -> HubParsers.parseLudoState(stateJson)?.takeIf { !it.over }?.turn
            "carrom" -> HubParsers.parseCarromState(stateJson)?.takeIf { !it.over }?.turn
            else -> null
        }
        turn != null && turn == mySeat
    }

    LaunchedEffect(hasInRoomBoardGame) {
        if (!hasInRoomBoardGame) {
            isInRoomStageExpanded = false
            isInRoomStageMinimized = false
        }
    }

    LaunchedEffect(screenShareState.role, isWatchingScreenShare) {
        if ((screenShareState.role == ScreenShareRole.SHARING || isWatchingScreenShare) && isInRoomStageExpanded) {
            isInRoomStageExpanded = false
            isInRoomStageMinimized = true
        }
    }

    BackHandler {
        if (openDirectChatPartner != null || showOneToOneChatSheet) {
            val reopenList = openedDmFromChatList
            openDirectChatPartner = null
            showOneToOneChatSheet = false
            openedDmFromChatList = false
            if (reopenList) showChatSheet = true
        } else if (isWatchingScreenShare && isScreenShareUiCleared) {
            isScreenShareUiCleared = false
        } else if (isInRoomStageExpanded) {
            isInRoomStageExpanded = false
            isInRoomStageMinimized = true
        } else if (isCurrentUserHost) {
            showHostLeaveDialog = true
        } else {
            if (screenShareState.role == ScreenShareRole.WATCHING) {
                RoomScreenShareManager.stopSessionAsync(context, "viewer_back_button")
            }
            if (com.example.service.OverlayPermissionHelper.canDrawOverlays(context)) {
                com.example.service.VoiceRoomOverlayManager.startServiceIfPermitted(context)
            }
            onBack()
        }
    }
    val scope = rememberCoroutineScope()

    val startInRoomBoardGame: (String, Int) -> Unit = { gameId, maxPlayers ->
        RoomGamesManager.dismissGamesPicker()
        if (hubBoardGamesEnabled && activeRoomId.isNotBlank()) {
            if (!isCurrentUserHost) {
                logVoiceRoomDiagnostic(false, "VoiceRoomGame.start", "Non-host tapped in-room game", "roomId=$activeRoomId, game=$gameId", category = "ROOM_GAME")
                inRoomGamePill = InRoomInlinePillState.OnlyHost
            } else {
                val gameTitle = RoomGameRegistry.titleForHubGame(gameId)
                inRoomGamePill = InRoomInlinePillState.Starting(
                    gameId = gameId,
                    gameTitle = gameTitle,
                    maxPlayers = maxPlayers
                )
                if (!GameHubRepository.canPlayRoomBoardGame(gameId)) {
                    logVoiceRoomDiagnostic(false, "VoiceRoomGame.start", "Hub not ready; waking up", "roomId=$activeRoomId, game=$gameId, hub=${hubState::class.simpleName}", category = "ROOM_GAME")
                    inRoomGamePill = InRoomInlinePillState.WakingUp(gameId, maxPlayers)
                    GameHubRepository.reconnectNow()
                } else {
                    scope.launch {
                        val ack = GameHubRepository.createRoom(
                            game = gameId,
                            max = maxPlayers,
                            linkVoiceRoomId = activeRoomId
                        )
                        if (ack.ok) {
                            inRoomGamePill = null
                            isInRoomStageExpanded = true
                            isInRoomStageMinimized = false
                        } else {
                            when (ack.error) {
                                "game_already_open", "game_in_voice_room" -> {
                                    val existingCode = ack.data?.optString("code")
                                        ?.takeIf { it.isNotBlank() && it != "null" }
                                        ?: ack.data?.optJSONObject("room")?.optString("code")
                                            ?.takeIf { it.isNotBlank() && it != "null" }
                                        ?: activeBoardVroom?.code.orEmpty()
                                    if (existingCode.isNotBlank()) {
                                        val alreadySeated = linkedHubRoom?.code == existingCode && isSeatedInBoard
                                        if (alreadySeated) {
                                            inRoomGamePill = null
                                            isInRoomStageExpanded = true
                                            isInRoomStageMinimized = false
                                        } else {
                                            var joinAck = GameHubRepository.joinRoomInVoice(existingCode, activeRoomId)
                                            if (!joinAck.ok && joinAck.error in setOf("room_full", "game_started", "already_started")) {
                                                joinAck = GameHubRepository.spectateRoomInVoice(existingCode, activeRoomId)
                                            }
                                            inRoomGamePill = null
                                            if (joinAck.ok) {
                                                isInRoomStageExpanded = true
                                                isInRoomStageMinimized = false
                                            } else {
                                                logVoiceRoomDiagnostic(false, "VoiceRoomGame.joinExisting", "Failed joining open game", "roomId=$activeRoomId, code=$existingCode, err=${joinAck.error}", category = "ROOM_GAME")
                                                HubErrorMapper.mapAckError(context, joinAck.error)?.let { msg ->
                                                    com.example.util.ToastDeduper.showOnce(context, msg)
                                                }
                                            }
                                        }
                                    } else {
                                        logVoiceRoomDiagnostic(false, "VoiceRoomGame.start", "Existing game code missing", "roomId=$activeRoomId, game=$gameId, err=${ack.error}", category = "ROOM_GAME")
                                        inRoomGamePill = null
                                    }
                                }
                                "not_host" -> {
                                    logVoiceRoomDiagnostic(false, "VoiceRoomGame.start", "Server rejected game start: not_host", "roomId=$activeRoomId, game=$gameId", category = "ROOM_GAME")
                                    inRoomGamePill = InRoomInlinePillState.OnlyHost
                                }
                                "timeout", "offline", "legacy", "not_ready" -> {
                                    logVoiceRoomDiagnostic(false, "VoiceRoomGame.start", "Game hub waking up (${ack.error})", "roomId=$activeRoomId, game=$gameId", category = "ROOM_GAME")
                                    inRoomGamePill = InRoomInlinePillState.WakingUp(gameId, maxPlayers)
                                    GameHubRepository.reconnectNow()
                                }
                                else -> {
                                    if (GameHubRepository.hubState.value !is HubState.Ready) {
                                        logVoiceRoomDiagnostic(false, "VoiceRoomGame.start", "Game hub disconnected during createRoom", "roomId=$activeRoomId, game=$gameId, err=${ack.error}", category = "ROOM_GAME")
                                        inRoomGamePill = InRoomInlinePillState.WakingUp(gameId, maxPlayers)
                                        GameHubRepository.reconnectNow()
                                    } else {
                                        logVoiceRoomDiagnostic(true, "VoiceRoomGame.start", "createRoom failed: ${ack.error}", "roomId=$activeRoomId, game=$gameId", category = "ROOM_GAME")
                                        inRoomGamePill = null
                                        HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                                            com.example.util.ToastDeduper.showOnce(context, msg)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val retryInRoomBoardGame: (String, Int) -> Unit = { gameId, maxPlayers ->
        if (hubBoardGamesEnabled && activeRoomId.isNotBlank() && isCurrentUserHost) {
            val gameTitle = RoomGameRegistry.titleForHubGame(gameId)
            inRoomGamePill = InRoomInlinePillState.Starting(gameId, gameTitle, maxPlayers)
            GameHubRepository.reconnectNow()
            scope.launch {
                GameHubRepository.ensureConnected(forceTokenRefresh = false)
                delay(400L)
                if (GameHubRepository.canPlayRoomBoardGame(gameId)) {
                    startInRoomBoardGame(gameId, maxPlayers)
                } else {
                    inRoomGamePill = InRoomInlinePillState.WakingUp(gameId, maxPlayers)
                }
            }
        }
    }

    val openOrJoinInRoomBoardGame: () -> Unit = {
        val vroom = activeBoardVroom
        if (vroom != null && activeRoomId.isNotBlank()) {
            val inLinkedRoom = linkedHubRoom != null && linkedHubRoom.code == vroom.code
            val alreadySeated = vroom.players.any { it.uid.equals(currentUserId, ignoreCase = true) }
            if (inLinkedRoom && alreadySeated) {
                isInRoomStageExpanded = true
                isInRoomStageMinimized = false
            } else if (!hubBoardGamesAvailable) {
                inRoomGamePill = InRoomInlinePillState.WakingUp(vroom.game, vroom.max)
                GameHubRepository.reconnectNow()
            } else {
                scope.launch {
                    val isWaitingAndOpen = !vroom.status.equals("playing", ignoreCase = true) &&
                        vroom.players.size < vroom.max &&
                        !alreadySeated
                    val ack = when {
                        isWaitingAndOpen -> GameHubRepository.joinRoomInVoice(vroom.code, activeRoomId)
                        !inLinkedRoom -> GameHubRepository.spectateRoomInVoice(vroom.code, activeRoomId)
                        else -> HubAck(ok = true)
                    }
                    if (ack.ok) {
                        inRoomGamePill = null
                        isInRoomStageExpanded = true
                        isInRoomStageMinimized = false
                    } else if (ack.error in setOf("timeout", "offline", "legacy", "not_ready")) {
                        inRoomGamePill = InRoomInlinePillState.WakingUp(vroom.game, vroom.max)
                        GameHubRepository.reconnectNow()
                    } else {
                        HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                            com.example.util.ToastDeduper.showOnce(context, msg)
                        }
                    }
                }
            }
        }
    }

    val triggerRoomEnded: (String, String) -> Unit = { reason, triggerDesc ->
        if (!isRoomEnded && !hasShownRoomEnded) {
            hasShownRoomEnded = true
            val effectiveRoomId = activeRoomId.ifBlank { cachedRoomId }
            val effectiveTitle = activeRoomTitle.ifBlank { cachedRoomTitle }
            Log.i("VoiceRoomExit", "Room exit: roomId=$effectiveRoomId, reason='$reason', trigger='$triggerDesc'")

            RoomScreenShareManager.onRoomExited(context, effectiveRoomId.ifBlank { null }, "room_ended")
            RoomGamesManager.onRoomExited(context, effectiveRoomId.ifBlank { null }, "room_ended")
            GameHubRepository.unwatchVoiceRoom(effectiveRoomId.ifBlank { null })
            com.example.realtime.AgoraVoiceManager.leaveChannel()
            com.example.realtime.AgoraVoiceManager.muteLocalAudioStream(true)
            viewModel?.setMicEnabled(false)
            viewModel?.roomVoiceSession?.value?.leave()

            if (com.example.service.OverlayPermissionHelper.canDrawOverlays(context)) {
                com.example.service.VoiceRoomOverlayManager.stopService(context)
            }
            com.example.service.VoiceRoomOverlayManager.clear()

            scope.launch(Dispatchers.IO) {
                var summary: RoomEndSummaryResponse? = null
                if (effectiveRoomId.isNotBlank()) {
                    for (retry in 1..3) {
                        try {
                            val summaryRes = SupabaseClient.api.getRoomEndSummary(roomIdEq = "eq.$effectiveRoomId")
                            if (summaryRes.isSuccessful && !summaryRes.body().isNullOrEmpty()) {
                                summary = summaryRes.body()!!.first()
                                break
                            }
                        } catch (_: Exception) {}
                        delay(500)
                    }
                }
                val durationSec = ((System.currentTimeMillis() - roomEnteredAt) / 1000).toInt().coerceAtLeast(0)
                val pCount = participantsData.size.coerceAtLeast(1)
                withContext(Dispatchers.Main) {
                    roomEndSummary = summary ?: RoomEndSummaryResponse(
                        room_id = effectiveRoomId,
                        title = effectiveTitle,
                        ended_reason = reason,
                        duration_seconds = durationSec,
                        total_joins = pCount,
                        peak_participants = pCount
                    )
                    isRoomEnded = true
                }
            }
        }
    }
    val isMicOn by com.example.realtime.RoomMicController.micOn.collectAsState()
    val lastTokenRole by viewModel?.lastRoomTokenRole?.collectAsState(null) ?: remember { mutableStateOf(null) }
    val lastCanPublish by viewModel?.lastRoomTokenCanPublish?.collectAsState(false) ?: remember { mutableStateOf(false) }
    var pendingInviteState by remember { mutableStateOf<com.example.SupabaseSpeakerRequest?>(null) }
    var latestReqKind by remember { mutableStateOf<String?>(null) }
    var latestReqStatus by remember { mutableStateOf<String?>(null) }
    val messages = remember { mutableStateListOf<ChillRoomMessage>() }
    var renderedMessageCount by remember { mutableStateOf(30) }
    val renderedMessages = remember(messages, renderedMessageCount, blockedUserIds) {
        derivedStateOf {
            messages.filterNot { msg ->
                !msg.userId.isNullOrBlank() &&
                    !msg.userId.equals("System", ignoreCase = true) &&
                    msg.messageType?.equals("system", ignoreCase = true) != true &&
                    blockedUserIds.contains(msg.userId)
            }.takeLast(renderedMessageCount).reversed()
        }
    }.value
    val chatListState = rememberLazyListState()

    // Auto-scroll to the newest message whenever new messages arrive in the room
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            try {
                chatListState.animateScrollToItem(0)
            } catch (_: Exception) {}
        }
    }
    val activeReactions = remember { mutableStateListOf<FloatingEmojiId>() }
    val speakerReactions = remember { mutableStateMapOf<String, List<FloatingEmojiId>>() }

    val isHostPresent = remember(participantsData, roomHostId) {
        participantsData.any { it.user_id == roomHostId && (it.role == "host" || it.role == "speaker") }
    }

    val myParticipant = participantsData.find { it.user_id == currentUserId }
    val myRole = myParticipant?.role ?: if (isCurrentUserHost) "speaker" else "listener"

    LaunchedEffect(activeRoomId, currentUserId) {
        if (activeRoomId.isNotBlank() && currentUserId.isNotBlank()) {
            val initialRole = if (currentUserId == roomHostId) "speaker" else "listener"
            viewModel?.startVoiceSession(
                context = context.applicationContext,
                roomId = activeRoomId,
                userId = currentUserId,
                userName = currentUserName,
                initialRole = initialRole
            )
            if (currentUserId == roomHostId && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    LaunchedEffect(myRole) {
        voiceSession?.onRoleChanged(myRole)
        if (myRole == "speaker" || myRole == "host") {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val hostSeat = remember(participantsData, supabaseProfiles, voiceProfilesState, roomHostId, isHostPresent, currentUserProfile, currentUserId, speakingUserIds) {
        val hostProfile = supabaseProfiles.find { it.uid == roomHostId }
        val cachedProf = voiceProfilesState[roomHostId ?: ""] ?: com.example.realtime.VoiceRoomProfileManager.getCachedProfile(roomHostId ?: "")
        val snippet = com.example.realtime.VoiceRoomRealtimeManager.getUserSnippet(roomHostId ?: "")
        val name: String = (hostProfile?.displayName?.ifBlank { null }
            ?: hostProfile?.username?.ifBlank { null }
            ?: cachedProf?.name?.ifBlank { null }
            ?: snippet?.name?.ifBlank { null }
            ?: (if (currentUserId == roomHostId) (currentUserProfile?.displayName?.ifBlank { null } ?: currentUserProfile?.username?.ifBlank { null }) else null)
            ?: "Host")
        val avatar: String = (hostProfile?.avatar?.ifBlank { null }
            ?: cachedProf?.avatar?.ifBlank { null }
            ?: snippet?.avatar?.ifBlank { null }
            ?: (if (currentUserId == roomHostId) currentUserProfile?.avatar?.ifBlank { null } else null)
            ?: "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400")
        val flagCode: String = hostProfile?.countryCode ?: cachedProf?.countryCode ?: snippet?.countryCode ?: "in"
        val pHost = participantsData.find { it.user_id == roomHostId }
        val hostUid = hostProfile?.uid ?: (roomHostId ?: "")

        ChillRoomSpeaker(
            name = name,
            imageUrl = avatar,
            flagCode = flagCode,
            isMuted = if (currentUserId == roomHostId) !isMicOn else (pHost?.let { !it.is_mic_enabled } ?: true),
            isCenter = true,
            gradientColors = listOf(Color(0xFFFFB800), Color(0xFFF59E0B), Color(0xFFFFB800)),
            isHost = true,
            userId = hostUid,
            isHostAway = !isHostPresent,
            isSpeaking = speakingUserIds.contains(hostUid)
        )
    }

    val allRoomSeats = remember(hostSeat, participantsData, supabaseProfiles, voiceProfilesState, roomHostId, isMicOn, speakingUserIds) {
        if (participantsData.isEmpty()) {
            listOf(hostSeat)
        } else {
            participantsData.map { p ->
                val pProfile = supabaseProfiles.find { it.uid == p.user_id }
                val cachedProf = voiceProfilesState[p.user_id] ?: com.example.realtime.VoiceRoomProfileManager.getCachedProfile(p.user_id)
                val snippet = com.example.realtime.VoiceRoomRealtimeManager.getUserSnippet(p.user_id)
                val isHost = (p.role == "host") || (p.user_id == roomHostId)
                val roleLabel = if (isHost) "Host" else if (p.role == "speaker") "Speaker" else "Learner"
                val name: String = (pProfile?.displayName?.ifBlank { null }
                    ?: pProfile?.username?.ifBlank { null }
                    ?: cachedProf?.name?.ifBlank { null }
                    ?: snippet?.name?.ifBlank { null }
                    ?: (if (p.user_id == currentUserId) (currentUserProfile?.displayName?.ifBlank { null } ?: currentUserProfile?.username?.ifBlank { null }) else null)
                    ?: roleLabel)
                val avatar: String = (pProfile?.avatar?.ifBlank { null }
                    ?: cachedProf?.avatar?.ifBlank { null }
                    ?: snippet?.avatar?.ifBlank { null }
                    ?: (if (p.user_id == currentUserId) currentUserProfile?.avatar?.ifBlank { null } else null)
                    ?: "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400")
                val flagCode: String = pProfile?.countryCode ?: cachedProf?.countryCode ?: snippet?.countryCode ?: "in"
                ChillRoomSpeaker(
                    name = name,
                    imageUrl = avatar,
                    flagCode = flagCode,
                    isMuted = if (p.user_id == currentUserId) !isMicOn else !p.is_mic_enabled,
                    isCenter = isHost,
                    gradientColors = if (isHost) listOf(Color(0xFFFFB800), Color(0xFFF59E0B), Color(0xFFFFB800)) else listOf(Color(0xFF8B5CF6), Color(0xFFEC4899)),
                    isHost = isHost,
                    userId = p.user_id,
                    isHostAway = if (isHost) !isHostPresent else false,
                    isSpeaking = speakingUserIds.contains(p.user_id)
                )
            }
        }
    }

    val speakerSeats = remember(participantsData, supabaseProfiles, voiceProfilesState, roomHostId, hostSeat, isMicOn, speakingUserIds, blockedUserIds) {
        participantsData.filter { p ->
            val isHost = (p.role == "host") || (p.user_id == roomHostId)
            !isHost && p.role == "speaker" && !blockedUserIds.contains(p.user_id)
        }.sortedBy { it.joined_at ?: "" }.take(7).map { p ->
            val pProfile = supabaseProfiles.find { it.uid == p.user_id }
            val cachedProf = voiceProfilesState[p.user_id] ?: com.example.realtime.VoiceRoomProfileManager.getCachedProfile(p.user_id)
            val snippet = com.example.realtime.VoiceRoomRealtimeManager.getUserSnippet(p.user_id)
            val name: String = (pProfile?.displayName?.ifBlank { null }
                ?: pProfile?.username?.ifBlank { null }
                ?: cachedProf?.name?.ifBlank { null }
                ?: snippet?.name?.ifBlank { null }
                ?: (if (p.user_id == currentUserId) (currentUserProfile?.displayName?.ifBlank { null } ?: currentUserProfile?.username?.ifBlank { null }) else null)
                ?: "Speaker")
            val avatar: String = (pProfile?.avatar?.ifBlank { null }
                ?: cachedProf?.avatar?.ifBlank { null }
                ?: snippet?.avatar?.ifBlank { null }
                ?: (if (p.user_id == currentUserId) currentUserProfile?.avatar?.ifBlank { null } else null)
                ?: "https://images.unsplash.com/photo-1506794778202-cad84cf45f1d?w=400")
            val flagCode: String = (pProfile?.countryCode?.ifBlank { null }
                ?: cachedProf?.countryCode
                ?: snippet?.countryCode
                ?: "in")
            ChillRoomSpeaker(
                name = name,
                imageUrl = avatar,
                flagCode = flagCode,
                isMuted = if (p.user_id == currentUserId) !isMicOn else !p.is_mic_enabled,
                isCenter = false,
                gradientColors = listOf(Color(0xFF8B5CF6), Color(0xFFEC4899)),
                isHost = false,
                userId = p.user_id,
                isSpeaking = speakingUserIds.contains(p.user_id)
            )
        }
    }

    val listenerSeats = remember(participantsData, supabaseProfiles, voiceProfilesState, roomHostId, blockedUserIds) {
        participantsData.filter { p ->
            val isHost = (p.role == "host") || (p.user_id == roomHostId)
            !isHost && p.role != "speaker" && !blockedUserIds.contains(p.user_id)
        }.map { p ->
            val pProfile = supabaseProfiles.find { it.uid == p.user_id }
            val cachedProf = voiceProfilesState[p.user_id] ?: com.example.realtime.VoiceRoomProfileManager.getCachedProfile(p.user_id)
            val snippet = com.example.realtime.VoiceRoomRealtimeManager.getUserSnippet(p.user_id)
            val name: String = (pProfile?.displayName?.ifBlank { null }
                ?: pProfile?.username?.ifBlank { null }
                ?: cachedProf?.name?.ifBlank { null }
                ?: snippet?.name?.ifBlank { null }
                ?: (if (p.user_id == currentUserId) (currentUserProfile?.displayName?.ifBlank { null } ?: currentUserProfile?.username?.ifBlank { null }) else null)
                ?: "Learner")
            val avatar: String = (pProfile?.avatar?.ifBlank { null }
                ?: cachedProf?.avatar?.ifBlank { null }
                ?: snippet?.avatar?.ifBlank { null }
                ?: (if (p.user_id == currentUserId) currentUserProfile?.avatar?.ifBlank { null } else null)
                ?: "https://images.unsplash.com/photo-1517841905240-472988babdf9?w=400")
            val flagCode: String = (pProfile?.countryCode?.ifBlank { null }
                ?: cachedProf?.countryCode
                ?: snippet?.countryCode
                ?: "in")
            Triple(name, avatar, flagCode)
        }
    }

    val listenerUserIds = remember(participantsData, roomHostId, blockedUserIds) {
        participantsData.filter { p ->
            val isHost = (p.role == "host") || (p.user_id == roomHostId)
            !isHost && p.role != "speaker" && !blockedUserIds.contains(p.user_id)
        }.map { it.user_id }
    }

    val speakers = remember(hostSeat, speakerSeats) {
        listOf(hostSeat) + speakerSeats
    }

    LaunchedEffect(participantsData.size, roomHostId, activeRoomId) {
        if (currentUserId.isNotBlank() && currentUserId == roomHostId && activeRoomId.isNotBlank()) {
            withContext(Dispatchers.IO) {
                try {
                    val token = SupabaseSessionManager.getBearerToken(context)
                    val sCount = (1 + speakerSeats.size).coerceAtLeast(1)
                    val lCount = listenerSeats.size
                    val totalP = 1 + speakerSeats.size + listenerSeats.size
                    SupabaseClient.api.updateVoiceRoom(
                        auth = token,
                        idEq = "eq.$activeRoomId",
                        updates = UpdateVoiceRoomRequest(
                            speaking_count = sCount,
                            listening_count = lCount,
                            participants = totalP
                        )
                    )
                } catch (_: Exception) {}
            }
        }
    }

    // 10-second polling loop to reconcile deleted participants (only when app is in foreground)
    val currentLifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(activeRoomId) {
        while (isActive) {
            kotlinx.coroutines.delay(10_000)
            val isForeground = currentLifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
            if (isForeground && activeRoomId.isNotBlank()) {
                try {
                    val token = SupabaseSessionManager.getBearerToken(context)
                    val partsRes = SupabaseClient.api.getRoomParticipants(auth = token, roomIdEq = "eq.$activeRoomId")
                    if (partsRes.isSuccessful) {
                        val freshList = partsRes.body() ?: emptyList()
                        withContext(Dispatchers.Main) {
                            participantsData = freshList
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    LaunchedEffect(activeRoomId) {
        renderedMessageCount = 6
        withContext(Dispatchers.IO) {
            try {
                val token = SupabaseSessionManager.getBearerToken(context)
                val roomRes = SupabaseClient.api.getVoiceRoomById(auth = token, idEq = "eq.$activeRoomId")
                var roomObj = if (roomRes.isSuccessful) roomRes.body()?.firstOrNull() else null
                if (roomObj == null || roomObj.is_live == false || roomObj.status == "ended") {
                    // Grace period + refreshed auth check: retry 3 times to avoid false auto-close on newly created private rooms
                    for (retry in 1..3) {
                        delay(1500)
                        try {
                            val freshToken = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: SupabaseSessionManager.getBearerToken(context)
                            val retryRes = SupabaseClient.api.getVoiceRoomById(auth = freshToken, idEq = "eq.$activeRoomId")
                            if (retryRes.isSuccessful) {
                                val candidate = retryRes.body()?.firstOrNull()
                                if (candidate != null && candidate.is_live == true && candidate.status != "ended") {
                                    roomObj = candidate
                                    break
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }

                if (roomObj != null && (roomObj.is_live == false || roomObj.status == "ended")) {
                    withContext(Dispatchers.Main) {
                        triggerRoomEnded("host_ended", "initial_fetch_room_ended")
                    }
                    return@withContext
                }
                if (roomObj == null) {
                    withContext(Dispatchers.Main) {
                        triggerRoomEnded("host_ended", "initial_fetch_room_not_found_after_retries")
                    }
                    return@withContext
                }
                roomHostId = roomObj.host_id ?: ""
                viewModel?.setActiveRoomHostId(roomHostId)
                roomTitle = roomObj.title ?: "Voice Circle"
                roomDescription = roomObj.description ?: ""
                roomLanguage = roomObj.language ?: ""
                roomCountryCode = roomObj.language_code.orEmpty().ifBlank { roomObj.country_code.orEmpty() }.ifBlank { LanguageData.getFlagCodeForLanguage(roomLanguage) }
                isPrivateRoomState = roomObj.is_private ?: false
                joinCodeState = roomObj.join_code ?: ""
                if (currentUserId.isNotBlank()) {
                    try {
                        val token = SupabaseSessionManager.getBearerToken(context)
                        val invRes = SupabaseClient.api.getSpeakerRequests(
                            auth = token,
                            roomIdEq = "eq.$activeRoomId",
                            userIdEq = "eq.$currentUserId",
                            kindEq = "eq.invite",
                            statusEq = "eq.pending"
                        )
                        if (invRes.isSuccessful) {
                            val invList = invRes.body() ?: emptyList()
                            if (invList.isNotEmpty()) {
                                withContext(Dispatchers.Main) {
                                    pendingInviteState = invList.first()
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
                val partsRes = SupabaseClient.api.getRoomParticipants(auth = token, roomIdEq = "eq.$activeRoomId")
                val dbList = if (partsRes.isSuccessful) partsRes.body() ?: emptyList() else emptyList()
                val liveList = com.example.realtime.VoiceRoomRealtimeManager.getLiveParticipants(activeRoomId)
                val combined = (dbList + liveList).distinctBy { it.user_id }.toMutableList()
                if (currentUserId.isNotBlank() && combined.none { it.user_id == currentUserId }) {
                    combined.add(
                        SupabaseRoomParticipant(
                            room_id = activeRoomId,
                            user_id = currentUserId,
                            role = if (currentUserId == roomHostId) "host" else (if (isSpeaker) "speaker" else "listener"),
                            is_mic_enabled = isMicOn
                        )
                    )
                }
                withContext(Dispatchers.Main) {
                    participantsData = combined
                }

                // Authoritative moderation status check from backend
                val modStatus = ModerationManager.fetchMyModerationStatus(context)
                withContext(Dispatchers.Main) {
                    myModerationStatus = modStatus
                    if (modStatus?.action_type == "suspend" && ModerationManager.isActionActive(modStatus)) {
                        com.example.realtime.RoomMicController.setMic(false, "MODERATION_SUSPEND", context)
                    }
                }

                // Broadcast presence and ping so everyone in room knows we are here, and replies
                val myName = currentUserProfile?.displayName ?: currentUserProfile?.username ?: "Learner"
                val myAvatar = currentUserProfile?.avatar ?: ""
                val myCountry = currentUserProfile?.countryCode ?: "in"
                val myRole = if (currentUserId == roomHostId) "host" else (if (isSpeaker) "speaker" else "listener")

                com.example.realtime.VoiceRoomRealtimeManager.broadcastParticipantUpdate(
                    roomId = activeRoomId,
                    userId = currentUserId,
                    action = "joined",
                    role = myRole,
                    isMicEnabled = isMicOn,
                    userName = myName,
                    userAvatar = myAvatar,
                    countryCode = myCountry
                )
                triggerUserEntryAnimation(context, currentUserId, myName)
                com.example.realtime.VoiceRoomRealtimeManager.broadcastParticipantUpdate(
                    roomId = activeRoomId,
                    userId = currentUserId,
                    action = "ping"
                )

                // Query existing messages ordered by created_at
                val msgsRes = SupabaseClient.api.getRoomMessages(auth = token, roomIdEq = "eq.$activeRoomId")
                if (msgsRes.isSuccessful) {
                    val list = msgsRes.body() ?: emptyList()
                    Log.d("VoiceRoomScreen", "[InitialFetch] Fetched ${list.size} room_messages for room $activeRoomId")
                    val mapped = list.map { msg ->
                        Log.d("VoiceRoomScreen", "[InitialFetch] Message: id=${msg.id}, type=${msg.message_type}, text='${msg.message}', userId=${msg.user_id}, createdAt=${msg.created_at}")
                        val rawType = msg.message_type
                        val isSystem = rawType?.equals("system", ignoreCase = true) == true
                        val isGift = rawType?.equals("gift", ignoreCase = true) == true
                        val p = supabaseProfiles.find { it.uid == msg.user_id }
                        val isMe = (msg.user_id == currentUserId)
                        val name = if (isMe) (p?.displayName ?: "You") else (p?.displayName ?: p?.username ?: "User")
                        val avatar = p?.avatar ?: (if (isMe) "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=200" else "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400")
                        val badge = if (msg.user_id == roomHostId) "Host" else null

                        val (iconUrl, senderBold, recipientBold) = if (isGift) {
                            parseGiftDetails(msg.message ?: "", payloadMap = msg.payload)
                        } else Triple(null, null, null)

                        ChillRoomMessage(
                            senderName = name,
                            senderImageUrl = avatar,
                            badge = badge,
                            badgeColor = if (badge == "Host") ChillGoldIcon else ChillPurpleAccent,
                            text = msg.message ?: "",
                            id = msg.id,
                            userId = msg.user_id,
                            createdAt = msg.created_at,
                            messageType = if (isSystem) "system" else if (isGift) "gift" else (rawType ?: "chat"),
                            iconUrl = iconUrl,
                            senderNameBold = senderBold,
                            recipientNameBold = recipientBold
                        )
                    }
                    withContext(Dispatchers.Main) {
                        if (messages.isEmpty()) {
                            messages.addAll(mapped)
                        } else {
                            for (m in mapped) {
                                if (messages.none { it.id == m.id }) {
                                    messages.add(m)
                                }
                            }
                        }
                    }
                } else {
                    val err = msgsRes.errorBody()?.string().orEmpty()
                    Log.e("VoiceRoomScreen", "[InitialFetch] Failed to fetch room_messages: code=${msgsRes.code()}, error=$err")
                    logVoiceRoomDiagnostic(msgsRes.code() >= 500, "VoiceRoomScreen.initialFetch", "Failed fetching room_messages (${msgsRes.code()})", "roomId=$activeRoomId, err=$err")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("VoiceRoomScreen", "Error fetching voice room data from Supabase", e)
                logVoiceRoomDiagnostic(!com.example.util.ErrorMapper.isNetworkException(e), "VoiceRoomScreen.initialFetch", "Error fetching room data", "roomId=$activeRoomId", e)
            }
        }
    }

    LaunchedEffect(activeRoomId) {
        val currentToken = SupabaseSessionManager.getAccessToken(context)
        VoiceRoomRealtimeManager.setAuthToken(currentToken)
        VoiceRoomRealtimeManager.start()
        VoiceRoomRealtimeManager.subscribeRoomChannel(activeRoomId)
        VoiceRoomRealtimeManager.subscribeRoomSpeakerRequests(activeRoomId)
        VoiceRoomRealtimeManager.subscribeRoomMessages(activeRoomId)
        VoiceRoomRealtimeManager.events.collect { event ->
            when (event) {
                is RealtimeTableEvent.RoomEmojiBroadcast -> {
                    if (event.roomId == activeRoomId) {
                        val emojiUrl = if (event.emoji.startsWith("http")) {
                            event.emoji
                        } else {
                            com.example.ui.components.FluentEmojiAssets.getUrlForEmoji(event.emoji)
                        }
                        val reactionId = FloatingEmojiId(emojiUrl, System.currentTimeMillis() + (0..999).random())
                        withContext(Dispatchers.Main) {
                            activeReactions.add(reactionId)
                            val randomSpeaker = speakers.randomOrNull()?.name
                            if (randomSpeaker != null) {
                                val current = speakerReactions[randomSpeaker] ?: emptyList()
                                speakerReactions[randomSpeaker] = current + reactionId
                            }
                        }
                    }
                }
                is RealtimeTableEvent.ParticipantChanged -> {
                    if (event.roomId.isNullOrBlank() || event.roomId == activeRoomId) {
                        val targetUid = event.userId ?: event.record?.optString("user_id").orEmpty()
                        val action = event.eventType.lowercase()
                        val targetRole = event.role ?: event.record?.optString("role") ?: "listener"
                        val targetMic = event.isMicEnabled ?: event.record?.optBoolean("is_mic_enabled", false) ?: false

                        val targetName = event.userName ?: event.record?.optString("user_name") ?: "Learner"

                        if (action == "ping") {
                            // Another participant is pinging for presence; reply with our info
                            if (currentUserId.isNotBlank()) {
                                val myName = currentUserProfile?.displayName ?: currentUserProfile?.username ?: "Learner"
                                val myAvatar = currentUserProfile?.avatar ?: ""
                                val myCountry = currentUserProfile?.countryCode ?: "in"
                                val myRole = if (currentUserId == roomHostId) "host" else (if (isSpeaker) "speaker" else "listener")
                                com.example.realtime.VoiceRoomRealtimeManager.broadcastParticipantUpdate(
                                    roomId = activeRoomId,
                                    userId = currentUserId,
                                    action = "sync_presence",
                                    role = myRole,
                                    isMicEnabled = isMicOn,
                                    userName = myName,
                                    userAvatar = myAvatar,
                                    countryCode = myCountry
                                )
                            }
                        } else if (action == "left" || action == "delete" || action == "kicked") {
                            if (targetUid.isNotBlank()) {
                                withContext(Dispatchers.Main) {
                                    participantsData = participantsData.filter { it.user_id != targetUid }
                                }
                            }
                        } else if (action in listOf("joined", "sync_presence", "update", "insert", "speaker_promoted")) {
                            if (targetUid.isNotBlank()) {
                                com.example.realtime.VoiceRoomProfileManager.recordProfile(targetUid, event.userName, event.userAvatar)
                                com.example.realtime.VoiceRoomProfileManager.loadParticipantProfile(context, targetUid, viewModel)
                                if (action == "joined") {
                                    triggerUserEntryAnimation(context, targetUid, targetName)
                                    val held = attachedRoomGroup
                                    if (held != null && targetUid != currentUserId && (currentUserId == roomHostId || held.holderUserId == currentUserId)) {
                                        com.example.realtime.VoiceRoomRealtimeManager.broadcastRoomGroupUpdate(
                                            roomId = activeRoomId,
                                            groupId = held.groupId,
                                            groupName = held.groupName,
                                            description = held.description,
                                            avatarUrl = held.avatarUrl,
                                            inviteCode = held.inviteCode,
                                            memberCount = held.memberCount,
                                            approveNewMembers = held.approveNewMembers,
                                            whoCanAddMembers = held.whoCanAddMembers,
                                            holderUserId = held.holderUserId,
                                            holderName = held.holderName,
                                            action = "attached"
                                        )
                                    }
                                }
                                val effectiveRole = if (targetUid == roomHostId) "host" else targetRole
                                withContext(Dispatchers.Main) {
                                    val existingIndex = participantsData.indexOfFirst { it.user_id == targetUid }
                                    if (existingIndex >= 0) {
                                        val updated = participantsData.toMutableList()
                                        updated[existingIndex] = updated[existingIndex].copy(
                                            role = effectiveRole,
                                            is_mic_enabled = targetMic
                                        )
                                        participantsData = updated
                                    } else {
                                        participantsData = participantsData + SupabaseRoomParticipant(
                                            room_id = activeRoomId,
                                            user_id = targetUid,
                                            role = effectiveRole,
                                            is_mic_enabled = targetMic
                                        )
                                    }
                                    if (targetUid == currentUserId) {
                                        val previousRole = participantsData.find { it.user_id == currentUserId }?.role ?: "listener"
                                        if (previousRole != "speaker" && effectiveRole == "speaker") {
                                            isSpeakerRequestPending = false
                                            com.example.realtime.RoomMicController.onRoleChanged("speaker", targetMic)
                                        }
                                    }
                                }
                            }
                        }

                        // Fetch fresh list from API in background on any participant update event
                        scope.launch(Dispatchers.IO) {
                            try {
                                val token = SupabaseSessionManager.getBearerToken(context)
                                val partsRes = SupabaseClient.api.getRoomParticipants(auth = token, roomIdEq = "eq.$activeRoomId")
                                if (partsRes.isSuccessful) {
                                    val list = partsRes.body() ?: emptyList()
                                    withContext(Dispatchers.Main) {
                                        participantsData = list
                                    }
                                }
                            } catch (_: Exception) {}
                        }
                    }
                }
                is RealtimeTableEvent.RoomChatBroadcast -> {
                    if (event.roomId == activeRoomId) {
                        val senderUid = event.userId
                        if (senderUid.isNotBlank() && senderUid != "anon_user" && senderUid != "System") {
                            withContext(Dispatchers.Main) {
                                if (participantsData.none { it.user_id == senderUid }) {
                                    participantsData = participantsData + SupabaseRoomParticipant(
                                        room_id = activeRoomId,
                                        user_id = senderUid,
                                        role = if (senderUid == roomHostId) "host" else "listener",
                                        is_mic_enabled = false
                                    )
                                }
                            }
                        }
                        if (event.message.contains("joined the room", ignoreCase = true) ||
                            event.message.contains("left the room", ignoreCase = true) ||
                            event.senderName.equals("System", ignoreCase = true)
                        ) {
                            scope.launch(Dispatchers.IO) {
                                try {
                                    val token = SupabaseSessionManager.getBearerToken(context)
                                    val partsRes = SupabaseClient.api.getRoomParticipants(auth = token, roomIdEq = "eq.$activeRoomId")
                                    if (partsRes.isSuccessful) {
                                        val list = partsRes.body() ?: emptyList()
                                        withContext(Dispatchers.Main) {
                                            participantsData = list
                                        }
                                    }
                                } catch (_: Exception) {}
                            }
                        }
                        withContext(Dispatchers.Main) {
                            val isBlockedSender = senderUid.isNotBlank() &&
                                !event.senderName.equals("System", ignoreCase = true) &&
                                com.example.repository.BlockRepository.blockedUserIds.value.contains(senderUid)
                            if (!isBlockedSender && messages.none { it.id == event.messageId }) {
                                val isMe = (event.userId == currentUserId)
                                val name = if (isMe) "You" else event.senderName.ifBlank { "User" }
                                val avatar = event.senderAvatar.ifBlank {
                                    if (isMe) "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=200"
                                    else "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400"
                                }
                                val badge = if (event.userId == roomHostId) "Host" else null
                                messages.add(
                                    ChillRoomMessage(
                                        senderName = name,
                                        senderImageUrl = avatar,
                                        badge = badge,
                                        badgeColor = if (badge == "Host") ChillGoldIcon else ChillPurpleAccent,
                                        text = event.message,
                                        id = event.messageId,
                                        userId = event.userId,
                                        createdAt = null
                                    )
                                )
                            }
                        }
                    }
                }
                is RealtimeTableEvent.RoomMessageInserted -> {
                    val record = event.record
                    Log.d("VoiceRoomScreen", "[Realtime] RoomMessageInserted received: record=$record, eventRoomId=${event.roomId}, activeRoomId=$activeRoomId")
                    if (record != null) {
                        val rId = record.optString("room_id")
                        if (rId == activeRoomId || event.roomId == activeRoomId || rId.isBlank()) {
                            val msgId = record.optString("id")
                            val userId = record.optString("user_id")
                            val text = record.optString("message")
                            val createdAt = record.optString("created_at")
                            val msgType = record.optString("message_type")
                            val isGift = msgType.equals("gift", ignoreCase = true)

                            // Only process gift messages from postgres_changes to rely on Realtime Broadcast for user and system messages
                            if (isGift) {
                                val rawPayload = record.opt("payload")
                                val payloadObj = if (rawPayload is org.json.JSONObject) rawPayload else if (rawPayload is String) {
                                    try { org.json.JSONObject(rawPayload) } catch (_: Exception) { null }
                                } else null

                                val (iconUrl, senderBold, recipientBold) = parseGiftDetails(text, payloadObj = payloadObj)

                                Log.d("VoiceRoomScreen", "[Realtime] Processing gift message: id=$msgId, text='$text', userId=$userId")

                                withContext(Dispatchers.Main) {
                                    val isBlockedGiftSender = userId.isNotBlank() &&
                                        com.example.repository.BlockRepository.blockedUserIds.value.contains(userId)
                                    if (!isBlockedGiftSender && (msgId.isBlank() || messages.none { it.id == msgId })) {
                                        val p = supabaseProfiles.find { it.uid == userId }
                                        val isMe = (userId == currentUserId)
                                        val name = if (isMe) (p?.displayName ?: "You") else (p?.displayName ?: p?.username ?: "User")
                                        val avatar = p?.avatar ?: (if (isMe) "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=200" else "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400")
                                        val badge = if (userId == roomHostId) "Host" else null
                                        messages.add(
                                            ChillRoomMessage(
                                                senderName = name,
                                                senderImageUrl = avatar,
                                                badge = badge,
                                                badgeColor = if (badge == "Host") ChillGoldIcon else ChillPurpleAccent,
                                                text = text,
                                                id = msgId,
                                                userId = userId,
                                                createdAt = createdAt,
                                                messageType = "gift",
                                                iconUrl = iconUrl,
                                                senderNameBold = senderBold,
                                                recipientNameBold = recipientBold
                                            )
                                        )

                                        val tier = payloadObj?.optInt("animation_tier", 0)?.takeIf { it > 0 }
                                            ?: payloadObj?.optInt("tier", 0)?.takeIf { it > 0 }
                                            ?: when {
                                                text.contains("Crown", ignoreCase = true) || text.contains("Diamond", ignoreCase = true) || text.contains("Cake", ignoreCase = true) || text.contains("Firework", ignoreCase = true) -> 3
                                                text.contains("Teddy", ignoreCase = true) || text.contains("Rose", ignoreCase = true) -> 2
                                                else -> 1
                                            }
                                        val qty = payloadObj?.optInt("quantity", 1)?.coerceAtLeast(1) ?: 1
                                        val sName = senderBold ?: name
                                        val rName = recipientBold ?: payloadObj?.optString("recipient_name") ?: "someone"
                                        val rIdParam = payloadObj?.optString("recipient_id") ?: ""

                                        val animData = GiftAnimationData(
                                            id = if (msgId.isNotBlank()) msgId else "gift_${System.currentTimeMillis()}_${(100..999).random()}",
                                            iconUrl = iconUrl ?: payloadObj?.optString("icon_url") ?: "",
                                            animationTier = tier,
                                            animationUrl = payloadObj?.optString("animation_url"),
                                            quantity = qty,
                                            senderName = sName,
                                            recipientName = rName,
                                            recipientId = rIdParam,
                                            giftName = payloadObj?.optString("gift_name")
                                        )
                                        GiftAnimationManager.enqueueAnimation(animData, context)
                                    }
                                }
                            }
                        }
                    }
                }
                is RealtimeTableEvent.RoomGroupAttachedEvent -> {
                    if (event.roomId == activeRoomId) {
                        withContext(Dispatchers.Main) {
                            if (event.action.equals("removed", ignoreCase = true) || event.groupId.isBlank()) {
                                attachedRoomGroup = null
                                attachedGroupJoinStatus = null
                            } else {
                                attachedRoomGroup = VoiceRoomAttachedGroup(
                                    groupId = event.groupId,
                                    groupName = event.groupName,
                                    description = event.description,
                                    avatarUrl = event.avatarUrl,
                                    inviteCode = event.inviteCode,
                                    memberCount = event.memberCount,
                                    approveNewMembers = event.approveNewMembers,
                                    whoCanAddMembers = event.whoCanAddMembers,
                                    holderUserId = event.holderUserId,
                                    holderName = event.holderName
                                )
                                attachedGroupJoinStatus = null
                            }
                        }
                    }
                }
                is RealtimeTableEvent.ModerationActionEnforced -> {
                    val mySupabaseUid = currentUserId.ifBlank { SupabaseSessionManager.getUserId(context) ?: "" }
                    val myFirebaseUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: ""
                    val targetUid = event.targetUserId.trim()

                    val isTargetMe = targetUid.isNotBlank() && (
                        (mySupabaseUid.isNotBlank() && targetUid.equals(mySupabaseUid, ignoreCase = true)) ||
                        (myFirebaseUid.isNotBlank() && targetUid.equals(myFirebaseUid, ignoreCase = true))
                    )

                    if (isTargetMe) {
                        Log.w("VoiceRoomScreen", "Moderation action received via realtime for ME: ${event.actionType}")
                        val updated = ModerationManager.fetchMyModerationStatus(context)
                        withContext(Dispatchers.Main) {
                            myModerationStatus = updated
                            if (event.actionType == "suspend") {
                                com.example.realtime.RoomMicController.setMic(false, "MODERATION_SUSPEND_REALTIME", context)
                                Toast.makeText(context, "Account suspended: ${event.reason ?: "Violation of guidelines"}", Toast.LENGTH_LONG).show()
                            } else if (event.actionType == "warning") {
                                Toast.makeText(context, "Community Warning: Messaging disabled for 1 hour.", Toast.LENGTH_LONG).show()
                            } else if (event.actionType == "mute") {
                                Toast.makeText(context, "Chat muted by moderation.", Toast.LENGTH_LONG).show()
                            }
                        }
                    } else {
                        Log.d("VoiceRoomScreen", "Ignoring realtime moderation broadcast for target '$targetUid': not for current user ('$mySupabaseUid' / '$myFirebaseUid')")
                    }
                }
                is RealtimeTableEvent.RoomLifecycleEvent -> {
                    if (!event.roomId.isNullOrBlank() && event.roomId == activeRoomId) {
                        if (event.action == "room_ended") {
                            withContext(Dispatchers.Main) {
                                triggerRoomEnded("host_ended", "realtime_room_lifecycle_ended")
                            }
                        }
                    }
                }
                is RealtimeTableEvent.VoiceRoomChanged -> {
                    val record = event.record
                    val rId = record?.optString("id")
                    if (!rId.isNullOrBlank() && rId == activeRoomId) {
                        val isLive = record?.optBoolean("is_live", true) ?: true
                        val status = record?.optString("status") ?: "active"
                        if (!isLive || status == "ended" || event.eventType.equals("DELETE", ignoreCase = true)) {
                            withContext(Dispatchers.Main) {
                                triggerRoomEnded("host_ended", "realtime_voice_room_changed")
                            }
                        }
                    }
                }
                is RealtimeTableEvent.SpeakerRequestChanged -> {
                    if (event.roomId == activeRoomId || event.roomId.isNullOrBlank()) {
                        val targetUid = event.userId ?: ""
                        val reqStatus = event.status ?: event.eventType
                        val isHost = (currentUserId.isNotBlank() && roomHostId != null && currentUserId.equals(roomHostId, ignoreCase = true))

                        withContext(Dispatchers.Main) {
                            latestReqKind = event.kind
                            latestReqStatus = reqStatus
                        }

                        if (isHost) {
                            viewModel?.checkPendingSpeakerRequestsForHost(activeRoomId, context)
                        }

                        if (targetUid.isNotBlank() && targetUid == currentUserId) {
                            val reqKind = event.kind
                            if (reqKind == "invite" && (reqStatus == "pending" || event.eventType == "INSERT")) {
                                withContext(Dispatchers.Main) {
                                    pendingInviteState = com.example.SupabaseSpeakerRequest(
                                        id = event.requestId ?: "inv_${System.currentTimeMillis()}",
                                        room_id = activeRoomId,
                                        user_id = currentUserId,
                                        status = "pending",
                                        kind = "invite",
                                        invited_by = event.invitedBy
                                    )
                                }
                            } else if (reqStatus == "accepted") {
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(context, "You are now a speaker!", Toast.LENGTH_SHORT).show()
                                    isSpeakerRequestPending = false
                                    com.example.realtime.RoomMicController.onRoleChanged("speaker", true)
                                    viewModel?.fetchRoomToken(activeRoomId, context)
                                }
                                scope.launch(Dispatchers.IO) {
                                    try {
                                        val token = SupabaseSessionManager.getBearerToken(context)
                                        val partsRes = SupabaseClient.api.getRoomParticipants(auth = token, roomIdEq = "eq.$activeRoomId")
                                        if (partsRes.isSuccessful) {
                                            val list = partsRes.body() ?: emptyList()
                                            withContext(Dispatchers.Main) {
                                                participantsData = list
                                            }
                                        }
                                    } catch (_: Exception) {}
                                }
                            } else if (reqStatus == "declined") {
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(context, "Host declined your request.", Toast.LENGTH_SHORT).show()
                                    isSpeakerRequestPending = false
                                }
                                viewModel?.checkMySpeakerRequest(activeRoomId, context)
                            }
                        }
                    }
                }
                is RealtimeTableEvent.RoomScreenShareChanged -> {
                    RoomScreenShareManager.onRealtimeShareEvent(context, event)
                }
                is RealtimeTableEvent.RoomGameSessionChanged -> {
                    RoomGamesManager.onRealtimeSessionEvent(context, event)
                }
                is RealtimeTableEvent.RoomNumberGameChanged -> {
                    NumberGuessManager.onRealtimeGameChanged(context, event)
                }
                is RealtimeTableEvent.RoomNumberGuessInserted -> {
                    NumberGuessManager.onRealtimeGuessInserted(event)
                }
                is RealtimeTableEvent.Reconnected -> {
                    RoomGamesManager.onRealtimeReconnected(context)
                }
                else -> {}
            }
        }
    }

    DisposableEffect(activeRoomId) {
        onDispose {
            VoiceRoomRealtimeManager.leaveRoomChannel(activeRoomId)
            if (viewModel?.activeRoomId?.value != activeRoomId) {
                RoomScreenShareManager.onRoomExited(context, activeRoomId, "room_screen_disposed")
                RoomGamesManager.onRoomExited(context, activeRoomId, "room_screen_disposed")
            }
        }
    }

    var chatInputValue by remember { mutableStateOf("") }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var showReactionsBar by remember { mutableStateOf(false) }
    var showInviteFriendSheet by remember { mutableStateOf(false) }
    var isRefreshingDrawer by remember { mutableStateOf(false) }

    val handleRefreshAudience: () -> Unit = {
        if (activeRoomId.isNotBlank() && !isRefreshingDrawer) {
            isRefreshingDrawer = true
            scope.launch(Dispatchers.IO) {
                try {
                    val uid = SupabaseSessionManager.ensureActiveSession(context) ?: SupabaseSessionManager.getUserId(context) ?: currentUserId
                    val isHost = (uid.isNotBlank() && roomHostId != null && uid.equals(roomHostId, ignoreCase = true))
                    if (isHost) {
                        viewModel?.checkPendingSpeakerRequestsForHost(activeRoomId, context)
                    }
                    val token = SupabaseSessionManager.getBearerToken(context)
                    val partsRes = SupabaseClient.api.getRoomParticipants(auth = token, roomIdEq = "eq.$activeRoomId")
                    if (partsRes.isSuccessful) {
                        val list = partsRes.body() ?: emptyList()
                        val uids = list.map { it.user_id }.filter { it.isNotBlank() }.distinct()
                        if (uids.isNotEmpty()) {
                            com.example.realtime.VoiceRoomProfileManager.loadParticipants(context, uids, viewModel)
                            com.example.repository.LevelRepository.prefetchLevels(context, uids)
                        }
                        withContext(Dispatchers.Main) {
                            participantsData = list
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    withContext(Dispatchers.Main) {
                        isRefreshingDrawer = false
                    }
                }
            }
        }
    }

    val handleInviteToMic: (String, String) -> Unit = { targetUserId, targetName ->
        if (targetUserId.isNotBlank() && activeRoomId.isNotBlank()) {
            viewModel?.inviteToSpeakerSeat(activeRoomId, targetUserId, context) { ok, msg ->
                Toast.makeText(
                    context,
                    msg ?: if (ok) "Mic invitation sent to $targetName!" else "Could not invite $targetName",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val handleKickParticipant: (String, String) -> Unit = { targetUserId, targetUserName ->
        if (targetUserId.isNotBlank() && activeRoomId.isNotBlank()) {
            scope.launch(Dispatchers.IO) {
                val bearerToken = SupabaseSessionManager.getBearerToken(context)
                var kicked = false
                try {
                    val req = ModeratorActionRequest(
                        target_user_id = targetUserId,
                        action_type = "kick_from_room",
                        room_id = activeRoomId,
                        reason = "Host removed participant"
                    )
                    val res = SupabaseClient.api.executeModeratorAction(auth = bearerToken, request = req)
                    if (res.isSuccessful) {
                        kicked = true
                    } else {
                        val leaveRes = SupabaseClient.api.leaveRoomParticipant(
                            auth = bearerToken,
                            roomIdEq = "eq.$activeRoomId",
                            userIdEq = "eq.$targetUserId"
                        )
                        kicked = leaveRes.isSuccessful
                    }
                } catch (_: Exception) {
                    try {
                        val leaveRes = SupabaseClient.api.leaveRoomParticipant(
                            auth = bearerToken,
                            roomIdEq = "eq.$activeRoomId",
                            userIdEq = "eq.$targetUserId"
                        )
                        kicked = leaveRes.isSuccessful
                    } catch (_: Exception) {}
                }
                withContext(Dispatchers.Main) {
                    if (kicked) {
                        participantsData = participantsData.filterNot { it.user_id == targetUserId }
                        Toast.makeText(context, "$targetUserName removed from the room.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Could not remove $targetUserName.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    LaunchedEffect(showPeopleSheet) {
        if (showPeopleSheet && activeRoomId.isNotBlank()) {
            val uid = SupabaseSessionManager.ensureActiveSession(context) ?: SupabaseSessionManager.getUserId(context) ?: currentUserId
            if (uid.isNotBlank()) currentUserId = uid
            val isHost = (uid.isNotBlank() && roomHostId != null && uid.equals(roomHostId, ignoreCase = true))
            Log.d("HostSpeakerRequests", "showPeopleSheet opened: isHost=$isHost, uid=$uid, hostId=$roomHostId, roomId=$activeRoomId")
            if (isHost) {
                viewModel?.checkPendingSpeakerRequestsForHost(activeRoomId, context)
            }
            withContext(Dispatchers.IO) {
                try {
                    val token = SupabaseSessionManager.getBearerToken(context)
                    val partsRes = SupabaseClient.api.getRoomParticipants(auth = token, roomIdEq = "eq.$activeRoomId")
                    if (partsRes.isSuccessful) {
                        val list = partsRes.body() ?: emptyList()
                        val uids = list.map { it.user_id }.filter { it.isNotBlank() }.distinct()
                        if (uids.isNotEmpty()) {
                            com.example.realtime.VoiceRoomProfileManager.loadParticipants(context, uids, viewModel)
                            com.example.repository.LevelRepository.prefetchLevels(context, uids)
                        }
                        withContext(Dispatchers.Main) {
                            participantsData = list
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    LaunchedEffect(activeRoomId, roomHostId, currentUserId) {
        while (isActive && activeRoomId.isNotBlank()) {
            delay(9000)
            try {
                // 1. Fetch room status & enforce server-authoritative 3-minute grace period (authenticated for private rooms)
                val pollToken = SupabaseSessionManager.getBearerToken(context)
                val roomsRes = SupabaseClient.api.getVoiceRoomById(auth = pollToken, idEq = "eq.$activeRoomId")
                if (roomsRes.isSuccessful) {
                    var roomObj = roomsRes.body()?.firstOrNull()
                    if (roomObj == null) {
                        // Retry with fresh authenticated bearer token before treating missing row as ended
                        val maxRetries = if ((System.currentTimeMillis() - roomEnteredAt) < 10_000L) 3 else 1
                        for (retry in 1..maxRetries) {
                            delay(if (maxRetries > 1) 2000 else 800)
                            try {
                                val freshToken = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: pollToken
                                val retryRes = SupabaseClient.api.getVoiceRoomById(auth = freshToken, idEq = "eq.$activeRoomId")
                                if (retryRes.isSuccessful && !retryRes.body().isNullOrEmpty()) {
                                    roomObj = retryRes.body()!!.first()
                                    break
                                }
                            } catch (_: Exception) {}
                        }
                    }

                    if (roomObj == null || roomObj.is_live == false || roomObj.status == "ended") {
                        withContext(Dispatchers.Main) {
                            triggerRoomEnded("host_ended", "polling_room_status_ended")
                        }
                        break
                    } else {
                        val hostLeftStr = roomObj.host_left_at
                        if (!hostLeftStr.isNullOrBlank()) {
                            val leftEpoch = try {
                                java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                                }.parse(hostLeftStr)?.time ?: 0L
                            } catch (_: Exception) { 0L }

                            if (leftEpoch > 0L) {
                                val elapsedSec = ((System.currentTimeMillis() - leftEpoch) / 1000).toInt()
                                val remaining = 180 - elapsedSec
                                if (remaining > 0) {
                                    withContext(Dispatchers.Main) {
                                        hostAwaySecondsLeft = remaining
                                    }
                                } else {
                                    // 3-minute grace period expired without host return
                                    val token = SupabaseSessionManager.getBearerToken(context)
                                    try {
                                        SupabaseClient.api.checkAndCleanupEndedRooms(auth = token)
                                    } catch (_: Exception) {}
                                    withContext(Dispatchers.Main) {
                                        triggerRoomEnded("host_timeout", "polling_host_timeout_expired")
                                    }
                                    break
                                }
                            }
                        } else {
                            withContext(Dispatchers.Main) {
                                hostAwaySecondsLeft = null
                            }
                        }
                    }
                }

                // 2. Fetch room participants
                val partsRes = SupabaseClient.api.getRoomParticipants(auth = pollToken, roomIdEq = "eq.$activeRoomId")
                if (partsRes.isSuccessful) {
                    val list = partsRes.body() ?: emptyList()
                    val liveList = com.example.realtime.VoiceRoomRealtimeManager.getLiveParticipants(activeRoomId)
                    val combined = (list + liveList).distinctBy { it.user_id }
                    withContext(Dispatchers.Main) {
                        if (combined.isNotEmpty()) {
                            participantsData = combined
                        }
                    }
                }
                val uid = SupabaseSessionManager.getUserId(context) ?: currentUserId
                val isHost = (uid.isNotBlank() && !roomHostId.isNullOrBlank() && uid.equals(roomHostId, ignoreCase = true))
                if (isHost) {
                    viewModel?.checkPendingSpeakerRequestsForHost(activeRoomId, context)
                } else {
                    viewModel?.checkMySpeakerRequest(activeRoomId, context)
                }
            } catch (_: Exception) {}
        }
    }

    LaunchedEffect(activeRoomId, roomHostId, currentUserId) {
        if (activeRoomId.isNotBlank()) {
            val uid = SupabaseSessionManager.getUserId(context) ?: currentUserId
            if (uid.isNotBlank() && currentUserId.isBlank()) {
                currentUserId = uid
            }
            val isHost = (uid.isNotBlank() && roomHostId != null && uid.equals(roomHostId, ignoreCase = true))
            Log.d("HostSpeakerRequests", "LaunchedEffect room sync: isHost=$isHost, uid=$uid, hostId=$roomHostId, roomId=$activeRoomId")
            if (isHost) {
                viewModel?.checkPendingSpeakerRequestsForHost(activeRoomId, context)
            } else {
                viewModel?.checkMySpeakerRequest(activeRoomId, context)
            }
        }
    }

    val allVisibleUserIds = remember(participantsData, roomHostId, messages.size) {
        (participantsData.map { it.user_id } +
            listOfNotNull(roomHostId) +
            messages.mapNotNull { it.userId })
            .filter { it.isNotBlank() }
            .distinct()
    }
    val syncedCosmeticIds = remember(activeRoomId) { mutableSetOf<String>() }

    LaunchedEffect(allVisibleUserIds) {
        val missingIds = allVisibleUserIds.filter { it !in syncedCosmeticIds }
        if (missingIds.isNotEmpty()) {
            syncedCosmeticIds.addAll(missingIds)
            com.example.store.CosmeticsManager.batchFetchUserCosmetics(context, missingIds)
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, activeRoomId, roomHostId) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && activeRoomId.isNotBlank()) {
                val uid = SupabaseSessionManager.getUserId(context) ?: currentUserId
                val isHost = (uid.isNotBlank() && roomHostId != null && uid.equals(roomHostId, ignoreCase = true))
                Log.d("HostSpeakerRequests", "ON_RESUME event: isHost=$isHost, uid=$uid, hostId=$roomHostId, roomId=$activeRoomId")
                viewModel?.refreshActiveRoomSpeakers(activeRoomId, context)
                if (isHost) {
                    viewModel?.hostRejoinVoiceRoom(activeRoomId, context, trigger = "on_resume_screen_reopen")
                    viewModel?.checkPendingSpeakerRequestsForHost(activeRoomId, context)
                } else {
                    viewModel?.checkMySpeakerRequest(activeRoomId, context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val handleRequestSpeakerSeat: () -> Unit = {
        val myPart = participantsData.find { it.user_id == currentUserId }
        val isAlreadySpeaker = (currentUserId == roomHostId || myPart?.role == "speaker" || speakerSeats.any { it.userId == currentUserId })
        if (isAlreadySpeaker) {
            Toast.makeText(context, "You are already a speaker in this room.", Toast.LENGTH_SHORT).show()
        } else if (isSpeakerRequestPending || mySpeakerRequestStatus == "pending") {
            Toast.makeText(context, "Your request to speak is pending host approval", Toast.LENGTH_SHORT).show()
        } else {
            isSpeakerRequestSubmitting = true
            if (viewModel != null) {
                viewModel.requestSpeakerSeat(activeRoomId, context) { success, message ->
                    isSpeakerRequestSubmitting = false
                    if (success) {
                        isSpeakerRequestPending = true
                    }
                    message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                }
            } else {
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
                                isSpeakerRequestSubmitting = false
                                Toast.makeText(context, "Please sign in to request a speaker seat.", Toast.LENGTH_SHORT).show()
                            }
                            return@launch
                        }

                        var reqId = "req_${System.currentTimeMillis()}"
                        var isSuccess = false
                        var rpcHandledError = false
                        var errorMsg: String? = null

                        try {
                            val rpcRes = SupabaseClient.api.requestSpeakerSeat(
                                auth = token,
                                body = mapOf("p_room_id" to activeRoomId)
                            )
                            if (rpcRes.isSuccessful || rpcRes.code() == 409) {
                                isSuccess = true
                                val rawBody = rpcRes.body()?.string()
                                if (!rawBody.isNullOrBlank()) {
                                    try {
                                        val idFromObj = org.json.JSONObject(rawBody).optString("request_id")
                                        if (!idFromObj.isNullOrBlank()) reqId = idFromObj
                                    } catch (_: Exception) {}
                                }
                            } else if (rpcRes.code() != 404 && rpcRes.code() < 500) {
                                rpcHandledError = true
                                errorMsg = com.example.util.ErrorMapper.mapHttp(
                                    rpcRes.code(),
                                    rpcRes.errorBody()?.string().orEmpty()
                                )
                            }
                        } catch (_: Exception) {}

                        if (!isSuccess && !rpcHandledError) {
                            val res = SupabaseClient.api.createSpeakerRequest(
                                auth = token,
                                body = SpeakerRequestInsert(
                                    room_id = activeRoomId,
                                    user_id = uid,
                                    status = "pending"
                                )
                            )
                            isSuccess = res.isSuccessful || res.code() == 409
                        }

                        withContext(Dispatchers.Main) {
                            isSpeakerRequestSubmitting = false
                            if (isSuccess) {
                                isSpeakerRequestPending = true
                                val myName = currentUserProfile?.displayName ?: currentUserProfile?.username ?: "Learner"
                                val myAvatar = currentUserProfile?.avatar ?: "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400"
                                com.example.realtime.VoiceRoomRealtimeManager.broadcastSpeakerRequest(
                                    roomId = activeRoomId,
                                    requestId = reqId,
                                    userId = uid,
                                    action = "requested",
                                    status = "pending",
                                    userName = myName,
                                    userAvatar = myAvatar
                                )
                                Toast.makeText(context, "Request to speak sent to host!", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, errorMsg ?: "Could not submit speaker request.", Toast.LENGTH_SHORT).show()
                                logVoiceRoomDiagnostic(false, "VoiceRoomScreen.speakerRequest", "Could not submit speaker request", "roomId=$activeRoomId, err=$errorMsg")
                            }
                        }
                    } catch (e: Exception) {
                        logVoiceRoomDiagnostic(true, "VoiceRoomScreen.speakerRequest", "Exception sending speaker request", "roomId=$activeRoomId", e)
                        withContext(Dispatchers.Main) {
                            isSpeakerRequestSubmitting = false
                            Toast.makeText(context, "Error sending request to speak", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }
    var showMoreFeaturesSheet by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showEditRoomSheet by remember { mutableStateOf(false) }
    
    // Gift Sheet State Variables
    var showGiftSheet by remember { mutableStateOf(false) }
    var giftTargetUserId by remember { mutableStateOf<String?>(null) }
    var selectedGift by remember { mutableStateOf(giftItemsList[0]) }
    var userCoins by remember { mutableStateOf(1250) }
    var selectedGiftTargetUser by remember { mutableStateOf("Riya") }
    var selectedGiftMultiplier by remember { mutableStateOf(1) }
    var isChangingGift by remember { mutableStateOf(false) }

    // Report Bottom Sheet States
    var selectedReportReasonIndex by remember { mutableStateOf(0) }
    var reportScreenshotUrl by remember { mutableStateOf<String?>(null) }
    var reportAudioClipUrl by remember { mutableStateOf<String?>(null) }
    var isUploadingScreenshot by remember { mutableStateOf(false) }
    var isUploadingClip by remember { mutableStateOf(false) }
    var isSubmittingReport by remember { mutableStateOf(false) }
    var reportAdditionalDetails by remember { mutableStateOf("") }
    var reportBlockHostToo by remember { mutableStateOf(false) }
    var showReportSubmittedSheet by remember { mutableStateOf(false) }

    val reportScreenshotLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            isUploadingScreenshot = true
            scope.launch(Dispatchers.IO) {
                try {
                    val inputStream = context.contentResolver.openInputStream(uri)
                    val bytes = inputStream?.readBytes()
                    inputStream?.close()
                    if (bytes != null && bytes.isNotEmpty()) {
                        val filename = "report_shot_${System.currentTimeMillis()}.jpg"
                        val reqBody = bytes.toRequestBody("image/jpeg".toMediaTypeOrNull(), 0, bytes.size)
                        
                        // Ensure session is fresh and authenticated
                        SupabaseSessionManager.ensureActiveSession(context)
                        val bearerAuth = SupabaseSessionManager.getBearerToken(context)
                        var usedBucket = "avatars"
                        var isUploadSuccess = false

                        // 1. Try raw bytes upload to avatars bucket (guaranteed public & accessible)
                        val rawRes = SupabaseClient.api.uploadStorageRawBytes(
                            auth = bearerAuth,
                            bucket = "avatars",
                            path = filename,
                            body = reqBody
                        )
                        if (rawRes.isSuccessful) {
                            isUploadSuccess = true
                            usedBucket = "avatars"
                        } else {
                            // 2. Try multipart upload to avatars bucket
                            val multiPart = okhttp3.MultipartBody.Part.createFormData("file", filename, reqBody)
                            val multiRes = SupabaseClient.api.uploadStorageFile(
                                auth = bearerAuth,
                                bucket = "avatars",
                                filename = filename,
                                file = multiPart
                            )
                            if (multiRes.isSuccessful) {
                                isUploadSuccess = true
                                usedBucket = "avatars"
                            } else {
                                // 3. Try reports bucket with raw bytes
                                val repRes = SupabaseClient.api.uploadStorageRawBytes(
                                    auth = bearerAuth,
                                    bucket = "reports",
                                    path = filename,
                                    body = reqBody
                                )
                                if (repRes.isSuccessful) {
                                    isUploadSuccess = true
                                    usedBucket = "reports"
                                }
                            }
                        }

                        if (isUploadSuccess) {
                            val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
                            val url = if (baseUrl.startsWith("http")) baseUrl else "https://$baseUrl"
                            val directUrl = "$url/storage/v1/object/public/$usedBucket/$filename"
                            // If uploaded to reports (private), resolve to a signed URL immediately
                            val finalUrl = if (usedBucket == "reports") {
                                com.example.SupabaseMediaResolver.resolveMediaUrl(directUrl) ?: directUrl
                            } else {
                                directUrl
                            }
                            reportScreenshotUrl = finalUrl
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "Screenshot attached successfully", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            logVoiceRoomDiagnostic(true, "VoiceRoomScreen.reportScreenshot", "Failed uploading report screenshot", "roomId=$activeRoomId")
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "Failed to upload screenshot. Please check connection.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("VoiceRoomScreen", "Screenshot upload failed", e)
                    logVoiceRoomDiagnostic(true, "VoiceRoomScreen.reportScreenshot", "Exception uploading report screenshot", "roomId=$activeRoomId", e)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, com.example.util.ErrorMapper.map(e), Toast.LENGTH_SHORT).show()
                    }
                } finally {
                    isUploadingScreenshot = false
                }
            }
        }
    }

    val reportClipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            isUploadingClip = true
            scope.launch(Dispatchers.IO) {
                try {
                    val inputStream = context.contentResolver.openInputStream(uri)
                    val bytes = inputStream?.readBytes()
                    inputStream?.close()
                    if (bytes != null && bytes.isNotEmpty()) {
                        val filename = "report_clip_${System.currentTimeMillis()}.mp3"
                        val reqBody = bytes.toRequestBody("audio/mpeg".toMediaTypeOrNull(), 0, bytes.size)
                        
                        // Ensure session is fresh and authenticated
                        SupabaseSessionManager.ensureActiveSession(context)
                        val bearerAuth = SupabaseSessionManager.getBearerToken(context)
                        var usedBucket = "avatars"
                        var isUploadSuccess = false

                        // 1. Try raw bytes upload to avatars bucket (reliable public storage)
                        val rawRes = SupabaseClient.api.uploadStorageRawBytes(
                            auth = bearerAuth,
                            bucket = "avatars",
                            path = filename,
                            body = reqBody
                        )
                        if (rawRes.isSuccessful) {
                            isUploadSuccess = true
                            usedBucket = "avatars"
                        } else {
                            // 2. Try multipart upload to avatars
                            val multiPart = okhttp3.MultipartBody.Part.createFormData("file", filename, reqBody)
                            val multiRes = SupabaseClient.api.uploadStorageFile(
                                auth = bearerAuth,
                                bucket = "avatars",
                                filename = filename,
                                file = multiPart
                            )
                            if (multiRes.isSuccessful) {
                                isUploadSuccess = true
                                usedBucket = "avatars"
                            } else {
                                // 3. Fallback to reports bucket
                                val repRes = SupabaseClient.api.uploadStorageRawBytes(
                                    auth = bearerAuth,
                                    bucket = "reports",
                                    path = filename,
                                    body = reqBody
                                )
                                if (repRes.isSuccessful) {
                                    isUploadSuccess = true
                                    usedBucket = "reports"
                                }
                            }
                        }

                        if (isUploadSuccess) {
                            val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
                            val url = if (baseUrl.startsWith("http")) baseUrl else "https://$baseUrl"
                            val directUrl = "$url/storage/v1/object/public/$usedBucket/$filename"
                            // If uploaded to reports (private), resolve to a signed URL immediately
                            val finalUrl = if (usedBucket == "reports") {
                                com.example.SupabaseMediaResolver.resolveMediaUrl(directUrl) ?: directUrl
                            } else {
                                directUrl
                            }
                            reportAudioClipUrl = finalUrl
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "Clip attached successfully", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            logVoiceRoomDiagnostic(true, "VoiceRoomScreen.reportClip", "Failed uploading report audio clip", "roomId=$activeRoomId")
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "Failed to upload clip. Please check connection.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("VoiceRoomScreen", "Clip upload failed", e)
                    logVoiceRoomDiagnostic(true, "VoiceRoomScreen.reportClip", "Exception uploading report clip", "roomId=$activeRoomId", e)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, com.example.util.ErrorMapper.map(e), Toast.LENGTH_SHORT).show()
                    }
                } finally {
                    isUploadingClip = false
                }
            }
        }
    }

    val funkyColors = LocalFunkyColors.current
    val appIsDarkMode = funkyColors.isDark
    val initialThemeIdx = remember(funkyColors.isMinimalGradient, funkyColors.isNeonLuxe, appIsDarkMode) {
        when {
            funkyColors.isMinimalGradient && funkyColors.isNeonLuxe && appIsDarkMode -> NEON_LUXE_DARK_ROOM_THEME_INDEX
            funkyColors.isMinimalGradient && funkyColors.isNeonLuxe -> NEON_LUXE_LIGHT_ROOM_THEME_INDEX
            appIsDarkMode -> 1
            else -> 0
        }
    }
    var selectedThemeIndex by remember { mutableStateOf(initialThemeIdx) }
    var isRoomDarkMode by remember { mutableStateOf(roomThemes[selectedThemeIndex].isDark) }
    var selectedDarkBgIndex by remember { mutableStateOf(0) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    
    val dbConversations by EncryptedChatRepository.conversations.collectAsState()
    val privateChats = remember(dbConversations, blockedUserIds) {
        dbConversations.filterNot { blockedUserIds.contains(it.otherUserId) }.map { conv ->
            val lastMsgPreview = when {
                conv.lastMessageText.startsWith("📷") || conv.lastMessageText.contains("Photo", ignoreCase = true) -> "Photo"
                conv.lastMessageText.startsWith("🎤") || conv.lastMessageText.contains("Voice message", ignoreCase = true) -> "Voice message"
                conv.lastMessageText.isBlank() -> "Encrypted conversation"
                else -> conv.lastMessageText
            }
            val formattedTime = if (conv.lastMessageTime > 0) {
                val diff = System.currentTimeMillis() - conv.lastMessageTime
                if (diff < 60_000) "Just now"
                else if (diff < 3600_000) "${diff / 60_000}m"
                else if (diff < 86400_000) "${diff / 3600_000}h"
                else "Yesterday"
            } else "Now"

            PrivateChatItem(
                id = conv.otherUserId,
                name = conv.otherUserName.ifBlank { "User" },
                imageUrl = conv.otherUserAvatar.orEmpty().ifBlank { "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400" },
                flagCode = conv.otherUserFlag.orEmpty().ifBlank { "in" },
                lastMessage = lastMsgPreview,
                time = formattedTime,
                unreadCount = conv.unreadCount,
                isOnline = true,
                isTyping = false
            )
        }
    }

    val fluentEmojis = listOf(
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

    val onSendRoomMessage: (String) -> Unit = { text ->
        if (text.isNotBlank()) {
            if (ModerationManager.isMessagingBlocked(myModerationStatus)) {
                val action = myModerationStatus?.action_type ?: "restricted"
                Toast.makeText(context, "Cannot send message: Your account is under $action moderation.", Toast.LENGTH_LONG).show()
            } else {
                val msgToSend = text.trim()
                chatInputValue = ""
                val localMsgId = "msg_${System.currentTimeMillis()}_${(100..999).random()}"
                val currentUserProfile = supabaseProfiles.find { it.uid == currentUserId }
                val senderName = currentUserProfile?.displayName ?: currentUserProfile?.username ?: "You"
                val senderAvatar = currentUserProfile?.avatar ?: "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=200"
                val badge = if (currentUserId == roomHostId) "Host" else null

                scope.launch(Dispatchers.IO) {
                    try {
                        SupabaseSessionManager.ensureActiveSession(context)
                        val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                        val resolvedUuid = SupabaseSessionManager.getUserId(context)

                        if (token.isNullOrBlank() ||
                            resolvedUuid.isNullOrBlank() ||
                            !SupabaseSessionManager.isValidUuid(resolvedUuid) ||
                            !SupabaseSessionManager.isValidUuid(activeRoomId)
                        ) {
                            logVoiceRoomDiagnostic(false, "VoiceRoomScreen.sendMessage", "Blocked sendMessage: missing auth or valid UUID", "roomId=$activeRoomId")
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "Authentication required to send messages", Toast.LENGTH_SHORT).show()
                            }
                            return@launch
                        }

                        // Guard against sending while no longer an active participant (e.g., kicked / failed join)
                        val isParticipantOrHost = isCurrentUserHost ||
                            participantsData.isEmpty() ||
                            participantsData.any { it.user_id == resolvedUuid || it.user_id == currentUserId }
                        if (!isParticipantOrHost) {
                            logVoiceRoomDiagnostic(false, "VoiceRoomScreen.sendMessage", "Blocked sendMessage: user not active room participant", "roomId=$activeRoomId")
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "You must be an active room participant to send messages.", Toast.LENGTH_SHORT).show()
                            }
                            return@launch
                        }

                        val request = SendRoomMessageRequest(
                            room_id = activeRoomId,
                            user_id = resolvedUuid,
                            message = msgToSend
                        )
                        val res = SupabaseClient.api.sendRoomMessage(
                            auth = token,
                            request = request
                        )

                        if (res.isSuccessful) {
                            val inserted = res.body()?.firstOrNull()
                            val msgId = inserted?.id ?: localMsgId
                            val createdAt = inserted?.created_at

                            withContext(Dispatchers.Main) {
                                messages.add(
                                    ChillRoomMessage(
                                        senderName = "You",
                                        senderImageUrl = senderAvatar,
                                        badge = badge,
                                        badgeColor = if (badge == "Host") ChillGoldIcon else ChillPurpleAccent,
                                        text = msgToSend,
                                        id = msgId,
                                        userId = resolvedUuid,
                                        createdAt = createdAt
                                    )
                                )
                            }

                            // Broadcast via Supabase Realtime only AFTER successful backend DB persistence
                            VoiceRoomRealtimeManager.broadcastRoomMessage(
                                roomId = activeRoomId,
                                message = msgToSend,
                                userId = resolvedUuid,
                                senderName = senderName,
                                senderAvatar = senderAvatar,
                                messageId = msgId
                            )
                        } else {
                            val code = res.code()
                            val errBody = res.errorBody()?.string() ?: ""
                            Log.e("VoiceRoomScreen", "sendRoomMessage failed: code=$code, err=$errBody")
                            val isRlsOrModerationDenied = code == 401 || code == 403 ||
                                errBody.contains("row-level security", ignoreCase = true) ||
                                errBody.contains("42501") ||
                                errBody.contains("muted", ignoreCase = true)
                            logVoiceRoomDiagnostic(!isRlsOrModerationDenied && code >= 500, "VoiceRoomScreen.sendMessage", "sendRoomMessage HTTP $code", "roomId=$activeRoomId, err=$errBody")
                            withContext(Dispatchers.Main) {
                                if (isRlsOrModerationDenied) {
                                    Toast.makeText(
                                        context,
                                        "You can't send messages in this room right now (muted or not a participant).",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    scope.launch(Dispatchers.IO) {
                                        val updatedStatus = ModerationManager.fetchMyModerationStatus(context)
                                        withContext(Dispatchers.Main) {
                                            myModerationStatus = updatedStatus
                                        }
                                    }
                                } else {
                                    Toast.makeText(context, "Could not send message right now.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("VoiceRoomScreen", "Exception in sendRoomMessage", e)
                        logVoiceRoomDiagnostic(!com.example.util.ErrorMapper.isNetworkException(e), "VoiceRoomScreen.sendMessage", "Exception in sendRoomMessage", "roomId=$activeRoomId", e)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "Network error: message not sent", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    val inlineContentMap = remember {
        fluentEmojis.associate { (url, unicode) ->
            unicode to androidx.compose.foundation.text.InlineTextContent(
                androidx.compose.ui.text.Placeholder(
                    width = 24.sp,
                    height = 24.sp,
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

    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val roomChatInputFocusRequester = remember { FocusRequester() }
    var containerWidthPx by remember { mutableFloatStateOf(0f) }
    val hudOffsetPx = remember { Animatable(0f) }

    LaunchedEffect(isWatchingScreenShare, isScreenShareUiCleared, containerWidthPx) {
        if (containerWidthPx > 0f) {
            val target = if (isWatchingScreenShare && isScreenShareUiCleared) containerWidthPx else 0f
            hudOffsetPx.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = 0.88f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        } else {
            hudOffsetPx.snapTo(0f)
        }
    }

    val swipeClearModifier = if (isWatchingScreenShare && !isImeVisible && containerWidthPx > 0f) {
        Modifier.pointerInput(isWatchingScreenShare, isScreenShareUiCleared, containerWidthPx) {
            detectHorizontalDragGestures(
                onHorizontalDrag = { _, dragAmount ->
                    val next = (hudOffsetPx.value + dragAmount).coerceIn(0f, containerWidthPx)
                    scope.launch { hudOffsetPx.snapTo(next) }
                },
                onDragEnd = {
                    val fraction = (hudOffsetPx.value / containerWidthPx).coerceIn(0f, 1f)
                    val shouldClear = if (!isScreenShareUiCleared) {
                        fraction > 0.22f
                    } else {
                        fraction > 0.78f
                    }
                    isScreenShareUiCleared = shouldClear
                    scope.launch {
                        val target = if (shouldClear) containerWidthPx else 0f
                        hudOffsetPx.animateTo(
                            targetValue = target,
                            animationSpec = spring(
                                dampingRatio = 0.88f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    }
                },
                onDragCancel = {
                    scope.launch {
                        val target = if (isWatchingScreenShare && isScreenShareUiCleared) containerWidthPx else 0f
                        hudOffsetPx.animateTo(
                            targetValue = target,
                            animationSpec = spring(
                                dampingRatio = 0.88f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    }
                }
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerWidthPx = it.width.toFloat() }
            .then(swipeClearModifier)
    ) {
        // Dynamic Adaptive Background (or Yeetalk-style Full-Bleed Live Screen Share Background)
        val rawTheme = roomThemes[selectedThemeIndex]
        val currentTheme = remember(rawTheme, isWatchingScreenShare) {
            if (isWatchingScreenShare) {
                rawTheme.copy(
                    isDark = true,
                    startColor = Color(0xFF0B0F1A),
                    endColor = Color(0xFF05070D),
                    cardBgColor = Color(0xFF0B101E).copy(alpha = 0.64f),
                    cardBorderColor = Color.White.copy(alpha = 0.16f),
                    primaryTextColor = Color.White,
                    secondaryTextColor = Color(0xFFCBD5E1),
                    chatBubbleBg = Color(0xFF0B101E).copy(alpha = 0.68f),
                    chatBubbleText = Color(0xFFF8FAFC)
                )
            } else {
                rawTheme
            }
        }
        val showFullScreenBoard = isInRoomStageExpanded && hasInRoomBoardGame && activeBoardVroom != null
        val effectiveDarkMode = isRoomDarkMode || isWatchingScreenShare || showFullScreenBoard
        val swipeFraction = if (isWatchingScreenShare && containerWidthPx > 0f) {
            (hudOffsetPx.value / containerWidthPx).coerceIn(0f, 1f)
        } else {
            0f
        }

        if (isWatchingScreenShare) {
            ViewerBackgroundScreenShareLayer(
                hostName = hostSeat.name,
                isConnecting = screenShareState.isConnecting,
                remoteScreenTrack = screenShareState.remoteScreenTrack,
                useFillMode = screenShareUseFillMode,
                scrimAlphaFraction = 1f - swipeFraction
            )
        } else if (showFullScreenBoard) {
            InRoomFullScreenGameBackdrop(
                gameId = activeBoardVroom!!.game,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            if (rawTheme.bgImageResId != null) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(id = rawTheme.bgImageResId),
                        contentDescription = "Theme Wallpaper background",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Mild dynamic overlay of selected theme gradient to tint beautifully
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        rawTheme.startColor.copy(alpha = 0.40f),
                                        rawTheme.endColor.copy(alpha = 0.75f)
                                    )
                                )
                            )
                    )
                }
            } else if (isRoomDarkMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(rawTheme.startColor, rawTheme.endColor)
                            )
                        )
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        if (w > 0f && h > 0f) {
                            val topCenter = Offset(w * 0.14f, h * 0.10f)
                            val bottomCenter = Offset(w * 0.88f, h * 0.82f)
                            val topRadius = maxOf(w, h) * 0.52f
                            val bottomRadius = maxOf(w, h) * 0.56f
                            val topAlpha = if (rawTheme.isNeonLuxe) 0.10f else 0.08f
                            val bottomAlpha = if (rawTheme.isNeonLuxe) 0.10f else 0.07f
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        rawTheme.accentColor.copy(alpha = topAlpha),
                                        rawTheme.accentColor.copy(alpha = topAlpha * 0.28f),
                                        Color.Transparent
                                    ),
                                    center = topCenter,
                                    radius = topRadius
                                ),
                                center = topCenter,
                                radius = topRadius
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        rawTheme.secondaryGlowColor.copy(alpha = bottomAlpha),
                                        rawTheme.secondaryGlowColor.copy(alpha = bottomAlpha * 0.25f),
                                        Color.Transparent
                                    ),
                                    center = bottomCenter,
                                    radius = bottomRadius
                                ),
                                center = bottomCenter,
                                radius = bottomRadius
                            )
                        }
                    }
                }
            } else if (rawTheme.isNeonLuxe) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(rawTheme.startColor, rawTheme.endColor)
                            )
                        )
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        if (w > 0f && h > 0f) {
                            val topCenter = Offset(w * 0.16f, h * 0.10f)
                            val bottomCenter = Offset(w * 0.86f, h * 0.84f)
                            val topRadius = maxOf(w, h) * 0.50f
                            val bottomRadius = maxOf(w, h) * 0.52f
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFBBEF1F).copy(alpha = 0.14f),
                                        Color(0xFFBBEF1F).copy(alpha = 0.04f),
                                        Color.Transparent
                                    ),
                                    center = topCenter,
                                    radius = topRadius
                                ),
                                center = topCenter,
                                radius = topRadius
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        rawTheme.secondaryGlowColor.copy(alpha = 0.07f),
                                        Color.Transparent
                                    ),
                                    center = bottomCenter,
                                    radius = bottomRadius
                                ),
                                center = bottomCenter,
                                radius = bottomRadius
                            )
                        }
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(id = R.drawable.chill_vibes_room_bg_1781561393087),
                        contentDescription = "Room background",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Mild dynamic overlay of selected light theme gradient to tint beautifully
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        rawTheme.startColor.copy(alpha = 0.55f),
                                        rawTheme.endColor.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                }
            }

            // Subtle atmospheric top vignette + bottom depth scrim to preserve wallpaper depth while keeping stage & chat legible
            val darkScrimBase = if (rawTheme.isNeonLuxe) Color(0xFF0D0303) else Color(0xFF060912)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (rawTheme.isDark) {
                            Brush.verticalGradient(
                                0.0f to darkScrimBase.copy(alpha = 0.42f),
                                0.20f to darkScrimBase.copy(alpha = 0.14f),
                                0.55f to darkScrimBase.copy(alpha = 0.24f),
                                1.0f to darkScrimBase.copy(alpha = 0.72f)
                            )
                        } else {
                            Brush.verticalGradient(
                                0.0f to Color.White.copy(alpha = 0.28f),
                                0.22f to Color.Transparent,
                                0.62f to Color.White.copy(alpha = 0.48f),
                                1.0f to Color.White.copy(alpha = 0.88f)
                            )
                        }
                    )
            )
        }

        LaunchedEffect(isImeVisible) {
            if (isImeVisible) {
                isScreenShareUiCleared = false
                showReactionsBar = false
                if (renderedMessages.isNotEmpty()) {
                    try {
                        chatListState.animateScrollToItem(0)
                    } catch (_: Exception) {}
                }
            }
        }

        // Minimal clean-screen controls when user swipes right (->) to clear the room UI
        AnimatedVisibility(
            visible = isWatchingScreenShare && isScreenShareUiCleared && !isImeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            ViewerScreenShareCleanOverlay(
                hostName = hostSeat.name,
                isConnecting = screenShareState.isConnecting,
                hasRemoteTrack = screenShareState.remoteScreenTrack != null,
                useFillMode = screenShareUseFillMode,
                canUseMic = isSpeaker,
                isMicOn = isMicOn,
                onToggleScaleMode = { screenShareUseFillMode = !screenShareUseFillMode },
                onToggleMic = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        com.example.realtime.RoomMicController.toggleMic(context)
                    }
                },
                onRestoreUi = { isScreenShareUiCleared = false },
                onStopWatching = {
                    isScreenShareUiCleared = false
                    RoomScreenShareManager.stopSessionAsync(context, "viewer_stop_button")
                }
            )
        }

        // Foreground Room HUD Container (slides smoothly right on swipe -> when watching screen share)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = if (isWatchingScreenShare) hudOffsetPx.value else 0f
                    alpha = (1f - swipeFraction * 0.35f).coerceIn(0f, 1f)
                }
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(top = 8.dp, bottom = 4.dp)
        ) {
            
            val realPeopleCount = remember(participantsData.size, allRoomSeats.size) {
                if (participantsData.isNotEmpty()) participantsData.size else allRoomSeats.size.coerceAtLeast(1)
            }
            val displayShortCode = remember(activeRoomId, joinCodeState) {
                RoomShareHelper.getDisplayRoomCode(activeRoomId, joinCodeState)
            }

            // 1. TOP HEADER SECTION (YeeTalk-style compact frosted pill + live flame count)
            YeetalkRoomTopHeader(
                roomTitle = roomTitle,
                displayShortCode = displayShortCode,
                realPeopleCount = realPeopleCount,
                pendingRequestsCount = pendingSpeakerRequests.size,
                isCurrentUserHost = isCurrentUserHost,
                currentTheme = currentTheme,
                onBackClick = {
                    if (isCurrentUserHost) {
                        showHostLeaveDialog = true
                    } else {
                        if (screenShareState.role == ScreenShareRole.WATCHING) {
                            RoomScreenShareManager.stopSessionAsync(context, "viewer_header_back")
                        }
                        if (com.example.service.OverlayPermissionHelper.canDrawOverlays(context)) {
                            com.example.service.VoiceRoomOverlayManager.startServiceIfPermitted(context)
                        }
                        onBack()
                    }
                },
                onTitleClick = {
                    if (roomHostId == currentUserId) {
                        showEditRoomSheet = true
                    } else {
                        Toast.makeText(context, "Only the Host can edit room settings!", Toast.LENGTH_SHORT).show()
                    }
                },
                onToolsClick = { showMoreFeaturesSheet = true },
                onPeopleCountClick = { showPeopleSheet = true }
            )

            Spacer(modifier = Modifier.height(if (isImeVisible) 4.dp else 10.dp))

            if (hostAwaySecondsLeft != null && hostAwaySecondsLeft!! > 0) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = if (effectiveDarkMode) Color(0xD9291E0B) else Color(0xFFFEF3C7),
                    border = BorderStroke(0.9.dp, Color(0xFFF59E0B).copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SoftHourglassIcon(
                            size = 16.dp,
                            color = if (effectiveDarkMode) Color(0xFFFBBF24) else Color(0xFFB45309)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        val mins = hostAwaySecondsLeft!! / 60
                        val secs = hostAwaySecondsLeft!! % 60
                        Text(
                            text = "Host is away · closes in ${String.format("%d:%02d", mins, secs)}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (effectiveDarkMode) Color(0xFFFDE68A) else Color(0xFFB45309)
                        )
                    }
                }
            }

            if (isPrivateRoomState) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = if (effectiveDarkMode) Color(0xCC0D1424) else Color.White.copy(alpha = 0.90f),
                    border = BorderStroke(
                        width = 0.9.dp,
                        color = if (effectiveDarkMode) Color(0xFFFBBF24).copy(alpha = 0.35f) else Color(0xFFFDE68A)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFF59E0B).copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                FunkyLockIcon(
                                    color = if (effectiveDarkMode) Color(0xFFFBBF24) else Color(0xFFB45309),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Private Room Code",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (effectiveDarkMode) Color.White.copy(alpha = 0.65f) else Color(0xFF64748B)
                                )
                                Text(
                                    text = joinCodeState.ifEmpty { "------" },
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (effectiveDarkMode) Color.White else Color(0xFF0F172A),
                                    letterSpacing = 2.sp
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (effectiveDarkMode) Color.White.copy(alpha = 0.12f) else Color(0xFFF1F5F9))
                                .clickable {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    val clip = android.content.ClipData.newPlainText("Join Code", joinCodeState)
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "Join code copied! Share with your friends.", Toast.LENGTH_SHORT).show()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            SoftShareIcon(
                                size = 16.dp,
                                color = if (effectiveDarkMode) Color.White else Color(0xFF0F172A)
                            )
                        }
                    }
                }
            }

            // Voice Connection State Banner
            when (val vState = voiceConnectionState) {
                is com.example.voice.VoiceConnectionState.Connecting -> {
                    VoiceConnectionBanner(
                        text = "Connecting voice...",
                        backgroundColor = Color(0xCC0D1424),
                        textColor = Color(0xFFCBD5E1),
                        isLoading = true
                    )
                }
                is com.example.voice.VoiceConnectionState.Reconnecting -> {
                    VoiceConnectionBanner(
                        text = "Reconnecting voice...",
                        backgroundColor = Color(0xD9451A03),
                        textColor = Color(0xFFFDE68A),
                        isLoading = true
                    )
                }
                is com.example.voice.VoiceConnectionState.Failed -> {
                    VoiceConnectionBanner(
                        text = vState.reason.ifBlank { "Voice connection failed, tap to retry" },
                        backgroundColor = Color(0xE07F1D1D),
                        textColor = Color(0xFFFECACA),
                        showRetry = true,
                        onRetry = { voiceSession?.retry() }
                    )
                }
                else -> {}
            }

            // Host In-Room Pending Requests Banner
            if (currentUserId == roomHostId && pendingSpeakerRequests.isNotEmpty()) {
                val firstReq = pendingSpeakerRequests.first()
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = if (effectiveDarkMode) Color(0xDB1C160C) else Color(0xFFFFFBEB),
                    border = BorderStroke(
                        width = 0.9.dp,
                        color = ChillGoldIcon.copy(alpha = 0.72f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(contentAlignment = Alignment.BottomEnd) {
                                AsyncImage(
                                    model = firstReq.requesterAvatar,
                                    contentDescription = firstReq.requesterName,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .background(ChillGoldIcon, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CustomRaisedHandIcon(
                                        tint = Color.Black,
                                        modifier = Modifier.size(9.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (pendingSpeakerRequests.size > 1) {
                                        "${firstReq.requesterName} +${pendingSpeakerRequests.size - 1} more"
                                    } else {
                                        firstReq.requesterName
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (effectiveDarkMode) Color.White else Color(0xFF0F172A),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Requested to speak",
                                    fontSize = 11.sp,
                                    color = if (effectiveDarkMode) Color.White.copy(alpha = 0.68f) else Color(0xFF92400E)
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (effectiveDarkMode) Color.White.copy(alpha = 0.12f) else Color(0xFFF1F5F9)
                                    )
                                    .clickable {
                                        viewModel?.respondToSpeakerRequest(firstReq.id, false, context)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "Decline",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (effectiveDarkMode) Color.White.copy(alpha = 0.80f) else Color(0xFF475569)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ChillGoldIcon)
                                    .clickable {
                                        viewModel?.respondToSpeakerRequest(firstReq.id, true, context)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "Accept",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF1E1B18)
                                )
                            }

                            if (pendingSpeakerRequests.size > 1) {
                                Text(
                                    text = "All",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ChillGoldIcon,
                                    modifier = Modifier
                                        .clickable { showPeopleSheet = true }
                                        .padding(horizontal = 4.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 1B. ROOM SCREEN SHARE BANNER / LIVE BAR (Yeetalk-style background rendering; strictly flag-gated)
            if (appFlags.screenShareEnabled) {
                if (isCurrentUserHost && (screenShareState.role == ScreenShareRole.SHARING || screenShareState.isConnecting)) {
                    HostScreenShareActiveBanner(
                        isConnecting = screenShareState.isConnecting,
                        viewerCount = screenShareState.remoteViewerCount,
                        isDarkMode = effectiveDarkMode,
                        onStopClick = {
                            RoomScreenShareManager.stopSessionAsync(context, "host_banner_stop")
                        }
                    )
                } else if (isWatchingScreenShare) {
                    ViewerScreenShareLiveBar(
                        hostName = hostSeat.name,
                        isConnecting = screenShareState.isConnecting,
                        useFillMode = screenShareUseFillMode,
                        onToggleScaleMode = { screenShareUseFillMode = !screenShareUseFillMode },
                        onClearUiClick = { isScreenShareUiCleared = true },
                        onStopWatching = {
                            isScreenShareUiCleared = false
                            RoomScreenShareManager.stopSessionAsync(context, "viewer_stop_button")
                        }
                    )
                } else if (!isCurrentUserHost && screenShareState.activeShareRow != null) {
                    ViewerScreenShareBanner(
                        hostName = hostSeat.name,
                        isDarkMode = effectiveDarkMode,
                        onWatchClick = {
                            val shareId = screenShareState.activeShareRow?.id.orEmpty()
                            if (shareId.isNotBlank() && activeRoomId.isNotBlank()) {
                                isScreenShareUiCleared = false
                                RoomScreenShareManager.startWatchingScreenShare(
                                    context = context,
                                    roomId = activeRoomId,
                                    shareId = shareId
                                )
                            }
                        }
                    )
                }
            }

            // 1C. PARTY GAMES BANNERS & IN-ROOM BOARD MINI BAR
            if (hasInRoomBoardGame && isInRoomStageMinimized && !isInRoomStageExpanded) {
                activeBoardVroom?.let { miniVroom ->
                    InRoomGameMiniBar(
                        vroom = miniVroom,
                        isMyTurn = isMyTurnInBoard,
                        isHost = isHostInBoard,
                        isSeated = isSeatedInBoard,
                        onOpen = openOrJoinInRoomBoardGame,
                        onCloseOrLeave = {
                            scope.launch {
                                if (isHostInBoard) {
                                    GameHubRepository.closeRoom()
                                } else {
                                    GameHubRepository.emitLeaveGame()
                                }
                                isInRoomStageExpanded = false
                                isInRoomStageMinimized = false
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }

            if (appFlags.roomGamesEnabled && roomGameState.phase != RoomGamePhase.PLAYING) {
                roomGameState.activeSession?.let { liveGameSession ->
                    RoomGameInviteBanner(
                        session = liveGameSession,
                        serverClockOffsetMs = roomGameState.serverClockOffsetMs,
                        hasSubmittedThisSession = roomGameState.submittedSessionId == liveGameSession.id,
                        mySubmittedScore = roomGameState.mySubmittedScore,
                        isJoining = roomGameState.isJoiningGame,
                        isDarkMode = effectiveDarkMode,
                        onPlayClick = {
                            RoomGamesManager.joinGame(context, liveGameSession.id)
                        }
                    )
                }
                if (!numberGuessState.isOverlayOpen) {
                    numberGuessState.gameState?.let { liveNumberGame ->
                        NumberGuessRoomBanner(
                            gameState = liveNumberGame,
                            currentUserId = currentUserId,
                            serverClockOffsetMs = numberGuessState.serverClockOffsetMs,
                            isJoining = numberGuessState.isJoining,
                            isDarkMode = effectiveDarkMode,
                            onJoinClick = {
                                NumberGuessManager.joinGame(context, liveNumberGame.gameId)
                            },
                            onOpenGameClick = {
                                NumberGuessManager.openOverlay()
                            }
                        )
                    }
                }
            }

            // 2. SPEAKERS & STAGE / CHAT VISUAL SYSTEM
            val currentParticipant = participantsData.find { it.user_id == currentUserId }
            val isCurrentUserSpeakerOrHost = (currentUserId == roomHostId || currentParticipant?.role == "speaker" || speakerSeats.any { it.userId == currentUserId })
            val isHostOrModerator = (currentUserId == roomHostId || currentParticipant?.role == "host" || currentParticipant?.role == "moderator")
            val myRoleInRoom = myParticipant?.role ?: if (isCurrentUserHost) "speaker" else "listener"
            val isListenerInRoom = !isCurrentUserHost && (myRoleInRoom == "listener")

            if (isInRoomStageExpanded && hasInRoomBoardGame) {
                YeetalkCompactSpeakerStrip(
                    speakers = speakers,
                    onSpeakerClick = { sp ->
                        if (sp.userId.isNotBlank() && sp.userId != currentUserId) {
                            selectedPersonTarget = ModerationTargetUser(
                                userId = sp.userId,
                                name = sp.name,
                                imageUrl = sp.imageUrl,
                                flagCode = sp.flagCode,
                                role = if (sp.isHost) "host" else "speaker"
                            )
                        }
                    },
                    isListener = isListenerInRoom,
                    isSpeakerRequestPending = isSpeakerRequestPending || mySpeakerRequestStatus == "pending",
                    isMicOn = isMicOn,
                    onQuickMicAction = {
                        if (isListenerInRoom) {
                            handleRequestSpeakerSeat()
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            com.example.realtime.RoomMicController.toggleMic(context)
                        }
                    }
                )
                Spacer(modifier = Modifier.height(4.dp))
                InRoomGameStage(
                    vroom = activeBoardVroom,
                    room = linkedHubRoom,
                    gameStateJson = hubGameStateJson,
                    gameOver = hubGameOver,
                    recentEmote = inRoomRecentEmote,
                    hubAvailability = hubAvailability,
                    currentUserId = currentUserId,
                    soundEnabled = inRoomBoardSoundEnabled,
                    hubHasBots = hubHasBots,
                    onToggleSound = {
                        val next = !inRoomBoardSoundEnabled
                        inRoomBoardSoundEnabled = next
                        inRoomGamePrefs.edit().putBoolean("in_room_board_sound_enabled", next).apply()
                    },
                    onMinimize = {
                        isInRoomStageExpanded = false
                        isInRoomStageMinimized = true
                    },
                    onTakeSeat = {
                        val code = activeBoardVroom?.code.orEmpty()
                        if (code.isNotBlank() && activeRoomId.isNotBlank() && hubBoardGamesAvailable) {
                            scope.launch {
                                val ack = GameHubRepository.joinRoomInVoice(code, activeRoomId)
                                if (!ack.ok) {
                                    HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                                        com.example.util.ToastDeduper.showOnce(context, msg)
                                    }
                                }
                            }
                        }
                    },
                    onAddBot = {
                        if (isHostInBoard && hubBoardGamesAvailable) {
                            scope.launch {
                                val ack = GameHubRepository.addBot()
                                if (!ack.ok && ack.error !in setOf("room_full", "not_lobby", "not_host")) {
                                    HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                                        com.example.util.ToastDeduper.showOnce(context, msg)
                                    }
                                }
                            }
                        }
                    },
                    onRemoveBot = {
                        if (isHostInBoard && hubBoardGamesAvailable) {
                            scope.launch {
                                val ack = GameHubRepository.removeBot()
                                if (!ack.ok && ack.error !in setOf("not_lobby", "not_host", "no_bot")) {
                                    HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                                        com.example.util.ToastDeduper.showOnce(context, msg)
                                    }
                                }
                            }
                        }
                    },
                    onStartGame = {
                        scope.launch {
                            val ack = GameHubRepository.emitGameStart()
                            if (!ack.ok) {
                                HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                                    com.example.util.ToastDeduper.showOnce(context, msg)
                                }
                            }
                        }
                    },
                    onLeaveSeat = {
                        scope.launch {
                            GameHubRepository.emitLeaveGame()
                            isInRoomStageExpanded = false
                            isInRoomStageMinimized = false
                        }
                    },
                    onCloseGame = {
                        scope.launch {
                            GameHubRepository.closeRoom()
                            isInRoomStageExpanded = false
                            isInRoomStageMinimized = false
                        }
                    },
                    onSendAction = { action, onBlocked ->
                        scope.launch {
                            val ack = GameHubRepository.sendGameAction(action)
                            if (!ack.ok) {
                                if (ack.error == "blocked") {
                                    onBlocked()
                                }
                                HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                                    com.example.util.ToastDeduper.showOnce(context, msg)
                                }
                            }
                        }
                    },
                    onSendEmote = { emoji ->
                        scope.launch {
                            GameHubRepository.sendEmote(emoji)
                        }
                    },
                    onPlayAgain = {
                        if (isHostInBoard && hubBoardGamesAvailable) {
                            scope.launch {
                                val ack = GameHubRepository.emitGameStart()
                                if (!ack.ok) {
                                    HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                                        com.example.util.ToastDeduper.showOnce(context, msg)
                                    }
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
                CompactGameChatOverlay(recentMessages = renderedMessages)
            } else {
                SpeakerSeatsGrid(
                    hostSeat = hostSeat,
                    speakerSeats = speakerSeats,
                    speakerReactions = speakerReactions,
                    currentTheme = currentTheme,
                    isRoomDarkMode = effectiveDarkMode,
                    activeRoomId = activeRoomId,
                    currentUserId = currentUserId,
                    scope = scope,
                    onHostClick = {
                        val targetHostUid = hostSeat.userId.ifBlank { roomHostId.orEmpty() }
                        if (targetHostUid.isNotBlank() && targetHostUid != currentUserId) {
                            selectedPersonTarget = ModerationTargetUser(
                                userId = targetHostUid,
                                name = hostSeat.name,
                                imageUrl = hostSeat.imageUrl,
                                flagCode = hostSeat.flagCode,
                                role = "host"
                            )
                        }
                    },
                    onSpeakerClick = { _, sp ->
                        if (sp.userId.isNotBlank() && sp.userId != currentUserId) {
                            selectedPersonTarget = ModerationTargetUser(
                                userId = sp.userId,
                                name = sp.name,
                                imageUrl = sp.imageUrl,
                                flagCode = sp.flagCode,
                                role = if (sp.isHost) "host" else "speaker"
                            )
                        }
                    },
                    isSpeakerRequestPending = isSpeakerRequestPending || mySpeakerRequestStatus == "pending",
                    isCurrentUserSpeakerOrHost = isCurrentUserSpeakerOrHost,
                    isCurrentUserHostOrModerator = isHostOrModerator,
                    onHostInviteSeatClick = { showPeopleSheet = true },
                    onRequestSpeakerSeat = handleRequestSpeakerSeat,
                    compactForKeyboard = isWatchingScreenShare
                )

                if (hasInRoomBoardGame && activeBoardVroom != null && !isInRoomStageMinimized) {
                    InRoomGameBanner(
                        vroom = activeBoardVroom,
                        currentUserId = currentUserId,
                        isDarkMode = effectiveDarkMode,
                        onActionClick = openOrJoinInRoomBoardGame
                    )
                }

                // 3. OPEN ATMOSPHERIC STAGE + CAPPED TRANSLUCENT CHAT LOG AT BOTTOM
                val speakerIdsSet = remember(speakers) {
                    speakers.map { it.userId }.filter { it.isNotBlank() }.toSet()
                }
                val occupiedSpeakerSeatsCount = remember(hostSeat, speakerSeats) {
                    (listOf(hostSeat) + speakerSeats.filter { it.userId.isBlank() || it.userId != hostSeat.userId }).size
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!isCurrentUserSpeakerOrHost && occupiedSpeakerSeatsCount < 8 && !isWatchingScreenShare && !isImeVisible) {
                            YeetalkListenerApplyCenterButton(
                                theme = currentTheme,
                                isDarkMode = effectiveDarkMode,
                                isSpeakerRequestPending = isSpeakerRequestPending || mySpeakerRequestStatus == "pending",
                                isSubmitting = isSpeakerRequestSubmitting,
                                onClick = handleRequestSpeakerSeat
                            )
                        }
                    }
                    RoomChatPanel(
                        chatListState = chatListState,
                        renderedMessages = renderedMessages,
                        messages = messages,
                        renderedMessageCount = renderedMessageCount,
                        onRenderedCountChange = { renderedMessageCount = it },
                        currentTheme = currentTheme,
                        currentUserId = currentUserId,
                        currentUserName = currentUserName,
                        isSpeakerRequestSubmitting = isSpeakerRequestSubmitting,
                        onSpeakerRequestSubmittingChange = { isSpeakerRequestSubmitting = it },
                        isSpeakerRequestPending = isSpeakerRequestPending,
                        onSpeakerRequestPendingChange = { isSpeakerRequestPending = it },
                        activeRoomId = activeRoomId,
                        scope = scope,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp, max = if (isImeVisible) 160.dp else 224.dp),
                        isOverLiveVideo = isWatchingScreenShare,
                        isCurrentUserSpeakerOrHost = isCurrentUserSpeakerOrHost,
                        isCurrentUserHost = (currentUserId == roomHostId && currentUserId.isNotBlank()),
                        speakerUserIds = speakerIdsSet,
                        onInviteUserToMic = handleInviteToMic
                    )
                }
            }

            androidx.compose.animation.AnimatedVisibility(visible = inRoomGamePill != null) {
                inRoomGamePill?.let { pill ->
                    InRoomGameStatusPill(
                        state = pill,
                        onRetry = {
                            if (pill is InRoomInlinePillState.WakingUp) {
                                retryInRoomBoardGame(pill.gameId, pill.maxPlayers)
                            }
                        }
                    )
                }
            }

            androidx.compose.animation.AnimatedVisibility(visible = showEmojiPicker) {
                androidx.compose.foundation.lazy.LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .background(
                            if (currentTheme.isDark) Color(0xFF1E293B).copy(alpha = 0.95f) else Color.White.copy(alpha = 0.95f),
                            RoundedCornerShape(20.dp)
                        )
                        .border(
                            1.dp,
                            if (currentTheme.isDark) Color.White.copy(alpha = 0.15f) else Color(0xFFF3F4F6),
                            RoundedCornerShape(20.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(fluentEmojis.size) { index ->
                        val (url, unicode) = fluentEmojis[index]
                        AsyncImage(
                            model = url,
                            contentDescription = "Emoji",
                            modifier = Modifier
                                .size(42.dp)
                                .clickable {
                                    chatInputValue += unicode
                                }
                        )
                    }
                }
            }

            // Moderation Banners above chat
            if (myModerationStatus?.action_type == "warning" && ModerationManager.isActionActive(myModerationStatus)) {
                Surface(
                    color = Color(0xFFFEF3C7),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 2.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SoftWarningIcon(size = 16.dp, color = Color(0xFFD97706))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Community Warning Active (1h): Messaging disabled. ${myModerationStatus?.reason?.let { "($it)" } ?: ""}",
                            fontSize = 11.sp,
                            color = Color(0xFF92400E),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            } else if (myModerationStatus?.action_type == "mute" && ModerationManager.isActionActive(myModerationStatus)) {
                Surface(
                    color = Color(0xFFF3F4F6),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 2.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FunkyLockIcon(color = Color(0xFF4B5563), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Moderation Mute: Outgoing messages are disabled.",
                            fontSize = 11.sp,
                            color = Color(0xFF374151),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(visible = showReactionsBar) {
                YeetalkReactionPickerGrid(
                    emojis = fluentEmojis,
                    isDark = currentTheme.isDark || currentTheme.isNeonLuxe,
                    onEmojiSelect = { url, _ ->
                        val uid = currentUserId.ifBlank { SupabaseSessionManager.getUserId(context) ?: "anon_user" }
                        VoiceRoomRealtimeManager.broadcastEmoji(activeRoomId, url, uid)

                        val reactionId = FloatingEmojiId(url, System.currentTimeMillis())
                        activeReactions.add(reactionId)

                        val primarySpeakerName = speakers.firstOrNull { it.userId == currentUserId }?.name
                            ?: speakers.firstOrNull()?.name
                        if (!primarySpeakerName.isNullOrBlank()) {
                            val current = speakerReactions[primarySpeakerName] ?: emptyList()
                            speakerReactions[primarySpeakerName] = current + reactionId
                        }
                        showReactionsBar = false
                    }
                )
            }

            // 4. SINGLE MINIMALIST YEETALK BOTTOM BAR
            val isChatBlocked = ModerationManager.isMessagingBlocked(myModerationStatus)
            val chatPlaceholder = when {
                myModerationStatus?.action_type == "warning" && isChatBlocked -> "Messaging disabled"
                myModerationStatus?.action_type == "mute" && isChatBlocked -> "Muted by moderation"
                myModerationStatus?.action_type == "suspend" && isChatBlocked -> "Account suspended"
                isMicOn && !isCurrentUserSpeakerOrHost.not() -> "Talking..."
                else -> "Say something..."
            }
            val unreadDmCount = remember(privateChats) { privateChats.sumOf { it.unreadCount } }

            YeetalkBottomBar(
                chatInputValue = chatInputValue,
                onChatInputChange = { chatInputValue = it },
                chatPlaceholder = chatPlaceholder,
                isChatBlocked = isChatBlocked,
                isImeVisible = isImeVisible,
                showEmojiPicker = showEmojiPicker,
                onToggleEmojiPicker = { showEmojiPicker = !showEmojiPicker },
                onSendMessage = onSendRoomMessage,
                focusRequester = roomChatInputFocusRequester,
                isMicOn = isMicOn,
                isListener = isListenerInRoom,
                isSpeakerRequestPending = isSpeakerRequestPending || mySpeakerRequestStatus == "pending",
                isSpeakerRequestSubmitting = isSpeakerRequestSubmitting,
                unreadDmCount = unreadDmCount,
                currentTheme = currentTheme,
                onMicOrApplyClick = {
                    if (isListenerInRoom) {
                        handleRequestSpeakerSeat()
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        com.example.realtime.RoomMicController.toggleMic(context)
                    }
                },
                onDmChatClick = { showChatSheet = true },
                onReactionsClick = { showReactionsBar = !showReactionsBar },
                onMoreClick = { showMoreFeaturesSheet = true },
                onGiftClick = {
                    giftTargetUserId = null
                    showGiftSheet = true
                }
            )

            if (showMoreFeaturesSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showMoreFeaturesSheet = false },
                    sheetState = sheetState,
                    containerColor = rawTheme.startColor,
                    dragHandle = { BottomSheetDefaults.DragHandle() },
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                ) {
                    YeetalkMoreBottomSheetContent(
                        currentThemeIndex = selectedThemeIndex,
                        isDarkMode = rawTheme.isDark,
                        isCurrentUserHost = isCurrentUserHost,
                        screenShareEnabled = appFlags.screenShareEnabled,
                        isScreenSharing = screenShareState.role == ScreenShareRole.SHARING || screenShareState.isConnecting,
                        roomGamesEnabled = appFlags.roomGamesEnabled,
                        realPeopleCount = realPeopleCount,
                        pendingRequestsCount = pendingSpeakerRequests.size,
                        unreadDmCount = unreadDmCount,
                        onThemeSelect = { idx ->
                            selectedThemeIndex = idx
                            isRoomDarkMode = roomThemes[idx].isDark
                        },
                        onInviteClick = { showInviteFriendSheet = true },
                        onPeopleClick = { showPeopleSheet = true },
                        onMessagesClick = { showChatSheet = true },
                        onBubbleClick = {
                            if (com.example.service.OverlayPermissionHelper.canDrawOverlays(context)) {
                                com.example.service.VoiceRoomOverlayManager.startServiceIfPermitted(context)
                                Toast.makeText(context, "Floating bubble active!", Toast.LENGTH_SHORT).show()
                            } else {
                                com.example.service.OverlayPermissionHelper.requestOverlayPermission(context)
                            }
                        },
                        onEditRoomClick = { showEditRoomSheet = true },
                        onScreenShareClick = {
                            if (screenShareState.role == ScreenShareRole.SHARING || screenShareState.isConnecting) {
                                RoomScreenShareManager.stopSessionAsync(context, "more_sheet_stop")
                            } else {
                                showSafeShareDialog = true
                            }
                        },
                        onGamesClick = { RoomGamesManager.openGamesPicker(context) },
                        onReportClick = { showReportDialog = true },
                        onLeaveClick = {
                            if (isCurrentUserHost) {
                                showHostLeaveDialog = true
                            } else {
                                GameHubRepository.unwatchVoiceRoom(activeRoomId)
                                viewModel?.leaveRoom(context, trigger = "user_leave_button")
                                onBack()
                            }
                        },
                        onDismiss = { showMoreFeaturesSheet = false },
                        hubBoardGamesAvailable = hubBoardGamesEnabled,
                        onStartBoardGameQuick = { gid, maxP ->
                            startInRoomBoardGame(gid, maxP)
                        },
                        isCurrentUserListener = isListenerInRoom,
                        isSpeakerRequestPending = isSpeakerRequestPending || mySpeakerRequestStatus == "pending",
                        onRequestMicClick = handleRequestSpeakerSeat
                    )
                }
            }
        }
    }

    if (!isScreenShareUiCleared) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            activeReactions.toList().forEach { reaction ->
                androidx.compose.runtime.key(reaction.id) {
                    FloatingEmojiAnimation(url = reaction.url, onComplete = { activeReactions.remove(reaction) })
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    if (showChatSheet) {
        val funkyColors = LocalFunkyColors.current
        ModalBottomSheet(
            onDismissRequest = {
                showChatSheet = false
            },
            sheetState = sheetState,
            containerColor = funkyColors.bg,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = funkyColors.line)
            }
        ) {
            ChatBottomSheetContent(
                privateChats = privateChats,
                selectedThemeIndex = selectedThemeIndex,
                onChatClick = { chatUser ->
                    openDirectChatPartner = chatUser
                    openedDmFromChatList = true
                    showChatSheet = false
                },
                onClose = { showChatSheet = false }
            )
        }
    }

    val drawerTalkers = remember(hostSeat, speakerSeats, supabaseProfiles, voiceProfilesState) {
        (listOf(hostSeat) + speakerSeats).distinctBy { it.userId.ifBlank { it.name } }.map { sp ->
            val pProfile = supabaseProfiles.find { it.uid == sp.userId }
            val cachedProf = voiceProfilesState[sp.userId] ?: com.example.realtime.VoiceRoomProfileManager.getCachedProfile(sp.userId)
            val nativeList = pProfile?.nativeLanguage?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
                ?: cachedProf?.nativeLanguages
                ?: emptyList()
            val learningList = pProfile?.learningLanguage?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
                ?: cachedProf?.learningLanguages
                ?: emptyList()
            val lvl = if (sp.userId.isNotBlank()) {
                com.example.repository.LevelRepository.getCachedLevel(sp.userId)?.level ?: 1
            } else 1
            YeetalkDrawerParticipant(
                userId = sp.userId,
                name = sp.name,
                avatarUrl = sp.imageUrl,
                countryCode = sp.flagCode,
                level = lvl,
                isHost = sp.isHost,
                isSpeaker = true,
                isMuted = sp.isMuted,
                nativeLanguages = nativeList,
                learningLanguages = learningList
            )
        }
    }

    val drawerAudience = remember(participantsData, supabaseProfiles, voiceProfilesState, roomHostId, blockedUserIds) {
        participantsData.filter { p ->
            val isHost = (p.role == "host") || (p.user_id == roomHostId)
            !isHost && p.role != "speaker" && !blockedUserIds.contains(p.user_id)
        }.map { p ->
            val pProfile = supabaseProfiles.find { it.uid == p.user_id }
            val cachedProf = voiceProfilesState[p.user_id] ?: com.example.realtime.VoiceRoomProfileManager.getCachedProfile(p.user_id)
            val snippet = com.example.realtime.VoiceRoomRealtimeManager.getUserSnippet(p.user_id)
            val name = pProfile?.displayName?.ifBlank { null }
                ?: pProfile?.username?.ifBlank { null }
                ?: cachedProf?.name?.ifBlank { null }
                ?: snippet?.name?.ifBlank { null }
                ?: if (p.user_id == currentUserId) (currentUserProfile?.displayName?.ifBlank { null } ?: currentUserProfile?.username?.ifBlank { null } ?: "Me") else "Listener"
            val avatar = pProfile?.avatar?.ifBlank { null }
                ?: cachedProf?.avatar?.ifBlank { null }
                ?: snippet?.avatar?.ifBlank { null }
                ?: "https://images.unsplash.com/photo-1517841905240-472988babdf9?w=400"
            val flag = pProfile?.countryCode?.ifBlank { null }
                ?: cachedProf?.countryCode
                ?: snippet?.countryCode
                ?: "in"
            val nativeList = pProfile?.nativeLanguage?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
                ?: cachedProf?.nativeLanguages
                ?: emptyList()
            val learningList = pProfile?.learningLanguage?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
                ?: cachedProf?.learningLanguages
                ?: emptyList()
            val lvl = if (p.user_id.isNotBlank()) {
                com.example.repository.LevelRepository.getCachedLevel(p.user_id)?.level ?: 1
            } else 1
            YeetalkDrawerParticipant(
                userId = p.user_id,
                name = name,
                avatarUrl = avatar,
                countryCode = flag,
                level = lvl,
                isHost = false,
                isSpeaker = false,
                isMuted = true,
                nativeLanguages = nativeList,
                learningLanguages = learningList
            )
        }
    }

    val existingJoinedGroupForAttached = remember(combinedMyGroups, attachedRoomGroup) {
        val gId = attachedRoomGroup?.groupId ?: return@remember null
        combinedMyGroups.find { it.id == gId && it.myStatus.equals("joined", ignoreCase = true) && it.tombstoneReason.isNullOrBlank() }
    }

    YeetalkParticipantsSideDrawer(
        visible = showPeopleSheet,
        talkers = drawerTalkers,
        audience = drawerAudience,
        pendingRequests = pendingSpeakerRequests,
        isCurrentUserHost = (currentUserId == roomHostId && currentUserId.isNotBlank()),
        isRefreshing = isRefreshingDrawer,
        currentTheme = roomThemes[selectedThemeIndex],
        onDismiss = { showPeopleSheet = false },
        onAddGroupChatClick = { showRoomGroupPickerSheet = true },
        onTalkerClick = { talker ->
            if (talker.userId.isNotBlank() && talker.userId != currentUserId) {
                showPeopleSheet = false
                selectedPersonTarget = ModerationTargetUser(
                    userId = talker.userId,
                    name = talker.name,
                    imageUrl = talker.avatarUrl,
                    flagCode = talker.countryCode,
                    role = if (talker.isHost) "host" else "speaker"
                )
            }
        },
        onAudienceClick = { listener ->
            if (listener.userId.isNotBlank() && listener.userId != currentUserId) {
                showPeopleSheet = false
                selectedPersonTarget = ModerationTargetUser(
                    userId = listener.userId,
                    name = listener.name,
                    imageUrl = listener.avatarUrl,
                    flagCode = listener.countryCode,
                    role = "listener"
                )
            }
        },
        onInviteToMicClick = handleInviteToMic,
        onKickUserClick = handleKickParticipant,
        onRespondToSpeakerRequest = { reqId, accept ->
            viewModel?.respondToSpeakerRequest(reqId, accept, context)
        },
        onRefreshAudience = handleRefreshAudience,
        attachedGroup = attachedRoomGroup,
        currentUserId = currentUserId,
        isGroupJoining = isJoiningAttachedGroup,
        isUserAlreadyInAttachedGroup = existingJoinedGroupForAttached != null,
        attachedGroupJoinStatus = attachedGroupJoinStatus,
        onJoinAttachedGroupClick = {
            val held = attachedRoomGroup ?: return@YeetalkParticipantsSideDrawer
            if (held.inviteCode.isBlank()) {
                Toast.makeText(context, "Invite link unavailable for this group", Toast.LENGTH_SHORT).show()
            } else if (!isJoiningAttachedGroup) {
                isJoiningAttachedGroup = true
                scope.launch {
                    val res = GroupChatRepository.joinGroupByInvite(context, held.inviteCode)
                    isJoiningAttachedGroup = false
                    res.onSuccess { joinedRes ->
                        attachedGroupJoinStatus = joinedRes.status
                        GroupChatRepository.syncUserGroups(context)
                        if (joinedRes.status.equals("joined", ignoreCase = true)) {
                            val targetGroup = combinedMyGroups.find { it.id == held.groupId } ?: LocalGroupConversation(
                                id = held.groupId,
                                name = held.groupName,
                                description = held.description,
                                avatarUrl = held.avatarUrl,
                                memberCount = held.memberCount.coerceAtLeast(1),
                                approveNewMembers = held.approveNewMembers,
                                whoCanAddMembers = held.whoCanAddMembers,
                                myStatus = "joined"
                            )
                            Toast.makeText(context, "Joined ${held.groupName}!", Toast.LENGTH_SHORT).show()
                            showPeopleSheet = false
                            activeOpenedGroup = targetGroup
                        } else {
                            Toast.makeText(context, "Join request sent to ${held.groupName} admins", Toast.LENGTH_SHORT).show()
                        }
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Could not join group", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        },
        onOpenAttachedGroupClick = {
            val held = attachedRoomGroup ?: return@YeetalkParticipantsSideDrawer
            val targetGroup = existingJoinedGroupForAttached ?: LocalGroupConversation(
                id = held.groupId,
                name = held.groupName,
                description = held.description,
                avatarUrl = held.avatarUrl,
                memberCount = held.memberCount.coerceAtLeast(1),
                approveNewMembers = held.approveNewMembers,
                whoCanAddMembers = held.whoCanAddMembers,
                myStatus = "joined"
            )
            activeOpenedGroup = targetGroup
        },
        onRemoveAttachedGroupClick = {
            attachedRoomGroup = null
            attachedGroupJoinStatus = null
            com.example.realtime.VoiceRoomRealtimeManager.broadcastRoomGroupUpdate(
                roomId = activeRoomId,
                groupId = "",
                groupName = "",
                description = "",
                avatarUrl = "",
                inviteCode = "",
                memberCount = 1,
                approveNewMembers = false,
                whoCanAddMembers = "admins",
                holderUserId = currentUserId,
                holderName = currentUserName,
                action = "removed"
            )
        }
    )

    if (showInviteFriendSheet) {
        val currentTheme = roomThemes[selectedThemeIndex]
        val displayRoomName = roomTitle.ifBlank { activeRoomTitle.ifBlank { "FunkyTalk Room" } }
        val displayInviteLink = RoomShareHelper.buildDefaultInviteLink(activeRoomId)
        ModalBottomSheet(
            onDismissRequest = { showInviteFriendSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = currentTheme.cardBgColor,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            InviteFriendBottomSheetContent(
                isDarkMode = currentTheme.isDark,
                roomName = displayRoomName,
                roomId = activeRoomId,
                inviteLink = displayInviteLink,
                onDismiss = { showInviteFriendSheet = false }
            )
        }
    }

    if (showEditRoomSheet) {
        VoiceRoomEditRoomSheetHost(
            currentTheme = roomThemes[selectedThemeIndex],
            roomTitle = roomTitle,
            onTitleChange = { roomTitle = it },
            roomTags = roomTags,
            onTagsChange = { roomTags = it },
            roomDescription = roomDescription,
            onDescriptionChange = { roomDescription = it },
            roomLanguage = roomLanguage,
            onLanguageChange = {
                roomLanguage = it
                roomCountryCode = LanguageData.getFlagCodeForLanguage(it)
            },
            roomCountryCode = roomCountryCode,
            onCountryCodeChange = { roomCountryCode = it },
            selectedThemeIndex = selectedThemeIndex,
            onThemeChange = { index ->
                selectedThemeIndex = index
                isRoomDarkMode = roomThemes[index].isDark
            },
            isPrivate = isPrivateRoomState,
            onPrivateChange = { isPrivateRoomState = it },
            joinCode = joinCodeState,
            onJoinCodeChange = { joinCodeState = it },
            isHost = (roomHostId == currentUserId),
            activeRoomId = activeRoomId,
            currentUserId = currentUserId,
            viewModel = viewModel,
            onDismiss = { showEditRoomSheet = false }
        )
    }

    val giftReceiversList = remember(participantsData, supabaseProfiles, roomHostId, hostSeat, speakerSeats, blockedUserIds) {
        val list = mutableListOf<GiftReceiverUser>()
        val hUid = hostSeat.userId.ifBlank { roomHostId ?: "" }
        if (hUid.isNotBlank() && !blockedUserIds.contains(hUid)) {
            list.add(
                GiftReceiverUser(
                    userId = hUid,
                    name = hostSeat.name,
                    avatarUrl = hostSeat.imageUrl,
                    countryCode = hostSeat.flagCode,
                    role = "host"
                )
            )
        }
        speakerSeats.forEach { sp ->
            if (sp.userId.isNotBlank() && !blockedUserIds.contains(sp.userId)) {
                list.add(
                    GiftReceiverUser(
                        userId = sp.userId,
                        name = sp.name,
                        avatarUrl = sp.imageUrl,
                        countryCode = sp.flagCode,
                        role = "speaker"
                    )
                )
            }
        }
        participantsData.filter { p ->
            p.user_id != hUid &&
                !blockedUserIds.contains(p.user_id) &&
                speakerSeats.none { it.userId == p.user_id }
        }.forEach { p ->
            val pProfile = supabaseProfiles.find { it.uid == p.user_id }
            val snippet = com.example.realtime.VoiceRoomRealtimeManager.getUserSnippet(p.user_id)
            val name = pProfile?.displayName?.ifBlank { null }
                ?: pProfile?.username?.ifBlank { null }
                ?: snippet?.name?.ifBlank { null }
                ?: "Listener"
            val avatar = pProfile?.avatar?.ifBlank { null } ?: snippet?.avatar
            val flagCode = pProfile?.countryCode?.ifBlank { null } ?: snippet?.countryCode ?: "in"
            list.add(
                GiftReceiverUser(
                    userId = p.user_id,
                    name = name,
                    avatarUrl = avatar,
                    countryCode = flagCode,
                    role = "listener"
                )
            )
        }
        list.distinctBy { it.userId }
    }

    // 1) Gift Bottom Sheet container
    if (showGiftSheet) {
        RoomGiftBottomSheet(
            roomId = activeRoomId,
            currentUserId = currentUserId,
            initialRecipientId = giftTargetUserId,
            participants = giftReceiversList,
            isDarkMode = isRoomDarkMode,
            onDismiss = { showGiftSheet = false },
            onGiftSentSuccess = { giftName, recipientName, qty, coinsSpent ->
                // Ephemeral notification Toast
                Toast.makeText(context, "Sent $qty $giftName to $recipientName!", Toast.LENGTH_SHORT).show()
            }
        )
    }

    // Suspension Modal Dialog (Active moderation enforcement)
    if (myModerationStatus?.action_type == "suspend" && ModerationManager.isActionActive(myModerationStatus)) {
        val funkyColors = LocalFunkyColors.current
        AlertDialog(
            onDismissRequest = { /* Modal cannot be dismissed without leaving */ },
            icon = {
                SoftWarningIcon(
                    size = 36.dp,
                    color = Color(0xFFDC2626)
                )
            },
            title = {
                Text(
                    text = "Account Suspended",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = funkyColors.ink
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your access to Funkytalk voice rooms has been suspended due to moderation policy violations.",
                        fontSize = 14.sp,
                        color = funkyColors.mute
                    )
                    Surface(
                        color = if (funkyColors.isDark) Color(0xFF7F1D1D).copy(alpha = 0.35f) else Color(0xFFFEF2F2),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "Reason: ${myModerationStatus?.reason ?: "Violation of Community Guidelines"}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (funkyColors.isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B)
                            )
                            if (!myModerationStatus?.expires_at.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Suspension expires: ${myModerationStatus?.expires_at}",
                                    fontSize = 12.sp,
                                    color = if (funkyColors.isDark) Color(0xFFFECACA) else Color(0xFFB91C1C)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onBack() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) {
                    Text("Leave Room", color = Color.White)
                }
            },
            shape = RoundedCornerShape(20.dp),
            containerColor = funkyColors.surface
        )
    }

    // 1b) Host Leave Room vs End Room Confirmation Dialog
    if (showHostLeaveDialog) {
        HostLeaveRoomSheet(
            onDismiss = { showHostLeaveDialog = false },
            onLeaveOnly = {
                showHostLeaveDialog = false
                viewModel?.hostLeaveRoomOnly(context, trigger = "host_leave_only_dialog") {
                    if (com.example.service.OverlayPermissionHelper.canDrawOverlays(context)) {
                        com.example.service.VoiceRoomOverlayManager.startServiceIfPermitted(context)
                    }
                    onBack()
                }
            },
            onEndRoom = {
                showHostLeaveDialog = false
                val pCount = participantsData.size.coerceAtLeast(1)
                scope.launch(Dispatchers.IO) {
                    withContext(Dispatchers.Main) {
                        isRoomEnded = true
                    }
                    com.example.realtime.AgoraVoiceManager.leaveChannel()
                    com.example.realtime.AgoraVoiceManager.muteLocalAudioStream(true)
                    viewModel?.setMicEnabled(false)
                    viewModel?.endActiveVoiceRoom(context) {
                        // End room RPC completed
                    }
                    var summary: RoomEndSummaryResponse? = null
                    for (retry in 1..3) {
                        try {
                            val summaryRes = SupabaseClient.api.getRoomEndSummary(roomIdEq = "eq.$activeRoomId")
                            if (summaryRes.isSuccessful && !summaryRes.body().isNullOrEmpty()) {
                                summary = summaryRes.body()!!.first()
                                break
                            }
                        } catch (_: Exception) {}
                        delay(500)
                    }
                    if (summary != null) {
                        withContext(Dispatchers.Main) {
                            roomEndSummary = summary
                        }
                    }
                }
            }
        )
    }

    // 1c) Safe-Share Pre-Flight Dialog (3-2-1 countdown -> MediaProjection capture consent)
    if (showSafeShareDialog) {
        SafeShareCountdownDialog(
            isDarkMode = isRoomDarkMode,
            onContinueToCapture = {
                showSafeShareDialog = false
                val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                if (projectionManager != null) {
                    mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
                } else {
                    Toast.makeText(context, "Screen capture is unavailable on this device.", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = {
                showSafeShareDialog = false
            }
        )
    }

    // Speaker Seat Invitation Dialog
    pendingInviteState?.let { invite ->
        com.example.ui.screens.voiceroom.InviteToTalkDialog(
            hostName = roomHostProfile?.displayName ?: roomHostProfile?.username ?: "Host",
            hostAvatarUrl = roomHostProfile?.avatar,
            hostCountryCode = roomHostProfile?.countryCode ?: "in",
            onDismiss = {
                val invId = invite.id
                pendingInviteState = null
                viewModel?.respondToSpeakerInvite(invId, false, activeRoomId, context) { _, _ -> }
            },
            onAccept = {
                val invId = invite.id
                pendingInviteState = null
                viewModel?.respondToSpeakerInvite(invId, true, activeRoomId, context) { ok, msg ->
                    Toast.makeText(context, msg ?: (if (ok) "You are now a speaker!" else "Failed to accept invite"), Toast.LENGTH_SHORT).show()
                }
            }
        )
    }



    // 2) Report Room Bottom Sheet container
    @OptIn(ExperimentalMaterial3Api::class)
    if (showReportDialog) {
        val reportSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val currentThemeForReport = roomThemes.getOrElse(selectedThemeIndex) { roomThemes[0] }
        val sheetContainerColor = if (currentThemeForReport.isDark) Color(0xFF0F172A) else Color.White
        val dragHandleColor = if (currentThemeForReport.isDark) Color.White.copy(alpha = 0.25f) else Color(0xFFE2E8F0)

        ModalBottomSheet(
            onDismissRequest = { showReportDialog = false },
            sheetState = reportSheetState,
            containerColor = sheetContainerColor,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 6.dp)
                        .width(44.dp)
                        .height(5.dp)
                        .background(dragHandleColor, CircleShape)
                )
            }
        ) {
            val reportCategories = listOf(
                "Harassment / Abuse",
                "Spam / Promotion",
                "Hate Speech",
                "Sexual / Inappropriate",
                "Dangerous Activity",
                "Other Concerns"
            )
            val recentMsgsSnapshot = messages.takeLast(20).map { msg ->
                ReportMessageSnapshot(
                    sender = msg.senderName,
                    text = msg.text,
                    timestamp = msg.createdAt ?: ""
                )
            }
            val speakerLogsSnapshot = participantsData.map { part ->
                val p = supabaseProfiles.find { it.uid == part.user_id }
                val isMe = (part.user_id == currentUserId)
                val name = if (isMe) (p?.displayName ?: "You") else (p?.displayName ?: p?.username ?: "User")
                val targetUuid = if (isMe) {
                    SupabaseSessionManager.getUserId(context) ?: part.user_id
                } else {
                    part.user_id
                }
                ReportSpeakerLogItem(
                    user_id = targetUuid,
                    name = name,
                    role = part.role ?: "listener",
                    is_mic_enabled = part.is_mic_enabled ?: false
                )
            }

            val showReportBlockHost = !roomHostId.isNullOrBlank() && roomHostId != currentUserId
            ReportRoomBottomSheetContent(
                selectedThemeIndex = selectedThemeIndex,
                selectedReasonIndex = selectedReportReasonIndex,
                onReasonIndexChange = { selectedReportReasonIndex = it },
                recentMessageCount = recentMsgsSnapshot.size,
                activeParticipantsCount = speakerLogsSnapshot.size,
                screenshotUrl = reportScreenshotUrl,
                isUploadingScreenshot = isUploadingScreenshot,
                onAttachScreenshot = { reportScreenshotLauncher.launch("image/*") },
                onRemoveScreenshot = { reportScreenshotUrl = null },
                clipUrl = reportAudioClipUrl,
                isUploadingClip = isUploadingClip,
                onAttachClip = { reportClipLauncher.launch("audio/*") },
                onRemoveClip = { reportAudioClipUrl = null },
                additionalDetails = reportAdditionalDetails,
                onDetailsChange = { reportAdditionalDetails = it },
                showBlockUserToo = showReportBlockHost,
                blockUserToo = reportBlockHostToo,
                onBlockUserTooChange = { reportBlockHostToo = it },
                isSubmitting = isSubmittingReport,
                onDismiss = {
                    reportBlockHostToo = false
                    showReportDialog = false
                },
                onSubmit = {
                    val category = reportCategories.getOrElse(selectedReportReasonIndex) { "Other Concerns" }
                    val shouldBlockToo = reportBlockHostToo
                    isSubmittingReport = true
                    scope.launch(Dispatchers.IO) {
                        try {
                            // Ensure session is fresh and extract Supabase auth UUID
                            val reporterId = SupabaseSessionManager.ensureActiveSession(context)
                            val firebaseUser = FirebaseAuth.getInstance().currentUser
                            val firebaseUid = firebaseUser?.uid
                            val hasSession = SupabaseSessionManager.hasValidAuthenticatedSession(context)
                            val token = SupabaseSessionManager.getAccessToken(context)
                            val jwtSub = SupabaseSessionManager.extractUserIdFromJwt(token)
                            val effectiveReporterId = if (SupabaseSessionManager.isValidUuid(jwtSub)) jwtSub!! else (reporterId ?: "")

                            // Diagnostic Logging required by prompt
                            Log.d("VoiceRoomReport", "=== Report Submission Diagnostic ===")
                            Log.d("VoiceRoomReport", "1. Firebase UID: $firebaseUid")
                            Log.d("VoiceRoomReport", "2. Supabase session exists: $hasSession")
                            Log.d("VoiceRoomReport", "3. Supabase session user.id: $effectiveReporterId")
                            Log.d("VoiceRoomReport", "4. reporter_id being inserted: $effectiveReporterId")
                            Log.d("VoiceRoomReport", "5. room_id: $activeRoomId")

                            val bearerAuth = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                            if (bearerAuth == null || effectiveReporterId.isBlank() || !SupabaseSessionManager.isValidUuid(effectiveReporterId)) {
                                Log.e("VoiceRoomReport", "Report blocked: No valid Supabase auth UUID or active JWT available")
                                logVoiceRoomDiagnostic(false, "VoiceRoomReport", "Report blocked: missing Supabase auth session", "roomId=$activeRoomId")
                                withContext(Dispatchers.Main) {
                                    isSubmittingReport = false
                                    Toast.makeText(context, "Authentication error: Active Supabase session required to submit report. Please log in again.", Toast.LENGTH_LONG).show()
                                }
                                return@launch
                            }

                            val details = reportAdditionalDetails.trim().ifEmpty { null }

                            // Submit report via Supabase RPC report_user (p_context_type = "room")
                            val targetReportedUserId = roomHostId?.takeIf { it.isNotBlank() && it != effectiveReporterId }
                                ?: participantsData.firstOrNull { it.user_id != effectiveReporterId }?.user_id
                                ?: roomHostId.orEmpty()

                            val reportReq = ReportUserRequest(
                                p_reported_user_id = targetReportedUserId,
                                p_context_type = "room",
                                p_category = category,
                                p_reason = details ?: category,
                                p_context_id = activeRoomId,
                                p_screenshot_url = reportScreenshotUrl
                            )
                            val res = SupabaseClient.api.reportUser(
                                apiKey = com.example.BuildConfig.SUPABASE_ANON_KEY,
                                auth = bearerAuth,
                                body = reportReq
                            )

                            if (res.isSuccessful) {
                                Log.i("VoiceRoomReport", "Report room persisted successfully: code=${res.code()}")
                                if (shouldBlockToo && targetReportedUserId.isNotBlank() && targetReportedUserId != effectiveReporterId) {
                                    com.example.repository.BlockRepository.blockUser(context, targetReportedUserId)
                                }

                                // Broadcast report event via Realtime websocket after persistence
                                VoiceRoomRealtimeManager.broadcastRoomReport(
                                    roomId = activeRoomId,
                                    reporterId = effectiveReporterId,
                                    category = category,
                                    reason = category,
                                    details = details
                                )

                                withContext(Dispatchers.Main) {
                                    isSubmittingReport = false
                                    reportBlockHostToo = false
                                    showReportDialog = false
                                    showReportSubmittedSheet = true
                                    reportAdditionalDetails = ""
                                    reportScreenshotUrl = null
                                    reportAudioClipUrl = null
                                    Toast.makeText(context, "Report submitted to moderation team", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                val errBody = res.errorBody()?.string() ?: res.message()
                                Log.e("VoiceRoomReport", "6. Supabase error code=${res.code()}: $errBody")
                                logVoiceRoomDiagnostic(res.code() >= 500, "VoiceRoomReport", "Report room HTTP ${res.code()}", "roomId=$activeRoomId, err=$errBody")
                                withContext(Dispatchers.Main) {
                                    isSubmittingReport = false
                                    val errToast = com.example.util.ErrorMapper.mapHttp(res.code(), errBody)
                                    Toast.makeText(context, errToast, Toast.LENGTH_LONG).show()
                                }
                            }
                        } catch (e: Exception) {
                            Log.e("VoiceRoomReport", "Report submission exception", e)
                            logVoiceRoomDiagnostic(true, "VoiceRoomReport", "Report submission exception", "roomId=$activeRoomId", e)
                            withContext(Dispatchers.Main) {
                                isSubmittingReport = false
                                Toast.makeText(context, com.example.util.ErrorMapper.map(e), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            )
        }
    }

    // 3) Report Submitted Sheet container
    @OptIn(ExperimentalMaterial3Api::class)
    if (showReportSubmittedSheet) {
        val submittedSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val currentThemeForSubmitted = roomThemes.getOrElse(selectedThemeIndex) { roomThemes[0] }
        val sheetContainerColor = if (currentThemeForSubmitted.isDark) Color(0xFF0F172A) else Color.White
        val dragHandleColor = if (currentThemeForSubmitted.isDark) Color.White.copy(alpha = 0.25f) else Color(0xFFE2E8F0)

        ModalBottomSheet(
            onDismissRequest = { showReportSubmittedSheet = false },
            sheetState = submittedSheetState,
            containerColor = sheetContainerColor,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 6.dp)
                        .width(44.dp)
                        .height(5.dp)
                        .background(dragHandleColor, CircleShape)
                )
            }
        ) {
            ReportSubmittedBottomSheetContent(
                selectedThemeIndex = selectedThemeIndex,
                onDismiss = { showReportSubmittedSheet = false }
            )
        }
    }

    // 4) Real E2EE 1-to-1 Chat Overlay (uses DirectChatScreen so UI, cosmetics, media & IME match the app)
    val activeInRoomDmPartner = openDirectChatPartner ?: if (showOneToOneChatSheet) oneToOneChatUser else null
    if (activeInRoomDmPartner != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null
                ) {
                    val reopenList = openedDmFromChatList
                    openDirectChatPartner = null
                    showOneToOneChatSheet = false
                    openedDmFromChatList = false
                    if (reopenList) showChatSheet = true
                }
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f)
                    .align(Alignment.BottomCenter)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) {},
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = LocalFunkyColors.current.bg,
                shadowElevation = 18.dp
            ) {
                DirectChatScreen(
                    partnerUserId = activeInRoomDmPartner.id,
                    partnerName = activeInRoomDmPartner.name,
                    partnerAvatarUrl = activeInRoomDmPartner.imageUrl,
                    partnerCountryCode = activeInRoomDmPartner.flagCode,
                    embeddedInSheet = true,
                    onBack = {
                        val reopenList = openedDmFromChatList
                        openDirectChatPartner = null
                        showOneToOneChatSheet = false
                        openedDmFromChatList = false
                        if (reopenList) showChatSheet = true
                    }
                )
            }
        }
    }

    selectedPersonTarget?.let { target ->
        VoiceRoomPersonProfileSheetHost(
            target = target,
            currentTheme = roomThemes[selectedThemeIndex],
            isTargetBlocked = blockedUserIds.contains(target.userId),
            onDismissSheet = { selectedPersonTarget = null },
            onStartDirectMessage = { partner ->
                oneToOneChatUser = partner
                selectedPersonTarget = null
                showOneToOneChatSheet = true
            },
            onSendGiftClick = { uid ->
                giftTargetUserId = uid
                selectedPersonTarget = null
                showGiftSheet = true
            },
            onRequestBlockTarget = { uid, name ->
                pendingBlockTarget = uid to name
            }
        )
    }

    pendingBlockTarget?.let { (targetUid, targetName) ->
        com.example.ui.components.BlockUserConfirmDialog(
            displayName = targetName,
            isBlocking = isBlockingUser,
            onDismiss = {
                if (!isBlockingUser) pendingBlockTarget = null
            },
            onConfirm = {
                isBlockingUser = true
                scope.launch {
                    com.example.repository.BlockRepository.blockUser(context, targetUid)
                        .onSuccess {
                            isBlockingUser = false
                            pendingBlockTarget = null
                            selectedPersonTarget = null
                            showOneToOneChatSheet = false
                            openDirectChatPartner = null
                            showPeopleSheet = false
                            Toast.makeText(context, "$targetName blocked", Toast.LENGTH_SHORT).show()
                        }
                        .onFailure { err ->
                            isBlockingUser = false
                            Toast.makeText(
                                context,
                                err.message ?: "Failed to block user.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                }
            }
        )
    }

    // Gift Animation Overlay (Non-blocking touch overlay for room animations)
    GiftAnimationOverlay(
        hostUserId = roomHostId,
        speakerUserIds = speakerSeats.map { it.userId }
    )

    // Entry Animation Overlay (Non-blocking touch overlay for room entrance animations & banner)
    EntryAnimationOverlay()

    VoiceRoomPartyGamesOverlaysHost(
        activeRoomId = activeRoomId,
        currentUserId = currentUserId,
        isCurrentUserHost = isCurrentUserHost,
        isRoomDarkMode = isRoomDarkMode,
        appFlagsRoomGamesEnabled = appFlags.roomGamesEnabled,
        hubBoardGamesEnabled = hubBoardGamesEnabled,
        hubBoardGamesAvailable = hubBoardGamesAvailable,
        roomGameState = roomGameState,
        numberGuessState = numberGuessState,
        onStartBoardGame = startInRoomBoardGame
    )

    com.example.ui.screens.voiceroom.VoiceRoomGroupHoldHost(
        activeRoomId = activeRoomId,
        currentUserId = currentUserId,
        currentUserName = currentUserName,
        currentTheme = roomThemes[selectedThemeIndex],
        combinedMyGroups = combinedMyGroups,
        attachedRoomGroup = attachedRoomGroup,
        showRoomGroupPickerSheet = showRoomGroupPickerSheet,
        showCreateRoomGroupSheet = showCreateRoomGroupSheet,
        activeOpenedGroup = activeOpenedGroup,
        onDismissPicker = { showRoomGroupPickerSheet = false },
        onOpenCreateGroup = { showCreateRoomGroupSheet = true },
        onDismissCreateGroup = { showCreateRoomGroupSheet = false },
        onAttachedGroupUpdated = { attached ->
            attachedRoomGroup = attached
            attachedGroupJoinStatus = "joined"
        },
        onCloseOpenedGroup = { activeOpenedGroup = null }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceRoomPersonProfileSheetHost(
    target: ModerationTargetUser,
    currentTheme: RoomTheme,
    isTargetBlocked: Boolean,
    onDismissSheet: () -> Unit,
    onStartDirectMessage: (PrivateChatItem) -> Unit,
    onSendGiftClick: (String) -> Unit,
    onRequestBlockTarget: (String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetBg = if (currentTheme.isDark) Color(0xFF0E1320) else Color.White
    val sheetCardBg = if (currentTheme.isDark) Color.White.copy(alpha = 0.07f) else Color(0xFFF8FAFC)
    val sheetBorder = if (currentTheme.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE2E8F0)
    val sheetText = if (currentTheme.isDark) Color.White else Color(0xFF0F172A)
    val sheetMuted = if (currentTheme.isDark) Color.White.copy(alpha = 0.64f) else Color(0xFF64748B)

    ModalBottomSheet(
        onDismissRequest = onDismissSheet,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = sheetBg,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 12.dp)
                .padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    currentTheme.accentColor.copy(alpha = 0.24f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                com.example.ui.components.PresenceAvatar(
                    avatarUrl = target.imageUrl,
                    size = 76.dp,
                    isOnline = true,
                    countryCode = target.flagCode,
                    userId = target.userId,
                    showFlagBadge = true,
                    enableFrameAnimation = true
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            com.example.store.DecoratedUserName(
                userId = target.userId,
                name = target.name,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                defaultColor = sheetText
            )
            Spacer(modifier = Modifier.height(6.dp))
            val targetLevelInfo = com.example.ui.components.rememberUserLevelInfo(target.userId)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = sheetCardBg,
                    border = BorderStroke(0.75.dp, sheetBorder)
                ) {
                    Text(
                        text = target.role.replaceFirstChar { it.uppercase() },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = sheetMuted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                if (targetLevelInfo != null) {
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = currentTheme.accentColor.copy(alpha = 0.14f),
                        border = BorderStroke(0.75.dp, currentTheme.accentColor.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "Lv ${targetLevelInfo.level} · ${targetLevelInfo.title}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (currentTheme.isDark) currentTheme.accentColor else Color(0xFF0F172A),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))

            if (!isTargetBlocked) {
                Surface(
                    onClick = {
                        onStartDirectMessage(
                            PrivateChatItem(
                                target.userId,
                                target.name,
                                target.imageUrl,
                                target.flagCode,
                                "",
                                "Now",
                                0,
                                true,
                                false
                            )
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = sheetCardBg,
                    border = BorderStroke(0.8.dp, sheetBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CustomChatBubbleIcon(tint = sheetText, modifier = Modifier.size(19.dp))
                        Text(
                            text = "Send Message",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = sheetText
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    onClick = { onSendGiftClick(target.userId) },
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFF59E0B).copy(alpha = if (currentTheme.isDark) 0.14f else 0.12f),
                    border = BorderStroke(0.8.dp, Color(0xFFF59E0B).copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CustomGiftBoxIcon(tint = Color(0xFFF59E0B), modifier = Modifier.size(20.dp))
                        Text(
                            text = "Send Gift",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (currentTheme.isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (isTargetBlocked) {
                Surface(
                    onClick = {
                        scope.launch {
                            com.example.repository.BlockRepository.unblockUser(context, target.userId)
                                .onSuccess {
                                    Toast.makeText(context, "${target.name} unblocked", Toast.LENGTH_SHORT).show()
                                    onDismissSheet()
                                }
                                .onFailure {
                                    Toast.makeText(context, it.message ?: "Failed to unblock user.", Toast.LENGTH_SHORT).show()
                                }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = sheetCardBg,
                    border = BorderStroke(0.8.dp, sheetBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FunkyLockIcon(color = sheetText, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Unblock",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = sheetText
                        )
                    }
                }
            } else {
                Surface(
                    onClick = { onRequestBlockTarget(target.userId, target.name) },
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFEF4444).copy(alpha = if (currentTheme.isDark) 0.14f else 0.09f),
                    border = BorderStroke(0.8.dp, Color(0xFFEF4444).copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        com.example.ui.components.SoftCloseIcon(size = 16.dp, color = Color(0xFFEF4444))
                        Text(
                            text = "Block user",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFEF4444)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceRoomPartyGamesOverlaysHost(
    activeRoomId: String,
    currentUserId: String,
    isCurrentUserHost: Boolean,
    isRoomDarkMode: Boolean,
    appFlagsRoomGamesEnabled: Boolean,
    hubBoardGamesEnabled: Boolean,
    hubBoardGamesAvailable: Boolean,
    roomGameState: com.example.games.RoomGameUiState,
    numberGuessState: com.example.games.NumberGuessUiState,
    onStartBoardGame: (String, Int) -> Unit
) {
    val context = LocalContext.current
    var isWaitingGameMinimized by remember(roomGameState.submittedSessionId) { mutableStateOf(false) }
    if (roomGameState.phase == RoomGamePhase.WAITING_RESULTS && !isWaitingGameMinimized) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(enabled = false) {},
            contentAlignment = Alignment.Center
        ) {
            RoomGameWaitingCard(
                gameTitle = roomGameState.activeSession?.title ?: "Party Game",
                submittedScore = roomGameState.mySubmittedScore ?: 0,
                rankSoFar = roomGameState.myRankSoFar,
                emojiSongSummary = roomGameState.emojiSongSummary,
                isSubmitting = roomGameState.isSubmittingScore,
                isDarkMode = isRoomDarkMode,
                onMinimize = { isWaitingGameMinimized = true }
            )
        }
    }

    if (appFlagsRoomGamesEnabled && roomGameState.showGamesPickerSheet && isCurrentUserHost) {
        RoomGamesPickerSheet(
            games = roomGameState.availableGames,
            isLoading = roomGameState.isLoadingGames,
            isStarting = roomGameState.isStartingGame || numberGuessState.isStarting,
            errorMessage = roomGameState.gamesLoadError,
            isDarkMode = isRoomDarkMode,
            onSelectGame = { selectedGame ->
                RoomGamesManager.startGame(context, activeRoomId, selectedGame.key)
            },
            onRetryLoad = {
                RoomGamesManager.openGamesPicker(context)
            },
            onDismiss = {
                RoomGamesManager.dismissGamesPicker()
            },
            hubBoardGamesAvailable = hubBoardGamesEnabled,
            isHubBoardReady = hubBoardGamesAvailable,
            onStartBoardGame = { gid, maxP ->
                onStartBoardGame(gid, maxP)
            }
        )
    }

    roomGameState.resultSheetSession?.let { finishedSession ->
        RoomGameResultSheet(
            session = finishedSession,
            currentUserId = currentUserId,
            isHost = isCurrentUserHost,
            isDarkMode = isRoomDarkMode,
            onPlayAgain = {
                RoomGamesManager.dismissResultSheet()
                RoomGamesManager.openGamesPicker(context)
            },
            onDismiss = {
                RoomGamesManager.dismissResultSheet()
            }
        )
    }

    numberGuessState.resultSheetState?.let { finishedNumberGame ->
        NumberGuessResultSheet(
            state = finishedNumberGame,
            currentUserId = currentUserId,
            isHost = isCurrentUserHost,
            isDarkMode = isRoomDarkMode,
            onPlayAgain = {
                NumberGuessManager.dismissResultSheet()
                RoomGamesManager.openGamesPicker(context)
            },
            onDismiss = {
                NumberGuessManager.dismissResultSheet()
            }
        )
    }

    if (roomGameState.phase == RoomGamePhase.PLAYING) {
        roomGameState.activeRun?.let { run ->
            val registered = RoomGameRegistry.get(run.gameType)
            registered?.content?.invoke(
                run,
                roomGameState.soundEnabled,
                { RoomGamesManager.toggleSoundEnabled(context) },
                { finalScore ->
                    RoomGamesManager.submitScore(context, run.sessionId, finalScore)
                },
                { emojiAnswers ->
                    RoomGamesManager.submitEmojiSongAnswers(context, run.sessionId, emojiAnswers)
                },
                {
                    RoomGamesManager.cancelActiveRunWithoutSubmit()
                }
            )
        }
    }

    if (appFlagsRoomGamesEnabled && numberGuessState.isOverlayOpen) {
        numberGuessState.gameState?.let { liveNumberGame ->
            NumberGuessGameOverlay(
                gameState = liveNumberGame,
                allGuesses = numberGuessState.allGuesses,
                currentUserId = currentUserId,
                serverClockOffsetMs = numberGuessState.serverClockOffsetMs,
                isSubmittingGuess = numberGuessState.isSubmittingGuess,
                lastFeedbackResult = numberGuessState.lastFeedbackResult,
                lastFeedbackTurnNo = numberGuessState.lastFeedbackTurnNo,
                onSubmitGuess = { guess ->
                    NumberGuessManager.submitGuess(context, liveNumberGame.gameId, guess)
                },
                onMinimize = {
                    NumberGuessManager.minimizeOverlay()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceRoomEditRoomSheetHost(
    currentTheme: RoomTheme,
    roomTitle: String,
    onTitleChange: (String) -> Unit,
    roomTags: String,
    onTagsChange: (String) -> Unit,
    roomDescription: String,
    onDescriptionChange: (String) -> Unit,
    roomLanguage: String,
    onLanguageChange: (String) -> Unit,
    roomCountryCode: String,
    onCountryCodeChange: (String) -> Unit,
    selectedThemeIndex: Int,
    onThemeChange: (Int) -> Unit,
    isPrivate: Boolean,
    onPrivateChange: (Boolean) -> Unit,
    joinCode: String,
    onJoinCodeChange: (String) -> Unit,
    isHost: Boolean,
    activeRoomId: String,
    currentUserId: String,
    viewModel: AuthViewModel?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = currentTheme.startColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .padding(vertical = 12.dp)
                        .width(40.dp)
                        .height(4.dp)
                        .background(
                            if (currentTheme.isDark) Color.White.copy(alpha = 0.3f) else Color(0xFFE5E5EA),
                            RoundedCornerShape(2.dp)
                        )
                )
            }
        }
    ) {
        EditRoomBottomSheetContent(
            roomTitle = roomTitle,
            onTitleChange = onTitleChange,
            roomTags = roomTags,
            onTagsChange = onTagsChange,
            roomDescription = roomDescription,
            onDescriptionChange = onDescriptionChange,
            roomLanguage = roomLanguage,
            onLanguageChange = onLanguageChange,
            roomCountryCode = roomCountryCode,
            onCountryCodeChange = onCountryCodeChange,
            selectedThemeIndex = selectedThemeIndex,
            onThemeChange = onThemeChange,
            isPrivate = isPrivate,
            onPrivateChange = onPrivateChange,
            joinCode = joinCode,
            onJoinCodeChange = onJoinCodeChange,
            isHost = isHost,
            onApplyChanges = {
                val resolvedCountry = LanguageData.resolveFlagCode(roomLanguage, roomCountryCode)
                onCountryCodeChange(resolvedCountry)
                viewModel?.updateActiveRoomTitle(roomTitle)
                scope.launch(Dispatchers.IO) {
                    try {
                        val token = SupabaseSessionManager.getBearerToken(context)
                        val request = UpdateVoiceRoomRequest(
                            title = roomTitle,
                            description = roomDescription,
                            language = roomLanguage,
                            country_code = resolvedCountry,
                            language_code = resolvedCountry,
                            language_flag = com.example.ui.components.getProgrammingIconUrl(roomLanguage).ifBlank { resolvedCountry },
                            tag = roomTags,
                            is_private = isPrivate,
                            join_code = if (isPrivate) joinCode else null
                        )
                        val res = SupabaseClient.api.updateVoiceRoom(
                            auth = token,
                            idEq = "eq.$activeRoomId",
                            updates = request
                        )
                        if (res.isSuccessful) {
                            Log.d("VoiceRoomScreen", "Supabase room updated successfully: $activeRoomId")
                        } else {
                            Log.w("VoiceRoomScreen", "Supabase update status: ${res.code()}")
                            logVoiceRoomDiagnostic(res.code() >= 500, "VoiceRoomEditSheet", "Room settings update HTTP ${res.code()}", "roomId=$activeRoomId, body=${res.errorBody()?.string().orEmpty()}")
                        }
                    } catch (e: Exception) {
                        Log.e("VoiceRoomScreen", "Supabase update error", e)
                        logVoiceRoomDiagnostic(true, "VoiceRoomEditSheet", "Room settings update exception", "roomId=$activeRoomId", e)
                    }
                    try {
                        VoiceRoomRealtimeManager.broadcastRoomMessage(
                            roomId = activeRoomId,
                            message = "Room updated: $roomTitle",
                            userId = currentUserId,
                            senderName = "System",
                            senderAvatar = "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=200",
                            messageId = "sys_${System.currentTimeMillis()}"
                        )
                    } catch (_: Exception) {}
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Room settings updated successfully!", Toast.LENGTH_SHORT).show()
                    }
                }
                onDismiss()
            },
            onDismiss = onDismiss
        )
    }
}

private fun triggerUserEntryAnimation(context: android.content.Context, userId: String, userName: String) {
    if (userId.isBlank()) return
    kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.Dispatchers.IO + com.example.util.networkOnlyExceptionHandler("EntryAnimation")
    ).launch {
        val cosmeticsMap = com.example.store.CosmeticsManager.getUserCosmetics(context, listOf(userId))
        val cosmetics = cosmeticsMap[userId] ?: com.example.store.CosmeticsManager.getCachedCosmetics(userId)
        val entrySlot = cosmetics?.entry_animation
        if (entrySlot != null && entrySlot.config != null) {
            val animConfig = parseEntryAnimationConfig(entrySlot.config)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                EntryAnimationManager.enqueueAnimation(
                    EntryAnimationData(
                        userId = userId,
                        userName = userName.ifBlank { "Learner" },
                        config = animConfig
                    ),
                    context
                )
            }
        }
    }
}

@Composable
fun ChatBottomSheetContent(
    privateChats: List<PrivateChatItem>,
    selectedThemeIndex: Int,
    onChatClick: (PrivateChatItem) -> Unit,
    onClose: () -> Unit = {}
) {
    val funkyColors = LocalFunkyColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vaultStatus by com.example.crypto.VaultSecurityManager.vaultStatus.collectAsState()

    LaunchedEffect(privateChats) {
        val partnerIds = privateChats.map { it.id }.filter { it.isNotBlank() }.distinct()
        if (partnerIds.isNotEmpty()) {
            com.example.store.CosmeticsManager.batchFetchUserCosmetics(context, partnerIds)
        }
    }

    if (vaultStatus == com.example.crypto.VaultStatus.LOCKED) {
        var password by remember { mutableStateOf("") }
        var passwordVisible by remember { mutableStateOf(false) }
        var isLoading by remember { mutableStateOf(false) }
        var errorMessage by remember { mutableStateOf<String?>(null) }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.82f)
                .background(funkyColors.bg)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(funkyColors.soft, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                FunkyLockIcon(
                    color = funkyColors.mango,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Unlock your chats",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.ink
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Enter your Vault password to access end-to-end encrypted conversations.",
                fontSize = 13.sp,
                color = funkyColors.mute,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    errorMessage = null
                },
                placeholder = { Text("Enter Vault Password", color = funkyColors.mute) },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        SoftEyeIcon(
                            visible = passwordVisible,
                            size = 20.dp,
                            tint = funkyColors.mute
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = funkyColors.surface,
                    unfocusedContainerColor = funkyColors.surface,
                    focusedTextColor = funkyColors.ink,
                    unfocusedTextColor = funkyColors.ink,
                    focusedIndicatorColor = funkyColors.mango,
                    unfocusedIndicatorColor = funkyColors.line
                )
            )
            errorMessage?.let { err ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = err, fontSize = 12.sp, color = Color(0xFFEF4444), fontWeight = FontWeight.Medium)
            }
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = {
                    if (password.isBlank()) {
                        errorMessage = "Please enter your password"
                        return@Button
                    }
                    isLoading = true
                    scope.launch {
                        val res = com.example.crypto.VaultSecurityManager.unlockWithPassword(context, password)
                        isLoading = false
                        res.onFailure { ex ->
                            errorMessage = ex.message ?: "Incorrect password."
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(25.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = funkyColors.mango,
                    contentColor = funkyColors.onMango
                ),
                enabled = !isLoading
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = funkyColors.onMango)
                } else {
                    Text("Unlock", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }
        return
    }

    var activeFilter by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }

    val filteredChats = remember(privateChats, activeFilter, searchQuery) {
        privateChats.filter {
            when (activeFilter) {
                "Unread" -> it.unreadCount > 0
                "Online" -> it.isOnline
                else -> true
            }
        }.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.86f)
            .background(funkyColors.bg)
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
    ) {
        // Header matching ChatsTabContent
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Chats",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    com.example.ui.components.SoftTinyLockIcon(
                        size = 11.dp,
                        tint = if (funkyColors.isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
                    )
                    Text(
                        text = "End-to-end encrypted",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = funkyColors.mute
                    )
                }
            }

            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(funkyColors.surface)
                    .border(1.dp, funkyColors.line, CircleShape)
            ) {
                SoftCloseIcon(size = 16.dp, color = funkyColors.ink)
            }
        }

        // Search Bar matching ChatsTabContent
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            singleLine = true,
            placeholder = { Text("Search chats or users", color = funkyColors.mute, fontSize = 14.sp) },
            leadingIcon = {
                SoftSearchIcon(size = 18.dp, color = funkyColors.mute)
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        SoftCloseIcon(size = 14.dp, color = funkyColors.mute)
                    }
                }
            },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = funkyColors.surface,
                unfocusedContainerColor = funkyColors.surface,
                focusedIndicatorColor = funkyColors.mango,
                unfocusedIndicatorColor = funkyColors.line,
                cursorColor = funkyColors.mango,
                focusedTextColor = funkyColors.ink,
                unfocusedTextColor = funkyColors.ink
            ),
            shape = RoundedCornerShape(100.dp)
        )

        // Filter Chips matching ChatsTabContent
        Row(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val unreadTotal = privateChats.count { it.unreadCount > 0 }
            listOf("All", "Unread", "Online").forEach { filter ->
                val isSelected = activeFilter == filter
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(if (isSelected) funkyColors.mango else funkyColors.surface)
                        .border(
                            1.dp,
                            if (isSelected) funkyColors.mango else funkyColors.line,
                            RoundedCornerShape(100.dp)
                        )
                        .clickable { activeFilter = filter }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (filter == "Online") {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(LiveGreen, CircleShape)
                        )
                    }
                    Text(
                        text = filter,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) funkyColors.onMango else funkyColors.ink,
                        fontSize = 13.5.sp
                    )
                    if (filter == "Unread" && unreadTotal > 0) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isSelected) funkyColors.onMango.copy(alpha = 0.2f) else funkyColors.mango)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = unreadTotal.toString(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) funkyColors.onMango else funkyColors.onMango
                            )
                        }
                    }
                }
            }
        }

        if (filteredChats.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(funkyColors.soft),
                        contentAlignment = Alignment.Center
                    ) {
                        FunkyChatIcon(color = funkyColors.mango, isFilled = true, modifier = Modifier.size(26.dp))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (searchQuery.isNotBlank()) "No matching chats" else "No conversations yet",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (searchQuery.isNotBlank()) {
                            "No conversation matches '$searchQuery'"
                        } else {
                            "Tap any speaker or open People to start a private end-to-end encrypted chat."
                        },
                        fontSize = 13.sp,
                        color = funkyColors.mute,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp)
            ) {
                items(filteredChats, key = { it.id }) { chat ->
                    PrivateChatItemRow(chat, selectedThemeIndex) {
                        onChatClick(chat)
                    }
                }
            }
        }
    }
}

@Composable
fun PrivateChatItemRow(chat: PrivateChatItem, selectedThemeIndex: Int, onClick: () -> Unit) {
    val funkyColors = LocalFunkyColors.current
    val e2eeColor = if (funkyColors.isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
    val e2eeBg = if (funkyColors.isDark) funkyColors.ok.copy(alpha = 0.16f) else Color(0xFFDCFCE7)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(20.dp),
        color = funkyColors.surface,
        border = BorderStroke(1.dp, funkyColors.line)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.example.ui.components.PresenceAvatar(
                avatarUrl = chat.imageUrl,
                size = 52.dp,
                isOnline = chat.isOnline,
                countryCode = chat.flagCode,
                userId = chat.id,
                showFlagBadge = true,
                enableFrameAnimation = false
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.example.store.DecoratedUserName(
                        userId = chat.id,
                        name = chat.name,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        defaultColor = funkyColors.ink,
                        animate = false
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(e2eeBg)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            com.example.ui.components.SoftTinyLockIcon(size = 9.dp, tint = e2eeColor)
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "E2EE",
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = e2eeColor
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = chat.lastMessage,
                    color = funkyColors.mute,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(chat.time, fontSize = 11.5.sp, color = funkyColors.mute)
                Spacer(modifier = Modifier.height(6.dp))
                if (chat.unreadCount > 0) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(20.dp)
                            .background(funkyColors.mango, CircleShape)
                    ) {
                        Text(
                            text = chat.unreadCount.toString(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.onMango
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VoiceBottomBarItem(
    icon: @Composable () -> Unit,
    label: String,
    tint: Color,
    hasDot: Boolean = false,
    badgeText: String? = null,
    onClick: () -> Unit = {}
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .defaultMinSize(minWidth = 50.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Box {
            Box(
                modifier = Modifier.padding(top = 2.dp, end = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                icon()
            }
            if (hasDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-2).dp)
                        .size(8.dp)
                        .background(Color(0xFFEF4444), CircleShape)
                        .border(1.5.dp, Color.White, CircleShape)
                )
            }
            if (badgeText != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 12.dp, y = (-5).dp)
                        .background(ChillPurpleAccent, RoundedCornerShape(8.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 9.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            color = tint,
            fontWeight = if (tint != Color.Gray) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

// ----------------------------------------
// CUSTOM HAND-DRAWN ICONS SYSTEM
// ----------------------------------------

@Composable
fun CustomChatBubbleIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val corner = w * 0.25f
        
        drawRoundRect(
            color = tint,
            topLeft = Offset(0f, 0f),
            size = Size(w, h * 0.75f),
            cornerRadius = CornerRadius(corner, corner)
        )
        val path = Path().apply {
            moveTo(w * 0.25f, h * 0.7f)
            lineTo(w * 0.15f, h * 0.95f)
            lineTo(w * 0.4f, h * 0.75f)
            close()
        }
        drawPath(path, color = tint)
    }
}

@Composable
fun CustomPeopleGroupIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        
        drawCircle(color = tint, radius = w * 0.18f, center = Offset(w * 0.3f, h * 0.25f))
        val pathLeft = Path().apply {
            moveTo(0f, h * 0.9f)
            quadraticBezierTo(w * 0.05f, h * 0.55f, w * 0.3f, h * 0.55f)
            quadraticBezierTo(w * 0.55f, h * 0.55f, w * 0.6f, h * 0.9f)
            close()
        }
        drawPath(pathLeft, color = tint)

        drawCircle(color = Color.White, radius = w * 0.2f, center = Offset(w * 0.7f, h * 0.3f))
        drawCircle(color = tint, radius = w * 0.15f, center = Offset(w * 0.7f, h * 0.3f))
        
        val backPerson = Path().apply {
            moveTo(w * 0.4f, h * 0.95f)
            quadraticBezierTo(w * 0.45f, h * 0.65f, w * 0.7f, h * 0.65f)
            quadraticBezierTo(w * 0.95f, h * 0.65f, w * 1f, h * 0.95f)
            close()
        }
        drawPath(backPerson, color = Color.White, style = Stroke(width = w * 0.06f))
        drawPath(backPerson, color = tint)
    }
}

@Composable
fun CustomMicIcon(tint: Color, modifier: Modifier = Modifier, isMuted: Boolean = false) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.35f, h * 0.1f),
            size = Size(w * 0.3f, h * 0.5f),
            cornerRadius = CornerRadius(w * 0.15f)
        )
        
        val stroke = Stroke(width = w * 0.08f, cap = StrokeCap.Round)
        val path = Path().apply {
            moveTo(w * 0.2f, h * 0.45f)
            quadraticBezierTo(w * 0.2f, h * 0.75f, w * 0.5f, h * 0.75f)
            quadraticBezierTo(w * 0.8f, h * 0.75f, w * 0.8f, h * 0.45f)
        }
        drawPath(path, color = tint, style = stroke)
        drawLine(color = tint, start = Offset(w * 0.5f, h * 0.75f), end = Offset(w * 0.5f, h * 0.95f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
        
        if (isMuted) {
            drawLine(
                color = Color.White,
                start = Offset(w * 0.15f, h * 0.15f),
                end = Offset(w * 0.85f, h * 0.85f),
                strokeWidth = w * 0.1f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFE53935),
                start = Offset(w * 0.18f, h * 0.18f),
                end = Offset(w * 0.82f, h * 0.82f),
                strokeWidth = w * 0.05f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun CustomReactionSmileIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        
        drawCircle(color = tint, radius = w/2, center = Offset(w/2, h/2))
        drawCircle(color = Color.White, radius = w * 0.1f, center = Offset(w * 0.35f, h * 0.4f))
        drawCircle(color = Color.White, radius = w * 0.1f, center = Offset(w * 0.65f, h * 0.4f))
        
        val path = Path().apply {
            moveTo(w * 0.3f, h * 0.6f)
            quadraticBezierTo(w * 0.5f, h * 0.75f, w * 0.7f, h * 0.6f)
        }
        drawPath(path, color = Color.White, style = Stroke(width = w * 0.08f, cap = StrokeCap.Round))
    }
}

@Composable
fun CustomGridMoreIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val box = w * 0.35f
        val radius = CornerRadius(w * 0.1f)
        
        drawRoundRect(color = tint, topLeft = Offset(w*0.1f, w*0.1f), size = Size(box, box), cornerRadius = radius)
        drawRoundRect(color = tint, topLeft = Offset(w*0.55f, w*0.1f), size = Size(box, box), cornerRadius = radius)
        drawRoundRect(color = tint, topLeft = Offset(w*0.1f, w*0.55f), size = Size(box, box), cornerRadius = radius)
        drawRoundRect(color = tint, topLeft = Offset(w*0.55f, w*0.55f), size = Size(box, box), cornerRadius = radius)
    }
}

@Composable
fun CustomMoodSmileOutline(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawCircle(color = tint, radius = w/2 - w*0.05f, center = Offset(w/2, h/2), style = Stroke(width = w*0.08f))
        
        drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.35f, h * 0.4f))
        drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.65f, h * 0.4f))
        
        val path = Path().apply {
            moveTo(w * 0.3f, h * 0.6f)
            quadraticBezierTo(w * 0.5f, h * 0.75f, w * 0.7f, h * 0.6f)
        }
        drawPath(path, color = tint, style = Stroke(width = w * 0.08f, cap = StrokeCap.Round))
    }
}

@Composable
fun CustomGiftBoxIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val boxW = w * 0.7f
        val boxH = h * 0.5f
        val topX = (w - boxW) / 2
        val topY = h * 0.4f
        
        drawRoundRect(
            color = tint,
            topLeft = Offset(topX, topY),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(w * 0.1f)
        )
        drawRect(
            color = Color.White.copy(alpha=0.9f),
            topLeft = Offset(w / 2 - w * 0.08f, topY),
            size = Size(w * 0.16f, boxH)
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(topX - w*0.05f, topY),
            size = Size(boxW + w*0.1f, h * 0.2f),
            cornerRadius = CornerRadius(w * 0.05f)
        )
        val bowPath = Path().apply {
            moveTo(w * 0.5f, topY)
            cubicTo(w * 0.15f, topY - h * 0.4f, w * 0.35f, topY - h * 0.4f, w * 0.5f, topY)
            cubicTo(w * 0.85f, topY - h * 0.4f, w * 0.65f, topY - h * 0.4f, w * 0.5f, topY)
        }
        drawPath(bowPath, color = tint, style = Stroke(width = w * 0.08f, cap = StrokeCap.Round))
    }
}

@Composable
fun CustomRaisedHandIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val r = w * 0.07f // soft, thick rounded radius for fingers

        // Palm base (very rounded)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.26f, h * 0.42f),
            size = Size(w * 0.48f, h * 0.34f),
            cornerRadius = CornerRadius(w * 0.18f)
        )

        // Wrist (soft bottom base)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.36f, h * 0.72f),
            size = Size(w * 0.28f, h * 0.14f),
            cornerRadius = CornerRadius(w * 0.06f)
        )

        // 4 Rounded fingers smoothly rising up with rounded caps
        // Index
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.28f, h * 0.18f),
            size = Size(w * 0.10f, h * 0.34f),
            cornerRadius = CornerRadius(r)
        )
        // Middle (longest)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.40f, h * 0.12f),
            size = Size(w * 0.10f, h * 0.40f),
            cornerRadius = CornerRadius(r)
        )
        // Ring
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.52f, h * 0.16f),
            size = Size(w * 0.10f, h * 0.36f),
            cornerRadius = CornerRadius(r)
        )
        // Pinky (shortest)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.64f, h * 0.26f),
            size = Size(w * 0.10f, h * 0.26f),
            cornerRadius = CornerRadius(r)
        )

        // Smooth thumb curved outwards
        val thumbPath = Path().apply {
            moveTo(w * 0.28f, h * 0.50f)
            quadraticTo(w * 0.10f, h * 0.52f, w * 0.12f, h * 0.64f)
            quadraticTo(w * 0.14f, h * 0.72f, w * 0.32f, h * 0.68f)
            close()
        }
        drawPath(thumbPath, color = tint)
    }
}

@Composable
fun CustomBriefcaseOutlineIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = w * 0.08f
        
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.35f, h * 0.15f),
            size = Size(w * 0.3f, h * 0.2f),
            cornerRadius = CornerRadius(w * 0.05f),
            style = Stroke(width = strokeW)
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.1f, h * 0.35f),
            size = Size(w * 0.8f, h * 0.55f),
            cornerRadius = CornerRadius(w * 0.15f),
            style = Stroke(width = strokeW)
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.3f, h * 0.6f),
            end = Offset(w * 0.7f, h * 0.6f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun CustomShareArrowIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        
        val arrowPath = Path().apply {
            moveTo(w * 0.2f, h * 0.7f)
            quadraticBezierTo(w * 0.2f, h * 0.3f, w * 0.75f, h * 0.35f)
        }
        drawPath(arrowPath, color = tint, style = Stroke(width = w * 0.1f, cap = StrokeCap.Round))
        
        val arrowhead = Path().apply {
            moveTo(w * 0.55f, h * 0.15f)
            lineTo(w * 0.85f, h * 0.35f)
            lineTo(w * 0.55f, h * 0.55f)
        }
        drawPath(arrowhead, color = tint, style = Stroke(width = w * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun CustomFlagIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = w * 0.08f
        
        // Flagpole
        drawLine(
            color = tint,
            start = Offset(w * 0.25f, h * 0.15f),
            end = Offset(w * 0.25f, h * 0.85f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
        // Flag Banner
        val bannerPath = Path().apply {
            moveTo(w * 0.25f, h * 0.2f)
            quadraticBezierTo(w * 0.55f, h * 0.1f, w * 0.85f, h * 0.25f)
            lineTo(w * 0.85f, h * 0.5f)
            quadraticBezierTo(w * 0.55f, h * 0.61f, w * 0.25f, h * 0.45f)
            close()
        }
        drawPath(bannerPath, color = tint)
    }
}

@Composable
fun CustomLeaveIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = w * 0.08f
        
        // Door bracket shape on the left
        val doorPath = Path().apply {
            moveTo(w * 0.55f, h * 0.15f)
            lineTo(w * 0.2f, h * 0.15f)
            lineTo(w * 0.2f, h * 0.85f)
            lineTo(w * 0.55f, h * 0.85f)
        }
        drawPath(doorPath, color = tint, style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
        
        // Arrow pointing right/outwards
        drawLine(
            color = tint,
            start = Offset(w * 0.35f, h * 0.5f),
            end = Offset(w * 0.8f, h * 0.5f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
        // Arrowhead
        val headPath = Path().apply {
            moveTo(w * 0.65f, h * 0.35f)
            lineTo(w * 0.8f, h * 0.5f)
            lineTo(w * 0.65f, h * 0.65f)
        }
        drawPath(headPath, color = tint, style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun CustomPencilIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = w * 0.08f
        
        // Diagonal pencil body
        val bodyPath = Path().apply {
            moveTo(w * 0.2f, h * 0.8f)
            lineTo(w * 0.35f, h * 0.8f)
            lineTo(w * 0.85f, h * 0.3f)
            lineTo(w * 0.7f, h * 0.15f)
            lineTo(w * 0.2f, h * 0.65f)
            close()
        }
        drawPath(bodyPath, color = tint, style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
        
        // Lead tip triangle
        val tipPath = Path().apply {
            moveTo(w * 0.2f, h * 0.65f)
            lineTo(w * 0.2f, h * 0.8f)
            lineTo(w * 0.35f, h * 0.8f)
            close()
        }
        drawPath(tipPath, color = tint)
    }
}

@Composable
fun CustomLanguageGlobeIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = w * 0.08f
        
        // Outer circle
        drawCircle(color = tint, radius = w/2 - strokeW, center = Offset(w/2, h/2), style = Stroke(width = strokeW))
        // Equator horizontal line
        drawLine(color = tint, start = Offset(strokeW, h/2), end = Offset(w - strokeW, h/2), strokeWidth = strokeW, cap = StrokeCap.Round)
        // Vertical prime meridian
        drawLine(color = tint, start = Offset(w/2, strokeW), end = Offset(w/2, h - strokeW), strokeWidth = strokeW, cap = StrokeCap.Round)
    }
}

@Composable
fun CustomPendingHourglassIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = w * 0.08f
        val capCorner = w * 0.06f

        // Top soft cap
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.22f, h * 0.15f),
            size = Size(w * 0.56f, h * 0.08f),
            cornerRadius = CornerRadius(capCorner)
        )

        // Bottom soft cap
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.22f, h * 0.77f),
            size = Size(w * 0.56f, h * 0.08f),
            cornerRadius = CornerRadius(capCorner)
        )

        // Curved soft glass body
        val glassPath = Path().apply {
            moveTo(w * 0.28f, h * 0.23f)
            // Left curve in to neck, then out to bottom
            cubicTo(w * 0.28f, h * 0.38f, w * 0.44f, h * 0.46f, w * 0.44f, h * 0.5f)
            cubicTo(w * 0.44f, h * 0.54f, w * 0.28f, h * 0.62f, w * 0.28f, h * 0.77f)
            // Bottom line
            lineTo(w * 0.72f, h * 0.77f)
            // Right curve back to top
            cubicTo(w * 0.72f, h * 0.62f, w * 0.56f, h * 0.54f, w * 0.56f, h * 0.5f)
            cubicTo(w * 0.56f, h * 0.46f, w * 0.72f, h * 0.38f, w * 0.72f, h * 0.23f)
            close()
        }
        drawPath(
            path = glassPath,
            color = tint,
            style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Falling sand stream in center
        drawLine(
            color = tint,
            start = Offset(w * 0.5f, h * 0.42f),
            end = Offset(w * 0.5f, h * 0.58f),
            strokeWidth = w * 0.04f,
            cap = StrokeCap.Round
        )

        // Sand accumulation at bottom (soft triangle/half-circle shape)
        val bottomSand = Path().apply {
            moveTo(w * 0.38f, h * 0.74f)
            quadraticTo(w * 0.5f, h * 0.58f, w * 0.62f, h * 0.74f)
            close()
        }
        drawPath(bottomSand, color = tint)

        // Sand accumulation at top (soft inverted triangle/half-circle shape)
        val topSand = Path().apply {
            moveTo(w * 0.34f, h * 0.26f)
            quadraticTo(w * 0.5f, h * 0.40f, w * 0.66f, h * 0.26f)
            close()
        }
        drawPath(topSand, color = tint)
    }
}

@Composable
fun CustomPaletteIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = w * 0.08f
        
        // Artist Palette kidney shape
        drawCircle(color = tint, radius = w/2 - strokeW, center = Offset(w/2, h/2), style = Stroke(width = strokeW))
        // Thumb hole
        drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.7f, h * 0.5f))
        // Colored spots
        drawCircle(color = tint, radius = w * 0.06f, center = Offset(w * 0.45f, h * 0.28f))
        drawCircle(color = tint, radius = w * 0.06f, center = Offset(w * 0.28f, h * 0.45f))
        drawCircle(color = tint, radius = w * 0.06f, center = Offset(w * 0.45f, h * 0.68f))
    }
}

@Composable
fun CustomTagsIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = w * 0.08f
        
        // Diagonal Price Tag shape
        val tagPath = Path().apply {
            moveTo(w * 0.15f, h * 0.45f)
            lineTo(w * 0.45f, h * 0.15f)
            lineTo(w * 0.85f, h * 0.15f)
            lineTo(w * 0.85f, h * 0.55f)
            lineTo(w * 0.55f, h * 0.85f)
            lineTo(w * 0.15f, h * 0.45f)
            close()
        }
        drawPath(tagPath, color = tint, style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Thread eyelet hole
        drawCircle(color = tint, radius = w * 0.06f, center = Offset(w * 0.65f, h * 0.35f))
    }
}

fun String.toFluentAnnotatedString(fluentEmojis: List<Pair<String, String>>): androidx.compose.ui.text.AnnotatedString {
    return androidx.compose.ui.text.buildAnnotatedString {
        var currentIndex = 0
        while (currentIndex < this@toFluentAnnotatedString.length) {
            var matched = false
            for ((_, unicode) in fluentEmojis) {
                if (this@toFluentAnnotatedString.startsWith(unicode, currentIndex)) {
                    appendInlineContent(unicode, unicode)
                    currentIndex += unicode.length
                    matched = true
                    break
                }
            }
            if (!matched) {
                val char = this@toFluentAnnotatedString[currentIndex]
                if (char.isHighSurrogate() && currentIndex + 1 < this@toFluentAnnotatedString.length) {
                    append(this@toFluentAnnotatedString.substring(currentIndex, currentIndex + 2))
                    currentIndex += 2
                } else {
                    append(char)
                    currentIndex++
                }
            }
        }
    }
}


@Composable
fun CuteStarIcon(modifier: Modifier = Modifier, tint: Color = Color(0xFFFBBF24)) {
    Canvas(modifier = modifier) {
        val path = Path().apply {
            val cx = size.width / 2
            val cy = size.height / 2
            val spikes = 5
            val outerRadius = size.width / 2
            val innerRadius = size.width * 0.22f
            var rot = Math.PI.toFloat() / 2f * 3f
            val step = Math.PI.toFloat() / spikes.toFloat()
            moveTo(cx, cy - outerRadius)
            for (i in 0 until spikes) {
                var x = cx + Math.cos(rot.toDouble()).toFloat() * outerRadius
                var y = cy + Math.sin(rot.toDouble()).toFloat() * outerRadius
                lineTo(x, y)
                rot += step
                x = cx + Math.cos(rot.toDouble()).toFloat() * innerRadius
                y = cy + Math.sin(rot.toDouble()).toFloat() * innerRadius
                lineTo(x, y)
                rot += step
            }
            close()
        }
        drawPath(path, color = tint)
    }
}

@Composable
fun CuteFireIcon(modifier: Modifier = Modifier, tint: Color = Color(0xFFEF4444)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val outerFlame = Path().apply {
            moveTo(w * 0.5f, h * 0.05f)
            quadraticTo(w * 0.15f, h * 0.45f, w * 0.2f, h * 0.72f)
            quadraticTo(w * 0.25f, h * 0.95f, w * 0.5f, h * 0.95f)
            quadraticTo(w * 0.75f, h * 0.95f, w * 0.8f, h * 0.72f)
            quadraticTo(w * 0.85f, h * 0.45f, w * 0.5f, h * 0.05f)
        }
        drawPath(outerFlame, color = tint)
        
        val innerFlame = Path().apply {
            moveTo(w * 0.5f, h * 0.4f)
            quadraticTo(w * 0.32f, h * 0.62f, w * 0.36f, h * 0.82f)
            quadraticTo(w * 0.5f, h * 0.92f, w * 0.5f, h * 0.92f)
            quadraticTo(w * 0.64f, h * 0.82f, w * 0.5f, h * 0.4f)
        }
        drawPath(innerFlame, color = Color(0xFFFBBF24))
    }
}

@Composable
fun CuteFestivalIcon(modifier: Modifier = Modifier, tint: Color = Color(0xFFEC4899)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cone = Path().apply {
            moveTo(w * 0.15f, h * 0.85f)
            lineTo(w * 0.72f, h * 0.28f)
            lineTo(w * 0.28f, h * 0.15f)
            close()
        }
        drawPath(cone, color = tint)
        drawCircle(Color(0xFF3B82F6), radius = 2.5.dp.toPx(), center = Offset(w * 0.82f, h * 0.22f))
        drawCircle(Color(0xFF10B981), radius = 2.dp.toPx(), center = Offset(w * 0.62f, h * 0.12f))
        drawCircle(Color(0xFFFBBF24), radius = 3.dp.toPx(), center = Offset(w * 0.86f, h * 0.48f))
    }
}

@Composable
fun CuteJewelIcon(modifier: Modifier = Modifier, tint: Color = Color(0xFF8B5CF6)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.86f)
            lineTo(w * 0.16f, h * 0.44f)
            lineTo(w * 0.34f, h * 0.16f)
            lineTo(w * 0.66f, h * 0.16f)
            lineTo(w * 0.84f, h * 0.44f)
            close()
        }
        drawPath(path, color = tint)
    }
}

@Composable
fun CutePlusIcon(modifier: Modifier = Modifier, tint: Color = Color(0xFFEC4899)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val thickness = w * 0.2f
        drawRoundRect(
            color = tint,
            topLeft = Offset((w - thickness) / 2f, h * 0.12f),
            size = Size(thickness, h * 0.76f),
            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.12f, (h - thickness) / 2f),
            size = Size(w * 0.76f, thickness),
            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
        )
    }
}

@Composable
fun CuteBackArrowIcon(modifier: Modifier = Modifier, tint: Color = Color.Black) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.62f, h * 0.22f)
            lineTo(w * 0.34f, h * 0.5f)
            lineTo(w * 0.62f, h * 0.78f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun CuteWaveformIcon(modifier: Modifier = Modifier, tint: Color = Color(0xFFFBBF24)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val spacing = w * 0.11f
        val barWidth = w * 0.11f
        val heights = listOf(0.45f, 0.85f, 0.55f, 0.75f, 0.35f)
        heights.forEachIndexed { i, factor ->
            val rx = i * (barWidth + spacing) + spacing * 1.5f
            val bh = h * factor
            val ry = (h - bh) / 2f
            drawRoundRect(
                color = tint,
                topLeft = Offset(rx, ry),
                size = Size(barWidth, bh),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun CuteSendIcon(modifier: Modifier = Modifier, tint: Color = Color.White) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.25f)
            lineTo(w * 0.86f, h * 0.5f)
            lineTo(w * 0.22f, h * 0.75f)
            lineTo(w * 0.38f, h * 0.5f)
            close()
        }
        drawPath(path, color = tint)
    }
}

@Composable
fun CuteSmileIcon(modifier: Modifier = Modifier, tint: Color = Color.Gray) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawCircle(
            color = tint,
            radius = (w / 2f) - 1.5.dp.toPx(),
            style = Stroke(width = 2.dp.toPx())
        )
        drawCircle(color = tint, radius = 1.5.dp.toPx(), center = Offset(w * 0.35f, h * 0.42f))
        drawCircle(color = tint, radius = 1.5.dp.toPx(), center = Offset(w * 0.65f, h * 0.42f))
        drawArc(
            color = tint,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.3f, h * 0.42f),
            size = Size(w * 0.4f, h * 0.32f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
fun CuteMegaphoneIcon(modifier: Modifier = Modifier, tint: Color = Color.Gray) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val body = Path().apply {
            moveTo(w * 0.28f, h * 0.42f)
            lineTo(w * 0.68f, h * 0.26f)
            lineTo(w * 0.74f, h * 0.74f)
            lineTo(w * 0.28f, h * 0.58f)
            close()
        }
        drawPath(body, color = tint)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.3f, h * 0.54f),
            size = Size(w * 0.12f, h * 0.26f),
            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
        )
    }
}

@Composable
fun CuteShieldCheckIcon(modifier: Modifier = Modifier, tint: Color = Color.Gray) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val shield = Path().apply {
            moveTo(w * 0.5f, h * 0.15f)
            lineTo(w * 0.85f, h * 0.25f)
            quadraticTo(w * 0.85f, h * 0.55f, w * 0.5f, h * 0.85f)
            quadraticTo(w * 0.15f, h * 0.55f, w * 0.15f, h * 0.25f)
            close()
        }
        drawPath(shield, color = tint.copy(alpha = 0.15f))
        drawPath(shield, color = tint, style = Stroke(width = 1.5.dp.toPx()))
        
        val check = Path().apply {
            moveTo(w * 0.38f, h * 0.48f)
            lineTo(w * 0.47f, h * 0.58f)
            lineTo(w * 0.64f, h * 0.38f)
        }
        drawPath(check, color = tint, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun CutePresentIcon(modifier: Modifier = Modifier, tint: Color = Color.White) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.2f, h * 0.35f),
            size = Size(w * 0.6f, h * 0.48f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        )
        drawRect(
            color = Color(0xFFFBBF24),
            topLeft = Offset(w * 0.45f, h * 0.35f),
            size = Size(w * 0.1f, h * 0.48f)
        )
        drawRect(
            color = Color(0xFFFBBF24),
            topLeft = Offset(w * 0.2f, h * 0.54f),
            size = Size(w * 0.6f, h * 0.08f)
        )
        drawArc(
            color = Color(0xFFFBBF24),
            startAngle = 135f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(w * 0.28f, h * 0.18f),
            size = Size(w * 0.22f, h * 0.22f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
        drawArc(
            color = Color(0xFFFBBF24),
            startAngle = -45f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(w * 0.5f, h * 0.18f),
            size = Size(w * 0.22f, h * 0.22f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
fun CuteCoinIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0xFFFFF0B3), Color(0xFFF59E0B))),
            radius = w / 2f
        )
        drawCircle(
            color = Color(0xFFD97706),
            radius = w / 2f,
            style = Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.5f),
            radius = w / 3.2f,
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

@Composable
fun CuteMicSmallIcon(modifier: Modifier = Modifier, tint: Color = Color(0xFFF59E0B)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.36f, h * 0.2f),
            size = Size(w * 0.28f, h * 0.44f),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        )
        drawArc(
            color = tint,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.22f, h * 0.34f),
            size = Size(w * 0.56f, h * 0.42f),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.5f, h * 0.76f),
            end = Offset(w * 0.5f, h * 0.94f),
            strokeWidth = 1.8.dp.toPx()
        )
    }
}

@Composable
fun GiftIconRepresentation(name: String, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        when (name) {
            "Rose" -> {
                val leafPath = Path().apply {
                    moveTo(w * 0.35f, h * 0.7f)
                    quadraticTo(w * 0.15f, h * 0.65f, w * 0.3f, h * 0.55f)
                    quadraticTo(w * 0.4f, h * 0.62f, w * 0.35f, h * 0.7f)
                }
                drawPath(leafPath, color = Color(0xFF10B981))
                val stemPath = Path().apply {
                    moveTo(w * 0.5f, h * 0.44f)
                    quadraticTo(w * 0.45f, h * 0.65f, w * 0.35f, h * 0.85f)
                }
                drawPath(
                    stemPath,
                    color = Color(0xFF059669),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
                drawCircle(Color(0xFFE11D48), radius = w * 0.22f, center = Offset(w * 0.5f, h * 0.35f))
                drawCircle(Color(0xFFF43F5E), radius = w * 0.16f, center = Offset(w * 0.44f, h * 0.3f))
                drawCircle(Color(0xFFFB7185), radius = w * 0.11f, center = Offset(w * 0.54f, h * 0.34f))
                drawCircle(Color(0xFFFFF1F2), radius = w * 0.05f, center = Offset(w * 0.48f, h * 0.28f))
            }
            "Heart" -> {
                val heartPath = Path().apply {
                    moveTo(w * 0.5f, h * 0.82f)
                    cubicTo(w * 0.1f, h * 0.48f, w * 0.12f, h * 0.15f, w * 0.5f, h * 0.34f)
                    cubicTo(w * 0.88f, h * 0.15f, w * 0.9f, h * 0.48f, w * 0.5f, h * 0.82f)
                }
                drawPath(
                    path = heartPath,
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFF5A79), Color(0xFFE11D48)),
                        center = Offset(w * 0.4f, h * 0.4f),
                        radius = w * 0.6f
                    )
                )
                drawArc(
                    color = Color.White.copy(alpha = 0.5f),
                    startAngle = 185f,
                    sweepAngle = 70f,
                    useCenter = false,
                    topLeft = Offset(w * 0.22f, h * 0.28f),
                    size = Size(w * 0.4f, h * 0.35f),
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            "Cake" -> {
                drawRoundRect(
                    color = Color(0xFFFDA4AF),
                    topLeft = Offset(w * 0.15f, h * 0.52f),
                    size = Size(w * 0.7f, h * 0.28f),
                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.12f, h * 0.48f),
                    size = Size(w * 0.76f, h * 0.08f),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawRoundRect(
                    color = Color(0xFFFEE2E2),
                    topLeft = Offset(w * 0.25f, h * 0.3f),
                    size = Size(w * 0.5f, h * 0.22f),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.23f, h * 0.26f),
                    size = Size(w * 0.54f, h * 0.07f),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                drawCircle(Color(0xFFEF4444), radius = w * 0.07f, center = Offset(w * 0.5f, h * 0.18f))
                drawCircle(Color(0xFFF43F5E), radius = w * 0.04f, center = Offset(w * 0.25f, h * 0.48f))
                drawCircle(Color(0xFFF43F5E), radius = w * 0.04f, center = Offset(w * 0.75f, h * 0.48f))
            }
            "Coffee" -> {
                drawOval(
                    color = Color(0xFFD1D5DB),
                    topLeft = Offset(w * 0.15f, h * 0.7f),
                    size = Size(w * 0.7f, h * 0.13f)
                )
                val cupPath = Path().apply {
                    moveTo(w * 0.23f, h * 0.38f)
                    lineTo(w * 0.77f, h * 0.38f)
                    quadraticTo(w * 0.72f, h * 0.72f, w * 0.5f, h * 0.72f)
                    quadraticTo(w * 0.28f, h * 0.72f, w * 0.23f, h * 0.38f)
                }
                drawPath(cupPath, color = Color.White)
                drawPath(cupPath, color = Color(0xFFE5E7EB), style = Stroke(width = 1.dp.toPx()))
                drawArc(
                    color = Color(0xFFE5E7EB),
                    startAngle = -80f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = Offset(w * 0.72f, h * 0.43f),
                    size = Size(w * 0.15f, h * 0.22f),
                    style = Stroke(width = 3.dp.toPx())
                )
                drawOval(
                    color = Color(0xFF78350F),
                    topLeft = Offset(w * 0.25f, h * 0.36f),
                    size = Size(w * 0.5f, h * 0.08f)
                )
                val steamPath = Path().apply {
                    moveTo(w * 0.45f, h * 0.28f)
                    quadraticTo(w * 0.4f, h * 0.22f, w * 0.45f, h * 0.14f)
                    moveTo(w * 0.55f, h * 0.3f)
                    quadraticTo(w * 0.6f, h * 0.24f, w * 0.55f, h * 0.16f)
                }
                drawPath(
                    steamPath,
                    color = Color(0xFF9CA3AF),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            "Mic" -> {
                drawRoundRect(
                    color = Color(0xFF374151),
                    topLeft = Offset(w * 0.44f, h * 0.5f),
                    size = Size(w * 0.12f, h * 0.35f),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                drawRect(
                    color = Color(0xFF8B5CF6),
                    topLeft = Offset(w * 0.42f, h * 0.46f),
                    size = Size(w * 0.16f, h * 0.05f)
                )
                val conePath = Path().apply {
                    moveTo(w * 0.4f, h * 0.45f)
                    lineTo(w * 0.6f, h * 0.45f)
                    lineTo(w * 0.56f, h * 0.36f)
                    lineTo(w * 0.44f, h * 0.36f)
                    close()
                }
                drawPath(conePath, color = Color(0xFF4B5563))
                drawCircle(Color(0xFF9CA3AF), radius = w * 0.18f, center = Offset(w * 0.5f, h * 0.26f))
                clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(w * 0.5f, h * 0.26f), w * 0.18f)) }) {
                    for (i in -4..4) {
                        val offset = i * w * 0.08f
                        drawLine(
                            Color(0xFF4B5563),
                            start = Offset(w * 0.2f + offset, h * 0.1f),
                            end = Offset(w * 0.8f + offset, h * 0.42f),
                            strokeWidth = 1.dp.toPx()
                        )
                        drawLine(
                            Color(0xFF4B5563),
                            start = Offset(w * 0.8f - offset, h * 0.1f),
                            end = Offset(w * 0.2f - offset, h * 0.42f),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }
            }
            "Crown" -> {
                val cPath = Path().apply {
                    moveTo(w * 0.18f, h * 0.72f)
                    lineTo(w * 0.14f, h * 0.32f)
                    lineTo(w * 0.36f, h * 0.53f)
                    lineTo(w * 0.5f, h * 0.22f)
                    lineTo(w * 0.64f, h * 0.53f)
                    lineTo(w * 0.86f, h * 0.32f)
                    lineTo(w * 0.82f, h * 0.72f)
                    close()
                }
                drawPath(
                    path = cPath,
                    brush = Brush.verticalGradient(listOf(Color(0xFFFBBF24), Color(0xFFD97706)))
                )
                drawRoundRect(
                    color = Color(0xFFB45309),
                    topLeft = Offset(w * 0.16f, h * 0.7f),
                    size = Size(w * 0.68f, h * 0.08f),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
                drawCircle(Color(0xFF2563EB), radius = w * 0.045f, center = Offset(w * 0.14f, h * 0.32f))
                drawCircle(Color(0xFF2563EB), radius = w * 0.045f, center = Offset(w * 0.5f, h * 0.22f))
                drawCircle(Color(0xFF2563EB), radius = w * 0.045f, center = Offset(w * 0.86f, h * 0.32f))
                val gemPath = Path().apply {
                    moveTo(w * 0.5f, h * 0.65f)
                    lineTo(w * 0.44f, h * 0.72f)
                    lineTo(w * 0.5f, h * 0.79f)
                    lineTo(w * 0.56f, h * 0.72f)
                    close()
                }
                drawPath(gemPath, color = Color(0xFF60A5FA))
            }
            "Rocket" -> {
                val rAngle = -30f
                rotate(rAngle, pivot = Offset(w * 0.5f, h * 0.5f)) {
                    val fPath = Path().apply {
                        moveTo(w * 0.42f, h * 0.72f)
                        lineTo(w * 0.5f, h * 0.95f)
                        lineTo(w * 0.58f, h * 0.72f)
                        close()
                    }
                    drawPath(
                        path = fPath,
                        brush = Brush.verticalGradient(listOf(Color(0xFFF97316), Color(0xFFFBBF24)))
                    )
                    val lWing = Path().apply {
                        moveTo(w * 0.32f, h * 0.58f)
                        lineTo(w * 0.22f, h * 0.72f)
                        lineTo(w * 0.42f, h * 0.72f)
                        close()
                    }
                    drawPath(lWing, color = Color(0xFFEF4444))
                    val rWing = Path().apply {
                        moveTo(w * 0.68f, h * 0.58f)
                        lineTo(w * 0.78f, h * 0.72f)
                        lineTo(w * 0.58f, h * 0.72f)
                        close()
                    }
                    drawPath(rWing, color = Color(0xFFEF4444))
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(w * 0.35f, h * 0.3f),
                        size = Size(w * 0.3f, h * 0.42f),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    )
                    drawRoundRect(
                        color = Color(0xFF9CA3AF),
                        topLeft = Offset(w * 0.35f, h * 0.3f),
                        size = Size(w * 0.3f, h * 0.42f),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                        style = Stroke(width = 1.dp.toPx())
                    )
                    val nosePath = Path().apply {
                        moveTo(w * 0.35f, h * 0.31f)
                        quadraticTo(w * 0.5f, h * 0.1f, w * 0.65f, h * 0.31f)
                        close()
                    }
                    drawPath(nosePath, color = Color(0xFFEF4444))
                    drawCircle(Color(0xFF3B82F6), radius = w * 0.08f, center = Offset(w * 0.5f, h * 0.48f))
                    drawCircle(
                        color = Color(0xFF9CA3AF),
                        radius = w * 0.08f,
                        center = Offset(w * 0.5f, h * 0.48f),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }
            "Diamond" -> {
                val dPath = Path().apply {
                    moveTo(w * 0.5f, h * 0.86f)
                    lineTo(w * 0.14f, h * 0.45f)
                    lineTo(w * 0.32f, h * 0.18f)
                    lineTo(w * 0.68f, h * 0.18f)
                    lineTo(w * 0.86f, h * 0.45f)
                    close()
                }
                drawPath(
                    path = dPath,
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFC084FC), Color(0xFF7C3AED)),
                        center = Offset(w * 0.5f, h * 0.3f),
                        radius = w * 0.6f
                    )
                )
                drawLine(Color(0xFFF3E8FF), start = Offset(w * 0.32f, h * 0.18f), end = Offset(w * 0.68f, h * 0.18f), strokeWidth = 1.dp.toPx())
                drawLine(Color(0xFFF3E8FF), start = Offset(w * 0.14f, h * 0.45f), end = Offset(w * 0.86f, h * 0.45f), strokeWidth = 1.dp.toPx())
                drawLine(Color(0xFFF3E8FF).copy(alpha = 0.5f), start = Offset(w * 0.32f, h * 0.18f), end = Offset(w * 0.35f, h * 0.45f), strokeWidth = 1.dp.toPx())
                drawLine(Color(0xFFF3E8FF).copy(alpha = 0.5f), start = Offset(w * 0.68f, h * 0.18f), end = Offset(w * 0.65f, h * 0.45f), strokeWidth = 1.dp.toPx())
                drawLine(Color(0xFFF3E8FF).copy(alpha = 0.6f), start = Offset(w * 0.35f, h * 0.45f), end = Offset(w * 0.5f, h * 0.86f), strokeWidth = 1.2.dp.toPx())
                drawLine(Color(0xFFF3E8FF).copy(alpha = 0.6f), start = Offset(w * 0.65f, h * 0.45f), end = Offset(w * 0.5f, h * 0.86f), strokeWidth = 1.2.dp.toPx())
                drawLine(Color(0xFFF3E8FF).copy(alpha = 0.6f), start = Offset(w * 0.5f, h * 0.18f), end = Offset(w * 0.5f, h * 0.45f), strokeWidth = 1.2.dp.toPx())
            }
            "Trophy" -> {
                drawRoundRect(
                    color = Color(0xFF374151),
                    topLeft = Offset(w * 0.32f, h * 0.72f),
                    size = Size(w * 0.36f, h * 0.13f),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                drawRect(
                    color = Color(0xFFD97706),
                    topLeft = Offset(w * 0.44f, h * 0.62f),
                    size = Size(w * 0.12f, h * 0.11f)
                )
                val bowlPath = Path().apply {
                    moveTo(w * 0.25f, h * 0.22f)
                    lineTo(w * 0.75f, h * 0.22f)
                    cubicTo(w * 0.72f, h * 0.48f, w * 0.65f, h * 0.63f, w * 0.5f, h * 0.63f)
                    cubicTo(w * 0.35f, h * 0.63f, w * 0.28f, h * 0.48f, w * 0.25f, h * 0.22f)
                }
                drawPath(
                    path = bowlPath,
                    brush = Brush.verticalGradient(listOf(Color(0xFFFBBF24), Color(0xFFD97706)))
                )
                drawArc(
                    color = Color(0xFFF59E0B),
                    startAngle = 100f,
                    sweepAngle = 170f,
                    useCenter = false,
                    topLeft = Offset(w * 0.16f, h * 0.26f),
                    size = Size(w * 0.15f, h * 0.24f),
                    style = Stroke(width = 3.dp.toPx())
                )
                drawArc(
                    color = Color(0xFFF59E0B),
                    startAngle = -90f,
                    sweepAngle = 170f,
                    useCenter = false,
                    topLeft = Offset(w * 0.69f, h * 0.26f),
                    size = Size(w * 0.15f, h * 0.24f),
                    style = Stroke(width = 3.dp.toPx())
                )
                val starPath = Path().apply {
                    val cx = w * 0.5f
                    val cy = h * 0.38f
                    val spikes = 5
                    val outerRadius = w * 0.08f
                    val innerRadius = w * 0.035f
                    var rot = Math.PI.toFloat() / 2f * 3f
                    val step = Math.PI.toFloat() / spikes.toFloat()
                    moveTo(cx, cy - outerRadius)
                    for (i in 0 until spikes) {
                        var x = cx + Math.cos(rot.toDouble()).toFloat() * outerRadius
                        var y = cy + Math.sin(rot.toDouble()).toFloat() * outerRadius
                        lineTo(x, y)
                        rot += step
                        x = cx + Math.cos(rot.toDouble()).toFloat() * innerRadius
                        y = cy + Math.sin(rot.toDouble()).toFloat() * innerRadius
                        lineTo(x, y)
                        rot += step
                    }
                    close()
                }
                drawPath(starPath, color = Color.White)
            }
        }
    }
}

@Composable
fun ReportRoomBottomSheetContent(
    selectedThemeIndex: Int,
    selectedReasonIndex: Int,
    onReasonIndexChange: (Int) -> Unit,
    recentMessageCount: Int,
    activeParticipantsCount: Int,
    screenshotUrl: String?,
    isUploadingScreenshot: Boolean,
    onAttachScreenshot: () -> Unit,
    onRemoveScreenshot: () -> Unit,
    clipUrl: String?,
    isUploadingClip: Boolean,
    onAttachClip: () -> Unit,
    onRemoveClip: () -> Unit,
    additionalDetails: String,
    onDetailsChange: (String) -> Unit,
    showBlockUserToo: Boolean = false,
    blockUserToo: Boolean = false,
    onBlockUserTooChange: (Boolean) -> Unit = {},
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit
) {
    val currentTheme = roomThemes.getOrElse(selectedThemeIndex) { roomThemes[0] }
    val isDark = currentTheme.isDark
    val sheetBg = if (isDark) Color(0xFF0F172A) else Color.White
    val cardBg = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)
    val cardBorder = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE2E8F0)
    val titleColor = if (isDark) Color.White else Color(0xFF0F172A)
    val subtitleColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
    val closeBtnBg = if (isDark) Color.White.copy(alpha = 0.1f) else Color(0xFFF1F5F9)
    val closeBtnTint = if (isDark) Color.White else Color(0xFF475569)

    data class ReportReasonItem(
        val title: String,
        val desc: String,
        val icon: @Composable () -> Unit
    )

    val reasons = listOf(
        ReportReasonItem("Harassment / Abuse", "Bullying, personal attacks, rude or hostile conduct") {
            Soft3DHarassmentIcon(modifier = Modifier.size(36.dp))
        },
        ReportReasonItem("Spam / Promotion", "Commercial ads, unwanted links or repeated spam") {
            Soft3DSpamIcon(modifier = Modifier.size(36.dp))
        },
        ReportReasonItem("Hate Speech", "Discrimination, intolerance or malicious abuse") {
            Soft3DHateIcon(modifier = Modifier.size(36.dp))
        },
        ReportReasonItem("Sexual / Inappropriate", "Unwanted explicit themes or suggestive behavior") {
            Soft3DSexualContentIcon(modifier = Modifier.size(36.dp))
        },
        ReportReasonItem("Dangerous Activity", "Threats of violence, illegal acts or severe harm") {
            Soft3DDangerousIcon(modifier = Modifier.size(36.dp))
        },
        ReportReasonItem("Other Concerns", "Rule violations or safety issues not listed above") {
            Soft3DOtherIcon(modifier = Modifier.size(36.dp))
        }
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(sheetBg)
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Soft3DReportShield(modifier = Modifier.size(42.dp))
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = "Report Room",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = titleColor
                    )
                    Text(
                        text = "Help maintain a respectful community",
                        fontSize = 12.sp,
                        color = subtitleColor
                    )
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(closeBtnBg)
            ) {
                SoftCloseIcon(
                    size = 18.dp,
                    color = closeBtnTint
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Why are you reporting?
        Text(
            text = "Why are you reporting?",
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = titleColor
        )
        Text(
            text = "Select the option that best describes the issue",
            fontSize = 12.sp,
            color = subtitleColor,
            modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
        )

        reasons.forEachIndexed { index, item ->
            val isSelected = selectedReasonIndex == index
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (isSelected) (if (isDark) Color(0xFF78350F).copy(alpha = 0.45f) else Color(0xFFFFFBEB)) 
                        else cardBg
                    )
                    .border(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) Color(0xFFF59E0B) else cardBorder,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .clickable { onReasonIndexChange(index) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    item.icon()
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = item.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) (if (isDark) Color(0xFFFBBF24) else Color(0xFF92400E)) else titleColor
                        )
                        Text(
                            text = item.desc,
                            fontSize = 11.sp,
                            color = if (isSelected) (if (isDark) Color(0xFFFCD34D) else Color(0xFFB45309)) else subtitleColor,
                            lineHeight = 14.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .background(
                            if (isSelected) Color(0xFFF59E0B) else Color.Transparent,
                            CircleShape
                        )
                        .border(
                            width = if (isSelected) 0.dp else 1.5.dp,
                            color = if (isSelected) Color.Transparent else (if (isDark) Color.White.copy(alpha = 0.25f) else Color(0xFFCBD5E1)),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        SoftCheckIcon(
                            size = 14.dp,
                            color = if (isDark) Color(0xFF451A03) else Color.White
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Evidence section (Accurate & genuine telemetry)
        Text(
            text = "Evidence (automatically attached)",
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = titleColor
        )
        Text(
            text = "Live telemetry captured on device to verify reported incident",
            fontSize = 12.sp,
            color = subtitleColor,
            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Card 1: Recent Messages Snapshot
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(cardBg, RoundedCornerShape(14.dp))
                    .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                    .padding(vertical = 12.dp, horizontal = 10.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Soft3DMessageStackIcon(modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Recent Messages\nSnapshot",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        lineHeight = 14.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .background(
                                if (isDark) Color(0xFF065F46).copy(alpha = 0.5f) else Color(0xFFDCFCE7),
                                RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            SoftCheckIcon(
                                size = 10.dp,
                                color = if (isDark) Color(0xFF34D399) else Color(0xFF15803D)
                            )
                            Text(
                                text = "$recentMessageCount Attached",
                                color = if (isDark) Color(0xFF34D399) else Color(0xFF15803D),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            // Card 2: Speaker & People Activity Log
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(cardBg, RoundedCornerShape(14.dp))
                    .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                    .padding(vertical = 12.dp, horizontal = 10.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Soft3DUsersGroupIcon(modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Speaker & People\nActivity Log",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        lineHeight = 14.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .background(
                                if (isDark) Color(0xFF065F46).copy(alpha = 0.5f) else Color(0xFFDCFCE7),
                                RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            SoftCheckIcon(
                                size = 10.dp,
                                color = if (isDark) Color(0xFF34D399) else Color(0xFF15803D)
                            )
                            Text(
                                text = "$activeParticipantsCount Members",
                                color = if (isDark) Color(0xFF34D399) else Color(0xFF15803D),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Optional add-ons
        Text(
            text = "Add more proof (optional)",
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = titleColor
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Screenshot Button
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .background(
                        color = if (screenshotUrl != null) {
                            if (isDark) Color(0xFF065F46).copy(alpha = 0.5f) else Color(0xFFECFDF5)
                        } else cardBg,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .border(
                        1.dp,
                        if (screenshotUrl != null) Color(0xFF10B981) else cardBorder,
                        RoundedCornerShape(12.dp)
                    )
                    .clickable {
                        if (!isUploadingScreenshot) {
                            if (screenshotUrl != null) onRemoveScreenshot() else onAttachScreenshot()
                        }
                    }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isUploadingScreenshot) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = titleColor,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Uploading...",
                            fontSize = 11.sp,
                            color = subtitleColor
                        )
                    }
                } else if (screenshotUrl != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Soft3DScreenshotIcon(modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            SoftCheckIcon(
                                size = 11.dp,
                                color = if (isDark) Color(0xFF34D399) else Color(0xFF047857)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Screenshot",
                                fontSize = 11.sp,
                                color = if (isDark) Color(0xFF34D399) else Color(0xFF047857),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        SoftCloseIcon(
                            size = 16.dp,
                            color = if (isDark) Color(0xFF34D399) else Color(0xFF047857)
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Soft3DScreenshotIcon(modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Screenshot",
                            fontSize = 12.sp,
                            color = titleColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Clip Button
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .background(
                        color = if (clipUrl != null) {
                            if (isDark) Color(0xFF065F46).copy(alpha = 0.5f) else Color(0xFFECFDF5)
                        } else cardBg,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .border(
                        1.dp,
                        if (clipUrl != null) Color(0xFF10B981) else cardBorder,
                        RoundedCornerShape(12.dp)
                    )
                    .clickable {
                        if (!isUploadingClip) {
                            if (clipUrl != null) onRemoveClip() else onAttachClip()
                        }
                    }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isUploadingClip) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = titleColor,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Uploading...",
                            fontSize = 11.sp,
                            color = subtitleColor
                        )
                    }
                } else if (clipUrl != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Soft3DVideoCamIcon(modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            SoftCheckIcon(
                                size = 11.dp,
                                color = if (isDark) Color(0xFF34D399) else Color(0xFF047857)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Clip",
                                fontSize = 11.sp,
                                color = if (isDark) Color(0xFF34D399) else Color(0xFF047857),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        SoftCloseIcon(
                            size = 16.dp,
                            color = if (isDark) Color(0xFF34D399) else Color(0xFF047857)
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Soft3DVideoCamIcon(modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Clip (Audio)",
                            fontSize = 12.sp,
                            color = titleColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Additional details
        Text(
            text = "Additional details (optional)",
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = titleColor
        )
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = additionalDetails,
            onValueChange = { if (it.length <= 300) onDetailsChange(it) },
            placeholder = {
                Text(
                    text = "Provide any specific context that helps our reviewers...",
                    fontSize = 13.sp,
                    color = subtitleColor
                )
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            minLines = 3,
            maxLines = 4,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = titleColor,
                unfocusedTextColor = titleColor,
                focusedBorderColor = Color(0xFFF59E0B),
                unfocusedBorderColor = cardBorder,
                focusedContainerColor = if (isDark) Color(0xFF1E293B) else Color.White,
                unfocusedContainerColor = if (isDark) Color(0xFF1E293B) else Color(0xFFFAFAFA)
            )
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.End
        ) {
            Text(
                text = "${additionalDetails.length}/300",
                fontSize = 11.sp,
                color = subtitleColor
            )
        }

        if (showBlockUserToo) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                    .clickable { onBlockUserTooChange(!blockUserToo) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = blockUserToo,
                    onCheckedChange = onBlockUserTooChange,
                    colors = CheckboxDefaults.colors(
                        checkedColor = Color(0xFFF59E0B),
                        checkmarkColor = Color(0xFF451A03)
                    )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Block this user too",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor
                    )
                    Text(
                        text = "They will not be able to message you, and you will not see their posts.",
                        fontSize = 11.5.sp,
                        color = subtitleColor
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Submit Button
        Button(
            onClick = onSubmit,
            enabled = !isSubmitting,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFFF59E0B),
                disabledContainerColor = Color(0xFFF59E0B).copy(alpha = 0.5f)
            ),
            shape = RoundedCornerShape(14.dp),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = Color(0xFF451A03),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Submitting Report...",
                    color = Color(0xFF451A03),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Soft3DReportShield(modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Submit Report",
                        color = Color(0xFF451A03),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
fun ReportSubmittedBottomSheetContent(
    selectedThemeIndex: Int,
    onDismiss: () -> Unit
) {
    val currentTheme = roomThemes.getOrElse(selectedThemeIndex) { roomThemes[0] }
    val isDark = currentTheme.isDark
    val sheetBg = if (isDark) Color(0xFF0F172A) else Color.White
    val cardBg = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)
    val cardBorder = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE2E8F0)
    val titleColor = if (isDark) Color.White else Color(0xFF0F172A)
    val subtitleColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(sheetBg)
            .padding(horizontal = 24.dp, vertical = 12.dp)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Spacer(modifier = Modifier.height(10.dp))
            Soft3DSuccessBadge(modifier = Modifier.size(80.dp))

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Report Submitted",
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = titleColor
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Thank you for helping keep our community safe!\nYour report has been sent to our moderation review queue.",
                fontSize = 13.sp,
                color = subtitleColor,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(24.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardBg, RoundedCornerShape(18.dp))
                    .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                    .padding(18.dp)
            ) {
                Text(
                    text = "What happens next?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = titleColor
                )
                Spacer(modifier = Modifier.height(12.dp))

                NextStepReportRow(
                    text = "Our moderation team reviews the chat snapshots and activity log",
                    textColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF334155),
                    icon = { Soft3DSearchAuditIcon(modifier = Modifier.size(22.dp)) }
                )
                NextStepReportRow(
                    text = "If violations are detected, prompt action will be taken",
                    textColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF334155),
                    icon = { Soft3DRulesActionIcon(modifier = Modifier.size(22.dp)) }
                )
                NextStepReportRow(
                    text = "Your reporter identity remains 100% confidential",
                    textColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF334155),
                    icon = { Soft3DPrivacyLockIcon(modifier = Modifier.size(22.dp)) }
                )
                NextStepReportRow(
                    text = "You will receive an in-app notice regarding the decision",
                    textColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF334155),
                    icon = { Soft3DBellNotificationIcon(modifier = Modifier.size(22.dp)) }
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFFF59E0B)
            ),
            shape = RoundedCornerShape(14.dp),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
        ) {
            Text(
                text = "Got it",
                color = Color(0xFF451A03),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun NextStepReportRow(
    text: String,
    textColor: Color = Color(0xFF334155),
    icon: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            icon()
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = text,
            fontSize = 12.sp,
            color = textColor,
            fontWeight = FontWeight.Medium,
            lineHeight = 16.sp
        )
    }
}

@Composable
fun HostLeaveRoomSheet(
    onDismiss: () -> Unit,
    onLeaveOnly: () -> Unit,
    onEndRoom: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val isDark = funkyColors.isDark
    var selectedOption by remember { mutableStateOf(0) } // 0 = Leave room, 1 = End room
    var showEndConfirmDialog by remember { mutableStateOf(false) }

    if (showEndConfirmDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showEndConfirmDialog = false },
            containerColor = funkyColors.surface,
            title = {
                Text(
                    text = "End room for everyone?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = funkyColors.ink
                )
            },
            text = {
                Text(
                    text = "This will close the room immediately for all participants and clear all seats.",
                    fontSize = 14.sp,
                    color = funkyColors.mute
                )
            },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        showEndConfirmDialog = false
                        onEndRoom()
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFEF4444)
                    )
                ) {
                    Text("End room", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { showEndConfirmDialog = false }
                ) {
                    Text("Cancel", color = funkyColors.mute)
                }
            }
        )
    }

    val sheetBg = if (isDark) funkyColors.surface else Color(0xFFFFFDF8)
    val closeCircleBg = if (isDark) funkyColors.soft else Color(0xFFF1F5F9)
    val unselectedCardBg = if (isDark) funkyColors.soft else Color(0xFFFAF9F6)
    val unselectedBorder = if (isDark) funkyColors.line else Color(0xFFE2E8F0)

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(sheetBg)
                .border(1.dp, funkyColors.line, RoundedCornerShape(32.dp))
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Drag handle & Close button row
                Box(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Drag Handle
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(unselectedBorder)
                            .align(Alignment.Center)
                    )

                    // Close Button X
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(closeCircleBg)
                            .clickable { onDismiss() }
                            .align(Alignment.CenterEnd),
                        contentAlignment = Alignment.Center
                    ) {
                        SoftCloseIcon(size = 15.dp, color = funkyColors.mute)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Hero Mascot Graphic
                Image(
                    painter = painterResource(id = R.drawable.img_leave_room_mascot),
                    contentDescription = "Leave Room Mascot",
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(130.dp),
                    contentScale = ContentScale.Fit
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Leave Room?",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = funkyColors.ink
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "As the Host, you can leave temporarily or end the session completely for everyone.",
                    fontSize = 13.sp,
                    color = funkyColors.mute,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Option 1: Leave Room
                val isOption0Selected = selectedOption == 0
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (isOption0Selected) {
                                if (isDark) Color(0xFF78350F).copy(alpha = 0.35f) else Color(0xFFFFFBEB)
                            } else unselectedCardBg
                        )
                        .border(
                            width = if (isOption0Selected) 1.5.dp else 1.dp,
                            color = if (isOption0Selected) Color(0xFFFFC107) else unselectedBorder,
                            shape = RoundedCornerShape(20.dp)
                        )
                        .clickable { selectedOption = 0 }
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isDark) Color(0xFF78350F).copy(alpha = 0.55f) else Color(0xFFFEF3C7)),
                            contentAlignment = Alignment.Center
                        ) {
                            SoftPersonIcon(
                                size = 24.dp,
                                color = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Leave room",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.ink
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Keeps room active with floating chat head. You have a 3-minute grace period to return.",
                                fontSize = 11.sp,
                                color = funkyColors.mute,
                                lineHeight = 15.sp
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        // Radio dot
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (isOption0Selected) Color(0xFFFFC107) else Color.Transparent)
                                .border(
                                    width = if (isOption0Selected) 0.dp else 1.5.dp,
                                    color = if (isOption0Selected) Color.Transparent else unselectedBorder,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isOption0Selected) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Option 2: End Room
                val isOption1Selected = selectedOption == 1
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (isOption1Selected) {
                                if (isDark) Color(0xFF7F1D1D).copy(alpha = 0.38f) else Color(0xFFFEF2F2)
                            } else unselectedCardBg
                        )
                        .border(
                            width = if (isOption1Selected) 1.5.dp else 1.dp,
                            color = if (isOption1Selected) Color(0xFFEF4444) else (if (isDark) Color(0xFFEF4444).copy(alpha = 0.35f) else Color(0xFFFEE2E2)),
                            shape = RoundedCornerShape(20.dp)
                        )
                        .clickable { selectedOption = 1 }
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isDark) Color(0xFF7F1D1D).copy(alpha = 0.55f) else Color(0xFFFEE2E2)),
                            contentAlignment = Alignment.Center
                        ) {
                            SoftExitIcon(
                                size = 24.dp,
                                color = Color(0xFFEF4444)
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "End room",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.ink
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Closes the room for all participants immediately and clears all seats.",
                                fontSize = 11.sp,
                                color = funkyColors.mute,
                                lineHeight = 15.sp
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        // Radio dot
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (isOption1Selected) Color(0xFFEF4444) else Color.Transparent)
                                .border(
                                    width = if (isOption1Selected) 0.dp else 1.5.dp,
                                    color = if (isOption1Selected) Color.Transparent else unselectedBorder,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isOption1Selected) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Primary CTA: Continue
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .shadow(elevation = 4.dp, shape = RoundedCornerShape(27.dp), spotColor = Color(0xFFFFB800).copy(alpha = 0.4f))
                        .clip(RoundedCornerShape(27.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color(0xFFFFD000), Color(0xFFFFB800))
                            )
                        )
                        .clickable {
                            if (selectedOption == 0) {
                                onLeaveOnly()
                            } else {
                                showEndConfirmDialog = true
                            }
                        }
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Continue",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        SoftForwardArrowIcon(
                            size = 18.dp,
                            color = Color.Black
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Secondary CTA: Cancel
                Text(
                    text = "Cancel",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = funkyColors.mute,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onDismiss() }
                        .padding(horizontal = 24.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
fun VoiceConnectionBanner(
    text: String,
    backgroundColor: Color,
    textColor: Color,
    isLoading: Boolean = false,
    showRetry: Boolean = false,
    onRetry: () -> Unit = {}
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = showRetry) { onRetry() },
        shape = RoundedCornerShape(16.dp),
        color = backgroundColor,
        border = BorderStroke(0.8.dp, textColor.copy(alpha = 0.22f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 1.8.dp,
                    color = textColor
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = textColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (showRetry) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "· Tap to retry",
                    color = textColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

private fun logVoiceRoomDiagnostic(
    isError: Boolean,
    source: String,
    message: String,
    detail: String = "",
    throwable: Throwable? = null,
    category: String = "VOICE_ROOM"
) {
    com.example.diagnostics.CrashAndErrorReporter.recordRoomOrGameVerbose(
        isError = isError,
        category = category,
        source = source,
        message = message,
        detail = detail,
        throwable = throwable
    )
}


