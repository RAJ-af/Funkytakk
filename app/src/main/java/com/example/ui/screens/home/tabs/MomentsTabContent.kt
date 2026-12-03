package com.example.ui.screens.home.tabs

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.MomentDto
import com.example.R
import com.example.moderation.ReportUserDialog
import com.example.repository.MomentRpcException
import com.example.repository.MomentsRepository
import com.example.ui.components.MomentCommentsBottomSheet
import com.example.ui.components.MomentV2Slide
import com.example.ui.components.MomentVideoPlayerDialog
import com.example.ui.screens.post.CreatePostScreen
import com.example.ui.theme.LocalAppDarkTheme
import com.example.ui.theme.LocalFunkyColors
import com.example.util.ToastDeduper
import kotlinx.coroutines.launch

private class MomentTabFeedState(val tabKey: String) {
    val items = mutableStateListOf<MomentDto>()
    var isInitialLoading by mutableStateOf(false)
    var isRefreshing by mutableStateOf(false)
    var isLoadingMore by mutableStateOf(false)
    var hasMore by mutableStateOf(true)
    var nextOffset by mutableIntStateOf(0)
    var errorMessage by mutableStateOf<String?>(null)
    var hasLoadedOnce by mutableStateOf(false)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MomentsTabContent(
    isTabActive: Boolean = true,
    currentUserNativeLanguage: String = "",
    currentUserId: String = "",
    currentUserName: String = "",
    currentUserAvatarUrl: String = "",
    currentUserCountryCode: String = "",
    onCreatePostVisibilityChange: (Boolean) -> Unit = {},
    onStartDirectChat: (userId: String, name: String, avatarUrl: String, countryCode: String) -> Unit = { _, _, _, _ -> }
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val funkyColors = LocalFunkyColors.current
    val isAppDark = LocalAppDarkTheme.current
    val vaultStatus by com.example.crypto.VaultSecurityManager.vaultStatus.collectAsState()
    val bookmarkedIds by com.example.data.SavedMomentsStore.savedIds.collectAsState()
    var showVaultGateDialog by remember { mutableStateOf(false) }
    var pendingBookmarkMoment by remember { mutableStateOf<MomentDto?>(null) }

    LaunchedEffect(vaultStatus) {
        if (vaultStatus == com.example.crypto.VaultStatus.UNLOCKED) {
            com.example.data.SavedMomentsStore.loadIfUnlocked(context)
            val pending = pendingBookmarkMoment
            if (pending != null) {
                pendingBookmarkMoment = null
                showVaultGateDialog = false
                val savedNow = com.example.data.SavedMomentsStore.toggleSave(context, pending)
                if (savedNow != null) {
                    Toast.makeText(
                        context,
                        if (savedNow) "Saved to encrypted bookmarks" else "Removed from Saved Moments",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                showVaultGateDialog = false
            }
        }
    }

    val isOnline by com.example.ui.components.AppNetworkManager.isOnline.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) } // 0: trending, 1: my_language
    val trendingFeed = remember {
        MomentTabFeedState("trending").apply {
            val cached = com.example.data.AppCacheStore.getSync<List<MomentDto>>(
                context = context,
                key = "moments_feed_trending",
                type = com.example.data.AppCacheStore.momentListType()
            )?.data
            if (!cached.isNullOrEmpty()) {
                items.addAll(cached)
                nextOffset = cached.size
            }
        }
    }
    val myLangFeed = remember {
        MomentTabFeedState("my_language").apply {
            val cached = com.example.data.AppCacheStore.getSync<List<MomentDto>>(
                context = context,
                key = "moments_feed_my_language",
                type = com.example.data.AppCacheStore.momentListType()
            )?.data
            if (!cached.isNullOrEmpty()) {
                items.addAll(cached)
                nextOffset = cached.size
            }
        }
    }
    val activeFeed = if (selectedTab == 0) trendingFeed else myLangFeed
    val blockedUserIds by com.example.repository.BlockRepository.blockedUserIds.collectAsState()

    var showCommentsSheet by remember { mutableStateOf(false) }
    var commentsInitialTab by remember { mutableIntStateOf(0) }
    var commentsInitialFixMode by remember { mutableStateOf(false) }
    var activeMomentIdForComments by remember { mutableStateOf<String?>(null) }
    var showCreatePostSheet by remember { mutableStateOf(false) }
    var showSavedMomentsScreen by remember { mutableStateOf(false) }
    var inspectedAuthor by remember { mutableStateOf<com.example.MomentAuthorDto?>(null) }
    var reportingMoment by remember { mutableStateOf<MomentDto?>(null) }
    var activeVideoUrl by remember { mutableStateOf<String?>(null) }
    var isClearScreenMode by remember { mutableStateOf(false) }
    var isVideoMuted by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(isTabActive) {
        if (!isTabActive) {
            isClearScreenMode = false
        }
    }
    LaunchedEffect(showCreatePostSheet, showSavedMomentsScreen, inspectedAuthor, showCommentsSheet) {
        if (showCreatePostSheet || showSavedMomentsScreen || inspectedAuthor != null || showCommentsSheet) {
            isClearScreenMode = false
        }
    }
    LaunchedEffect(showCreatePostSheet, showSavedMomentsScreen, inspectedAuthor, isClearScreenMode) {
        onCreatePostVisibilityChange(
            showCreatePostSheet || showSavedMomentsScreen || inspectedAuthor != null || isClearScreenMode
        )
    }
    BackHandler(
        enabled = isTabActive &&
            isClearScreenMode &&
            !showCreatePostSheet &&
            !showSavedMomentsScreen &&
            inspectedAuthor == null &&
            !showCommentsSheet &&
            reportingMoment == null &&
            !showVaultGateDialog
    ) {
        isClearScreenMode = false
    }
    DisposableEffect(Unit) {
        onDispose { onCreatePostVisibilityChange(false) }
    }

    fun removeMomentEverywhere(momentId: String) {
        trendingFeed.items.removeAll { it.id == momentId }
        myLangFeed.items.removeAll { it.id == momentId }
        if (activeMomentIdForComments == momentId) {
            showCommentsSheet = false
            activeMomentIdForComments = null
        }
    }

    fun updateMomentEverywhere(momentId: String, transform: (MomentDto) -> MomentDto) {
        val tIdx = trendingFeed.items.indexOfFirst { it.id == momentId }
        if (tIdx != -1) trendingFeed.items[tIdx] = transform(trendingFeed.items[tIdx])
        val mIdx = myLangFeed.items.indexOfFirst { it.id == momentId }
        if (mIdx != -1) myLangFeed.items[mIdx] = transform(myLangFeed.items[mIdx])
    }

    fun updateAuthorFollowEverywhere(authorId: String, following: Boolean) {
        for (i in trendingFeed.items.indices) {
            val m = trendingFeed.items[i]
            if (m.author.id == authorId) {
                trendingFeed.items[i] = m.copy(author = m.author.copy(following = following))
            }
        }
        for (i in myLangFeed.items.indices) {
            val m = myLangFeed.items[i]
            if (m.author.id == authorId) {
                myLangFeed.items[i] = m.copy(author = m.author.copy(following = following))
            }
        }
    }

    fun performToggleLike(moment: MomentDto) {
        if (!isOnline) {
            Toast.makeText(context, com.example.util.ErrorMapper.MSG_OFFLINE, Toast.LENGTH_SHORT).show()
            return
        }
        val prevLiked = moment.liked_by_me
        val prevCount = moment.likes_count
        val nextLiked = !prevLiked
        val nextCount = (prevCount + if (nextLiked) 1 else -1).coerceAtLeast(0)
        updateMomentEverywhere(moment.id) {
            it.copy(liked_by_me = nextLiked, likes_count = nextCount)
        }
        coroutineScope.launch {
            MomentsRepository.toggleMomentLike(context, moment.id)
                .onSuccess { resp ->
                    updateMomentEverywhere(moment.id) {
                        it.copy(liked_by_me = resp.liked, likes_count = resp.likes_count)
                    }
                }
                .onFailure { err ->
                    if ((err as? MomentRpcException)?.isNotFound == true) {
                        Toast.makeText(context, err.message, Toast.LENGTH_SHORT).show()
                        removeMomentEverywhere(moment.id)
                    } else {
                        updateMomentEverywhere(moment.id) {
                            it.copy(liked_by_me = prevLiked, likes_count = prevCount)
                        }
                        ToastDeduper.showOnce(
                            context,
                            err.message ?: com.example.util.ErrorMapper.MSG_MOMENTS_RETRY
                        )
                    }
                }
        }
    }

    suspend fun loadFeedPage(feed: MomentTabFeedState, reset: Boolean) {
        if (reset) {
            if (feed.items.isEmpty()) feed.isInitialLoading = true else feed.isRefreshing = true
            feed.errorMessage = null
        } else {
            if (!feed.hasMore || feed.isLoadingMore || feed.isInitialLoading) return
            feed.isLoadingMore = true
        }

        val offset = if (reset) 0 else feed.nextOffset
        val result = com.example.util.StartupTimingTracker.measure("moments_${feed.tabKey}") {
            MomentsRepository.getMomentsFeed(
                context = context,
                tab = feed.tabKey,
                limit = 20,
                offset = offset
            )
        }

        result.onSuccess { page ->
            val authorIds = page.map { it.author.id }.filter { it.isNotBlank() }.distinct()
            if (authorIds.isNotEmpty()) {
                coroutineScope.launch {
                    try {
                        com.example.store.CosmeticsManager.batchFetchUserCosmetics(context, authorIds)
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                }
            }
            if (reset) {
                feed.items.clear()
                feed.items.addAll(page)
                feed.nextOffset = page.size
                com.example.data.AppCacheStore.put(
                    context = context,
                    key = "moments_feed_${feed.tabKey}",
                    value = page,
                    type = com.example.data.AppCacheStore.momentListType()
                )
            } else {
                val existingIds = feed.items.map { it.id }.toHashSet()
                val unique = page.filter { it.id !in existingIds }
                feed.items.addAll(unique)
                feed.nextOffset = offset + page.size
            }
            feed.hasMore = page.size >= 20
            feed.hasLoadedOnce = true
            feed.errorMessage = null
        }.onFailure { err ->
            val msg = com.example.util.ErrorMapper.mapMomentsError(
                throwable = err,
                isOnline = isOnline
            )
            feed.errorMessage = msg
            if (feed.items.isNotEmpty()) {
                com.example.util.ToastDeduper.showOnce(context, msg)
            }
        }

        feed.isInitialLoading = false
        feed.isRefreshing = false
        feed.isLoadingMore = false
    }

    LaunchedEffect(selectedTab) {
        isClearScreenMode = false
        val target = if (selectedTab == 0) trendingFeed else myLangFeed
        if (!target.hasLoadedOnce && !target.isInitialLoading) {
            loadFeedPage(target, reset = true)
        }
    }

    val visibleFeedItems = remember(activeFeed.items.toList(), blockedUserIds) {
        activeFeed.items.filterNot { blockedUserIds.contains(it.author.id) }
    }
    LaunchedEffect(visibleFeedItems.isEmpty()) {
        if (visibleFeedItems.isEmpty()) {
            isClearScreenMode = false
        }
    }
    val verticalPagerState = rememberPagerState(pageCount = { visibleFeedItems.size })
    val isFeedBlockedByOverlay = !isTabActive ||
        showCommentsSheet ||
        showCreatePostSheet ||
        showSavedMomentsScreen ||
        inspectedAuthor != null ||
        reportingMoment != null ||
        activeVideoUrl != null ||
        showVaultGateDialog

    LaunchedEffect(verticalPagerState.currentPage, visibleFeedItems.size, selectedTab) {
        val count = visibleFeedItems.size
        if (count > 0 && verticalPagerState.currentPage >= count - 3 && activeFeed.hasMore) {
            loadFeedPage(activeFeed, reset = false)
        }
    }

    val currentDisplayedMoment = visibleFeedItems.getOrNull(verticalPagerState.currentPage)
    val pullToRefreshState = rememberPullToRefreshState()

    val isCurrentSlideLightCanvas = currentDisplayedMoment != null &&
        currentDisplayedMoment.media.isEmpty() &&
        MomentsRepository.resolveBgPreset(currentDisplayedMoment.bg_key).isDarkText
    val useLightHeaderContrast = !isAppDark && (visibleFeedItems.isEmpty() || isCurrentSlideLightCanvas)
    val headerInk = if (useLightHeaderContrast) funkyColors.ink else Color.White
    val headerMutedInk = if (useLightHeaderContrast) funkyColors.mute else Color.White.copy(alpha = 0.72f)
    val headerBtnBg = if (useLightHeaderContrast) funkyColors.surface else Color.White.copy(alpha = 0.2f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(funkyColors.bg)
    ) {
        PullToRefreshBox(
            isRefreshing = activeFeed.isRefreshing,
            onRefresh = {
                coroutineScope.launch { loadFeedPage(activeFeed, reset = true) }
            },
            state = pullToRefreshState,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullToRefreshState,
                    isRefreshing = activeFeed.isRefreshing,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 100.dp),
                    containerColor = funkyColors.surface,
                    color = funkyColors.mango
                )
            },
            modifier = Modifier.fillMaxSize()
        ) {
            when {
                activeFeed.isInitialLoading && visibleFeedItems.isEmpty() -> {
                    com.example.ui.components.MomentsSkeleton()
                }

                visibleFeedItems.isEmpty() -> {
                    val isErrorState = !activeFeed.errorMessage.isNullOrBlank()
                    if (isErrorState) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            com.example.ui.components.FriendlyErrorRetryCard(
                                message = activeFeed.errorMessage!!,
                                onRetry = {
                                    coroutineScope.launch { loadFeedPage(activeFeed, reset = true) }
                                },
                                isOnline = isOnline,
                                testTagPrefix = "moments"
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(funkyColors.soft)
                                        .border(1.dp, funkyColors.line, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_sparkle),
                                        contentDescription = null,
                                        tint = funkyColors.mango,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Text(
                                    text = if (selectedTab == 1) "No posts in your languages yet" else "No moments yet. Be the first to post!",
                                    color = funkyColors.ink,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Pull down to refresh or share your own language moment.",
                                    color = funkyColors.mute,
                                    fontSize = 13.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            coroutineScope.launch { loadFeedPage(activeFeed, reset = true) }
                                        },
                                        enabled = isOnline,
                                        border = BorderStroke(1.dp, funkyColors.line),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Refresh", color = funkyColors.ink)
                                    }
                                    Button(
                                        onClick = {
                                            if (!isOnline) {
                                                Toast.makeText(context, com.example.util.ErrorMapper.MSG_OFFLINE, Toast.LENGTH_SHORT).show()
                                            } else {
                                                showCreatePostSheet = true
                                            }
                                        },
                                        enabled = isOnline,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = funkyColors.mango,
                                            contentColor = funkyColors.onMango,
                                            disabledContainerColor = funkyColors.soft,
                                            disabledContentColor = funkyColors.mute
                                        ),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Create Moment", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    VerticalPager(
                        state = verticalPagerState,
                        key = { idx -> visibleFeedItems.getOrNull(idx)?.id ?: idx },
                        modifier = Modifier.fillMaxSize()
                    ) { pageIndex ->
                        val moment = visibleFeedItems.getOrNull(pageIndex) ?: return@VerticalPager
                        val isBookmarked = bookmarkedIds.contains(moment.id)

                        MomentV2Slide(
                            moment = moment,
                            isBookmarked = isBookmarked,
                            contentBottomPadding = 16.dp,
                            isActiveSlide = (verticalPagerState.currentPage == pageIndex),
                            isFeedPaused = isFeedBlockedByOverlay,
                            isClearScreen = isClearScreenMode,
                            onToggleClearScreen = { isClearScreenMode = it },
                            isVideoMuted = isVideoMuted,
                            onToggleVideoMute = { isVideoMuted = !isVideoMuted },
                            onAuthorClick = { author ->
                                if (author.id.isNotBlank()) {
                                    inspectedAuthor = author
                                }
                            },
                            onOpenComments = {
                                activeMomentIdForComments = moment.id
                                commentsInitialTab = 0
                                commentsInitialFixMode = false
                                showCommentsSheet = true
                            },
                            onOpenCorrections = {
                                activeMomentIdForComments = moment.id
                                commentsInitialTab = 1
                                commentsInitialFixMode = !moment.author.is_me
                                showCommentsSheet = true
                            },
                            onPlayVideo = { url -> activeVideoUrl = url },
                            onToggleFollow = {
                                if (moment.author.is_me) return@MomentV2Slide
                                val prevFollowing = moment.author.following
                                val optimisticNext = !prevFollowing
                                updateAuthorFollowEverywhere(moment.author.id, optimisticNext)
                                coroutineScope.launch {
                                    MomentsRepository.toggleFollowUser(
                                        context = context,
                                        targetUserId = moment.author.id,
                                        currentlyFollowing = prevFollowing
                                    ).onSuccess { nowFollowing ->
                                        updateAuthorFollowEverywhere(moment.author.id, nowFollowing)
                                        val displayName = moment.author.name ?: moment.author.username ?: "User"
                                        Toast.makeText(
                                            context,
                                            if (nowFollowing) "Following $displayName" else "Unfollowed $displayName",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }.onFailure { err ->
                                        updateAuthorFollowEverywhere(moment.author.id, prevFollowing)
                                        com.example.util.ToastDeduper.showOnce(
                                            context,
                                            err.message ?: com.example.util.ErrorMapper.MSG_MOMENTS_RETRY
                                        )
                                    }
                                }
                            },
                            onToggleLike = { performToggleLike(moment) },
                            onToggleBookmark = {
                                if (com.example.crypto.VaultSecurityManager.isVaultLocked() ||
                                    vaultStatus != com.example.crypto.VaultStatus.UNLOCKED
                                ) {
                                    pendingBookmarkMoment = moment
                                    showVaultGateDialog = true
                                } else {
                                    val savedNow = com.example.data.SavedMomentsStore.toggleSave(context, moment)
                                    if (savedNow != null) {
                                        Toast.makeText(
                                            context,
                                            if (savedNow) "Saved to encrypted bookmarks" else "Removed from Saved Moments",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        Toast.makeText(
                                            context,
                                            "Could not update saved moment.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            onShare = {
                                val shareText = buildString {
                                    if (!moment.title.isNullOrBlank()) append(moment.title).append("\n")
                                    if (!moment.content.isNullOrBlank()) append(moment.content)
                                }.ifBlank { "Check out this moment on FunkyTalk!" }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share moment"))
                            }
                        )
                    }
                }
            }
        }

        // Top Overlay: Title, Tabs, and Create/Menu actions
        AnimatedVisibility(
            visible = !isClearScreenMode,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 8.dp)
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Moments",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    color = headerInk
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (!isOnline) {
                                Toast.makeText(context, com.example.util.ErrorMapper.MSG_OFFLINE, Toast.LENGTH_SHORT).show()
                            } else {
                                showCreatePostSheet = true
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(headerBtnBg)
                            .then(
                                if (useLightHeaderContrast) Modifier.border(1.dp, funkyColors.line, CircleShape)
                                else Modifier
                            )
                            .testTag("moments_create_button")
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_plus),
                            contentDescription = "Create Moment",
                            tint = headerInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    var showTopMenu by remember { mutableStateOf(false) }
                    Box {
                        IconButton(
                            onClick = { showTopMenu = true },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(headerBtnBg)
                                .then(
                                    if (useLightHeaderContrast) Modifier.border(1.dp, funkyColors.line, CircleShape)
                                    else Modifier
                                )
                                .testTag("moments_more_menu_button")
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_more_vert),
                                contentDescription = "Menu",
                                tint = headerInk,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showTopMenu,
                            onDismissRequest = { showTopMenu = false },
                            containerColor = funkyColors.surface,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, funkyColors.line)
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Create Moment",
                                        color = funkyColors.ink,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(funkyColors.mango.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_plus),
                                            contentDescription = null,
                                            tint = funkyColors.mango,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                },
                                onClick = {
                                    showTopMenu = false
                                    if (!isOnline) {
                                        com.example.util.ToastDeduper.showOnce(context, com.example.util.ErrorMapper.MSG_NO_INTERNET)
                                    } else {
                                        showCreatePostSheet = true
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Refresh feed",
                                        color = funkyColors.ink,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(funkyColors.soft),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_refresh),
                                            contentDescription = null,
                                            tint = funkyColors.ink,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                },
                                onClick = {
                                    showTopMenu = false
                                    coroutineScope.launch { loadFeedPage(activeFeed, reset = true) }
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Saved Moments",
                                        color = funkyColors.ink,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(funkyColors.mango.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_bookmark_filled),
                                            contentDescription = null,
                                            tint = funkyColors.mango,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                },
                                onClick = {
                                    showTopMenu = false
                                    showSavedMomentsScreen = true
                                },
                                modifier = Modifier.testTag("moments_saved_menu_item")
                            )
                            if (currentDisplayedMoment != null) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    color = funkyColors.line.copy(alpha = 0.6f)
                                )
                                if (!currentDisplayedMoment.author.is_me) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Not interested",
                                                color = funkyColors.ink,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp
                                            )
                                        },
                                        leadingIcon = {
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(funkyColors.soft),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    painter = painterResource(id = R.drawable.ic_visibility_off),
                                                    contentDescription = null,
                                                    tint = funkyColors.ink,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        },
                                        onClick = {
                                            showTopMenu = false
                                            val targetId = currentDisplayedMoment.id
                                            removeMomentEverywhere(targetId)
                                            coroutineScope.launch {
                                                MomentsRepository.markMomentNotInterested(context, targetId)
                                                    .onFailure { err ->
                                                        if ((err as? MomentRpcException)?.isNotFound != true) {
                                                            com.example.util.ToastDeduper.showOnce(
                                                                context,
                                                                err.message ?: com.example.util.ErrorMapper.MSG_MOMENTS_RETRY
                                                            )
                                                        }
                                                    }
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Report post",
                                                color = funkyColors.danger,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp
                                            )
                                        },
                                        leadingIcon = {
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(funkyColors.danger.copy(alpha = 0.12f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    painter = painterResource(id = R.drawable.ic_flag),
                                                    contentDescription = null,
                                                    tint = funkyColors.danger,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        },
                                        onClick = {
                                            showTopMenu = false
                                            reportingMoment = currentDisplayedMoment
                                        }
                                    )
                                } else {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Delete post",
                                                color = funkyColors.danger,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp
                                            )
                                        },
                                        leadingIcon = {
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(funkyColors.danger.copy(alpha = 0.12f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    painter = painterResource(id = R.drawable.ic_trash),
                                                    contentDescription = null,
                                                    tint = funkyColors.danger,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        },
                                        onClick = {
                                            showTopMenu = false
                                            val targetId = currentDisplayedMoment.id
                                            coroutineScope.launch {
                                                MomentsRepository.deleteMoment(context, targetId)
                                                    .onSuccess {
                                                        removeMomentEverywhere(targetId)
                                                        Toast.makeText(context, "Post deleted", Toast.LENGTH_SHORT).show()
                                                    }
                                                    .onFailure { err ->
                                                        if ((err as? MomentRpcException)?.isNotFound == true) {
                                                            removeMomentEverywhere(targetId)
                                                        }
                                                        com.example.util.ToastDeduper.showOnce(
                                                            context,
                                                            err.message ?: com.example.util.ErrorMapper.MSG_MOMENTS_RETRY
                                                        )
                                                    }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Trending vs My language tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.clickable { selectedTab = 0 }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_flame),
                            contentDescription = null,
                            tint = if (selectedTab == 0) funkyColors.mango else headerMutedInk,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Trending",
                            fontSize = 15.sp,
                            fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium,
                            color = if (selectedTab == 0) headerInk else headerMutedInk
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    if (selectedTab == 0) {
                        Box(
                            modifier = Modifier
                                .width(76.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(funkyColors.mango)
                        )
                    } else {
                        Spacer(modifier = Modifier.height(3.dp))
                    }
                }

                Column(
                    modifier = Modifier.clickable { selectedTab = 1 }
                ) {
                    Text(
                        text = "My language",
                        fontSize = 15.sp,
                        fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium,
                        color = if (selectedTab == 1) headerInk else headerMutedInk
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    if (selectedTab == 1) {
                        Box(
                            modifier = Modifier
                                .width(86.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(funkyColors.mango)
                        )
                    } else {
                        Spacer(modifier = Modifier.height(3.dp))
                    }
                }
            }
            }
        }
    }

    // Comments & Corrections Modal Bottom Sheet
    val currentMomentForSheet = remember(activeMomentIdForComments, activeFeed.items.toList()) {
        activeMomentIdForComments?.let { id ->
            activeFeed.items.firstOrNull { it.id == id }
                ?: trendingFeed.items.firstOrNull { it.id == id }
                ?: myLangFeed.items.firstOrNull { it.id == id }
        }
    }

    if (showCommentsSheet && currentMomentForSheet != null) {
        MomentCommentsBottomSheet(
            moment = currentMomentForSheet,
            currentUserNativeLanguage = currentUserNativeLanguage,
            initialTab = commentsInitialTab,
            initialNativeFixMode = commentsInitialFixMode,
            onDismiss = {
                showCommentsSheet = false
                activeMomentIdForComments = null
            },
            onMomentRemoved = {
                removeMomentEverywhere(currentMomentForSheet.id)
            },
            onCountsChanged = { newCommentsCount, newCorrectionsCount ->
                updateMomentEverywhere(currentMomentForSheet.id) {
                    it.copy(
                        comments_count = newCommentsCount.coerceAtLeast(0),
                        corrections_count = newCorrectionsCount.coerceAtLeast(0)
                    )
                }
            },
            onAuthorClick = { author ->
                if (author.id.isNotBlank()) {
                    showCommentsSheet = false
                    activeMomentIdForComments = null
                    inspectedAuthor = author
                }
            }
        )
    }

    // Create Moment Sheet
    if (showCreatePostSheet) {
        CreatePostScreen(
            defaultLanguage = currentUserNativeLanguage,
            onDismiss = { showCreatePostSheet = false },
            onPostCreated = { newMoment ->
                val enrichedAuthor = newMoment.author.copy(
                    id = newMoment.author.id.ifBlank { currentUserId },
                    name = newMoment.author.name?.takeIf { it.isNotBlank() }
                        ?: currentUserName.takeIf { it.isNotBlank() },
                    avatar_url = newMoment.author.avatar_url?.takeIf { it.isNotBlank() }
                        ?: currentUserAvatarUrl.takeIf { it.isNotBlank() },
                    country_code = newMoment.author.country_code?.takeIf { it.isNotBlank() }
                        ?: currentUserCountryCode.takeIf { it.isNotBlank() },
                    is_me = true
                )
                val normalizedMoment = newMoment.copy(author = enrichedAuthor)
                trendingFeed.items.removeAll { it.id == normalizedMoment.id }
                trendingFeed.items.add(0, normalizedMoment)
                if (myLangFeed.hasLoadedOnce) {
                    myLangFeed.items.removeAll { it.id == normalizedMoment.id }
                    myLangFeed.items.add(0, normalizedMoment)
                }
                selectedTab = 0
                showCreatePostSheet = false
                coroutineScope.launch {
                    verticalPagerState.scrollToPage(0)
                }
            }
        )
    }

    // Video Player Dialog
    activeVideoUrl?.let { videoUrl ->
        MomentVideoPlayerDialog(
            videoUrl = videoUrl,
            onDismiss = { activeVideoUrl = null }
        )
    }

    // Report Dialog
    reportingMoment?.let { moment ->
        ReportUserDialog(
            reportedUserId = moment.author.id,
            reportedUserName = moment.author.name ?: moment.author.username ?: "User",
            contextType = "moment",
            contextId = moment.id,
            onDismiss = { reportingMoment = null }
        )
    }

    if (showVaultGateDialog) {
        com.example.ui.screens.chat.VaultManagementDialogs(
            onDismissRequest = {
                showVaultGateDialog = false
                pendingBookmarkMoment = null
            }
        )
    }

    if (showSavedMomentsScreen) {
        com.example.ui.screens.moments.SavedMomentsScreen(
            currentUserNativeLanguage = currentUserNativeLanguage,
            onBack = { showSavedMomentsScreen = false },
            onOpenMomentAuthorProfile = { author ->
                if (author.id.isNotBlank()) {
                    inspectedAuthor = author
                }
            }
        )
    }

    inspectedAuthor?.let { author ->
        val displayName = author.name?.takeIf { it.isNotBlank() }
            ?: author.username?.takeIf { it.isNotBlank() }
            ?: "Learner"
        com.example.ui.screens.UserProfileFeedScreen(
            userId = author.id,
            username = author.username.orEmpty().ifBlank { displayName },
            profileName = displayName,
            avatarUrl = author.avatar_url.orEmpty(),
            countryCode = author.country_code.orEmpty(),
            nativeLanguages = author.native_languages.joinToString(", "),
            learningLanguages = author.learning_languages.joinToString(", "),
            onBack = { inspectedAuthor = null },
            onStartChat = {
                inspectedAuthor = null
                if (author.id.isNotBlank()) {
                    onStartDirectChat(
                        author.id,
                        displayName,
                        author.avatar_url.orEmpty(),
                        author.country_code.orEmpty()
                    )
                }
            }
        )
    }
}
