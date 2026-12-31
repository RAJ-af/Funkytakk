package com.example.ui.screens.home.tabs

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.UserProfile
import com.example.repository.DailyMissionsState
import com.example.repository.LanguagePassState
import com.example.ui.components.CircleFlag
import com.example.ui.components.FriendlyErrorRetryCard
import com.example.ui.components.FunkySearchIcon
import com.example.ui.components.HomeFeedSkeleton
import com.example.ui.components.SoftFilterIcon
import com.example.ui.components.UserAvatarImage
import com.example.ui.screens.home.components.FollowedStoriesAndPresenceRow
import com.example.ui.screens.home.components.SpeakingWaveform
import com.example.ui.screens.home.models.CustomRoom
import com.example.ui.screens.home.models.FollowedFriend
import com.example.ui.theme.LocalFunkyColors
import com.example.util.UiState
import java.util.Calendar

/**
 * Rex Design: iOS 26 Liquid-Glass inspired Home layout.
 * - Uses 100% of the app's existing FunkyColors palette (Dark & Light safe)
 * - Fully rollbackable from Settings -> Experiments -> Main Screen Design
 * - File backup stored in backups/rex_design/
 */
@Composable
internal fun RexHomeTabContent(
    currentUserProfile: UserProfile,
    activeFriendsList: List<FollowedFriend>,
    roomsList: List<CustomRoom>,
    filteredRooms: List<CustomRoom>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedLanguageFilters: Set<String>,
    onLanguageSelected: (String) -> Unit,
    hasActiveEvents: Boolean,
    isOnline: Boolean,
    homeUiState: UiState<Unit>,
    homeLoadError: String?,
    missionsState: DailyMissionsState?,
    missionsLoading: Boolean,
    passState: LanguagePassState?,
    unopenedChestsCount: Int,
    storyAuthors: List<com.example.stories.StoryAuthor>,
    userNotes: List<com.example.stories.UserNote>,
    hubAvailability: com.example.hub.HubAvailability,
    onOpenEvents: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenChests: () -> Unit,
    onOpenLeaderboard: () -> Unit,
    onOpenSpinOffers: () -> Unit,
    onOpenMissions: () -> Unit,
    onOpenLanguagePass: () -> Unit,
    onCreateRoom: () -> Unit,
    onJoinWithCode: () -> Unit,
    onOpenFilter: () -> Unit,
    onJoinRoom: (CustomRoom) -> Unit,
    onRetryLoad: () -> Unit,
    onFriendClick: (FollowedFriend) -> Unit,
    onOpenStoryViewer: (String) -> Unit,
    onOpenCreateStory: () -> Unit,
    onOpenNoteEditor: () -> Unit,
    onOpenProfile: (() -> Unit)?
) {
    val funkyColors = LocalFunkyColors.current
    val chipSelectedLanguage = when (selectedLanguageFilters.size) {
        0 -> "All"
        1 -> selectedLanguageFilters.first()
        else -> ""
    }
    val onlineFriendsCount = remember(activeFriendsList) {
        activeFriendsList.count { it.isOnline || it.isSpeaking }
    }
    val showFeaturedHero = searchQuery.isBlank() && selectedLanguageFilters.isEmpty() && filteredRooms.isNotEmpty()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .displayCutoutPadding()
            .testTag("rex_home_feed"),
        contentPadding = PaddingValues(top = 6.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Floating iOS Liquid-Glass Greeting Header
        item(key = "rex_header") {
            RexGreetingHeader(
                currentUserProfile = currentUserProfile,
                hasActiveEvents = hasActiveEvents,
                isOnline = isOnline,
                onOpenNotifications = onOpenNotifications,
                onOpenEvents = onOpenEvents,
                onJoinWithCode = onJoinWithCode,
                onProfileClick = onOpenProfile
            )
        }

        // 2. Bevel-inspired Live Vibe & Daily Missions Pulse Card
        item(key = "rex_pulse_card") {
            RexLivePulseCard(
                liveRoomsCount = roomsList.size,
                onlineFriendsCount = onlineFriendsCount,
                missionsState = missionsState,
                isOnline = isOnline,
                onCreateRoom = onCreateRoom,
                onOpenMissions = onOpenMissions
            )
        }

        // 3. Real Friends Presence, Notes & Stories Row
        item(key = "rex_stories_row") {
            FollowedStoriesAndPresenceRow(
                currentUserId = currentUserProfile.uid,
                currentUserAvatarUrl = currentUserProfile.avatar,
                currentUserCountryCode = currentUserProfile.countryCode ?: "",
                currentUserDisplayName = currentUserProfile.displayName?.ifBlank { null }
                    ?: currentUserProfile.username?.ifBlank { null }
                    ?: "",
                activeFriendsList = activeFriendsList,
                authors = storyAuthors,
                notes = userNotes,
                hubAvailability = hubAvailability,
                onOpenStoryViewer = onOpenStoryViewer,
                onOpenCreateStory = onOpenCreateStory,
                onOpenNoteEditor = onOpenNoteEditor,
                onFriendClick = onFriendClick,
                showNoteQuickChip = false,
                rowTestTag = "active_friends_row",
                compactHomeStyle = true
            )
        }

        // 4. 4-Column iOS Squircle Quick Action Glass Deck
        item(key = "rex_quick_deck") {
            RexQuickActionDeck(
                missionsState = missionsState,
                missionsLoading = missionsLoading,
                passState = passState,
                unopenedChestsCount = unopenedChestsCount,
                onOpenMissions = onOpenMissions,
                onOpenSeason = onOpenLanguagePass,
                onOpenSpin = onOpenSpinOffers,
                onOpenRanks = onOpenLeaderboard,
                onOpenChests = onOpenChests
            )
        }

        // 5. Floating Liquid-Glass Search Pill + Filter Circle
        item(key = "rex_search") {
            RexSearchAndFilterRow(
                searchQuery = searchQuery,
                onSearchQueryChange = onSearchQueryChange,
                onOpenFilter = onOpenFilter
            )
        }

        // 6. Language Filter Capsule Pills
        item(key = "rex_lang_chips") {
            RexLanguageFilterRow(
                selectedLanguageFilter = chipSelectedLanguage,
                selectedLanguages = selectedLanguageFilters,
                onLanguageSelected = onLanguageSelected
            )
        }

        // Offline retry banner (when stale rooms exist)
        if (!homeLoadError.isNullOrBlank() && roomsList.isNotEmpty()) {
            item(key = "rex_offline_banner") {
                RexGlassSurface(
                    cornerRadius = 20.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("home_offline_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_alert),
                                contentDescription = "Connection status",
                                tint = funkyColors.inkAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = homeLoadError,
                                color = funkyColors.ink,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onRetryLoad,
                            enabled = isOnline,
                            shape = RoundedCornerShape(100.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = funkyColors.mango,
                                contentColor = funkyColors.onMango,
                                disabledContainerColor = funkyColors.soft,
                                disabledContentColor = funkyColors.mute
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("home_retry_button")
                        ) {
                            Text("Retry", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 7. Rooms Section Header
        item(key = "rex_rooms_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Live Rooms",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        letterSpacing = (-0.3).sp
                    )
                    if (filteredRooms.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = funkyColors.mango.copy(alpha = if (funkyColors.isDark) 0.18f else 0.15f),
                            border = BorderStroke(0.75.dp, funkyColors.mango.copy(alpha = 0.42f))
                        ) {
                            Text(
                                text = "${filteredRooms.size}",
                                style = TextStyle(
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = funkyColors.inkAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (isOnline && filteredRooms.isNotEmpty()) {
                    RexPressPillButton(
                        text = "New",
                        onClick = onCreateRoom,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = funkyColors.ink,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        testTag = "rex_header_create_room_btn"
                    )
                }
            }
        }

        // 8. Rooms Content (Loading / Error / Empty / Hero + Compact Glass Cards)
        when {
            homeUiState is UiState.Loading && roomsList.isEmpty() -> {
                item(key = "rex_loading") {
                    HomeFeedSkeleton(modifier = Modifier.testTag("home_feed_skeleton"))
                }
            }
            homeUiState is UiState.Error && roomsList.isEmpty() -> {
                item(key = "rex_error") {
                    FriendlyErrorRetryCard(
                        message = homeUiState.message,
                        onRetry = onRetryLoad,
                        isOnline = isOnline,
                        testTagPrefix = "home",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
            filteredRooms.isEmpty() -> {
                item(key = "rex_empty") {
                    RexEmptyRoomsCard(
                        hasAnyRooms = roomsList.isNotEmpty(),
                        isOnline = isOnline,
                        onCreateRoom = onCreateRoom
                    )
                }
            }
            else -> {
                if (showFeaturedHero) {
                    val heroRoom = filteredRooms.first()
                    item(key = "rex_hero_${heroRoom.id}") {
                        RexFeaturedRoomCard(
                            room = heroRoom,
                            onJoin = { onJoinRoom(heroRoom) }
                        )
                    }
                    if (filteredRooms.size > 1) {
                        itemsIndexed(
                            items = filteredRooms.drop(1),
                            key = { _, room -> "rex_room_${room.id}" }
                        ) { _, room ->
                            RexCompactRoomCard(
                                room = room,
                                onJoin = { onJoinRoom(room) }
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = filteredRooms,
                        key = { _, room -> "rex_room_${room.id}" }
                    ) { _, room ->
                        RexCompactRoomCard(
                            room = room,
                            onJoin = { onJoinRoom(room) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RexGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    accentRim: Boolean = false,
    content: @Composable () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = if (funkyColors.isDark) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.08f),
                funkyColors.glassSurfaceColor(0.84f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                funkyColors.surface.copy(alpha = 0.96f),
                funkyColors.glassSurfaceColor(0.92f)
            )
        )
    }
    val borderBrush = when {
        accentRim -> funkyColors.accentBorderBrush(if (funkyColors.isDark) 0.45f else 0.50f)
        funkyColors.isDark -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.06f)
            )
        )
        else -> Brush.verticalGradient(
            listOf(
                funkyColors.line.copy(alpha = 0.95f),
                funkyColors.line.copy(alpha = 0.65f)
            )
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgBrush)
            .border(width = 0.9.dp, brush = borderBrush, shape = shape)
    ) {
        content()
    }
}

@Composable
private fun RexGreetingHeader(
    currentUserProfile: UserProfile,
    hasActiveEvents: Boolean,
    isOnline: Boolean,
    onOpenNotifications: () -> Unit,
    onOpenEvents: () -> Unit,
    onJoinWithCode: () -> Unit,
    onProfileClick: (() -> Unit)?
) {
    val funkyColors = LocalFunkyColors.current
    val unreadNotifs by com.example.NotificationsManager.unreadCount.collectAsState()
    val reactionUnread by com.example.stories.StoriesNotesRepository.unreadReactionCount.collectAsState()
    val totalBellUnread = unreadNotifs + reactionUnread

    val greetingLabel = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Late night vibes"
        }
    }
    val displayName = remember(currentUserProfile.displayName, currentUserProfile.username) {
        currentUserProfile.displayName?.trim()?.takeIf { it.isNotBlank() }?.substringBefore(" ")
            ?: currentUserProfile.username?.trim()?.takeIf { it.isNotBlank() }
            ?: "Friend"
    }
    val initial = remember(displayName) {
        displayName.firstOrNull()?.uppercase() ?: "F"
    }
    val avatarStr = currentUserProfile.avatar?.trim().orEmpty()
    val hasCustomAvatar = avatarStr.isNotBlank() && avatarStr != "null"
    val countryCode = currentUserProfile.countryCode?.trim().orEmpty()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        val isCompact = maxWidth < 360.dp
        val avatarSize = if (isCompact) 46.dp else 52.dp

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .then(
                        if (onProfileClick != null) Modifier.clickable(onClick = onProfileClick)
                        else Modifier
                    )
                    .padding(end = 6.dp, top = 2.dp, bottom = 2.dp)
                    .testTag("home_profile_greeting_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(modifier = Modifier.size(avatarSize)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(funkyColors.accentBrush())
                            .border(
                                width = 1.4.dp,
                                brush = Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.55f),
                                        Color.White.copy(alpha = 0.10f)
                                    )
                                ),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (hasCustomAvatar) {
                            UserAvatarImage(
                                avatarUrl = avatarStr,
                                contentDescription = displayName,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = initial,
                                color = funkyColors.onMango,
                                fontSize = if (isCompact) 18.sp else 20.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }

                    if (countryCode.isNotBlank() && !countryCode.equals("un", ignoreCase = true)) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = 2.dp, y = 2.dp)
                                .size(19.dp)
                                .clip(CircleShape)
                                .background(funkyColors.surface)
                                .border(2.dp, funkyColors.bg, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            CircleFlag(
                                countryCode = countryCode,
                                allowProgramming = false,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = greetingLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = funkyColors.mute,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = displayName,
                        fontSize = if (isCompact) 19.sp else 22.sp,
                        lineHeight = 25.sp,
                        fontWeight = FontWeight.Black,
                        color = funkyColors.ink,
                        letterSpacing = (-0.5).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                RexGlassIconCircle(
                    contentDescription = "Notifications",
                    badgeCount = totalBellUnread,
                    testTag = "home_notification_bell_button",
                    onClick = {
                        com.example.stories.StoriesNotesRepository.clearReactionBadge()
                        onOpenNotifications()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = null,
                        tint = funkyColors.ink,
                        modifier = Modifier.size(20.dp)
                    )
                }

                RexGlassIconCircle(
                    contentDescription = "Funky Events",
                    showDot = hasActiveEvents,
                    testTag = "home_events_button",
                    onClick = onOpenEvents
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Event,
                        contentDescription = null,
                        tint = funkyColors.ink,
                        modifier = Modifier.size(19.dp)
                    )
                }

                RexGlassIconCircle(
                    contentDescription = "Join room with code",
                    enabled = isOnline,
                    testTag = "home_join_code_button",
                    onClick = onJoinWithCode
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VpnKey,
                        contentDescription = null,
                        tint = if (isOnline) funkyColors.ink else funkyColors.mute,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RexGlassIconCircle(
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
    enabled: Boolean = true,
    badgeCount: Int = 0,
    showDot: Boolean = false,
    icon: @Composable () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "rexIconScale"
    )
    val circleShape = CircleShape

    Box(
        modifier = Modifier
            .size(48.dp)
            .scale(scale)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(circleShape)
                .background(
                    if (funkyColors.isDark) {
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.12f), funkyColors.glassSurfaceColor(0.84f))
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(funkyColors.surface, funkyColors.glassSurfaceColor(0.92f))
                        )
                    }
                )
                .border(
                    width = 0.85.dp,
                    brush = if (funkyColors.isDark) {
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f)))
                    } else {
                        Brush.verticalGradient(listOf(funkyColors.line, funkyColors.line.copy(alpha = 0.6f)))
                    },
                    shape = circleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            icon()
        }

        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-2).dp, y = 2.dp)
                    .clip(CircleShape)
                    .background(funkyColors.secondaryAccent)
                    .padding(horizontal = 4.5.dp, vertical = 1.dp)
                    .heightIn(min = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (badgeCount > 99) "99+" else "$badgeCount",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black
                )
            }
        } else if (showDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-6).dp, y = 6.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(funkyColors.secondaryAccent)
                    .border(1.5.dp, funkyColors.bg, CircleShape)
            )
        }
    }
}

