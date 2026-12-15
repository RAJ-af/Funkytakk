package com.example.ui.screens.stories

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.hub.HubClient
import com.example.hub.HubState
import com.example.stories.StoriesNotesRepository
import com.example.stories.StoriesNotesRepository.OptimisticPostOutcome
import com.example.stories.StoriesNotesRepository.PendingStoryUpload
import com.example.stories.StoriesNotesRepository.StoryPostOutcome
import com.example.ui.components.FunkyCloseIcon
import com.example.ui.components.FunkyPlayIcon
import com.example.ui.stories.StoryStyle
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private enum class CreateStoryTab { PHOTO, VIDEO, TEXT }

private val StudioBg = Color(0xFF090B10)
private val StudioSurface = Color(0xFF121621)
private val StudioCard = Color(0xFF171C2A)
private val StudioBorder = Color.White.copy(alpha = 0.13f)

@Composable
fun CreateStorySheet(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val funkyColors = LocalFunkyColors.current
    val hubState by HubClient.state.collectAsState()
    val isHubStoryReady = hubState is HubState.Ready && HubClient.hasFeature("stories")

    var selectedTab by remember { mutableStateOf(CreateStoryTab.PHOTO) }

    var selectedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var selectedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var storyText by remember { mutableStateOf("") }
    var bgIndex by remember { mutableIntStateOf(0) }
    var caption by remember { mutableStateOf("") }

    var isUploading by remember { mutableStateOf(false) }
    var waitingForConnection by remember { mutableStateOf(false) }
    var waitingIsVideo by remember { mutableStateOf(false) }
    var uploadProgress by remember { mutableFloatStateOf(0f) }
    var uploadNotice by remember { mutableStateOf<String?>(null) }
    var canRetryUpload by remember { mutableStateOf(false) }
    var isVideoTooLong by remember { mutableStateOf(false) }
    var pendingRetryUpload by remember { mutableStateOf<PendingStoryUpload?>(null) }
    var queuedTextNoticeVisible by remember { mutableStateOf(false) }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun createTempMediaUri(extension: String): Uri {
        val dir = File(context.cacheDir, "story_capture").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.$extension")
        return FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
    }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { saved ->
        val uri = pendingCameraUri
        if (saved && uri != null) {
            selectedPhotoUri = uri
            selectedTab = CreateStoryTab.PHOTO
            uploadNotice = null
            canRetryUpload = false
            waitingForConnection = false
            pendingRetryUpload = null
        }
    }

    fun handlePickedVideo(uri: Uri) {
        selectedVideoUri = uri
        selectedTab = CreateStoryTab.VIDEO
        waitingForConnection = false
        pendingRetryUpload = null
        val durMs = StoriesNotesRepository.extractVideoDurationMs(context, uri)
        if (durMs > 15_500L) {
            isVideoTooLong = true
            canRetryUpload = false
            uploadNotice = StoriesNotesRepository.localizedStoryErrorMessage(context, "video_too_long")
        } else {
            isVideoTooLong = false
            canRetryUpload = false
            uploadNotice = null
        }
    }

    val recordVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { saved ->
        val uri = pendingCameraUri
        if (saved && uri != null) {
            handlePickedVideo(uri)
        }
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedPhotoUri = uri
            selectedTab = CreateStoryTab.PHOTO
            uploadNotice = null
            canRetryUpload = false
            waitingForConnection = false
            pendingRetryUpload = null
        }
    }

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            handlePickedVideo(uri)
        }
    }

    fun launchMediaUpload(uri: Uri, isVideo: Boolean, retryPayload: PendingStoryUpload? = null) {
        if (isUploading) return
        if (isVideo && isVideoTooLong) {
            uploadNotice = StoriesNotesRepository.localizedStoryErrorMessage(context, "video_too_long")
            canRetryUpload = false
            return
        }
        if (!isHubStoryReady) {
            waitingIsVideo = isVideo
            waitingForConnection = true
            uploadNotice = null
            canRetryUpload = false
            HubClient.reconnectNow()
            return
        }
        waitingForConnection = false
        isUploading = true
        uploadProgress = if (retryPayload != null) 0.2f else 0.05f
        uploadNotice = null
        canRetryUpload = false
        scope.launch {
            val outcome = StoriesNotesRepository.postMediaStory(
                context = context,
                uri = uri,
                isVideo = isVideo,
                caption = caption,
                retryFrom = retryPayload,
                onProgress = { prog -> uploadProgress = prog }
            )
            isUploading = false
            when (outcome) {
                is StoryPostOutcome.Success -> {
                    pendingRetryUpload = null
                    canRetryUpload = false
                    onDismiss()
                }
                is StoryPostOutcome.Failure -> {
                    if (outcome.message == context.getString(R.string.outbox_waiting_connection)) {
                        waitingIsVideo = isVideo
                        waitingForConnection = true
                        uploadNotice = null
                        canRetryUpload = false
                    } else {
                        uploadNotice = outcome.message
                        canRetryUpload = outcome.canRetry
                        pendingRetryUpload = if (outcome.canRetry) outcome.pendingUpload else null
                    }
                }
            }
        }
    }

    LaunchedEffect(waitingForConnection, isHubStoryReady) {
        if (waitingForConnection && isHubStoryReady && !isUploading) {
            val uri = if (waitingIsVideo) selectedVideoUri else selectedPhotoUri
            if (uri != null) {
                launchMediaUpload(uri, isVideo = waitingIsVideo, retryPayload = pendingRetryUpload)
            } else {
                waitingForConnection = false
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isUploading) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(enabled = true) {
            if (!isUploading) onDismiss()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioBg)
        ) {
            // Subtle ambient studio glow
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w > 0f && h > 0f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                funkyColors.mango.copy(alpha = 0.11f),
                                Color.Transparent
                            ),
                            center = Offset(w * 0.16f, h * 0.12f),
                            radius = maxOf(w, h) * 0.55f
                        ),
                        center = Offset(w * 0.16f, h * 0.12f),
                        radius = maxOf(w, h) * 0.55f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF38BDF8).copy(alpha = 0.08f),
                                Color.Transparent
                            ),
                            center = Offset(w * 0.85f, h * 0.86f),
                            radius = maxOf(w, h) * 0.52f
                        ),
                        center = Offset(w * 0.85f, h * 0.86f),
                        radius = maxOf(w, h) * 0.52f
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Top Studio Header: Close + Title + Connection pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(StudioSurface)
                            .border(0.85.dp, StudioBorder, CircleShape)
                            .clickable(enabled = !isUploading) { onDismiss() },
                        contentAlignment = Alignment.Center
                    ) {
                        FunkyCloseIcon(color = Color.White, modifier = Modifier.size(16.dp))
                    }

                    Text(
                        text = stringResource(R.string.story_create_title),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 0.2.sp
                    )

                    if (!isHubStoryReady) {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = StudioSurface,
                            border = BorderStroke(0.8.dp, Color(0xFFFBBF24).copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = if (selectedTab == CreateStoryTab.TEXT) "Offline Queue" else "Connecting",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFBBF24),
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.size(44.dp))
                    }
                }

                // Segmented Studio Mode Pill: Photo | Video | Text
                val visibleTabs = listOf(CreateStoryTab.PHOTO, CreateStoryTab.VIDEO, CreateStoryTab.TEXT)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = StudioSurface,
                    border = BorderStroke(0.85.dp, StudioBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        visibleTabs.forEach { tab ->
                            val isSelected = selectedTab == tab
                            val label = when (tab) {
                                CreateStoryTab.PHOTO -> stringResource(R.string.story_tab_photo)
                                CreateStoryTab.VIDEO -> stringResource(R.string.story_tab_video)
                                CreateStoryTab.TEXT -> stringResource(R.string.story_tab_text)
                            }
                            Surface(
                                onClick = {
                                    if (!isUploading) {
                                        selectedTab = tab
                                        uploadNotice = null
                                        canRetryUpload = false
                                        waitingForConnection = false
                                        pendingRetryUpload = null
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) Color.White else Color.Transparent,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .testTag("story_tab_${tab.name.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        color = if (isSelected) StudioBg else Color.White.copy(alpha = 0.68f)
                                    )
                                }
                            }
                        }
                    }
                }

                // Center Interactive Stage (fills available vertical height cleanly)
                when (selectedTab) {
                    CreateStoryTab.PHOTO -> {
                        val photoUri = selectedPhotoUri
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            if (photoUri == null) {
                                StoryStudioEmptyStage(
                                    isVideo = false,
                                    headline = "Share a moment",
                                    subtitle = stringResource(R.string.story_option_gallery),
                                    primaryLabel = stringResource(R.string.story_pick_photo_camera),
                                    secondaryLabel = stringResource(R.string.story_pick_photo_gallery),
                                    primaryTag = "story_photo_camera_btn",
                                    secondaryTag = "story_photo_gallery_btn",
                                    accentColor = funkyColors.mango,
                                    onPrimaryClick = {
                                        val uri = createTempMediaUri("jpg")
                                        pendingCameraUri = uri
                                        takePhotoLauncher.launch(uri)
                                    },
                                    onSecondaryClick = {
                                        pickPhotoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                            } else {
                                StudioMediaPreviewStage(
                                    uri = photoUri,
                                    isVideo = false,
                                    enabled = !isUploading,
                                    onClearClick = {
                                        selectedPhotoUri = null
                                        uploadNotice = null
                                        canRetryUpload = false
                                        waitingForConnection = false
                                        pendingRetryUpload = null
                                    },
                                    onChangeClick = {
                                        pickPhotoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                            }
                        }

                        StoryCaptionInput(
                            caption = caption,
                            enabled = !isUploading,
                            accentColor = funkyColors.mango,
                            onCaptionChange = { caption = it }
                        )

                        if (waitingForConnection && !waitingIsVideo) {
                            StoryWaitingConnectionBanner(
                                accentColor = funkyColors.mango,
                                onCancel = { waitingForConnection = false }
                            )
                        } else if (uploadNotice != null) {
                            StoryCalmRetryBanner(
                                message = uploadNotice!!,
                                canRetry = canRetryUpload && photoUri != null,
                                onRetry = {
                                    if (photoUri != null) {
                                        launchMediaUpload(photoUri, isVideo = false, retryPayload = pendingRetryUpload)
                                    }
                                }
                            )
                        }

                        StoryShareButton(
                            enabled = photoUri != null && !isUploading,
                            isUploading = isUploading,
                            uploadProgress = uploadProgress,
                            accentColor = funkyColors.mango,
                            onAccentColor = funkyColors.onMango,
                            onClick = {
                                if (photoUri != null) {
                                    launchMediaUpload(photoUri, isVideo = false, retryPayload = null)
                                }
                            },
                            testTag = "story_media_post_button"
                        )
                    }

                    CreateStoryTab.VIDEO -> {
                        val videoUri = selectedVideoUri
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            if (videoUri == null) {
                                StoryStudioEmptyStage(
                                    isVideo = true,
                                    headline = "Record or pick a clip",
                                    subtitle = stringResource(R.string.story_video_too_long),
                                    primaryLabel = stringResource(R.string.story_pick_video_camera),
                                    secondaryLabel = stringResource(R.string.story_pick_video_gallery),
                                    primaryTag = "story_video_camera_btn",
                                    secondaryTag = "story_video_gallery_btn",
                                    accentColor = funkyColors.mango,
                                    onPrimaryClick = {
                                        val uri = createTempMediaUri("mp4")
                                        pendingCameraUri = uri
                                        recordVideoLauncher.launch(uri)
                                    },
                                    onSecondaryClick = {
                                        pickVideoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                        )
                                    }
                                )
                            } else {
                                StudioMediaPreviewStage(
                                    uri = videoUri,
                                    isVideo = true,
                                    enabled = !isUploading,
                                    onClearClick = {
                                        selectedVideoUri = null
                                        isVideoTooLong = false
                                        uploadNotice = null
                                        canRetryUpload = false
                                        waitingForConnection = false
                                        pendingRetryUpload = null
                                    },
                                    onChangeClick = {
                                        pickVideoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                        )
                                    }
                                )
                            }
                        }

                        StoryCaptionInput(
                            caption = caption,
                            enabled = !isUploading,
                            accentColor = funkyColors.mango,
                            onCaptionChange = { caption = it }
                        )

                        if (waitingForConnection && waitingIsVideo) {
                            StoryWaitingConnectionBanner(
                                accentColor = funkyColors.mango,
                                onCancel = { waitingForConnection = false }
                            )
                        } else if (uploadNotice != null) {
                            StoryCalmRetryBanner(
                                message = uploadNotice!!,
                                canRetry = canRetryUpload && videoUri != null,
                                onRetry = {
                                    if (videoUri != null) {
                                        launchMediaUpload(videoUri, isVideo = true, retryPayload = pendingRetryUpload)
                                    }
                                }
                            )
                        }

                        StoryShareButton(
                            enabled = videoUri != null && !isUploading && !isVideoTooLong,
                            isUploading = isUploading,
                            uploadProgress = uploadProgress,
                            accentColor = funkyColors.mango,
                            onAccentColor = funkyColors.onMango,
                            onClick = {
                                if (videoUri != null) {
                                    launchMediaUpload(videoUri, isVideo = true, retryPayload = null)
                                }
                            },
                            testTag = "story_video_post_button"
                        )
                    }

                    CreateStoryTab.TEXT -> {
                        val colors = StoryStyle.gradients.getOrElse(bgIndex) { StoryStyle.gradients.first() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(26.dp))
                                .background(Brush.verticalGradient(colors))
                                .border(0.9.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(26.dp))
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicTextField(
                                value = storyText,
                                onValueChange = { if (it.length <= 200) storyText = it },
                                textStyle = TextStyle(
                                    fontSize = 25.sp,
                                    lineHeight = 33.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    textAlign = TextAlign.Center
                                ),
                                cursorBrush = SolidColor(Color.White),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("story_text_composer_input"),
                                decorationBox = { inner ->
                                    Box(contentAlignment = Alignment.Center) {
                                        if (storyText.isEmpty()) {
                                            Text(
                                                text = stringResource(R.string.story_text_hint),
                                                fontSize = 24.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White.copy(alpha = 0.68f),
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                        inner()
                                    }
                                }
                            )
                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = Color.Black.copy(alpha = 0.28f),
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Text(
                                    text = "${storyText.length}/200",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White.copy(alpha = 0.90f),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Gradient Backdrop Rail
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StoryStyle.gradients.forEachIndexed { idx, palette ->
                                val selected = idx == bgIndex
                                val swatchScale by animateFloatAsState(
                                    targetValue = if (selected) 1.15f else 1f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    ),
                                    label = "storySwatchScale_$idx"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .graphicsLayer {
                                            scaleX = swatchScale
                                            scaleY = swatchScale
                                        }
                                        .clip(CircleShape)
                                        .background(Brush.verticalGradient(palette))
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) Color.White else Color.White.copy(alpha = 0.35f),
                                            shape = CircleShape
                                        )
                                        .clickable { bgIndex = idx }
                                )
                            }
                        }

                        if (uploadNotice != null) {
                            StoryCalmRetryBanner(
                                message = uploadNotice!!,
                                canRetry = canRetryUpload,
                                onRetry = {
                                    if (!isUploading && storyText.isNotBlank()) {
                                        isUploading = true
                                        uploadNotice = null
                                        canRetryUpload = false
                                        scope.launch {
                                            when (val outcome = StoriesNotesRepository.postTextStory(storyText, bgIndex)) {
                                                OptimisticPostOutcome.PostedNow -> {
                                                    isUploading = false
                                                    onDismiss()
                                                }
                                                OptimisticPostOutcome.QueuedOffline -> {
                                                    isUploading = false
                                                    queuedTextNoticeVisible = true
                                                    delay(950L)
                                                    onDismiss()
                                                }
                                                is OptimisticPostOutcome.Failure -> {
                                                    isUploading = false
                                                    if (outcome.message != "empty") {
                                                        uploadNotice = outcome.message
                                                        canRetryUpload = true
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            )
                        }

                        AnimatedVisibility(visible = queuedTextNoticeVisible) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = funkyColors.mango.copy(alpha = 0.16f),
                                border = BorderStroke(0.8.dp, funkyColors.mango.copy(alpha = 0.48f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("story_queued_result_chip")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = funkyColors.mango
                                    )
                                    Text(
                                        text = stringResource(R.string.outbox_will_post_when_connected),
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                if (isUploading) return@Button
                                isUploading = true
                                uploadNotice = null
                                canRetryUpload = false
                                scope.launch {
                                    when (val outcome = StoriesNotesRepository.postTextStory(storyText, bgIndex)) {
                                        OptimisticPostOutcome.PostedNow -> {
                                            isUploading = false
                                            onDismiss()
                                        }
                                        OptimisticPostOutcome.QueuedOffline -> {
                                            isUploading = false
                                            queuedTextNoticeVisible = true
                                            delay(950L)
                                            onDismiss()
                                        }
                                        is OptimisticPostOutcome.Failure -> {
                                            isUploading = false
                                            if (outcome.message != "empty") {
                                                uploadNotice = outcome.message
                                                canRetryUpload = true
                                            }
                                        }
                                    }
                                }
                            },
                            enabled = !isUploading && storyText.isNotBlank(),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = funkyColors.mango,
                                contentColor = funkyColors.onMango,
                                disabledContainerColor = StudioSurface,
                                disabledContentColor = Color.White.copy(alpha = 0.40f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("story_text_post_button")
                        ) {
                            if (isUploading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = funkyColors.onMango
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.story_post_action),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold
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
private fun StoryStudioEmptyStage(
    isVideo: Boolean,
    headline: String,
    subtitle: String,
    primaryLabel: String,
    secondaryLabel: String,
    primaryTag: String,
    secondaryTag: String,
    accentColor: Color,
    onPrimaryClick: () -> Unit,
    onSecondaryClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f))
                    .border(1.2.dp, accentColor.copy(alpha = 0.42f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(30.dp)) {
                    val w = size.width
                    val h = size.height
                    val strokeW = 2.2.dp.toPx()
                    if (isVideo) {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(w * 0.08f, h * 0.22f),
                            size = Size(w * 0.58f, h * 0.56f),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                            style = Stroke(width = strokeW)
                        )
                        drawLine(
                            color = Color.White,
                            start = Offset(w * 0.68f, h * 0.40f),
                            end = Offset(w * 0.92f, h * 0.28f),
                            strokeWidth = strokeW
                        )
                        drawLine(
                            color = Color.White,
                            start = Offset(w * 0.92f, h * 0.28f),
                            end = Offset(w * 0.92f, h * 0.72f),
                            strokeWidth = strokeW
                        )
                        drawLine(
                            color = Color.White,
                            start = Offset(w * 0.92f, h * 0.72f),
                            end = Offset(w * 0.68f, h * 0.60f),
                            strokeWidth = strokeW
                        )
                    } else {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(w * 0.08f, h * 0.22f),
                            size = Size(w * 0.84f, h * 0.64f),
                            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                            style = Stroke(width = strokeW)
                        )
                        drawCircle(
                            color = accentColor,
                            radius = w * 0.15f,
                            center = Offset(w * 0.50f, h * 0.54f),
                            style = Stroke(width = strokeW)
                        )
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(w * 0.34f, h * 0.12f),
                            size = Size(w * 0.32f, h * 0.10f),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = headline,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.62f),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(26.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    onClick = onPrimaryClick,
                    shape = RoundedCornerShape(16.dp),
                    color = StudioCard,
                    border = BorderStroke(1.dp, StudioBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag(primaryTag)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = primaryLabel,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    onClick = onSecondaryClick,
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag(secondaryTag)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = secondaryLabel,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = StudioBg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun StudioMediaPreviewStage(
    uri: Uri,
    isVideo: Boolean,
    enabled: Boolean,
    onClearClick: () -> Unit,
    onChangeClick: () -> Unit
) {
    val context = LocalContext.current
    var videoThumb by remember(uri, isVideo) { mutableStateOf<Bitmap?>(null) }
    var videoDurationLabel by remember(uri, isVideo) { mutableStateOf<String?>(null) }
    var isVideoPlaying by remember(uri, isVideo) { mutableStateOf(false) }

    LaunchedEffect(uri, isVideo) {
        if (!isVideo) {
            videoThumb = null
            videoDurationLabel = null
            isVideoPlaying = false
            return@LaunchedEffect
        }
        val (bmp, durText) = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val sec = ((durMs + 500L) / 1000L).coerceAtLeast(0L)
                val formatted = if (sec > 0L) String.format("0:%02d", sec.coerceAtMost(59L)) else null
                frame to formatted
            } catch (_: Throwable) {
                null to null
            } finally {
                runCatching { retriever.release() }
            }
        }
        videoThumb = bmp
        videoDurationLabel = durText
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(26.dp))
            .background(StudioSurface)
            .border(0.9.dp, StudioBorder, RoundedCornerShape(26.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (isVideo) {
            if (isVideoPlaying) {
                val player = remember(uri) {
                    ExoPlayer.Builder(context).build().apply {
                        setMediaItem(MediaItem.fromUri(uri))
                        repeatMode = Player.REPEAT_MODE_ALL
                        prepare()
                        playWhenReady = true
                    }
                }
                DisposableEffect(player) {
                    onDispose { player.release() }
                }
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { it.player = player },
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { isVideoPlaying = false }
                )
            } else {
                val thumb = videoThumb
                if (thumb != null) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = "Video story preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { isVideoPlaying = true }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.linearGradient(listOf(Color(0xFF151C28), Color(0xFF232C3F))))
                            .clickable { isVideoPlaying = true }
                    )
                }
            }
        } else {
            AsyncImage(
                model = uri,
                contentDescription = "Story preview",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top & bottom subtle gradient scrims so overlay controls always have crisp contrast
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.54f), Color.Transparent)))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.58f))))
        )

        // Top-left media pill
        Surface(
            shape = RoundedCornerShape(100.dp),
            color = Color(0xCC090B10),
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.24f)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
        ) {
            Text(
                text = when {
                    isVideo && !videoDurationLabel.isNullOrBlank() -> "VIDEO · $videoDurationLabel"
                    isVideo -> "VIDEO"
                    else -> "PHOTO"
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
            )
        }

        // Top-right Change + Clear pills
        if (enabled) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onChangeClick,
                    shape = RoundedCornerShape(100.dp),
                    color = Color(0xCC090B10),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.28f))
                ) {
                    Text(
                        text = stringResource(
                            if (isVideo) R.string.story_pick_video_gallery else R.string.story_pick_photo_gallery
                        ),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC090B10))
                        .border(0.75.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                        .clickable { onClearClick() },
                    contentAlignment = Alignment.Center
                ) {
                    FunkyCloseIcon(color = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }

        if (isVideo && !isVideoPlaying) {
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC090B10))
                    .border(1.2.dp, Color.White.copy(alpha = 0.42f), CircleShape)
                    .clickable { isVideoPlaying = true },
                contentAlignment = Alignment.Center
            ) {
                FunkyPlayIcon(color = Color.White, modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun StoryCaptionInput(
    caption: String,
    enabled: Boolean,
    accentColor: Color,
    onCaptionChange: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = StudioSurface,
        border = BorderStroke(0.9.dp, StudioBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = caption,
                onValueChange = { if (enabled && it.length <= 140) onCaptionChange(it) },
                enabled = enabled,
                textStyle = TextStyle(fontSize = 14.sp, color = Color.White),
                cursorBrush = SolidColor(accentColor),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (caption.isEmpty()) {
                        Text(
                            text = stringResource(R.string.story_caption_hint),
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.50f)
                        )
                    }
                    inner()
                }
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${caption.length}/140",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.55f)
            )
        }
    }
}

