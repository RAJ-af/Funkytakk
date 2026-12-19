package com.example.ui.screens.stories

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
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
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.stories.StoriesNotesRepository
import com.example.ui.components.FunkyCloseIcon
import com.example.ui.components.FunkyPlayIcon
import com.example.ui.components.Story3DCameraOrb
import com.example.ui.components.Story3DGalleryOrb
import com.example.ui.components.Story3DSendPlaneIcon
import com.example.ui.components.Story3DTextAaOrb
import com.example.ui.components.Story3DVideoReelOrb
import com.example.ui.stories.StoryStyle
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private enum class CreateStoryTab { PHOTO, VIDEO, TEXT }

private val StudioBg = Color(0xFF07090F)
private val StudioSurface = Color(0xFF111623)
private val StudioCard = Color(0xFF181F30)
private val StudioBorder = Color.White.copy(alpha = 0.14f)

@Composable
fun CreateStorySheet(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current

    var selectedTab by remember { mutableStateOf(CreateStoryTab.PHOTO) }

    var selectedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var selectedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var storyText by remember { mutableStateOf("") }
    var bgIndex by remember { mutableIntStateOf(0) }
    var caption by remember { mutableStateOf("") }

    var inlineNotice by remember { mutableStateOf<String?>(null) }
    var isVideoTooLong by remember { mutableStateOf(false) }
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
            inlineNotice = null
        }
    }

    fun handlePickedVideo(uri: Uri) {
        selectedVideoUri = uri
        selectedTab = CreateStoryTab.VIDEO
        val durMs = StoriesNotesRepository.extractVideoDurationMs(context, uri)
        if (durMs > 15_500L) {
            isVideoTooLong = true
            inlineNotice = StoriesNotesRepository.localizedStoryErrorMessage(context, "video_too_long")
        } else {
            isVideoTooLong = false
            inlineNotice = null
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
            inlineNotice = null
        }
    }

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            handlePickedVideo(uri)
        }
    }

    fun triggerInstantShare() {
        when (selectedTab) {
            CreateStoryTab.PHOTO -> {
                val uri = selectedPhotoUri ?: return
                val err = StoriesNotesRepository.submitMediaStoryFast(
                    context = context,
                    uri = uri,
                    isVideo = false,
                    caption = caption
                )
                if (err != null) {
                    inlineNotice = err
                } else {
                    onDismiss()
                }
            }
            CreateStoryTab.VIDEO -> {
                val uri = selectedVideoUri ?: return
                if (isVideoTooLong) {
                    inlineNotice = StoriesNotesRepository.localizedStoryErrorMessage(context, "video_too_long")
                    return
                }
                val err = StoriesNotesRepository.submitMediaStoryFast(
                    context = context,
                    uri = uri,
                    isVideo = true,
                    caption = caption
                )
                if (err != null) {
                    inlineNotice = err
                } else {
                    onDismiss()
                }
            }
            CreateStoryTab.TEXT -> {
                if (StoriesNotesRepository.submitTextStoryFast(storyText, bgIndex)) {
                    onDismiss()
                }
            }
        }
    }

    val canShareCurrent = when (selectedTab) {
        CreateStoryTab.PHOTO -> selectedPhotoUri != null
        CreateStoryTab.VIDEO -> selectedVideoUri != null && !isVideoTooLong
        CreateStoryTab.TEXT -> storyText.isNotBlank()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.let { win ->
                win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                WindowCompat.setDecorFitsSystemWindows(win, false)
                @Suppress("DEPRECATION")
                win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
        BackHandler(enabled = true, onBack = onDismiss)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioBg)
        ) {
            val isCompactViewport = maxHeight < 700.dp

            // Ambient 3D Studio Lighting Orbs
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w > 0f && h > 0f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFFF6B9D).copy(alpha = 0.14f), Color.Transparent),
                            center = Offset(w * 0.15f, h * 0.10f),
                            radius = maxOf(w, h) * 0.55f
                        ),
                        center = Offset(w * 0.15f, h * 0.10f),
                        radius = maxOf(w, h) * 0.55f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF38BDF8).copy(alpha = 0.11f), Color.Transparent),
                            center = Offset(w * 0.88f, h * 0.85f),
                            radius = maxOf(w, h) * 0.52f
                        ),
                        center = Offset(w * 0.88f, h * 0.85f),
                        radius = maxOf(w, h) * 0.52f
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = if (isCompactViewport) 6.dp else 10.dp),
                verticalArrangement = Arrangement.spacedBy(if (isCompactViewport) 8.dp else 10.dp)
            ) {
                // Pinned Instagram Top Bar: Close | Title | Top glossy Share Pill (ZERO "Connecting" text)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss)
                            .testTag("story_close_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .shadow(6.dp, CircleShape)
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(listOf(Color(0xFF222A3D), StudioSurface))
                                )
                                .border(0.9.dp, StudioBorder, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            FunkyCloseIcon(color = Color.White, modifier = Modifier.size(15.dp))
                        }
                    }

                    Text(
                        text = stringResource(R.string.story_create_title),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 0.2.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )

                    val topShareBrush = if (canShareCurrent) {
                        Brush.horizontalGradient(
                            listOf(Color(0xFFFF7A59), funkyColors.mango, Color(0xFFE879F9))
                        )
                    } else {
                        Brush.horizontalGradient(listOf(StudioSurface, StudioSurface))
                    }
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .shadow(
                                elevation = if (canShareCurrent) 8.dp else 0.dp,
                                shape = RoundedCornerShape(100.dp),
                                ambientColor = funkyColors.mango.copy(alpha = 0.45f)
                            )
                            .clip(RoundedCornerShape(100.dp))
                            .background(topShareBrush)
                            .border(
                                width = if (canShareCurrent) 0.9.dp else 0.7.dp,
                                color = if (canShareCurrent) Color.White.copy(alpha = 0.35f) else StudioBorder,
                                shape = RoundedCornerShape(100.dp)
                            )
                            .testTag("story_top_share_button")
                            .clickable(enabled = canShareCurrent, onClick = ::triggerInstantShare)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.story_insta_share_short),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (canShareCurrent) Color.White else Color.White.copy(alpha = 0.42f)
                            )
                            Story3DSendPlaneIcon(
                                size = 14.dp,
                                tint = if (canShareCurrent) Color.White else Color.White.copy(alpha = 0.42f)
                            )
                        }
                    }
                }

                // 3D Frosted Segmented Mode Pill: Photo | Video | Text
                val visibleTabs = listOf(CreateStoryTab.PHOTO, CreateStoryTab.VIDEO, CreateStoryTab.TEXT)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = StudioSurface,
                    border = BorderStroke(0.9.dp, StudioBorder),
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
                                    selectedTab = tab
                                    inlineNotice = null
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) Color.White else Color.Transparent,
                                shadowElevation = if (isSelected) 4.dp else 0.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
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

                // Flexible Weight-1f Center Stage (never pushes bottom dock off-screen)
                when (selectedTab) {
                    CreateStoryTab.PHOTO -> {
                        val photoUri = selectedPhotoUri
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            if (photoUri == null) {
                                Insta3DPickerStage(
                                    isVideo = false,
                                    isCompact = isCompactViewport,
                                    headline = stringResource(R.string.story_insta_photo_headline),
                                    subtitle = stringResource(R.string.story_option_gallery),
                                    cameraLabel = stringResource(R.string.story_insta_camera_card),
                                    galleryLabel = stringResource(R.string.story_insta_gallery_card),
                                    cameraTag = "story_photo_camera_btn",
                                    galleryTag = "story_photo_gallery_btn",
                                    onCameraClick = {
                                        val uri = createTempMediaUri("jpg")
                                        pendingCameraUri = uri
                                        takePhotoLauncher.launch(uri)
                                    },
                                    onGalleryClick = {
                                        pickPhotoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onQuickTextClick = {
                                        selectedTab = CreateStoryTab.TEXT
                                        inlineNotice = null
                                    }
                                )
                            } else {
                                StudioMediaPreviewStage(
                                    uri = photoUri,
                                    isVideo = false,
                                    onClearClick = {
                                        selectedPhotoUri = null
                                        inlineNotice = null
                                    },
                                    onChangeClick = {
                                        pickPhotoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                            }
                        }

                        if (photoUri != null) {
                            StoryCaptionInput(
                                caption = caption,
                                accentColor = funkyColors.mango,
                                onCaptionChange = { caption = it }
                            )
                        }

                        if (inlineNotice != null) {
                            StoryInlineAlertBanner(message = inlineNotice!!)
                        }

                        Story3DPrimaryShareButton(
                            enabled = photoUri != null,
                            accentStart = Color(0xFFFF7A59),
                            accentEnd = funkyColors.mango,
                            onClick = ::triggerInstantShare,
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
                                Insta3DPickerStage(
                                    isVideo = true,
                                    isCompact = isCompactViewport,
                                    headline = stringResource(R.string.story_insta_video_headline),
                                    subtitle = stringResource(R.string.story_video_too_long),
                                    cameraLabel = stringResource(R.string.story_insta_video_cam_card),
                                    galleryLabel = stringResource(R.string.story_insta_video_gal_card),
                                    cameraTag = "story_video_camera_btn",
                                    galleryTag = "story_video_gallery_btn",
                                    onCameraClick = {
                                        val uri = createTempMediaUri("mp4")
                                        pendingCameraUri = uri
                                        recordVideoLauncher.launch(uri)
                                    },
                                    onGalleryClick = {
                                        pickVideoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                        )
                                    },
                                    onQuickTextClick = {
                                        selectedTab = CreateStoryTab.TEXT
                                        inlineNotice = null
                                    }
                                )
                            } else {
                                StudioMediaPreviewStage(
                                    uri = videoUri,
                                    isVideo = true,
                                    onClearClick = {
                                        selectedVideoUri = null
                                        isVideoTooLong = false
                                        inlineNotice = null
                                    },
                                    onChangeClick = {
                                        pickVideoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                        )
                                    }
                                )
                            }
                        }

                        if (videoUri != null) {
                            StoryCaptionInput(
                                caption = caption,
                                accentColor = funkyColors.mango,
                                onCaptionChange = { caption = it }
                            )
                        }

                        if (inlineNotice != null) {
                            StoryInlineAlertBanner(message = inlineNotice!!)
                        }

                        Story3DPrimaryShareButton(
                            enabled = videoUri != null && !isVideoTooLong,
                            accentStart = Color(0xFFA855F7),
                            accentEnd = Color(0xFFEC4899),
                            onClick = ::triggerInstantShare,
                            testTag = "story_video_post_button"
                        )
                    }

                    CreateStoryTab.TEXT -> {
                        val colors = StoryStyle.gradients.getOrElse(bgIndex) { StoryStyle.gradients.first() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .shadow(12.dp, RoundedCornerShape(28.dp))
                                .clip(RoundedCornerShape(28.dp))
                                .background(Brush.verticalGradient(colors))
                                .border(1.1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(28.dp))
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicTextField(
                                value = storyText,
                                onValueChange = { if (it.length <= 200) storyText = it },
                                textStyle = TextStyle(
                                    fontSize = 26.sp,
                                    lineHeight = 34.sp,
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
                                                color = Color.White.copy(alpha = 0.72f),
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                        inner()
                                    }
                                }
                            )
                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = Color.Black.copy(alpha = 0.30f),
                                border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.22f)),
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Text(
                                    text = "${storyText.length}/200",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White.copy(alpha = 0.92f),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Floating 3D Gradient Backdrop Orbs Rail (48.dp touch target)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable { bgIndex = idx }
                                        .testTag("story_bg_swatch_$idx"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .graphicsLayer {
                                                scaleX = swatchScale
                                                scaleY = swatchScale
                                            }
                                            .shadow(if (selected) 8.dp else 2.dp, CircleShape)
                                            .clip(CircleShape)
                                            .background(Brush.verticalGradient(palette))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) Color.White else Color.White.copy(alpha = 0.35f),
                                                shape = CircleShape
                                            )
                                    )
                                }
                            }
                        }

                        Story3DPrimaryShareButton(
                            enabled = storyText.isNotBlank(),
                            accentStart = Color(0xFFFF7A59),
                            accentEnd = funkyColors.mango,
                            onClick = ::triggerInstantShare,
                            testTag = "story_text_post_button"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Insta3DPickerStage(
    isVideo: Boolean,
    isCompact: Boolean,
    headline: String,
    subtitle: String,
    cameraLabel: String,
    galleryLabel: String,
    cameraTag: String,
    galleryTag: String,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onQuickTextClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = if (isCompact) 12.dp else 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (isVideo) {
                Story3DVideoReelOrb(size = if (isCompact) 54.dp else 70.dp)
            } else {
                Story3DCameraOrb(size = if (isCompact) 54.dp else 70.dp)
            }

            Spacer(modifier = Modifier.height(if (isCompact) 8.dp else 12.dp))

            Text(
                text = headline,
                fontSize = if (isCompact) 16.sp else 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.64f),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(if (isCompact) 14.dp else 20.dp))

            // Two 3D Glass Tile Cards (Instagram-style Gallery / Camera grid)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = if (isCompact) 92.dp else 108.dp)
                        .shadow(8.dp, RoundedCornerShape(22.dp))
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.verticalGradient(listOf(Color(0xFF21293E), StudioCard))
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                        .clickable(onClick = onCameraClick)
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                        .testTag(cameraTag),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isVideo) {
                            Story3DVideoReelOrb(size = 46.dp)
                        } else {
                            Story3DCameraOrb(size = 46.dp)
                        }
                        Text(
                            text = cameraLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = if (isCompact) 92.dp else 108.dp)
                        .shadow(8.dp, RoundedCornerShape(22.dp))
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.verticalGradient(listOf(Color(0xFF23304E), StudioCard))
                        )
                        .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                        .clickable(onClick = onGalleryClick)
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                        .testTag(galleryTag),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Story3DGalleryOrb(size = 46.dp)
                        Text(
                            text = galleryLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Quick Aa Text Mode 3D Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .shadow(6.dp, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.horizontalGradient(listOf(Color(0xFF1F2337), Color(0xFF2B213A)))
                    )
                    .border(0.9.dp, Color(0xFFF59E0B).copy(alpha = 0.32f), RoundedCornerShape(18.dp))
                    .clickable(onClick = onQuickTextClick)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("story_quick_text_card"),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Story3DTextAaOrb(size = 40.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.story_insta_text_card),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = stringResource(R.string.story_text_hint),
                            fontSize = 11.5.sp,
                            color = Color.White.copy(alpha = 0.60f),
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
                val formatted = if (sec > 0L) String.format(Locale.US, "0:%02d", sec.coerceAtMost(59L)) else null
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
            .shadow(12.dp, RoundedCornerShape(28.dp))
            .clip(RoundedCornerShape(28.dp))
            .background(StudioSurface)
            .border(1.dp, StudioBorder, RoundedCornerShape(28.dp)),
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

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.56f), Color.Transparent)))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.56f))))
        )

        Surface(
            shape = RoundedCornerShape(100.dp),
            color = Color(0xCC090B10),
            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.25f)),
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

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onChangeClick,
                shape = RoundedCornerShape(100.dp),
                color = Color(0xCC090B10),
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.28f)),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("story_change_media_btn")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (isVideo) R.string.story_pick_video_gallery else R.string.story_pick_photo_gallery
                        ),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClearClick)
                    .testTag("story_clear_media_btn"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC090B10))
                        .border(0.8.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    FunkyCloseIcon(color = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }

        if (isVideo && !isVideoPlaying) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .shadow(10.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color(0xCC090B10))
                    .border(1.3.dp, Color.White.copy(alpha = 0.48f), CircleShape)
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = caption,
                onValueChange = { if (it.length <= 140) onCaptionChange(it) },
                textStyle = TextStyle(fontSize = 14.sp, color = Color.White),
                cursorBrush = SolidColor(accentColor),
                modifier = Modifier
                    .weight(1f)
                    .testTag("story_caption_input"),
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
private fun StoryInlineAlertBanner(message: String) {
    val errorColor = Color(0xFFF87171)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = errorColor.copy(alpha = 0.16f),
        border = BorderStroke(0.9.dp, errorColor.copy(alpha = 0.45f)),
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
        }
    }
}

