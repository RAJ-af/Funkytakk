package com.example.ui.screens.stories

import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.hub.GameHubRepository
import com.example.stories.STORY_QUICK_EMOJIS
import com.example.stories.StoriesNotesRepository
import com.example.stories.UserNote
import com.example.ui.components.FunkyCloseIcon
import com.example.ui.components.FunkyDeleteIcon
import com.example.ui.components.Story3DSendPlaneIcon
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorSheet(
    existingNote: UserNote?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val funkyColors = LocalFunkyColors.current

    var noteText by remember(existingNote) { mutableStateOf(existingNote?.text.orEmpty()) }
    var selectedEmoji by remember(existingNote) { mutableStateOf(existingNote?.emoji.orEmpty()) }
    var isDeleting by remember { mutableStateOf(false) }

    val canShare = (noteText.isNotBlank() || selectedEmoji.isNotBlank()) && !isDeleting

    val remainingLabel = remember(existingNote) {
        val exp = existingNote?.expMs ?: 0L
        if (exp <= 0L) null
        else {
            val diffMs = (exp - GameHubRepository.currentServerNowMs()).coerceAtLeast(0L)
            val hours = diffMs / (60L * 60L * 1000L)
            if (hours >= 1L) {
                context.getString(R.string.note_hours_left_format, hours.toInt())
            } else {
                val mins = (diffMs / (60L * 1000L)).coerceAtLeast(1L)
                context.getString(R.string.note_minutes_left_format, mins.toInt())
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isDeleting) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (funkyColors.isDark) Color(0xFF0E121B) else funkyColors.surface,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(funkyColors.line.copy(alpha = 0.7f))
            )
        }
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.let { win ->
                WindowCompat.setDecorFitsSystemWindows(win, false)
                @Suppress("DEPRECATION")
                win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Instagram-Style Pinned Top Header: Close | New Note | 3D Share Pill (NEVER off-screen!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = !isDeleting) { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(funkyColors.soft)
                            .border(0.9.dp, funkyColors.line, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        FunkyCloseIcon(color = funkyColors.ink, modifier = Modifier.size(15.dp))
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.note_insta_title),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = remainingLabel ?: stringResource(R.string.note_insta_subtitle),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = funkyColors.mute,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val shareBrush = if (canShare) {
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFFFF7A59),
                            funkyColors.mango,
                            Color(0xFFE879F9)
                        )
                    )
                } else {
                    Brush.horizontalGradient(listOf(funkyColors.soft, funkyColors.soft))
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .shadow(
                            elevation = if (canShare) 8.dp else 0.dp,
                            shape = RoundedCornerShape(100.dp),
                            ambientColor = funkyColors.mango.copy(alpha = 0.45f),
                            spotColor = funkyColors.mango.copy(alpha = 0.45f)
                        )
                        .clip(RoundedCornerShape(100.dp))
                        .background(shareBrush)
                        .border(
                            width = if (canShare) 0.9.dp else 0.6.dp,
                            color = if (canShare) Color.White.copy(alpha = 0.35f) else funkyColors.line,
                            shape = RoundedCornerShape(100.dp)
                        )
                        .testTag("note_share_button")
                        .clickable(enabled = canShare) {
                            if (StoriesNotesRepository.submitNoteFast(noteText, selectedEmoji)) {
                                onDismiss()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.note_share_action),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (canShare) Color.White else funkyColors.mute
                        )
                        Story3DSendPlaneIcon(
                            size = 15.dp,
                            tint = if (canShare) Color.White else funkyColors.mute
                        )
                    }
                }
            }

            // Scrollable Instagram 3D Stage (Thought Bubble + Glossy Input + 3D Mood Pills)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 3D Live Thought-Bubble over Glowing Avatar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    funkyColors.mango.copy(alpha = 0.12f),
                                    funkyColors.soft.copy(alpha = 0.45f)
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = if (funkyColors.isDark) 0.12f else 0.6f),
                            shape = RoundedCornerShape(24.dp)
                        )
                        .padding(vertical = 12.dp, horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val previewDisplay = buildString {
                            if (selectedEmoji.isNotBlank()) append(selectedEmoji)
                            if (selectedEmoji.isNotBlank() && noteText.isNotBlank()) append(" ")
                            if (noteText.isNotBlank()) append(noteText.trim())
                        }
                        // Floating 3D glossy thought card
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (funkyColors.isDark) Color(0xFF1A2030) else Color.White,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (previewDisplay.isNotBlank()) {
                                    funkyColors.mango.copy(alpha = 0.55f)
                                } else {
                                    funkyColors.line
                                }
                            ),
                            shadowElevation = 8.dp,
                            modifier = Modifier.widthIn(min = 128.dp, max = 252.dp)
                        ) {
                            Text(
                                text = previewDisplay.ifBlank { stringResource(R.string.note_insta_placeholder) },
                                fontSize = 14.sp,
                                fontWeight = if (previewDisplay.isNotBlank()) FontWeight.Bold else FontWeight.Medium,
                                color = if (previewDisplay.isNotBlank()) funkyColors.ink else funkyColors.mute,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                        // 3D Thought-bubble spheres
                        Box(
                            modifier = Modifier
                                .padding(top = 4.dp, end = 28.dp)
                                .size(11.dp)
                                .shadow(4.dp, CircleShape)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            Color.White,
                                            if (funkyColors.isDark) Color(0xFF1D2435) else Color(0xFFF3F4F6)
                                        )
                                    )
                                )
                                .border(0.8.dp, funkyColors.line, CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .padding(top = 2.dp, end = 12.dp)
                                .size(6.5.dp)
                                .clip(CircleShape)
                                .background(if (funkyColors.isDark) Color(0xFF1D2435) else Color.White)
                                .border(0.7.dp, funkyColors.line, CircleShape)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        // Glowing 3D Avatar Ring
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .shadow(10.dp, CircleShape, ambientColor = funkyColors.mango.copy(alpha = 0.45f))
                                .clip(CircleShape)
                                .background(
                                    Brush.sweepGradient(
                                        listOf(
                                            Color(0xFFFF7A59),
                                            funkyColors.mango,
                                            Color(0xFF38BDF8),
                                            Color(0xFFE879F9),
                                            Color(0xFFFF7A59)
                                        )
                                    )
                                )
                                .padding(3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(funkyColors.surface),
                                contentAlignment = Alignment.Center
                            ) {
                                val avatarUrl = existingNote?.avatar
                                if (!avatarUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = avatarUrl,
                                        contentDescription = existingNote?.name ?: "You",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = (existingNote?.name?.take(1) ?: "Y").uppercase(),
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Black,
                                        color = funkyColors.ink
                                    )
                                }
                            }
                        }
                    }
                }

                // 3D Frosted Glass Input Box
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (funkyColors.isDark) Color(0xFF171C29) else funkyColors.bg,
                    border = BorderStroke(1.dp, funkyColors.line),
                    shadowElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        BasicTextField(
                            value = noteText,
                            onValueChange = { if (it.length <= 60) noteText = it },
                            textStyle = TextStyle(
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = funkyColors.ink
                            ),
                            cursorBrush = SolidColor(funkyColors.mango),
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("note_text_input"),
                            decorationBox = { inner ->
                                Box {
                                    if (noteText.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.note_insta_placeholder),
                                            fontSize = 15.5.sp,
                                            color = funkyColors.mute
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (selectedEmoji.isNotBlank()) selectedEmoji else "",
                                fontSize = 18.sp
                            )
                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = funkyColors.soft,
                                border = BorderStroke(0.6.dp, funkyColors.line)
                            ) {
                                Text(
                                    text = "${noteText.length}/60",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (noteText.length >= 55) funkyColors.mango else funkyColors.mute,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                // Spring-bouncy 3D Mood Emoji Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    STORY_QUICK_EMOJIS.forEach { emoji ->
                        val isSelected = selectedEmoji == emoji
                        val chipScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.08f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "noteEmojiScale_$emoji"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .graphicsLayer {
                                    scaleX = chipScale
                                    scaleY = chipScale
                                }
                                .shadow(
                                    elevation = if (isSelected) 6.dp else 1.dp,
                                    shape = RoundedCornerShape(16.dp),
                                    ambientColor = if (isSelected) funkyColors.mango.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.1f)
                                )
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (isSelected) {
                                        Brush.verticalGradient(
                                            listOf(
                                                funkyColors.mango.copy(alpha = 0.34f),
                                                funkyColors.mango.copy(alpha = 0.16f)
                                            )
                                        )
                                    } else {
                                        Brush.verticalGradient(listOf(funkyColors.soft, funkyColors.surface))
                                    }
                                )
                                .border(
                                    width = if (isSelected) 1.5.dp else 0.7.dp,
                                    color = if (isSelected) funkyColors.mango else funkyColors.line,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    selectedEmoji = if (isSelected) "" else emoji
                                }
                                .testTag("note_emoji_$emoji"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = emoji, fontSize = 20.sp)
                        }
                    }
                }

                if (existingNote != null) {
                    OutlinedButton(
                        onClick = {
                            if (isDeleting) return@OutlinedButton
                            isDeleting = true
                            scope.launch {
                                val res = StoriesNotesRepository.clearNote()
                                isDeleting = false
                                if (res.isSuccess) {
                                    onDismiss()
                                } else {
                                    res.exceptionOrNull()?.message?.let { msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                        enabled = !isDeleting,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, funkyColors.danger.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("note_delete_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FunkyDeleteIcon(color = funkyColors.danger, modifier = Modifier.size(16.dp))
                            Text(
                                text = stringResource(R.string.note_delete_action),
                                color = funkyColors.danger,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