@Composable
private fun StoryWaitingConnectionBanner(
    accentColor: Color,
    onCancel: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioSurface,
        border = BorderStroke(0.85.dp, accentColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("story_waiting_connection_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = accentColor
            )
            Text(
                text = stringResource(R.string.outbox_waiting_connection),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onCancel,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("story_waiting_cancel_btn")
            ) {
                Text(
                    text = stringResource(R.string.hub_cancel_action),
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
            }
        }
    }
}

@Composable
private fun StoryCalmRetryBanner(
    message: String,
    canRetry: Boolean,
    onRetry: () -> Unit
) {
    val errorColor = Color(0xFFF87171)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = errorColor.copy(alpha = 0.14f),
        border = BorderStroke(0.85.dp, errorColor.copy(alpha = 0.38f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(errorColor)
            )
            Text(
                text = message,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier.weight(1f)
            )
            if (canRetry) {
                Surface(
                    onClick = onRetry,
                    shape = RoundedCornerShape(100.dp),
                    color = Color.White,
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("story_retry_upload_btn")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.retry),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = StudioBg
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryShareButton(
    enabled: Boolean,
    isUploading: Boolean,
    uploadProgress: Float,
    accentColor: Color,
    onAccentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    val pct = (uploadProgress.coerceIn(0f, 1f) * 100f).roundToInt()
    val animatedFill by animateFloatAsState(
        targetValue = uploadProgress.coerceIn(0.05f, 1f),
        animationSpec = tween(180),
        label = "storyUploadFill"
    )
    if (isUploading) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = StudioSurface,
            border = BorderStroke(0.9.dp, StudioBorder),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag(testTag)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(animatedFill)
                        .background(accentColor)
                )
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.story_uploading_percent_format, pct),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (animatedFill > 0.52f) onAccentColor else Color.White
                    )
                }
            }
        }
    } else {
        Button(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accentColor,
                contentColor = onAccentColor,
                disabledContainerColor = StudioSurface,
                disabledContentColor = Color.White.copy(alpha = 0.40f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag(testTag)
        ) {
            Text(
                text = stringResource(R.string.story_post_action),
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}
