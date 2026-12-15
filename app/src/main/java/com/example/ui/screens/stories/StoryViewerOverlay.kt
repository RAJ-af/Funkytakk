package com.example.ui.screens.stories

import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.hub.GameHubRepository
import com.example.moderation.ReportUserDialog
import com.example.repository.BlockRepository
import com.example.stories.STORY_GRADIENT_PRESETS
import com.example.stories.STORY_QUICK_EMOJIS
import com.example.stories.StoriesNotesRepository
import com.example.stories.StoryAuthor
import com.example.stories.StoryItem
import com.example.stories.StoryReplyQuote
import com.example.stories.StoryViewerEntry
import com.example.ui.components.BlockUserConfirmDialog
import com.example.ui.components.FunkyCloseIcon
import com.example.ui.components.FunkyDeleteIcon
import com.example.ui.components.FunkyReportIcon
import com.example.ui.components.FunkyVerticalMoreIcon
import com.example.ui.components.SoftEyeIcon
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun StoryViewerOverlay(
    authors: List<StoryAuthor>,
    initialAuthorUid: String,
    currentUserId: String,
    onDismiss: () -> Unit,
    onReplyToStory: (StoryReplyQuote) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    if (authors.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val startPage = remember(initialAuthorUid) {
        authors.indexOfFirst { it.uid == initialAuthorUid }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = startPage, pageCount = { authors.size })

    val itemIndexByAuthor = remember { mutableStateMapOf<String, Int>() }
    var isHoldingPause by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showViewersSheet by remember { mutableStateOf(false) }
    var reportTarget by remember { mutableStateOf<Pair<StoryAuthor, StoryItem>?>(null) }
    var blockTarget by remember { mutableStateOf<StoryAuthor?>(null) }
    var isBlocking by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }

    val modalPaused = showOverflowMenu || showViewersSheet || reportTarget != null || blockTarget != null || isDeleting
    val isPaused = isHoldingPause || modalPaused

    BackHandler(enabled = true) {
        when {
            showViewersSheet -> showViewersSheet = false
            reportTarget != null -> reportTarget = null
            blockTarget != null -> blockTarget = null
            showOverflowMenu -> showOverflowMenu = false
            else -> onDismiss()
        }
    }

    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    val dismissThresholdPx = with(density) { 110.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(authors.size) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragOffsetPx > dismissThresholdPx) {
                            onDismiss()
                        }
                        dragOffsetPx = 0f
                    },
                    onDragCancel = { dragOffsetPx = 0f }
                ) { _, dragAmount ->
                    if (dragAmount > 0f || dragOffsetPx > 0f) {
                        dragOffsetPx = (dragOffsetPx + dragAmount).coerceAtLeast(0f)
                    }
                }
            }
            .testTag("story_viewer_overlay")
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            key = { index -> authors.getOrNull(index)?.uid ?: "author_$index" }
        ) { pageIdx ->
            val author = authors.getOrNull(pageIdx) ?: return@HorizontalPager
            val isCurrentAuthorPage = pagerState.currentPage == pageIdx
            val items = author.items
            if (items.isEmpty()) return@HorizontalPager

            val initialItemIdx = remember(author.uid) {
                val firstUnseen = items.indexOfFirst { !it.seen }
                if (firstUnseen >= 0) firstUnseen else 0
            }
            val currentItemIdx = (itemIndexByAuthor[author.uid] ?: initialItemIdx)
                .coerceIn(0, items.lastIndex)
            val currentItem = items[currentItemIdx]
            val isOwnStory = author.uid == currentUserId

            fun goNext() {
                if (currentItemIdx < items.lastIndex) {
                    itemIndexByAuthor[author.uid] = currentItemIdx + 1
                } else if (pageIdx < authors.lastIndex) {
                    scope.launch { pagerState.animateScrollToPage(pageIdx + 1) }
                } else {
                    onDismiss()
                }
            }

            fun goPrev() {
                if (currentItemIdx > 0) {
                    itemIndexByAuthor[author.uid] = currentItemIdx - 1
                } else if (pageIdx > 0) {
                    scope.launch { pagerState.animateScrollToPage(pageIdx - 1) }
                }
            }

            // Mark seen & preload next image when active
            LaunchedEffect(isCurrentAuthorPage, author.uid, currentItem.id) {
                if (!isCurrentAuthorPage) return@LaunchedEffect
                if (!currentItem.seen) {
                    launch {
                        StoriesNotesRepository.markViewed(author.uid, currentItem.id)
                    }
                }
                val nextUrl = items.getOrNull(currentItemIdx + 1)
                    ?.takeIf { it.type == "image" }?.url
                    ?: authors.getOrNull(pageIdx + 1)?.items?.firstOrNull()
                        ?.takeIf { it.type == "image" }?.url
                if (!nextUrl.isNullOrBlank()) {
                    runCatching {
                        ImageLoader(context).enqueue(
                            ImageRequest.Builder(context).data(nextUrl).build()
                        )
                    }
                }
            }

            // Progress timer for image & text stories (5s each); video uses ExoPlayer position
            var itemProgress by remember(author.uid, currentItem.id) { mutableFloatStateOf(0f) }
            LaunchedEffect(isCurrentAuthorPage, author.uid, currentItem.id, currentItem.type, isPaused) {
                if (!isCurrentAuthorPage || currentItem.type == "video") return@LaunchedEffect
                val durationMs = 5000f
                while (isActive && itemProgress < 1f) {
                    delay(40L)
                    if (!isPaused) {
                        itemProgress = (itemProgress + (40f / durationMs)).coerceAtMost(1f)
                    }
                }
                if (itemProgress >= 1f && isCurrentAuthorPage && !isPaused) {
                    goNext()
                }
            }

            var containerWidthPx by remember { mutableFloatStateOf(1f) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { containerWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            ) {
                // Main media / text body
                when (currentItem.type) {
                    "text" -> {
                        val grad = STORY_GRADIENT_PRESETS.getOrElse(currentItem.bg) {
                            STORY_GRADIENT_PRESETS.first()
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Brush.linearGradient(listOf(grad.first, grad.second)))
                                .padding(horizontal = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = currentItem.text.orEmpty(),
                                fontSize = 24.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    "video" -> {
                        StoryVideoPlayer(
                            url = currentItem.url.orEmpty(),
                            isActivePage = isCurrentAuthorPage,
                            isPaused = isPaused,
                            onProgress = { progress -> itemProgress = progress },
                            onEnded = { if (isCurrentAuthorPage && !modalPaused) goNext() }
                        )
                    }

                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = currentItem.url,
                                contentDescription = author.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                // Subtle top & bottom gradient scrims for readability
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.62f), Color.Transparent)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                            )
                        )
                )

                // Gesture overlay (Tap left 30% prev, right 70% next, hold to pause)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 96.dp, bottom = 96.dp)
                        .pointerInput(author.uid, currentItem.id, containerWidthPx) {
                            detectTapGestures(
                                onPress = {
                                    val pressedAt = System.currentTimeMillis()
                                    isHoldingPause = true
                                    try {
                                        awaitRelease()
                                    } finally {
                                        isHoldingPause = false
                                    }
                                    val heldMs = System.currentTimeMillis() - pressedAt
                                    if (heldMs > 220L) {
                                        // Hold release stays on current story without skipping
                                    }
                                },
                                onTap = { offset ->
                                    if (offset.x < containerWidthPx * 0.30f) {
                                        goPrev()
                                    } else {
                                        goNext()
                                    }
                                }
                            )
                        }
                )

                // Top progress segments + header bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .align(Alignment.TopCenter)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items.forEachIndexed { idx, _ ->
                            val fill = when {
                                idx < currentItemIdx -> 1f
                                idx == currentItemIdx -> itemProgress.coerceIn(0f, 1f)
                                else -> 0f
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(Color.White.copy(alpha = 0.32f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(fill)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(Color.White)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            AsyncImage(
                                model = author.avatar,
                                contentDescription = author.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.2f))
                                    .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                            )
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = author.name,
                                    color = Color.White,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = formatRelativeTime(currentItem.tsMs),
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 11.5.sp
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box {
                                IconButton(
                                    onClick = { showOverflowMenu = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("story_more_button")
                                ) {
                                    FunkyVerticalMoreIcon(
                                        color = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu && isCurrentAuthorPage,
                                    onDismissRequest = { showOverflowMenu = false }
                                ) {
                                    if (isOwnStory) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.story_delete),
                                                    color = MaterialTheme.colorScheme.error,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            },
                                            leadingIcon = {
                                                FunkyDeleteIcon(
                                                    color = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                isDeleting = true
                                                scope.launch {
                                                    val res = StoriesNotesRepository.deleteStory(currentItem.id)
                                                    isDeleting = false
                                                    if (res.isFailure) {
                                                        Toast.makeText(
                                                            context,
                                                            res.exceptionOrNull()?.message
                                                                ?: context.getString(R.string.story_upload_failed),
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    } else if (items.size <= 1) {
                                                        onDismiss()
                                                    } else {
                                                        itemIndexByAuthor[author.uid] =
                                                            currentItemIdx.coerceAtMost((items.size - 2).coerceAtLeast(0))
                                                    }
                                                }
                                            }
                                        )
                                    } else {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.story_report),
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            },
                                            leadingIcon = {
                                                FunkyReportIcon(
                                                    color = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                reportTarget = author to currentItem
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.story_block_user),
                                                    color = MaterialTheme.colorScheme.error,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                blockTarget = author
                                            }
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("story_close_button")
                            ) {
                                FunkyCloseIcon(
                                    color = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Bottom caption + footer controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!currentItem.caption.isNullOrBlank() && currentItem.type != "text") {
                        Text(
                            text = currentItem.caption,
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                        )
                    }

                    if (isOwnStory) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { showViewersSheet = true },
                                shape = RoundedCornerShape(99.dp),
                                color = Color.White.copy(alpha = 0.16f),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("story_views_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SoftEyeIcon(visible = true, size = 18.dp, tint = Color.White)
                                    Text(
                                        text = stringResource(
                                            R.string.story_views_format,
                                            currentItem.views ?: 0
                                        ),
                                        color = Color.White,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            // Quick reaction strip
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                STORY_QUICK_EMOJIS.forEach { emoji ->
                                    val selected = currentItem.mine == emoji
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (selected) Color.White.copy(alpha = 0.34f)
                                                else Color.Black.copy(alpha = 0.42f)
                                            )
                                            .border(
                                                width = if (selected) 1.5.dp else 0.8.dp,
                                                color = if (selected) Color.White else Color.White.copy(alpha = 0.25f),
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                scope.launch {
                                                    val res = StoriesNotesRepository.reactToStory(
                                                        author.uid,
                                                        currentItem.id,
                                                        emoji
                                                    )
                                                    if (res.isFailure) {
                                                        res.exceptionOrNull()?.message?.let { msg ->
                                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                }
                                            }
                                            .testTag("story_react_$emoji"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(text = emoji, fontSize = 19.sp)
                                    }
                                }
                            }

                            // "Send message..." DM reply bar
                            Surface(
                                onClick = {
                                    val preview = when (currentItem.type) {
                                        "text" -> currentItem.text.orEmpty()
                                        "video" -> currentItem.caption ?: "Video story"
                                        else -> currentItem.caption ?: "Photo story"
                                    }
                                    onReplyToStory(
                                        StoryReplyQuote(
                                            authorUid = author.uid,
                                            authorName = author.name,
                                            storyId = currentItem.id,
                                            preview = preview
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(99.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.32f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("story_reply_dm_button")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.story_send_message_hint),
                                        color = Color.White.copy(alpha = 0.88f),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showViewersSheet) {
        val activeAuthor = authors.getOrNull(pagerState.currentPage)
        val activeIdx = activeAuthor?.let { itemIndexByAuthor[it.uid] ?: 0 } ?: 0
        val activeItem = activeAuthor?.items?.getOrNull(activeIdx)
        if (activeItem != null) {
            StoryViewersSheet(
                storyId = activeItem.id,
                onDismiss = { showViewersSheet = false }
            )
        }
    }

    reportTarget?.let { (targetAuthor, targetItem) ->
        ReportUserDialog(
            reportedUserId = targetAuthor.uid,
            reportedUserName = targetAuthor.name,
            contextType = "story",
            contextId = targetItem.id,
            onDismiss = { reportTarget = null },
            onReportSubmitted = { reportTarget = null }
        )
    }

    blockTarget?.let { targetAuthor ->
        BlockUserConfirmDialog(
            displayName = targetAuthor.name,
            isBlocking = isBlocking,
            onConfirm = {
                if (isBlocking) return@BlockUserConfirmDialog
                isBlocking = true
                scope.launch {
                    val res = BlockRepository.blockUser(context, targetAuthor.uid)
                    isBlocking = false
                    blockTarget = null
                    if (res.isSuccess) {
                        onDismiss()
                    } else {
                        Toast.makeText(
                            context,
                            context.getString(R.string.hub_err_not_found),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onDismiss = { blockTarget = null }
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun StoryVideoPlayer(
    url: String,
    isActivePage: Boolean,
    isPaused: Boolean,
    onProgress: (Float) -> Unit,
    onEnded: () -> Unit
) {
    val context = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    onEnded()
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player, isActivePage, isPaused) {
        player.playWhenReady = isActivePage && !isPaused
        if (!isActivePage) {
            player.seekTo(0L)
        }
    }

    LaunchedEffect(player, isActivePage, isPaused) {
        if (!isActivePage) return@LaunchedEffect
        while (isActive) {
            val dur = player.duration.takeIf { it > 0L } ?: 15_000L
            val pos = player.currentPosition.coerceAtLeast(0L)
            onProgress((pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f))
            delay(50L)
        }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        },
        update = { view ->
            if (view.player !== player) view.player = player
        },
        modifier = Modifier.fillMaxSize()
    )
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryViewersSheet(
    storyId: String,
    onDismiss: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    var viewers by remember { mutableStateOf<List<StoryViewerEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(storyId) {
        isLoading = true
        val res = StoriesNotesRepository.fetchViewers(storyId)
        viewers = res.getOrDefault(emptyList())
        isLoading = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = funkyColors.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.story_viewers_title),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
                if (!isLoading) {
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = funkyColors.soft,
                        border = BorderStroke(0.6.dp, funkyColors.line)
                    ) {
                        Text(
                            text = "${viewers.size}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = funkyColors.mango, modifier = Modifier.size(28.dp))
                    }
                }
                viewers.isEmpty() -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = funkyColors.soft.copy(alpha = 0.55f),
                        border = BorderStroke(0.8.dp, funkyColors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(104.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.story_no_viewers_yet),
                                color = funkyColors.mute,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(viewers, key = { it.uid }) { viewer ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    AsyncImage(
                                        model = viewer.avatar,
                                        contentDescription = viewer.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(funkyColors.soft)
                                    )
                                    Column {
                                        Text(
                                            text = viewer.name,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = funkyColors.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (viewer.tsMs > 0L) {
                                            Text(
                                                text = formatRelativeTime(viewer.tsMs),
                                                fontSize = 11.5.sp,
                                                color = funkyColors.mute
                                            )
                                        }
                                    }
                                }
                                if (!viewer.reaction.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(100.dp),
                                        color = funkyColors.soft,
                                        border = BorderStroke(0.6.dp, funkyColors.line)
                                    ) {
                                        Text(
                                            text = viewer.reaction,
                                            fontSize = 17.sp,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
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

private fun formatRelativeTime(tsMs: Long): String {
    if (tsMs <= 0L) return "now"
    val diffSec = ((GameHubRepository.currentServerNowMs() - tsMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "Just now"
        diffSec < 3600L -> "${diffSec / 60L}m"
        else -> "${diffSec / 3600L}h"
    }
}