/**
 * Bevel-inspired compact glass pulse bar:
 * Left = live voice pulse & Start Room action; Right = Daily Missions circular progress ring.
 */
@Composable
private fun RexLivePulseCard(
    liveRoomsCount: Int,
    onlineFriendsCount: Int,
    missionsState: DailyMissionsState?,
    isOnline: Boolean,
    onCreateRoom: () -> Unit,
    onOpenMissions: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val haptic = LocalHapticFeedback.current
    val totalMissions = (missionsState?.missions?.size ?: 0).coerceAtLeast(1)
    val doneMissions = missionsState?.completedCount ?: 0
    val missionRatio = if (missionsState != null) (doneMissions.toFloat() / totalMissions.toFloat()).coerceIn(0f, 1f) else 0f
    val animatedRatio by animateFloatAsState(
        targetValue = missionRatio,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "rexMissionRing"
    )
    val hasClaimable = (missionsState?.claimableCount ?: 0) > 0

    val pulseTransition = rememberInfiniteTransition(label = "rexLiveDot")
    val dotPulse by pulseTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotAlpha"
    )

    RexGlassSurface(
        cornerRadius = 24.dp,
        accentRim = hasClaimable,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("rex_live_pulse_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (isOnline && liveRoomsCount > 0) funkyColors.mango.copy(alpha = dotPulse)
                                else funkyColors.mute.copy(alpha = 0.55f)
                            )
                    )
                    Text(
                        text = when {
                            !isOnline -> "Offline mode"
                            liveRoomsCount == 1 -> "1 live room"
                            liveRoomsCount > 1 -> "$liveRoomsCount live rooms"
                            else -> "Quiet right now"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        letterSpacing = (-0.2).sp
                    )
                }
                Text(
                    text = if (onlineFriendsCount > 0) {
                        "$onlineFriendsCount friends active · Tap to start"
                    } else {
                        "Host a voice circle in one tap"
                    },
                    fontSize = 11.5.sp,
                    color = funkyColors.mute,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Bevel-style Daily Missions circular ring shortcut
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenMissions()
                        }
                        .testTag("rex_missions_ring_button"),
                    contentAlignment = Alignment.Center
                ) {
                    val trackColor = funkyColors.line.copy(alpha = if (funkyColors.isDark) 0.55f else 0.70f)
                    val arcBrush = funkyColors.accentBrush()
                    Canvas(modifier = Modifier.size(38.dp)) {
                        val stroke = 3.4.dp.toPx()
                        drawCircle(color = trackColor, style = Stroke(width = stroke))
                        drawArc(
                            brush = arcBrush,
                            startAngle = -90f,
                            sweepAngle = 360f * animatedRatio,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }
                    Text(
                        text = if (missionsState != null) "$doneMissions/$totalMissions" else "—",
                        style = TextStyle(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (hasClaimable) funkyColors.inkAccent else funkyColors.ink
                    )
                }

                // Compact glowing Start Room CTA
                val startInteraction = remember { MutableInteractionSource() }
                val startPressed by startInteraction.collectIsPressedAsState()
                val startScale by animateFloatAsState(
                    targetValue = if (startPressed) 0.94f else 1f,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
                    label = "rexStartScale"
                )
                Box(
                    modifier = Modifier
                        .scale(startScale)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(100.dp))
                        .background(
                            if (isOnline) funkyColors.accentBrush()
                            else Brush.horizontalGradient(listOf(funkyColors.soft, funkyColors.soft))
                        )
                        .clickable(
                            enabled = isOnline,
                            interactionSource = startInteraction,
                            indication = null,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onCreateRoom()
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("rex_start_room_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = if (isOnline) funkyColors.onMango else funkyColors.mute,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Start",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isOnline) funkyColors.onMango else funkyColors.mute
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RexQuickActionDeck(
    missionsState: DailyMissionsState?,
    missionsLoading: Boolean,
    passState: LanguagePassState?,
    unopenedChestsCount: Int,
    onOpenMissions: () -> Unit,
    onOpenSeason: () -> Unit,
    onOpenSpin: () -> Unit,
    onOpenRanks: () -> Unit,
    onOpenChests: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val missionsTotal = (missionsState?.missions?.size ?: 0).coerceAtLeast(1)
    val missionsDone = missionsState?.completedCount ?: 0
    val missionsClaimable = missionsState?.claimableCount ?: 0
    val missionsSub = when {
        missionsClaimable > 0 -> stringResource(R.string.home_ready_chip_format, missionsClaimable)
        missionsState != null -> "$missionsDone/$missionsTotal"
        missionsLoading -> "…"
        else -> "Daily"
    }
    val seasonClaimable = passState?.claimableCount ?: 0
    val seasonSub = when {
        seasonClaimable > 0 -> stringResource(R.string.home_ready_chip_format, seasonClaimable)
        passState?.active == true -> "Tier ${passState.tier}/${passState.maxTier}"
        else -> "Pass"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RexSquircleTile(
                title = "Missions",
                subtitle = missionsSub,
                highlight = missionsClaimable > 0,
                testTag = "compact_missions_strip_btn",
                onClick = onOpenMissions,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Missions",
                    tint = funkyColors.onMango,
                    modifier = Modifier.size(20.dp)
                )
            }

            RexSquircleTile(
                title = "Season",
                subtitle = seasonSub,
                highlight = seasonClaimable > 0,
                testTag = "compact_season_strip_btn",
                onClick = onOpenSeason,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.StarOutline,
                    contentDescription = "Season",
                    tint = funkyColors.onMango,
                    modifier = Modifier.size(20.dp)
                )
            }

            RexSquircleTile(
                title = "Spin",
                subtitle = "New",
                highlight = false,
                testTag = "home_spin_offers_card",
                onClick = onOpenSpin,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_gift),
                    contentDescription = "Spin Offers",
                    tint = funkyColors.onMango,
                    modifier = Modifier.size(19.dp)
                )
            }

            RexSquircleTile(
                title = "Ranks",
                subtitle = "Live",
                highlight = false,
                testTag = "home_leaderboard_card",
                onClick = onOpenRanks,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_crown_filled),
                    contentDescription = "Leaderboard",
                    tint = funkyColors.onMango,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        if (unopenedChestsCount > 0) {
            RexGlassSurface(
                cornerRadius = 18.dp,
                accentRim = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onOpenChests)
                    .testTag("home_mystery_chest_button")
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(funkyColors.accentBrush()),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_gift),
                                contentDescription = "Mystery Chests",
                                tint = funkyColors.onMango,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = if (unopenedChestsCount == 1) "1 Mystery Chest ready" else "$unopenedChestsCount Mystery Chests ready",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.ink
                        )
                    }
                    Text(
                        text = "Open ›",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.inkAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun RexSquircleTile(
    title: String,
    subtitle: String,
    highlight: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "rexTileScale"
    )

    RexGlassSurface(
        cornerRadius = 22.dp,
        accentRim = highlight,
        modifier = modifier
            .scale(scale)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .testTag(testTag)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (highlight) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 8.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(funkyColors.ok)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(funkyColors.accentBrush())
                        .border(
                            0.8.dp,
                            Color.White.copy(alpha = 0.34f),
                            RoundedCornerShape(14.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    icon()
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = title,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        fontSize = 10.sp,
                        fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
                        color = if (highlight) funkyColors.ok else funkyColors.mute,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun RexSearchAndFilterRow(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onOpenFilter: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RexGlassSurface(
            cornerRadius = 100.dp,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FunkySearchIcon(
                    color = funkyColors.inkAccent,
                    modifier = Modifier.size(17.dp)
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search language or room…",
                            color = funkyColors.mute,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = funkyColors.ink,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(funkyColors.inkAccent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {}),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                            .testTag("home_search_input")
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(funkyColors.soft)
                            .clickable { onSearchQueryChange("") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = funkyColors.ink,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        RexGlassIconCircle(
            contentDescription = "Filter rooms",
            testTag = "home_filter_button",
            onClick = onOpenFilter
        ) {
            SoftFilterIcon(
                color = funkyColors.ink,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun RexLanguageFilterRow(
    selectedLanguageFilter: String,
    selectedLanguages: Set<String>,
    onLanguageSelected: (String) -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val haptic = LocalHapticFeedback.current
    val categories = remember {
        listOf(
            "All" to "",
            "English" to "us",
            "Hindi" to "in",
            "Korean" to "kr",
            "Japanese" to "jp",
            "Chinese" to "cn",
            "Russian" to "ru"
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        categories.forEach { (label, flagCode) ->
            val isAll = label == "All"
            val isActive = if (isAll) {
                selectedLanguages.isEmpty() && (selectedLanguageFilter == "All" || selectedLanguageFilter.isBlank())
            } else {
                selectedLanguages.any { it.equals(label, ignoreCase = true) } ||
                    selectedLanguageFilter.equals(label, ignoreCase = true)
            }

            Box(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(
                        if (isActive) funkyColors.accentBrush()
                        else Brush.verticalGradient(
                            listOf(
                                if (funkyColors.isDark) Color.White.copy(alpha = 0.09f) else funkyColors.surface,
                                funkyColors.glassSurfaceColor(if (funkyColors.isDark) 0.80f else 0.92f)
                            )
                        )
                    )
                    .border(
                        width = if (isActive) 0.dp else 0.8.dp,
                        color = if (isActive) Color.Transparent
                        else if (funkyColors.isDark) Color.White.copy(alpha = 0.14f) else funkyColors.line,
                        shape = RoundedCornerShape(100.dp)
                    )
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onLanguageSelected(label)
                    }
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isAll) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_globe),
                            contentDescription = null,
                            tint = if (isActive) funkyColors.onMango else funkyColors.inkAccent,
                            modifier = Modifier.size(14.dp)
                        )
                    } else {
                        CircleFlag(
                            countryCode = flagCode,
                            allowProgramming = false,
                            modifier = Modifier
                                .size(15.dp)
                                .clip(CircleShape)
                        )
                    }
                    Text(
                        text = label,
                        fontSize = 12.5.sp,
                        fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (isActive) funkyColors.onMango else funkyColors.ink
                    )
                }
            }
        }
    }
}

@Composable
private fun RexFeaturedRoomCard(
    room: CustomRoom,
    onJoin: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "rexHeroRoomScale"
    )
    val totalCount = room.speakingCount + room.listeningCount
    val cardShape = RoundedCornerShape(28.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .scale(scale)
            .heightIn(min = 192.dp)
            .clip(cardShape)
            .background(room.bgGradient)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.34f), funkyColors.mango.copy(alpha = 0.30f))
                ),
                shape = cardShape
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onJoin()
                }
            )
            .testTag("room_card_${room.id}")
    ) {
        if (room.imageUrl.isNotBlank()) {
            AsyncImage(
                model = room.imageUrl,
                contentDescription = room.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }

        // Rich atmospheric dark veil so white text & frosted dock always stay crisp
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.32f),
                            Color.Black.copy(alpha = 0.56f),
                            Color.Black.copy(alpha = 0.86f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top badges row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(100.dp))
                            .background(room.badgeColor.copy(alpha = 0.92f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            SpeakingWaveform(modifier = Modifier.height(12.dp))
                            Text(
                                text = room.badgeText.ifBlank { "LIVE" },
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }

                    if (room.language.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(100.dp))
                                .background(Color.White.copy(alpha = 0.18f))
                                .border(0.75.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(100.dp))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (room.flagCode.isNotBlank()) {
                                    CircleFlag(
                                        countryCode = room.flagCode,
                                        allowProgramming = false,
                                        modifier = Modifier
                                            .size(13.dp)
                                            .clip(CircleShape)
                                    )
                                }
                                Text(
                                    text = room.language,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(Color.Black.copy(alpha = 0.38f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(100.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "$totalCount listening",
                        style = TextStyle(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = Color.White.copy(alpha = 0.94f)
                    )
                }
            }

            // Room headline
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = room.title,
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    letterSpacing = (-0.4).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (room.subtitle.isNotBlank()) {
                    Text(
                        text = room.subtitle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Frosted bottom dock inside hero card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.13f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    RexAvatarStack(avatars = room.avatars)
                    Text(
                        text = "${room.speakingCount} speaking",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.90f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(funkyColors.accentBrush())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Join",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.onMango
                    )
                }
            }
        }
    }
}

@Composable
private fun RexCompactRoomCard(
    room: CustomRoom,
    onJoin: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "rexCompactRoomScale"
    )
    val isLive = room.badgeText.equals("LIVE", ignoreCase = true) || room.badgeText.equals("HOT", ignoreCase = true)
    val totalCount = room.speakingCount + room.listeningCount

    RexGlassSurface(
        cornerRadius = 24.dp,
        accentRim = isLive,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .scale(scale)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onJoin()
                }
            )
            .testTag("room_card_${room.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Artwork thumbnail tile with subtle badge
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(room.bgGradient)
                    .border(0.8.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (room.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = room.imageUrl,
                        contentDescription = room.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.30f))
                    )
                }
                if (isLive) {
                    SpeakingWaveform(modifier = Modifier.height(18.dp))
                } else if (room.flagCode.isNotBlank()) {
                    CircleFlag(
                        countryCode = room.flagCode,
                        allowProgramming = false,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (room.badgeText.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(room.badgeColor.copy(alpha = if (funkyColors.isDark) 0.24f else 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = room.badgeText,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black,
                                color = if (funkyColors.isDark) Color.White else room.badgeColor
                            )
                        }
                    }
                    if (room.language.isNotBlank()) {
                        Text(
                            text = room.language,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.inkAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Text(
                    text = room.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RexAvatarStack(avatars = room.avatars, avatarSize = 20.dp)
                    Text(
                        text = "${room.speakingCount} speaking · $totalCount total",
                        style = TextStyle(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum"
                        ),
                        color = funkyColors.mute,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(
                        if (funkyColors.isDark) Color.White.copy(alpha = 0.10f)
                        else funkyColors.soft
                    )
                    .border(
                        0.8.dp,
                        if (funkyColors.isDark) Color.White.copy(alpha = 0.18f) else funkyColors.line,
                        RoundedCornerShape(100.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Join",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
            }
        }
    }
}

@Composable
private fun RexAvatarStack(
    avatars: List<String>,
    avatarSize: Dp = 24.dp
) {
    val funkyColors = LocalFunkyColors.current
    val shown = remember(avatars) { avatars.take(3) }
    if (shown.isEmpty()) return
    val overlap = avatarSize * 0.34f
    val totalWidth = avatarSize + (avatarSize - overlap) * (shown.size - 1)
    Box(modifier = Modifier.width(totalWidth).height(avatarSize)) {
        shown.forEachIndexed { idx, url ->
            Box(
                modifier = Modifier
                    .offset(x = (avatarSize - overlap) * idx)
                    .size(avatarSize)
                    .clip(CircleShape)
                    .background(funkyColors.surface)
                    .border(1.5.dp, Color.White.copy(alpha = 0.65f), CircleShape)
            ) {
                UserAvatarImage(
                    avatarUrl = url,
                    contentDescription = "Speaker",
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun RexPressPillButton(
    text: String,
    onClick: () -> Unit,
    testTag: String,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val funkyColors = LocalFunkyColors.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "rexPillScale"
    )
    Box(
        modifier = Modifier
            .scale(scale)
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(100.dp))
            .background(
                if (funkyColors.isDark) Color.White.copy(alpha = 0.10f)
                else funkyColors.surface
            )
            .border(
                0.8.dp,
                if (funkyColors.isDark) Color.White.copy(alpha = 0.20f) else funkyColors.line,
                RoundedCornerShape(100.dp)
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            leadingIcon?.invoke()
            Text(
                text = text,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.ink
            )
        }
    }
}

@Composable
private fun RexEmptyRoomsCard(
    hasAnyRooms: Boolean,
    isOnline: Boolean,
    onCreateRoom: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    RexGlassSurface(
        cornerRadius = 26.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_search_off),
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = funkyColors.mute.copy(alpha = 0.7f)
            )
            Text(
                text = if (!hasAnyRooms) "No live rooms right now" else "No matching rooms found",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = funkyColors.ink
            )
            if (!hasAnyRooms) {
                Text(
                    text = if (isOnline) "Start the first voice circle for today." else "Connect to the internet to join or host rooms.",
                    fontSize = 13.sp,
                    color = funkyColors.mute
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onCreateRoom,
                    enabled = isOnline,
                    shape = RoundedCornerShape(100.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = funkyColors.mango,
                        contentColor = funkyColors.onMango,
                        disabledContainerColor = funkyColors.soft,
                        disabledContentColor = funkyColors.mute
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("home_empty_create_room_button")
                ) {
                    Text("Create Room", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}
