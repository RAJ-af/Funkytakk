package com.example.ui.screens.stories

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.core.content.FileProvider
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

@OptIn(ExperimentalMaterial3Api::class)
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

    // Automatically upload pending media draft when Hub becomes Ready with "stories" feature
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

    ModalBottomSheet(
        onDismissRequest = { if (!isUploading) onDismiss() },
        containerColor = funkyColors.surface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.story_create_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
                if (!isHubStoryReady) {
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = funkyColors.soft,
                        border = BorderStroke(0.6.dp, funkyColors.line)
                    ) {
                        Text(
                            text = if (selectedTab == CreateStoryTab.TEXT) {
                                stringResource(R.string.outbox_will_post_when_connected)
                            } else {
                                stringResource(R.string.hub_starting_up_stories)
                            },
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.mute,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 3-Tab Segmented Switch: Photo | Video | Text
            val visibleTabs = listOf(CreateStoryTab.PHOTO, CreateStoryTab.VIDEO, CreateStoryTab.TEXT)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = funkyColors.soft,
                border = BorderStroke(0.8.dp, funkyColors.line),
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
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) funkyColors.surface else Color.Transparent,
                            shadowElevation = if (isSelected) 1.dp else 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .testTag("story_tab_${tab.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (isSelected) funkyColors.ink else funkyColors.mute
                                )
                            }
                        }
                    }
                }
            }

            when (selectedTab) {
                CreateStoryTab.PHOTO -> {
                    val photoUri = selectedPhotoUri
                    if (photoUri == null) {
                        StoryEmptyMediaPickerCard(
                            isVideo = false,
                            subtitle = stringResource(R.string.story_option_gallery),
                            primaryLabel = stringResource(R.string.story_pick_photo_camera),
                            secondaryLabel = stringResource(R.string.story_pick_photo_gallery),
                            primaryTag = "story_photo_camera_btn",
                            secondaryTag = "story_photo_gallery_btn",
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
                        MediaPreviewCard(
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

                    StoryCaptionInput(
                        caption = caption,
                        enabled = !isUploading,
                        onCaptionChange = { caption = it }
                    )

                    if (waitingForConnection && !waitingIsVideo) {
                        StoryWaitingConnectionBanner(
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
                    if (videoUri == null) {
                        StoryEmptyMediaPickerCard(
                            isVideo = true,
                            subtitle = stringResource(R.string.story_video_too_long),
                            primaryLabel = stringResource(R.string.story_pick_video_camera),
                            secondaryLabel = stringResource(R.string.story_pick_video_gallery),
                            primaryTag = "story_video_camera_btn",
                            secondaryTag = "story_video_gallery_btn",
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
                        MediaPreviewCard(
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

                    StoryCaptionInput(
                        caption = caption,
                        enabled = !isUploading,
                        onCaptionChange = { caption = it }
                    )

                    if (waitingForConnection && waitingIsVideo) {
                        StoryWaitingConnectionBanner(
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
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Brush.verticalGradient(colors))
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicTextField(
                            value = storyText,
                            onValueChange = { if (it.length <= 200) storyText = it },
                            textStyle = TextStyle(
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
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
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White.copy(alpha = 0.72f),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                        Text(
                            text = "${storyText.length}/200",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.align(Alignment.BottomEnd)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StoryStyle.gradients.forEachIndexed { idx, palette ->
                            val selected = idx == bgIndex
                            val swatchScale by animateFloatAsState(
                                targetValue = if (selected) 1.16f else 1f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                ),
                                label = "storySwatchScale_$idx"
                            )
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .graphicsLayer {
                                        scaleX = swatchScale
                                        scaleY = swatchScale
                                    }
                                    .clip(CircleShape)
                                    .background(Brush.verticalGradient(palette))
                                    .border(
                                        width = if (selected) 2.6.dp else 1.dp,
                                        color = if (selected) funkyColors.ink else Color.White.copy(alpha = 0.55f),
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
                            color = funkyColors.mango.copy(alpha = 0.14f),
                            border = BorderStroke(0.8.dp, funkyColors.mango.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("story_queued_result_chip")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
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
                                    color = funkyColors.ink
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
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = funkyColors.mango,
                            contentColor = funkyColors.onMango,
                            disabledContainerColor = funkyColors.soft,
                            disabledContentColor = funkyColors.mute
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("story_text_post_button")
                    ) {
                        if (isUploading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = funkyColors.onMango)
                        } else {
                            Text(text = stringResource(R.string.story_post_action), fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryEmptyMediaPickerCard(
    isVideo: Boolean,
    subtitle: String,
    primaryLabel: String,
    secondaryLabel: String,
    primaryTag: String,
    secondaryTag: String,
    onPrimaryClick: () -> Unit,
    onSecondaryClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = funkyColors.soft.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, funkyColors.line),
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(funkyColors.mango.copy(alpha = 0.14f))
                    .border(1.dp, funkyColors.mango.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(26.dp)) {
                    val w = size.width
                    val h = size.height
                    val strokeW = 2.dp.toPx()
                    if (isVideo) {
                        drawRoundRect(
                            color = funkyColors.ink,
                            topLeft = Offset(w * 0.08f, h * 0.22f),
                            size = Size(w * 0.58f, h * 0.56f),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                            style = Stroke(width = strokeW)
                        )
                        drawLine(
                            color = funkyColors.ink,
                            start = Offset(w * 0.68f, h * 0.40f),
                            end = Offset(w * 0.92f, h * 0.28f),
                            strokeWidth = strokeW
                        )
                        drawLine(
                            color = funkyColors.ink,
                            start = Offset(w * 0.92f, h * 0.28f),
                            end = Offset(w * 0.92f, h * 0.72f),
                            strokeWidth = strokeW
                        )
                        drawLine(
                            color = funkyColors.ink,
                            start = Offset(w * 0.92f, h * 0.72f),
                            end = Offset(w * 0.68f, h * 0.60f),
                            strokeWidth = strokeW
                        )
                    } else {
                        drawRoundRect(
                            color = funkyColors.ink,
                            topLeft = Offset(w * 0.08f, h * 0.22f),
                            size = Size(w * 0.84f, h * 0.64f),
                            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                            style = Stroke(width = strokeW)
                        )
                        drawCircle(
                            color = funkyColors.mango,
                            radius = w * 0.14f,
                            center = Offset(w * 0.50f, h * 0.54f),
                            style = Stroke(width = strokeW)
                        )
                        drawRoundRect(
                            color = funkyColors.ink,
                            topLeft = Offset(w * 0.34f, h * 0.12f),
                            size = Size(w * 0.32f, h * 0.10f),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = subtitle,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = funkyColors.mute,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StorySourcePill(
                    label = primaryLabel,
                    emphasized = false,
                    onClick = onPrimaryClick,
                    modifier = Modifier.testTag(primaryTag)
                )
                StorySourcePill(
                    label = secondaryLabel,
                    emphasized = true,
                    onClick = onSecondaryClick,
                    modifier = Modifier.testTag(secondaryTag)
                )
            }
        }
    }
}

@Composable
private fun StorySourcePill(
    label: String,
    emphasized: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (emphasized) funkyColors.mango else funkyColors.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (emphasized) funkyColors.mango else funkyColors.line
        ),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (emphasized) funkyColors.onMango else funkyColors.ink
            )
        }
    }
}

@Composable
private fun MediaPreviewCard(
    uri: Uri,
    isVideo: Boolean,
    enabled: Boolean,
    onClearClick: () -> Unit,
    onChangeClick: () -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    var videoThumb by remember(uri, isVideo) { mutableStateOf<Bitmap?>(null) }
    var videoDurationLabel by remember(uri, isVideo) { mutableStateOf<String?>(null) }

    LaunchedEffect(uri, isVideo) {
        if (!isVideo) {
            videoThumb = null
            videoDurationLabel = null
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
            .fillMaxWidth()
            .height(236.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(funkyColors.soft)
            .border(0.9.dp, funkyColors.line, RoundedCornerShape(22.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (isVideo) {
            val thumb = videoThumb
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = "Video story preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF151C28), Color(0xFF232C3F))
                            )
                        )
                )
            }
        } else {
            AsyncImage(
                model = uri,
                contentDescription = "Story preview",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top & bottom subtle gradient scrims so overlay controls are always legible
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                    )
                )
        )

        // Top-left media badge
        Surface(
            shape = RoundedCornerShape(100.dp),
            color = Color(0xCC0D1119),
            border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.24f)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
        ) {
            Text(
                text = when {
                    isVideo && !videoDurationLabel.isNullOrBlank() -> "VIDEO · $videoDurationLabel"
                    isVideo -> "VIDEO"
                    else -> "PHOTO"
                },
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }

        // Top-right clear selection button
        if (enabled) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC0D1119))
                    .border(0.7.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                    .clickable { onClearClick() },
                contentAlignment = Alignment.Center
            ) {
                FunkyCloseIcon(color = Color.White, modifier = Modifier.size(14.dp))
            }
        }

        if (isVideo) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(Color(0xBB0D1119))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                FunkyPlayIcon(color = Color.White, modifier = Modifier.size(22.dp))
            }
        }

        Surface(
            onClick = onChangeClick,
            enabled = enabled,
            shape = RoundedCornerShape(100.dp),
            color = Color(0xD90E131D),
            contentColor = Color.White,
            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.35f)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp)
        ) {
            Text(
                text = stringResource(
                    if (isVideo) R.string.story_pick_video_gallery else R.string.story_pick_photo_gallery
                ),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
    }
}

@Composable
private fun StoryCaptionInput(
    caption: String,
    enabled: Boolean,
    onCaptionChange: (String) -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = funkyColors.bg,
        border = BorderStroke(1.dp, funkyColors.line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = caption,
                onValueChange = { if (enabled && it.length <= 140) onCaptionChange(it) },
                enabled = enabled,
                textStyle = TextStyle(fontSize = 14.sp, color = funkyColors.ink),
                cursorBrush = SolidColor(funkyColors.mango),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (caption.isEmpty()) {
                        Text(
                            text = stringResource(R.string.story_caption_hint),
                            fontSize = 14.sp,
                            color = funkyColors.mute
                        )
                    }
                    inner()
                }
            )
            Text(
                text = "${caption.length}/140",
                fontSize = 11.sp,
                color = funkyColors.mute
            )
        }
    }
}

@Composable
private fun StoryWaitingConnectionBanner(
    onCancel: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = funkyColors.soft,
        border = BorderStroke(0.8.dp, funkyColors.line),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("story_waiting_connection_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = funkyColors.mango
            )
            Text(
                text = stringResource(R.string.outbox_waiting_connection),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = funkyColors.ink,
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
                    color = funkyColors.ink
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
    val funkyColors = LocalFunkyColors.current
    val errorColor = Color(0xFFEF4444)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = errorColor.copy(alpha = 0.11f),
        border = BorderStroke(0.8.dp, errorColor.copy(alpha = 0.36f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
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
                color = funkyColors.ink,
                modifier = Modifier.weight(1f)
            )
            if (canRetry) {
                Surface(
                    onClick = onRetry,
                    shape = RoundedCornerShape(100.dp),
                    color = errorColor.copy(alpha = 0.18f),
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
                            color = funkyColors.ink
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
    onClick: () -> Unit,
    testTag: String
) {
    val funkyColors = LocalFunkyColors.current
    val pct = (uploadProgress.coerceIn(0f, 1f) * 100f).roundToInt()
    val animatedFill by animateFloatAsState(
        targetValue = uploadProgress.coerceIn(0.05f, 1f),
        animationSpec = tween(180),
        label = "storyUploadFill"
    )
    if (isUploading) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = funkyColors.soft,
            border = BorderStroke(1.dp, funkyColors.line),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag(testTag)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(animatedFill)
                        .background(funkyColors.mango)
                )
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.story_uploading_percent_format, pct),
                        fontWeight = FontWeight.ExtraBold,
                        color = if (animatedFill > 0.52f) funkyColors.onMango else funkyColors.ink
                    )
                }
            }
        }
    } else {
        Button(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = funkyColors.mango,
                contentColor = funkyColors.onMango,
                disabledContainerColor = funkyColors.soft,
                disabledContentColor = funkyColors.mute
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag(testTag)
        ) {
            Text(
                text = stringResource(R.string.story_post_action),
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}
