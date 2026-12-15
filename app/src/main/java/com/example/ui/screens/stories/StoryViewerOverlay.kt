package com.example.ui.screens.stories

import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import coil.compose.SubcomposeAsyncImage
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
import com.example.ui.components.FunkySendIcon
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
    onReplyToStory: (StoryReplyQuote) -> Unit,
    onInlineReply: ((StoryAuthor, StoryItem, String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val funkyColors = LocalFunkyColors.current
    val focusManager = LocalFocusManager.current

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
    var isTypingReply by remember { mutableStateOf(false) }
    var isVideoMuted by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showViewersSheet by remember { mutableStateOf(false) }
    var reportTarget by remember { mutableStateOf<Pair<StoryAuthor, StoryItem>?>(null) }
    var blockTarget by remember { mutableStateOf<StoryAuthor?>(null) }
    var isBlocking by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }

    val modalPaused = showOverflowMenu || showViewersSheet || reportTarget != null || blockTarget != null || isDeleting
    val isPaused = isHoldingPause || isTypingReply || modalPaused

    BackHandler(enabled = true) {
        when {
            showViewersSheet -> showViewersSheet = false
            reportTarget != null -> reportTarget = null
            blockTarget != null -> blockTarget = null
            showOverflowMenu -> showOverflowMenu = false
            isTypingReply -> {
                focusManager.clearFocus()
                isTypingReply = false
            }
            else -> onDismiss()
        }
    }

    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val animatedDragOffset by animateFloatAsState(
        targetValue = dragOffsetPx,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "storyDragOffset"
    )
    val dragScale = (1f - (animatedDragOffset / 2400f)).coerceIn(0.88f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050608))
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
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = animatedDragOffset * 0.72f
                    scaleX = dragScale
                    scaleY = dragScale
                },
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
                focusManager.clearFocus()
                if (currentItemIdx < items.lastIndex) {
                    itemIndexByAuthor[author.uid] = currentItemIdx + 1
                } else if (pageIdx < authors.lastIndex) {
                    scope.launch { pagerState.animateScrollToPage(pageIdx + 1) }
                } else {
                    onDismiss()
                }
            }

            fun goPrev() {
                focusManager.clearFocus()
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
            val hudAlpha by animateFloatAsState(
                targetValue = if (isHoldingPause) 0.16f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "storyHudAlpha"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF0C0E14))
                    .border(
                        width = 0.7.dp,
                        color = Color.White.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .onSizeChanged { containerWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            ) {
                // Main media / text stage
                when (currentItem.type) {
                    "text" -> {
                        val grad = STORY_GRADIENT_PRESETS.getOrElse(currentItem.bg) {
                            STORY_GRADIENT_PRESETS.first()
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Brush.linearGradient(listOf(grad.first, grad.second)))
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.14f),
                                            Color.Transparent
                                        )
                                    )
                                )
                                .padding(horizontal = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = currentItem.text.orEmpty(),
                                fontSize = 26.sp,
                                lineHeight = 35.sp,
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
                            isMuted = isVideoMuted,
                            onProgress = { progress -> itemProgress = progress },
                            onEnded = { if (isCurrentAuthorPage && !modalPaused && !isTypingReply) goNext() }
                        )
                    }

                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF0A0C10)),
                            contentAlignment = Alignment.Center
                        ) {
                            SubcomposeAsyncImage(
                                model = currentItem.url,
                                contentDescription = author.name,
                                contentScale = ContentScale.Fit,
                                loading = {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = funkyColors.mango,
                                            strokeWidth = 2.5.dp,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                // Subtle top & bottom gradient scrims for crisp readability
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(144.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.68f), Color.Transparent)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f))
                            )
                        )
                )

                // Gesture overlay (Tap left 30% prev, right 70% next, hold to pause)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 92.dp, bottom = 104.dp)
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
                                        // Hold release stays on current story without advancing
                                    }
                                },
                                onTap = { offset ->
                                    if (isTypingReply) {
                                        focusManager.clearFocus()
                                    } else if (offset.x < containerWidthPx * 0.30f) {
                                        goPrev()
                                    } else {
                                        goNext()
                                    }
                                }
                            )
                        }
                )

                // Subtle centered "Paused" pill when user holds down on story
                AnimatedVisibility(
                    visible = isHoldingPause,
                    enter = fadeIn() + scaleIn(initialScale = 0.92f),
                    exit = fadeOut() + scaleOut(targetScale = 0.92f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 64.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = Color.Black.copy(alpha = 0.60f),
                        border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.22f))
                    ) {
                        Text(
                            text = "Paused",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                // Top progress segments + modern glass header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .align(Alignment.TopCenter)
                        .graphicsLayer { alpha = hudAlpha }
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
                                    .background(Color.White.copy(alpha = 0.28f))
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
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .border(
                                        width = 1.6.dp,
                                        color = if (!currentItem.seen && !isOwnStory) funkyColors.mango else Color.White.copy(alpha = 0.55f),
                                        shape = CircleShape
                                    )
                                    .padding(2.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!author.avatar.isNullOrBlank()) {
                                    AsyncImage(
                                        model = author.avatar,
                                        contentDescription = author.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape)
                                    )
                                } else {
                                    Text(
                                        text = author.name.take(1).uppercase(),
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = if (isOwnStory) "Your story" else author.name,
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

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (currentItem.type == "video") {
                                IconButton(
                                    onClick = { isVideoMuted = !isVideoMuted },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.36f))
                                            .border(0.7.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isVideoMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                            contentDescription = if (isVideoMuted) "Unmute video" else "Mute video",
                                            tint = Color.White,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }

                            Box {
                                IconButton(
                                    onClick = { showOverflowMenu = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("story_more_button")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.36f))
                                            .border(0.7.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        FunkyVerticalMoreIcon(
                                            color = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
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
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.36f))
                                        .border(0.7.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    FunkyCloseIcon(
                                        color = Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom caption + footer controls (react strip, views pill, or inline E2EE reply bar)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                        .graphicsLayer { alpha = hudAlpha },
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!currentItem.caption.isNullOrBlank() && currentItem.type != "text") {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.Black.copy(alpha = 0.44f),
                                border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.16f))
                            ) {
                                Text(
                                    text = currentItem.caption,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    if (isOwnStory) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { showViewersSheet = true },
                                shape = RoundedCornerShape(99.dp),
                                color = Color.Black.copy(alpha = 0.46f),
                                border = BorderStroke(0.9.dp, Color.White.copy(alpha = 0.24f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("story_views_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SoftEyeIcon(visible = true, size = 18.dp, tint = funkyColors.mango)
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

                            val totalReacts = if (currentItem.reactionCount > 0) {
                                currentItem.reactionCount
                            } else {
                                currentItem.reactions.values.sum()
                            }
                            if (totalReacts > 0) {
                                Surface(
                                    onClick = { showViewersSheet = true },
                                    shape = RoundedCornerShape(99.dp),
                                    color = funkyColors.mango.copy(alpha = 0.16f),
                                    border = BorderStroke(0.8.dp, funkyColors.mango.copy(alpha = 0.42f)),
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Text(text = "✨", fontSize = 13.sp)
                                        Text(
                                            text = "$totalReacts",
                                            color = funkyColors.mango,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            // Frosted reaction strip
                            Surface(
                                shape = RoundedCornerShape(99.dp),
                                color = Color.Black.copy(alpha = 0.36f),
                                border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.16f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    STORY_QUICK_EMOJIS.forEach { emoji ->
                                        val selected = currentItem.mine == emoji
                                        val pillScale by animateFloatAsState(
                                            targetValue = if (selected) 1.12f else 1f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            ),
                                            label = "emojiScale_$emoji"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .graphicsLayer {
                                                    scaleX = pillScale
                                                    scaleY = pillScale
                                                }
                                                .clip(CircleShape)
                                                .background(
                                                    if (selected) funkyColors.mango.copy(alpha = 0.28f)
                                                    else Color.Transparent
                                                )
                                                .border(
                                                    width = if (selected) 1.4.dp else 0.dp,
                                                    color = if (selected) funkyColors.mango else Color.Transparent,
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
                                            Text(text = emoji, fontSize = 20.sp)
                                        }
                                    }
                                }
                            }

                            // Inline E2EE reply composer OR tap-to-open-DM bar
                            if (onInlineReply != null) {
                                var replyDraft by remember(author.uid, currentItem.id) { mutableStateOf("") }
                                fun submitReply() {
                                    val clean = replyDraft.trim()
                                    if (clean.isNotEmpty()) {
                                        onInlineReply(author, currentItem, clean)
                                        replyDraft = ""
                                        focusManager.clearFocus()
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(99.dp),
                                    color = Color.Black.copy(alpha = 0.44f),
                                    border = BorderStroke(
                                        width = if (isTypingReply) 1.4.dp else 1.dp,
                                        color = if (isTypingReply) funkyColors.mango.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.30f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("story_reply_dm_button")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 18.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.weight(1f),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            if (replyDraft.isEmpty()) {
                                                Text(
                                                    text = stringResource(R.string.story_send_message_hint),
                                                    color = Color.White.copy(alpha = 0.72f),
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                            BasicTextField(
                                                value = replyDraft,
                                                onValueChange = { if (it.length <= 300) replyDraft = it },
                                                singleLine = true,
                                                textStyle = TextStyle(
                                                    color = Color.White,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium
                                                ),
                                                cursorBrush = SolidColor(funkyColors.mango),
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                                keyboardActions = KeyboardActions(onSend = { submitReply() }),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .onFocusChanged { isTypingReply = it.isFocused }
                                            )
                                        }

                                        AnimatedVisibility(
                                            visible = replyDraft.isNotBlank(),
                                            enter = fadeIn() + scaleIn(initialScale = 0.8f),
                                            exit = fadeOut() + scaleOut(targetScale = 0.8f)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(funkyColors.mango)
                                                    .clickable(onClick = ::submitReply),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                FunkySendIcon(
                                                    color = Color(0xFF0E1305),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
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
                                    color = Color.Black.copy(alpha = 0.44f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.30f)),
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
                                            color = Color.White.copy(alpha = 0.86f),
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
    isMuted: Boolean,
    onProgress: (Float) -> Unit,
    onEnded: () -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    var isBuffering by remember(url) { mutableStateOf(true) }
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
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

    LaunchedEffect(player, isMuted) {
        player.volume = if (isMuted) 0f else 1f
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

    Box(modifier = Modifier.fillMaxSize()) {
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

        if (isActivePage && isBuffering) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.56f),
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = funkyColors.mango,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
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
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(funkyColors.line)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = funkyColors.mango.copy(alpha = 0.14f),
                        border = BorderStroke(0.7.dp, funkyColors.mango.copy(alpha = 0.36f))
                    ) {
                        Box(
                            modifier = Modifier.size(36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            SoftEyeIcon(visible = true, size = 18.dp, tint = funkyColors.mango)
                        }
                    }
                    Text(
                        text = stringResource(R.string.story_viewers_title),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink
                    )
                }
                if (!isLoading) {
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = funkyColors.mango.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, funkyColors.mango.copy(alpha = 0.38f))
                    ) {
                        Text(
                            text = "${viewers.size}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.mango,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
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
                        shape = RoundedCornerShape(20.dp),
                        color = funkyColors.soft.copy(alpha = 0.55f),
                        border = BorderStroke(0.8.dp, funkyColors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SoftEyeIcon(visible = false, size = 24.dp, tint = funkyColors.mute)
                            Text(
                                text = stringResource(R.string.story_no_viewers_yet),
                                color = funkyColors.ink,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "When friends view or react to your story, they’ll show up here.",
                                color = funkyColors.mute,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(viewers, key = { it.uid }) { viewer ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = funkyColors.soft.copy(alpha = 0.62f),
                                border = BorderStroke(0.7.dp, funkyColors.line),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(funkyColors.surface)
                                                .border(0.8.dp, funkyColors.line, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (!viewer.avatar.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = viewer.avatar,
                                                    contentDescription = viewer.name,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .clip(CircleShape)
                                                )
                                            } else {
                                                Text(
                                                    text = viewer.name.take(1).uppercase(),
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = funkyColors.ink
                                                )
                                            }
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = viewer.name,
                                                fontSize = 14.5.sp,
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
                                            color = funkyColors.mango.copy(alpha = 0.14f),
                                            border = BorderStroke(0.7.dp, funkyColors.mango.copy(alpha = 0.36f))
                                        ) {
                                            Text(
                                                text = viewer.reaction,
                                                fontSize = 17.sp,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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

private fun formatRelativeTime(tsMs: Long): String {
    if (tsMs <= 0L) return "now"
    val diffSec = ((GameHubRepository.currentServerNowMs() - tsMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "Just now"
        diffSec < 3600L -> "${diffSec / 60L}m"
        else -> "${diffSec / 3600L}h"
    }
}