@Composable
private fun Story3DPrimaryShareButton(
    enabled: Boolean,
    accentStart: Color,
    accentEnd: Color,
    onClick: () -> Unit,
    testTag: String
) {
    val bgBrush = if (enabled) {
        Brush.horizontalGradient(listOf(accentStart, accentEnd, Color(0xFFE879F9)))
    } else {
        Brush.horizontalGradient(listOf(StudioSurface, StudioCard))
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .shadow(
                elevation = if (enabled) 10.dp else 0.dp,
                shape = RoundedCornerShape(20.dp),
                ambientColor = accentEnd.copy(alpha = 0.5f),
                spotColor = accentStart.copy(alpha = 0.5f)
            )
            .clip(RoundedCornerShape(20.dp))
            .background(bgBrush)
            .border(
                width = if (enabled) 1.dp else 0.8.dp,
                color = if (enabled) Color.White.copy(alpha = 0.34f) else StudioBorder,
                shape = RoundedCornerShape(20.dp)
            )
            .testTag(testTag)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.story_post_action),
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (enabled) Color.White else Color.White.copy(alpha = 0.42f)
            )
            Story3DSendPlaneIcon(
                size = 18.dp,
                tint = if (enabled) Color.White else Color.White.copy(alpha = 0.42f)
            )
        }
    }
}
