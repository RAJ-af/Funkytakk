package com.example.ui.screens.stories

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.stories.STORY_GRADIENT_PRESETS
import com.example.stories.StoriesNotesRepository
import com.example.ui.components.FunkyBackArrowIcon
import com.example.ui.components.FunkyPlayIcon
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.launch
import java.io.File

private sealed interface StoryDraftMode {
    data object Picker : StoryDraftMode
    data object TextComposer : StoryDraftMode
    data class MediaPreview(val uri: Uri, val isVideo: Boolean) : StoryDraftMode
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateStorySheet(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val funkyColors = LocalFunkyColors.current
    val mediaConfigured by StoriesNotesRepository.mediaConfigured.collectAsState()

    var mode by remember {
        mutableStateOf<StoryDraftMode>(
            if (mediaConfigured) StoryDraftMode.Picker else StoryDraftMode.TextComposer
        )
    }
    var storyText by remember { mutableStateOf("") }
    var bgIndex by remember { mutableIntStateOf(0) }
    var caption by remember { mutableStateOf("") }
    var isUploading by remember { mutableStateOf(false) }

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
            mode = StoryDraftMode.MediaPreview(uri = uri, isVideo = false)
        }
    }

    val recordVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { saved ->
        val uri = pendingCameraUri
        if (saved && uri != null) {
            mode = StoryDraftMode.MediaPreview(uri = uri, isVideo = true)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
            val isVideo = mime.startsWith("video/")
            mode = StoryDraftMode.MediaPreview(uri = uri, isVideo = isVideo)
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
                .padding(horizontal = 22.dp, vertical = 8.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (mode !is StoryDraftMode.Picker && mediaConfigured) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(funkyColors.soft)
                            .clickable(enabled = !isUploading) { mode = StoryDraftMode.Picker },
                        contentAlignment = Alignment.Center
                    ) {
                        FunkyBackArrowIcon(color = funkyColors.ink, modifier = Modifier.size(16.dp))
                    }
                }
                Text(
                    text = stringResource(R.string.story_create_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
            }

            when (val current = mode) {
                is StoryDraftMode.Picker -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (mediaConfigured) {
                            StoryOptionRow(
                                emoji = "📷",
                                label = stringResource(R.string.story_option_camera_photo),
                                onClick = {
                                    val uri = createTempMediaUri("jpg")
                                    pendingCameraUri = uri
                                    takePhotoLauncher.launch(uri)
                                }
                            )
                            StoryOptionRow(
                                emoji = "🎥",
                                label = stringResource(R.string.story_option_camera_video),
                                onClick = {
                                    val uri = createTempMediaUri("mp4")
                                    pendingCameraUri = uri
                                    recordVideoLauncher.launch(uri)
                                }
                            )
                            StoryOptionRow(
                                emoji = "🖼️",
                                label = stringResource(R.string.story_option_gallery),
                                onClick = {
                                    galleryLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                }
                            )
                        }
                        StoryOptionRow(
                            emoji = "Aa",
                            label = stringResource(R.string.story_option_text),
                            onClick = { mode = StoryDraftMode.TextComposer }
                        )
                    }
                }

                is StoryDraftMode.TextComposer -> {
                    val colors = STORY_GRADIENT_PRESETS.getOrElse(bgIndex) { STORY_GRADIENT_PRESETS.first() }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Brush.linearGradient(listOf(colors.first, colors.second)))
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

                    // Gradient selector
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        STORY_GRADIENT_PRESETS.forEachIndexed { idx, pair ->
                            val selected = idx == bgIndex
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(pair.first, pair.second)))
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) funkyColors.ink else Color.White.copy(alpha = 0.55f),
                                        shape = CircleShape
                                    )
                                    .clickable { bgIndex = idx }
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (isUploading) return@Button
                            isUploading = true
                            scope.launch {
                                val res = StoriesNotesRepository.postTextStory(storyText, bgIndex)
                                isUploading = false
                                if (res.isSuccess) {
                                    onDismiss()
                                } else {
                                    res.exceptionOrNull()?.message?.let { msg ->
                                        if (msg != "empty") {
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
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

                is StoryDraftMode.MediaPreview -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = current.uri,
                            contentDescription = "Story preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (current.isVideo) {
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
                    }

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
                                onValueChange = { if (it.length <= 140) caption = it },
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

                    Button(
                        onClick = {
                            if (isUploading) return@Button
                            isUploading = true
                            scope.launch {
                                val res = StoriesNotesRepository.postMediaStory(
                                    context = context,
                                    uri = current.uri,
                                    isVideo = current.isVideo,
                                    caption = caption
                                )
                                isUploading = false
                                if (res.isSuccess) {
                                    onDismiss()
                                } else {
                                    val msg = res.exceptionOrNull()?.message ?: context.getString(R.string.story_upload_failed)
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    if (!StoriesNotesRepository.mediaConfigured.value) {
                                        mode = StoryDraftMode.TextComposer
                                    }
                                }
                            }
                        },
                        enabled = !isUploading,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = funkyColors.mango,
                            contentColor = funkyColors.onMango
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("story_media_post_button")
                    ) {
                        if (isUploading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = funkyColors.onMango)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.story_posting), fontWeight = FontWeight.Bold)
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
private fun StoryOptionRow(
    emoji: String,
    label: String,
    onClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = funkyColors.bg,
        border = BorderStroke(0.8.dp, funkyColors.line),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(funkyColors.mango.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = emoji, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = funkyColors.inkAccent)
            }
            Text(
                text = label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.ink
            )
        }
    }
}
