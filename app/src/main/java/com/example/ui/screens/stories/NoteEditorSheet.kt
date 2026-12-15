package com.example.ui.screens.stories

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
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
import coil.compose.AsyncImage
import com.example.R
import com.example.hub.GameHubRepository
import com.example.hub.HubClient
import com.example.hub.HubState
import com.example.stories.STORY_QUICK_EMOJIS
import com.example.stories.StoriesNotesRepository
import com.example.stories.StoriesNotesRepository.OptimisticPostOutcome
import com.example.stories.UserNote
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.delay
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
    val hubState by HubClient.state.collectAsState()
    val isHubNoteReady = hubState is HubState.Ready && HubClient.hasFeature("notes")

    var noteText by remember(existingNote) { mutableStateOf(existingNote?.text.orEmpty()) }
    var selectedEmoji by remember(existingNote) { mutableStateOf(existingNote?.emoji.orEmpty()) }
    var isSaving by remember { mutableStateOf(false) }
    var queuedNoticeVisible by remember { mutableStateOf(false) }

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
        onDismissRequest = { if (!isSaving) onDismiss() },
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.note_sheet_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isHubNoteReady) {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = funkyColors.soft,
                            border = BorderStroke(0.6.dp, funkyColors.line),
                            modifier = Modifier.testTag("note_offline_chip")
                        ) {
                            Text(
                                text = stringResource(R.string.outbox_will_post_when_connected),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = funkyColors.mute,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (!remainingLabel.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = funkyColors.soft
                        ) {
                            Text(
                                text = remainingLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.mute,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Instagram-inspired Live Thought-Bubble Preview
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = funkyColors.soft.copy(alpha = 0.45f),
                border = BorderStroke(0.8.dp, funkyColors.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val previewDisplay = buildString {
                        if (selectedEmoji.isNotBlank()) append(selectedEmoji)
                        if (selectedEmoji.isNotBlank() && noteText.isNotBlank()) append(" ")
                        if (noteText.isNotBlank()) append(noteText.trim())
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = funkyColors.surface,
                        border = BorderStroke(
                            width = 0.9.dp,
                            color = if (previewDisplay.isNotBlank()) funkyColors.mango.copy(alpha = 0.45f) else funkyColors.line
                        ),
                        shadowElevation = 2.dp,
                        modifier = Modifier.widthIn(min = 96.dp, max = 230.dp)
                    ) {
                        Text(
                            text = previewDisplay.ifBlank { stringResource(R.string.note_input_hint) },
                            fontSize = 13.sp,
                            fontWeight = if (previewDisplay.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (previewDisplay.isNotBlank()) funkyColors.ink else funkyColors.mute,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                    // Trailing thought-bubble dots
                    Box(
                        modifier = Modifier
                            .padding(top = 3.dp, end = 22.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(funkyColors.surface)
                            .border(0.8.dp, funkyColors.line, CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp, end = 10.dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(funkyColors.surface)
                            .border(0.6.dp, funkyColors.line, CircleShape)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(funkyColors.mango.copy(alpha = 0.16f))
                            .border(1.5.dp, funkyColors.mango.copy(alpha = 0.55f), CircleShape),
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
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                color = funkyColors.ink
                            )
                        }
                    }
                }
            }

            // Input card with 60-char counter
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = funkyColors.bg,
                border = BorderStroke(1.dp, funkyColors.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    BasicTextField(
                        value = noteText,
                        onValueChange = { if (it.length <= 60) noteText = it },
                        textStyle = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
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
                                        text = stringResource(R.string.note_input_hint),
                                        fontSize = 15.sp,
                                        color = funkyColors.mute
                                    )
                                }
                                inner()
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (selectedEmoji.isNotBlank()) selectedEmoji else "",
                            fontSize = 18.sp
                        )
                        Text(
                            text = "${noteText.length}/60",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (noteText.length >= 55) funkyColors.mango else funkyColors.mute
                        )
                    }
                }
            }

            // Emoji chips with spring bounce
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                STORY_QUICK_EMOJIS.forEach { emoji ->
                    val isSelected = selectedEmoji == emoji
                    val chipScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.07f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "noteEmojiScale_$emoji"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                            .graphicsLayer {
                                scaleX = chipScale
                                scaleY = chipScale
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) funkyColors.mango.copy(alpha = 0.22f) else funkyColors.soft)
                            .border(
                                width = if (isSelected) 1.3.dp else 0.6.dp,
                                color = if (isSelected) funkyColors.mango else funkyColors.line,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                selectedEmoji = if (isSelected) "" else emoji
                            }
                            .testTag("note_emoji_$emoji"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = emoji, fontSize = 19.sp)
                    }
                }
            }

            AnimatedVisibility(visible = queuedNoticeVisible) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = funkyColors.mango.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, funkyColors.mango.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_queued_result_chip")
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (existingNote != null) {
                    OutlinedButton(
                        onClick = {
                            if (isSaving) return@OutlinedButton
                            isSaving = true
                            scope.launch {
                                val res = StoriesNotesRepository.clearNote()
                                isSaving = false
                                if (res.isSuccess) {
                                    onDismiss()
                                } else {
                                    res.exceptionOrNull()?.message?.let { msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, funkyColors.line),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("note_delete_button")
                    ) {
                        Text(
                            text = stringResource(R.string.note_delete_action),
                            color = funkyColors.ink,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Button(
                    onClick = {
                        if (isSaving) return@Button
                        isSaving = true
                        scope.launch {
                            when (val outcome = StoriesNotesRepository.setNote(noteText, selectedEmoji)) {
                                OptimisticPostOutcome.PostedNow -> {
                                    isSaving = false
                                    onDismiss()
                                }
                                OptimisticPostOutcome.QueuedOffline -> {
                                    isSaving = false
                                    queuedNoticeVisible = true
                                    delay(950L)
                                    onDismiss()
                                }
                                is OptimisticPostOutcome.Failure -> {
                                    isSaving = false
                                    if (outcome.message != "empty") {
                                        Toast.makeText(context, outcome.message, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }
                    },
                    enabled = !isSaving && (noteText.isNotBlank() || selectedEmoji.isNotBlank()),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = funkyColors.mango,
                        contentColor = funkyColors.onMango,
                        disabledContainerColor = funkyColors.soft,
                        disabledContentColor = funkyColors.mute
                    ),
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 48.dp)
                        .testTag("note_share_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = funkyColors.onMango
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.note_share_action),
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}
