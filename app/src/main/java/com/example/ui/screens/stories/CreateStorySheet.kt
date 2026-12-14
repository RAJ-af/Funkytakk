package com.example.ui.screens.stories

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import com.example.ui.components.FunkyPlayIcon
import com.example.ui.stories.StoryStyle
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = funkyColors.bg,
                            border = BorderStroke(1.dp, funkyColors.line),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(text = "📷", fontSize = 32.sp)
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    StorySourcePill(
                                        label = stringResource(R.string.story_pick_photo_camera),
                                        onClick = {
                                            val uri = createTempMediaUri("jpg")
                                            pendingCameraUri = uri
                                            takePhotoLauncher.launch(uri)
                                        },
                                        modifier = Modifier.testTag("story_photo_camera_btn")
                                    )
                                    StorySourcePill(
                                        label = stringResource(R.string.story_pick_photo_gallery),
                                        onClick = {
                                            pickPhotoLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        modifier = Modifier.testTag("story_photo_gallery_btn")
                                    )
                                }
                            }
                        }
                    } else {
                        MediaPreviewCard(
                            uri = photoUri,
                            isVideo = false,
                            enabled = !isUploading,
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
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = funkyColors.bg,
                            border = BorderStroke(1.dp, funkyColors.line),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(text = "🎥", fontSize = 32.sp)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.story_video_too_long),
                                    fontSize = 11.5.sp,
                                    color = funkyColors.mute
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    StorySourcePill(
                                        label = stringResource(R.string.story_pick_video_camera),
                                        onClick = {
                                            val uri = createTempMediaUri("mp4")
                                            pendingCameraUri = uri
                                            recordVideoLauncher.launch(uri)
                                        },
                                        modifier = Modifier.testTag("story_video_camera_btn")
                                    )
                                    StorySourcePill(
                                        label = stringResource(R.string.story_pick_video_gallery),
                                        onClick = {
                                            pickVideoLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                            )
                                        },
                                        modifier = Modifier.testTag("story_video_gallery_btn")
                                    )
                                }
                            }
                        }
                    } else {
                        MediaPreviewCard(
                            uri = videoUri,
                            isVideo = true,
                            enabled = !isUploading,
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
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StoryStyle.gradients.forEachIndexed { idx, palette ->
                            val selected = idx == bgIndex
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Brush.verticalGradient(palette))
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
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
private fun StorySourcePill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = funkyColors.surface,
        border = BorderStroke(1.dp, funkyColors.line),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.ink
            )
        }
    }
}

@Composable
private fun MediaPreviewCard(
    uri: Uri,
    isVideo: Boolean,
    enabled: Boolean,
    onChangeClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(230.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = uri,
            contentDescription = "Story preview",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (isVideo) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                FunkyPlayIcon(color = Color.White, modifier = Modifier.size(22.dp))
            }
        }
        Surface(
            onClick = onChangeClick,
            enabled = enabled,
            shape = RoundedCornerShape(100.dp),
            color = Color.Black.copy(alpha = 0.72f),
            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.35f)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp)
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
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = funkyColors.soft,
        border = BorderStroke(0.8.dp, funkyColors.line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = message,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = funkyColors.ink,
                modifier = Modifier.weight(1f)
            )
            if (canRetry) {
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("story_retry_upload_btn")
                ) {
                    Text(
                        text = stringResource(R.string.retry),
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.mango
                    )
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
                        .fillMaxWidth(uploadProgress.coerceIn(0.05f, 1f))
                        .background(funkyColors.mango)
                )
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.story_uploading_percent_format, pct),
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink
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
