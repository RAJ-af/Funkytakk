package com.example.ui.screens.leaderboard

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.UserProfile
import com.example.leaderboard.LeaderboardBoard
import com.example.leaderboard.LeaderboardBoardResult
import com.example.leaderboard.LeaderboardEntry
import com.example.leaderboard.LeaderboardRepository
import com.example.store.CosmeticsConfigParser
import com.example.store.CosmeticsManager
import com.example.store.DecoratedUserName
import com.example.ui.components.PresenceAvatar
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaderboardScreen(
    supabaseProfiles: List<UserProfile>,
    onBack: () -> Unit,
    onOpenUserProfile: (LeaderboardEntry) -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val scope = rememberCoroutineScope()

    var boards by remember { mutableStateOf<List<LeaderboardBoard>>(emptyList()) }
    var selectedBoardId by remember { mutableStateOf<Long?>(null) }
    var entriesByBoardId by remember { mutableStateOf<Map<Long, List<LeaderboardEntry>>>(emptyMap()) }
    var isLoadingBoards by remember { mutableStateOf(true) }
    var isLoadingBoardRows by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    BackHandler(onBack = onBack)

    suspend fun loadBoardRows(
        boardId: Long,
        forceRefresh: Boolean,
        isPullRefresh: Boolean = false
    ) {
        if (isPullRefresh) {
            isRefreshing = true
        } else if (entriesByBoardId[boardId] == null) {
            isLoadingBoardRows = true
        }

        LeaderboardRepository.fetchLeaderboard(
            context = context,
            boardId = boardId,
            limit = 50,
            cachedProfiles = supabaseProfiles,
            forceRefresh = forceRefresh
        ).onSuccess { result ->
            when (result) {
                is LeaderboardBoardResult.Success -> {
                    entriesByBoardId = entriesByBoardId + (boardId to result.rows)
                    errorMessage = null
                    isLoadingBoardRows = false
                    isRefreshing = false
                }
                is LeaderboardBoardResult.BoardNotFound -> {
                    // Tab was switched off on the server: reload tabs and select a valid board
                    LeaderboardRepository.fetchBoards(context = context, forceRefresh = true)
                        .onSuccess { freshBoards ->
                            boards = freshBoards
                            val nextBoardId = freshBoards.firstOrNull()?.id
                            selectedBoardId = nextBoardId
                            if (nextBoardId != null) {
                                LeaderboardRepository.fetchLeaderboard(
                                    context = context,
                                    boardId = nextBoardId,
                                    limit = 50,
                                    cachedProfiles = supabaseProfiles,
                                    forceRefresh = true
                                ).onSuccess { nextResult ->
                                    if (nextResult is LeaderboardBoardResult.Success) {
                                        entriesByBoardId = entriesByBoardId + (nextBoardId to nextResult.rows)
                                        errorMessage = null
                                    }
                                }.onFailure { err ->
                                    errorMessage = err.message ?: "Unable to load leaderboard."
                                }
                            } else {
                                errorMessage = null
                            }
                            isLoadingBoardRows = false
                            isRefreshing = false
                        }
                        .onFailure { err ->
                            errorMessage = err.message ?: "Unable to load leaderboard."
                            isLoadingBoardRows = false
                            isRefreshing = false
                        }
                }
            }
        }.onFailure { err ->
            errorMessage = err.message ?: "Could not load leaderboard."
            isLoadingBoardRows = false
            isRefreshing = false
        }
    }

    suspend fun reloadAll(forceRefresh: Boolean, isPullRefresh: Boolean = false) {
        if (isPullRefresh) {
            isRefreshing = true
        } else if (boards.isEmpty()) {
            isLoadingBoards = true
        }

        LeaderboardRepository.fetchBoards(
            context = context,
            forceRefresh = forceRefresh
        ).onSuccess { loadedBoards ->
            boards = loadedBoards
            isLoadingBoards = false
            val targetId = selectedBoardId?.takeIf { cur -> loadedBoards.any { it.id == cur } }
                ?: loadedBoards.firstOrNull()?.id
            selectedBoardId = targetId
            if (targetId != null) {
                loadBoardRows(boardId = targetId, forceRefresh = forceRefresh, isPullRefresh = isPullRefresh)
            } else {
                errorMessage = null
                isLoadingBoardRows = false
                isRefreshing = false
            }
        }.onFailure { err ->
            isLoadingBoards = false
            isLoadingBoardRows = false
            isRefreshing = false
            errorMessage = err.message ?: "Could not load leaderboard."
        }
    }

    LaunchedEffect(Unit) {
        reloadAll(forceRefresh = false)
    }

    LaunchedEffect(selectedBoardId) {
        val boardId = selectedBoardId ?: return@LaunchedEffect
        loadBoardRows(boardId = boardId, forceRefresh = false)
    }

    val currentEntries = remember(selectedBoardId, entriesByBoardId) {
        val id = selectedBoardId ?: return@remember emptyList()
        entriesByBoardId[id].orEmpty()
    }

    LaunchedEffect(currentEntries) {
        val uids = currentEntries.map { it.userId }.filter { it.isNotBlank() }.distinct()
        if (uids.isNotEmpty()) {
            com.example.repository.LevelRepository.prefetchLevels(context, uids)
            try {
                CosmeticsManager.batchFetchUserCosmetics(context, uids)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
        }
    }

    val firstEntry = currentEntries.getOrNull(0)
    val secondEntry = currentEntries.getOrNull(1)
    val thirdEntry = currentEntries.getOrNull(2)
    val restEntries = remember(currentEntries) {
        if (currentEntries.size > 3) currentEntries.drop(3) else emptyList()
    }

    val stageTopBg = if (funkyColors.isDark) Color(0xFF1E1711) else Color(0xFF2B2017)
    val stageBottomBg = if (funkyColors.isDark) Color(0xFF140F0B) else Color(0xFF1C140E)

    val livePulse by rememberInfiniteTransition(label = "livePulse").animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "liveDotAlpha"
    )

    val pullToRefreshState = rememberPullToRefreshState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(colors = listOf(stageTopBg, stageBottomBg))
            )
    ) {
        // Warm Mango stage spotlight behind #1 podium
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        funkyColors.mango.copy(alpha = 0.24f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.28f),
                    radius = size.width * 0.65f
                ),
                radius = size.width * 0.65f,
                center = Offset(size.width * 0.5f, size.height * 0.28f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Top Bar: Back Button + Centered Title + Live Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("leaderboard_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_back),
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Text(
                    text = "Leaderboard",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp
                )

                Surface(
                    onClick = {
                        scope.launch {
                            reloadAll(forceRefresh = true, isPullRefresh = true)
                        }
                    },
                    shape = RoundedCornerShape(99.dp),
                    color = Color(0xFF22C55E).copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, Color(0xFF22C55E).copy(alpha = 0.45f)),
                    modifier = Modifier
                        .height(34.dp)
                        .testTag("leaderboard_live_refresh_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .alpha(livePulse)
                                .clip(CircleShape)
                                .background(Color(0xFF4ADE80))
                        )
                        Text(
                            text = "LIVE",
                            color = Color(0xFF86EFAC),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp
                        )
                    }
                }
            }

            // Server-driven Category Pills (scrollable horizontally, any number/titles)
            if (boards.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    boards.forEach { board ->
                        val isSelected = selectedBoardId == board.id
                        Surface(
                            onClick = { selectedBoardId = board.id },
                            shape = RoundedCornerShape(99.dp),
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.10f),
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) Color.White else Color.White.copy(alpha = 0.20f)
                            ),
                            modifier = Modifier
                                .height(40.dp)
                                .testTag("leaderboard_tab_${board.id}")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = board.title,
                                    color = if (isSelected) Color(0xFF231910) else Color.White.copy(alpha = 0.90f),
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    scope.launch {
                        val currentId = selectedBoardId
                        if (currentId != null && boards.isNotEmpty()) {
                            loadBoardRows(boardId = currentId, forceRefresh = true, isPullRefresh = true)
                        } else {
                            reloadAll(forceRefresh = true, isPullRefresh = true)
                        }
                    }
                },
                state = pullToRefreshState,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullToRefreshState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                        containerColor = funkyColors.surface,
                        color = funkyColors.mango
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    (isLoadingBoards || (isLoadingBoardRows && currentEntries.isEmpty())) -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = funkyColors.mango)
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Loading leaderboard...",
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    errorMessage != null && currentEntries.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = errorMessage ?: "Unable to load leaderboard.",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = { scope.launch { reloadAll(forceRefresh = true) } },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = funkyColors.mango,
                                        contentColor = funkyColors.onMango
                                    ),
                                    shape = RoundedCornerShape(99.dp)
                                ) {
                                    Text("Retry", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    boards.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Surface(
                                    shape = CircleShape,
                                    color = funkyColors.mango.copy(alpha = 0.16f),
                                    modifier = Modifier.size(64.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_crown_filled),
                                            contentDescription = null,
                                            tint = funkyColors.mango,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = "Leaderboard is not available right now.",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = { scope.launch { reloadAll(forceRefresh = true) } },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = funkyColors.mango,
                                        contentColor = funkyColors.onMango
                                    ),
                                    shape = RoundedCornerShape(99.dp)
                                ) {
                                    Text("Refresh", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    currentEntries.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Surface(
                                    shape = CircleShape,
                                    color = funkyColors.mango.copy(alpha = 0.16f),
                                    modifier = Modifier.size(64.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_crown_filled),
                                            contentDescription = null,
                                            tint = funkyColors.mango,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = "No entries on this board yet",
                                    color = Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Pull down or tap Refresh to check again.",
                                    color = Color.White.copy(alpha = 0.70f),
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = {
                                        val id = selectedBoardId
                                        if (id != null) {
                                            scope.launch { loadBoardRows(id, forceRefresh = true) }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = funkyColors.mango,
                                        contentColor = funkyColors.onMango
                                    ),
                                    shape = RoundedCornerShape(99.dp)
                                ) {
                                    Text("Refresh", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    else -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // -----------------------------------------------------
                            // TOP 3 PODIUM STAGE (Only renders places that exist)
                            // -----------------------------------------------------
                            val hasAllThree = firstEntry != null && secondEntry != null && thirdEntry != null
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 6.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                            ) {
                                if (secondEntry != null) {
                                    PodiumSlot(
                                        entry = secondEntry,
                                        pedestalHeight = 86.dp,
                                        ringColor = Color(0xFFD6DCE8),
                                        badgeColor = Color(0xFFCBD5E1),
                                        badgeTextColor = Color(0xFF1E293B),
                                        isChampion = false,
                                        onClick = { onOpenUserProfile(secondEntry) },
                                        modifier = if (hasAllThree) Modifier.weight(1f) else Modifier.widthIn(min = 104.dp, max = 132.dp)
                                    )
                                }
                                if (firstEntry != null) {
                                    PodiumSlot(
                                        entry = firstEntry,
                                        pedestalHeight = 114.dp,
                                        ringColor = funkyColors.mango,
                                        badgeColor = funkyColors.mango,
                                        badgeTextColor = funkyColors.onMango,
                                        isChampion = true,
                                        onClick = { onOpenUserProfile(firstEntry) },
                                        modifier = if (hasAllThree) Modifier.weight(1.08f) else Modifier.widthIn(min = 112.dp, max = 144.dp)
                                    )
                                }
                                if (thirdEntry != null) {
                                    PodiumSlot(
                                        entry = thirdEntry,
                                        pedestalHeight = 68.dp,
                                        ringColor = Color(0xFFD97736),
                                        badgeColor = Color(0xFFD97736),
                                        badgeTextColor = Color.White,
                                        isChampion = false,
                                        onClick = { onOpenUserProfile(thirdEntry) },
                                        modifier = if (hasAllThree) Modifier.weight(1f) else Modifier.widthIn(min = 104.dp, max = 132.dp)
                                    )
                                }
                            }

                            // -----------------------------------------------------
                            // ROUNDED BOTTOM SHEET STARTING AT RANK 4+
                            // -----------------------------------------------------
                            Surface(
                                color = funkyColors.bg,
                                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .navigationBarsPadding()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp, bottom = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(42.dp)
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(99.dp))
                                                .background(funkyColors.line)
                                        )
                                    }

                                    if (restEntries.isEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(24.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Top ${currentEntries.size} leaders shown on the podium above.",
                                                color = funkyColors.mute,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(
                                                restEntries,
                                                key = { "${selectedBoardId}_${it.rank}_${it.userId}" }
                                            ) { entry ->
                                                LeaderboardListRow(
                                                    entry = entry,
                                                    onClick = { onOpenUserProfile(entry) }
                                                )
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
    }
}

@Composable
private fun PodiumSlot(
    entry: LeaderboardEntry,
    pedestalHeight: Dp,
    ringColor: Color,
    badgeColor: Color,
    badgeTextColor: Color,
    isChampion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    val userCosmeticsMap by CosmeticsManager.userCosmeticsMap.collectAsState()
    val hasCosmeticFrame = remember(entry.userId, userCosmeticsMap) {
        val row = userCosmeticsMap[entry.userId] ?: CosmeticsManager.getCachedCosmetics(entry.userId)
        val rawConfig = row?.avatar_frame?.config
        if (rawConfig != null) {
            runCatching { CosmeticsConfigParser.parseAvatarFrame(rawConfig) }.getOrNull() != null
        } else {
            false
        }
    }
    val avatarSize = if (isChampion) 70.dp else 58.dp
    val slotSize = if (isChampion) 78.dp else 66.dp

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (isChampion) {
            Icon(
                painter = painterResource(id = R.drawable.ic_crown_filled),
                contentDescription = "First place crown",
                tint = funkyColors.mango,
                modifier = Modifier
                    .size(26.dp)
                    .offset(y = if (hasCosmeticFrame) (-4).dp else 2.dp)
            )
            if (hasCosmeticFrame) {
                Spacer(modifier = Modifier.height(4.dp))
            }
        } else {
            Spacer(modifier = Modifier.height(16.dp))
        }

        Box(
            modifier = Modifier
                .size(slotSize)
                .clickable(onClick = onClick)
                .testTag("leaderboard_podium_rank_${entry.rank}"),
            contentAlignment = Alignment.Center
        ) {
            if (!hasCosmeticFrame) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .border(2.5.dp, ringColor, CircleShape)
                )
            }

            PresenceAvatar(
                avatarUrl = entry.avatarUrl.ifBlank { null },
                size = avatarSize,
                userId = entry.userId,
                enableFrameAnimation = true,
                reserveOuterSpace = false,
                countryCode = entry.countryCode.takeIf { it.isNotBlank() },
                isOnline = entry.isOnline
            )

            // Circular rank badge (rank strictly from server)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .zIndex(10f)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
                    .border(1.5.dp, Color(0xFF1F160F), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${entry.rank}",
                    color = badgeTextColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }

        Spacer(modifier = Modifier.height(if (hasCosmeticFrame) 10.dp else 6.dp))

        DecoratedUserName(
            userId = entry.userId,
            name = entry.displayName,
            fontSize = if (isChampion) 14.sp else 13.sp,
            fontWeight = FontWeight.ExtraBold,
            defaultColor = if (isChampion) funkyColors.mango else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (entry.username.isNotBlank()) {
            Text(
                text = "@${entry.username}",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Surface(
            shape = RoundedCornerShape(99.dp),
            color = Color.White.copy(alpha = 0.14f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(funkyColors.mango)
                )
                Text(
                    text = "${entry.score}",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Architectural Podium Block with Big Rank Numeral
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(pedestalHeight)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .background(
                    Brush.verticalGradient(
                        colors = if (isChampion) {
                            listOf(
                                funkyColors.mango.copy(alpha = 0.42f),
                                Color(0xFF3A2B1D).copy(alpha = 0.70f)
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = 0.24f),
                                Color.White.copy(alpha = 0.08f)
                            )
                        }
                    )
                )
                .border(
                    width = 1.dp,
                    color = if (isChampion) funkyColors.mango.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${entry.rank}",
                color = Color.White.copy(alpha = 0.92f),
                fontSize = if (isChampion) 46.sp else 36.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
private fun LeaderboardListRow(
    entry: LeaderboardEntry,
    onClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("leaderboard_row_${entry.rank}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Large rank numeral on left (from server)
        Text(
            text = "${entry.rank}",
            color = funkyColors.mute.copy(alpha = 0.65f),
            fontSize = 28.sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(44.dp)
        )

        Spacer(modifier = Modifier.width(6.dp))

        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(20.dp),
            color = funkyColors.surface,
            border = BorderStroke(1.dp, funkyColors.line),
            shadowElevation = 1.dp,
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PresenceAvatar(
                    avatarUrl = entry.avatarUrl.ifBlank { null },
                    size = 46.dp,
                    userId = entry.userId,
                    enableFrameAnimation = true,
                    countryCode = entry.countryCode.takeIf { it.isNotBlank() },
                    isOnline = entry.isOnline
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DecoratedUserName(
                            userId = entry.userId,
                            name = entry.displayName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            defaultColor = funkyColors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (entry.isVerified) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_verified),
                                contentDescription = "Verified",
                                tint = funkyColors.mango,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    if (entry.username.isNotBlank()) {
                        Text(
                            text = "@${entry.username}",
                            color = funkyColors.mute,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = LeaderboardRepository.formatFollowersCount(entry.followers),
                        color = funkyColors.mute.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = funkyColors.soft
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_star_filled),
                            contentDescription = null,
                            tint = funkyColors.mango,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "${entry.score}",
                            color = funkyColors.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}
