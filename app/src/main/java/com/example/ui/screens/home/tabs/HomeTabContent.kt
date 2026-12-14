package com.example.ui.screens.home.tabs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.UserProfile
import com.example.repository.DailyMissionsState
import com.example.repository.LanguagePassState
import com.example.repository.MissionsAndPassParser
import com.example.repository.MissionsAndPassRepository
import com.example.stories.StoriesKitMapper
import com.example.ui.components.FriendlyErrorRetryCard
import com.example.ui.components.HomeFeedSkeleton
import com.example.ui.screens.gamification.DailyMissionsCard
import com.example.ui.screens.home.components.*
import com.example.ui.screens.home.models.CustomRoom
import com.example.ui.screens.home.models.FollowedFriend
import com.example.ui.stories.StoriesRow
import com.example.ui.theme.LocalFunkyColors
import com.example.util.UiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeTabContent(
    currentUserProfile: UserProfile,
    activeFriendsList: List<FollowedFriend>,
    roomsList: List<CustomRoom>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedLanguageFilters: Set<String>,
    onLanguageSelected: (String) -> Unit,
    filterSpeakOrLearnMode: String = "They speak",
    filterOnlyLive: Boolean,
    filterByLevel: String,
    selectedSortOption: String,
    hasActiveEvents: Boolean = false,
    onOpenEvents: () -> Unit,
    onOpenNotifications: () -> Unit = {},
    onOpenChests: () -> Unit = {},
    onOpenLeaderboard: () -> Unit = {},
    onOpenSpinOffers: () -> Unit = {},
    onCreateRoom: () -> Unit,
    onJoinWithCode: () -> Unit,
    onOpenFilter: () -> Unit,
    onJoinRoom: (CustomRoom) -> Unit,
    homeUiState: UiState<Unit> = UiState.Content(Unit),
    isOnline: Boolean = true,
    homeLoadError: String? = null,
    onRetryLoad: () -> Unit = {},
    onFriendClick: (FollowedFriend) -> Unit = {},
    onOpenLanguagePass: () -> Unit = {},
    storyAuthors: List<com.example.stories.StoryAuthor> = emptyList(),
    userNotes: List<com.example.stories.UserNote> = emptyList(),
    hubAvailability: com.example.hub.HubAvailability = com.example.hub.HubAvailability.Unavailable,
    onOpenStoryViewer: (String) -> Unit = {},
    onOpenCreateStory: () -> Unit = {},
    onOpenNoteEditor: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val funkyColors = LocalFunkyColors.current
    val uiExperiments = com.example.ui.theme.LocalUiExperiments.current
    val missionsState by MissionsAndPassRepository.missionsState.collectAsState()
    val missionsLoading by MissionsAndPassRepository.missionsLoading.collectAsState()
    val missionsError by MissionsAndPassRepository.missionsError.collectAsState()
    val claimingMissionCodes by MissionsAndPassRepository.claimingMissionCodes.collectAsState()
    val passState by MissionsAndPassRepository.passState.collectAsState()
    val chipSelectedLanguage = when (selectedLanguageFilters.size) {
        0 -> "All"
        1 -> selectedLanguageFilters.first()
        else -> ""
    }

    androidx.compose.runtime.LaunchedEffect(roomsList, activeFriendsList) {
        val ids = buildList {
            activeFriendsList.forEach { if (it.id.isNotBlank()) add(it.id) }
            roomsList.forEach { room ->
                if (room.hostId.isNotBlank()) add(room.hostId)
                addAll(room.avatarUserIds)
            }
        }
        if (ids.isNotEmpty()) {
            com.example.repository.LevelRepository.prefetchLevels(context, ids)
        }
    }

    var showMissionsSheet by remember { mutableStateOf(false) }

    val friendOverrides = remember(activeFriendsList) {
        activeFriendsList
            .filter { it.id.isNotBlank() }
            .associate { it.id to (it.name to it.avatarUrl) }
    }
    val storyTiles = remember(
        currentUserProfile.uid,
        currentUserProfile.displayName,
        currentUserProfile.username,
        currentUserProfile.avatar,
        storyAuthors,
        userNotes,
        friendOverrides
    ) {
        StoriesKitMapper.buildStoryTiles(
            currentUid = currentUserProfile.uid,
            selfName = currentUserProfile.displayName?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.username?.takeIf { it.isNotBlank() }
                ?: "You",
            selfAvatar = currentUserProfile.avatar,
            authors = storyAuthors,
            notes = userNotes,
            friendOverrides = friendOverrides
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        // 1. BRAND HEADER & CREATION PILL
        item {
            HomeHeader(
                hasActiveEvents = hasActiveEvents,
                isOnline = isOnline,
                onOpenEvents = onOpenEvents,
                onOpenNotifications = onOpenNotifications,
                onOpenChests = onOpenChests,
                onCreateRoom = onCreateRoom,
                onJoinWithCode = onJoinWithCode
            )
        }

        // 2. GREETING + LEADERBOARD/SPIN CHIPS
        item {
            HomeGreetingCard(
                currentUserProfile = currentUserProfile,
                onOpenLeaderboard = if (uiExperiments.useModernHome) onOpenLeaderboard else null,
                onOpenSpinOffers = if (uiExperiments.useModernHome) onOpenSpinOffers else null
            )
        }

        if (!uiExperiments.useModernHome) {
            item {
                HomeQuickAccessStrip(
                    onOpenLeaderboard = onOpenLeaderboard,
                    onOpenSpinOffers = onOpenSpinOffers
                )
            }
        }

        // 3. STORIES ROW (104 dp, no header, plain circular photos + ring outside)
        if (storyTiles.isNotEmpty()) {
            item {
                StoriesRow(
                    tiles = storyTiles,
                    onOpen = { tile ->
                        if (tile.hasStory) {
                            onOpenStoryViewer(tile.uid)
                        } else if (!tile.isMe) {
                            val matchedFriend = activeFriendsList.firstOrNull { it.id == tile.uid }
                                ?: FollowedFriend(
                                    id = tile.uid,
                                    name = tile.name,
                                    avatarUrl = tile.avatarUrl.orEmpty(),
                                    flagCode = "",
                                    isSpeaking = false,
                                    statusText = "",
                                    isOnline = false
                                )
                            onFriendClick(matchedFriend)
                        }
                    },
                    onAddStory = onOpenCreateStory,
                    onEditNote = onOpenNoteEditor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .testTag("home_stories_row")
                )
            }
        }

        // 4. MERGED 64 dp TODAY'S MISSIONS + SEASON STRIP
        item {
            CompactMissionsAndSeasonStrip(
                missionsState = missionsState,
                missionsLoading = missionsLoading,
                missionsError = missionsError,
                passState = passState,
                onOpenMissions = { showMissionsSheet = true },
                onOpenSeason = onOpenLanguagePass
            )
        }

        // 5. FRIENDS ROW (56 dp avatars, frames & flags kept, no story rings)
        item {
            ActiveFriendsRow(
                activeFriendsList = activeFriendsList,
                onFriendClick = onFriendClick
            )
        }

        // 6. SEARCH & FILTER ROW
        item {
            HomeSearchBar(
                searchQuery = searchQuery,
                onSearchQueryChange = onSearchQueryChange,
                onOpenFilter = onOpenFilter
            )
        }

        // 4. LANGUAGE CATEGORIES HORIZONTAL PILLS ROW
        item {
            LanguageFilterChips(
                selectedLanguageFilter = chipSelectedLanguage,
                selectedLanguages = selectedLanguageFilters,
                onLanguageSelected = onLanguageSelected
            )
        }

        if (!homeLoadError.isNullOrBlank() && roomsList.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = funkyColors.surface,
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("home_offline_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_alert),
                                contentDescription = "Connection status",
                                tint = funkyColors.inkAccent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = homeLoadError,
                                color = funkyColors.ink,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Button(
                            onClick = onRetryLoad,
                            enabled = isOnline,
                            shape = RoundedCornerShape(12.dp),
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
                            Text(
                                text = "Retry",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 5. HIGH-FIDELITY ACTIVE ROOM CARDS LIST
        val filteredRooms = roomsList.filter { room ->
            val matchesLang = if (selectedLanguageFilters.isEmpty()) {
                true
            } else if (filterSpeakOrLearnMode == "They're learning") {
                selectedLanguageFilters.any { targetLang ->
                    room.hostLearningLanguages.any { it.equals(targetLang, ignoreCase = true) } ||
                        room.language.equals(targetLang, ignoreCase = true) ||
                        room.subtitle.contains(targetLang, ignoreCase = true) ||
                        room.title.contains(targetLang, ignoreCase = true)
                }
            } else {
                selectedLanguageFilters.any { targetLang ->
                    room.language.equals(targetLang, ignoreCase = true) ||
                        room.hostNativeLanguages.any { it.equals(targetLang, ignoreCase = true) }
                }
            }
            val matchesQuery = searchQuery.isBlank() ||
                room.title.contains(searchQuery, ignoreCase = true) ||
                room.subtitle.contains(searchQuery, ignoreCase = true) ||
                room.language.contains(searchQuery, ignoreCase = true)
            val matchesLive = !filterOnlyLive || room.badgeText == "LIVE"
            val matchesLevel = when (filterByLevel) {
                "All", "All Levels" -> true
                "Beginner" -> room.tag.contains("Beginner", ignoreCase = true) ||
                    room.subtitle.contains("Beginner", ignoreCase = true) ||
                    room.title.contains("Beginner", ignoreCase = true)
                "Intermediate" -> room.tag.contains("Intermediate", ignoreCase = true) ||
                    room.subtitle.contains("Intermediate", ignoreCase = true) ||
                    room.title.contains("Intermediate", ignoreCase = true)
                "Advanced" -> room.tag.contains("Advanced", ignoreCase = true) ||
                    room.subtitle.contains("Advanced", ignoreCase = true) ||
                    room.title.contains("Advanced", ignoreCase = true) ||
                    room.tag.contains("Fluent", ignoreCase = true) ||
                    room.title.contains("Idioms", ignoreCase = true) ||
                    room.tag.contains("hospitality", ignoreCase = true)
                else -> true
            }
            matchesLang && matchesQuery && matchesLive && matchesLevel
        }.sortedWith(
            when (selectedSortOption) {
                "Popular" -> compareByDescending { it.speakingCount + it.listeningCount }
                "Most Listeners" -> compareByDescending { it.listeningCount }
                else -> compareBy { it.id }
            }
        )

        when {
            homeUiState is UiState.Loading && roomsList.isEmpty() -> {
                item {
                    HomeFeedSkeleton(modifier = Modifier.testTag("home_feed_skeleton"))
                }
            }
            homeUiState is UiState.Error && roomsList.isEmpty() -> {
                item {
                    FriendlyErrorRetryCard(
                        message = homeUiState.message,
                        onRetry = onRetryLoad,
                        isOnline = isOnline,
                        testTagPrefix = "home",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
                    )
                }
            }
            filteredRooms.isEmpty() -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_search_off),
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = funkyColors.mute.copy(alpha = 0.65f)
                            )
                            Text(
                                text = if (roomsList.isEmpty()) "No live rooms right now" else "No matching rooms found",
                                fontWeight = FontWeight.SemiBold,
                                color = funkyColors.ink
                            )
                            if (roomsList.isEmpty()) {
                                Text(
                                    text = if (isOnline) "Be the first to start a voice circle!" else "Connect to the internet to join or create live rooms.",
                                    fontSize = 13.sp,
                                    color = funkyColors.mute
                                )
                                Button(
                                    onClick = onCreateRoom,
                                    enabled = isOnline,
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
                                    Text("Create Room", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                itemsIndexed(filteredRooms) { index, room ->
                    LiveVoiceRoomCard(
                        room = room,
                        index = index,
                        onJoin = { onJoinRoom(room) }
                    )
                }
            }
        }
    }

    if (showMissionsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMissionsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = funkyColors.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 18.dp)
            ) {
                DailyMissionsCard(
                    missionsState = missionsState,
                    isLoading = missionsLoading,
                    errorMessage = missionsError,
                    claimingCodes = claimingMissionCodes,
                    forceExpanded = true,
                    onClaimMission = { mission ->
                        scope.launch {
                            val outcome = MissionsAndPassRepository.claimMission(context, mission.code)
                            if (outcome.ok) {
                                val msg = if (outcome.passXp > 0) {
                                    "+${outcome.xp} XP · +${outcome.passXp} Pass XP"
                                } else {
                                    "+${outcome.xp} XP"
                                }
                                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                            } else if (!outcome.errorCode.equals("not_completed", ignoreCase = true)) {
                                android.widget.Toast.makeText(
                                    context,
                                    MissionsAndPassParser.genericClaimErrorMessage(),
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    onRetry = {
                        scope.launch {
                            MissionsAndPassRepository.refreshDailyMissions(context)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun CompactMissionsAndSeasonStrip(
    missionsState: DailyMissionsState?,
    missionsLoading: Boolean,
    missionsError: String?,
    passState: LanguagePassState?,
    onOpenMissions: () -> Unit,
    onOpenSeason: () -> Unit
) {
    val showMissions = missionsState != null || missionsLoading || !missionsError.isNullOrBlank()
    val showSeason = passState?.active == true
    if (!showMissions && !showSeason) return

    val funkyColors = LocalFunkyColors.current

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (funkyColors.isMinimalGradient) funkyColors.glassSurfaceColor() else funkyColors.surface,
        border = BorderStroke(1.dp, funkyColors.line),
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 4.dp)
            .height(64.dp)
            .testTag("compact_missions_season_strip")
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showMissions) {
                val total = (missionsState?.missions?.size ?: 0).coerceAtLeast(1)
                val done = missionsState?.completedCount ?: 0
                val claimable = missionsState?.claimableCount ?: 0
                val progress = if (missionsState != null) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                val chipText = when {
                    claimable > 0 -> stringResource(R.string.home_ready_chip_format, claimable)
                    missionsState != null -> "$done/$total"
                    !missionsError.isNullOrBlank() -> stringResource(R.string.retry)
                    else -> "…"
                }
                val isReadyChip = claimable > 0

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(onClick = onOpenMissions)
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                        .testTag("compact_missions_strip_btn"),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.daily_missions_title),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = if (isReadyChip) funkyColors.ok else funkyColors.soft
                        ) {
                            Text(
                                text = chipText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isReadyChip) Color.White else funkyColors.ink,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(funkyColors.line.copy(alpha = 0.45f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress)
                                .clip(CircleShape)
                                .background(funkyColors.accentBrush())
                        )
                    }
                }
            }

            if (showMissions && showSeason) {
                VerticalDivider(
                    thickness = 1.dp,
                    color = funkyColors.line.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxHeight(0.60f)
                )
            }

            if (showSeason && passState != null) {
                val season = passState.season
                val seasonTitle = season?.title?.takeIf { it.isNotBlank() }
                    ?: season?.language?.takeIf { it.isNotBlank() }?.let { "$it Season" }
                    ?: stringResource(R.string.language_pass_title)
                val readyCount = passState.claimableCount
                val chipText = if (readyCount > 0) {
                    stringResource(R.string.home_ready_chip_format, readyCount)
                } else {
                    "T${passState.tier}/${passState.maxTier}"
                }
                val isReadyChip = readyCount > 0

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(onClick = onOpenSeason)
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                        .testTag("compact_season_strip_btn"),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = seasonTitle,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = if (isReadyChip) funkyColors.ok else funkyColors.soft
                        ) {
                            Text(
                                text = chipText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isReadyChip) Color.White else funkyColors.ink,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(funkyColors.line.copy(alpha = 0.45f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(passState.tierProgressFraction)
                                .clip(CircleShape)
                                .background(funkyColors.accentBrush())
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeQuickAccessStrip(
    onOpenLeaderboard: () -> Unit,
    onOpenSpinOffers: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            onClick = onOpenLeaderboard,
            shape = RoundedCornerShape(20.dp),
            color = funkyColors.surface,
            border = BorderStroke(1.dp, funkyColors.line),
            shadowElevation = 1.dp,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 66.dp)
                .testTag("home_leaderboard_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = funkyColors.mango.copy(alpha = 0.16f),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_crown_filled),
                            contentDescription = "Live Leaderboard",
                            tint = funkyColors.mango,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "Leaderboard",
                            color = funkyColors.ink,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = androidx.compose.ui.graphics.Color(0xFF22C55E).copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "LIVE",
                                color = androidx.compose.ui.graphics.Color(0xFF16A34A),
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = "Voice · Popular · Logins",
                        color = funkyColors.mute,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        Surface(
            onClick = onOpenSpinOffers,
            shape = RoundedCornerShape(20.dp),
            color = funkyColors.surface,
            border = BorderStroke(1.dp, funkyColors.line),
            shadowElevation = 1.dp,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 66.dp)
                .testTag("home_spin_offers_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = funkyColors.soft,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_gift),
                            contentDescription = "Special Offers Spin",
                            tint = funkyColors.mango,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "Spin Offers",
                            color = funkyColors.ink,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = funkyColors.soft
                        ) {
                            Text(
                                text = "SOON",
                                color = funkyColors.mango,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = "Coin Discounts",
                        color = funkyColors.mute,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
