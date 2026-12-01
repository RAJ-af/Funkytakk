package com.example.ui.components

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.games.EmojiSongAnswerSubmit
import com.example.games.EmojiSongQuestionsPayload
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Lightweight Emoji Song Guess overlay for voice rooms (Galaxy M02 optimized).
 * - Memory-only questions; never logs or persists questions/answers.
 * - Options strictly retain exact server order.
 * - No right/wrong feedback mid-run; timed-out questions are omitted cleanly.
 */
@Composable
fun EmojiSongGameOverlay(
    payload: EmojiSongQuestionsPayload,
    alreadyElapsedMs: Long,
    onSubmitAnswers: (List<EmojiSongAnswerSubmit>) -> Unit,
    onExitRequested: () -> Unit
) {
    val questions = payload.questions
    val perQuestionMs = (payload.secondsPerQuestion.coerceIn(5, 30)) * 1000L

    val initialIndex = remember(payload.sessionId, alreadyElapsedMs, perQuestionMs, questions.size) {
        if (alreadyElapsedMs <= 1_000L) 0
        else (alreadyElapsedMs / perQuestionMs).toInt().coerceIn(0, (questions.size - 1).coerceAtLeast(0))
    }
    val initialRemainderMs = remember(payload.sessionId, alreadyElapsedMs, perQuestionMs, questions.size) {
        if (alreadyElapsedMs <= 1_000L) perQuestionMs
        else {
            val usedInCurrent = alreadyElapsedMs % perQuestionMs
            (perQuestionMs - usedInCurrent).coerceIn(1_500L, perQuestionMs)
        }
    }

    var currentIndex by remember(payload.sessionId) { mutableIntStateOf(initialIndex) }
    var timeLeftMs by remember(payload.sessionId) { mutableLongStateOf(initialRemainderMs) }
    var currentQuestionBudgetMs by remember(payload.sessionId) { mutableLongStateOf(initialRemainderMs) }
    var questionAppearedMonoMs by remember(payload.sessionId) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var selectedOptionIdx by remember(payload.sessionId) { mutableStateOf<Int?>(null) }
    var isSelectionLocked by remember(payload.sessionId) { mutableStateOf(false) }
    var isFinishedSubmitted by remember(payload.sessionId) { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }

    val answers = remember(payload.sessionId) { mutableStateListOf<EmojiSongAnswerSubmit>() }
    val coroutineScope = rememberCoroutineScope()

    fun finishAndSubmit() {
        if (isFinishedSubmitted) return
        isFinishedSubmitted = true
        onSubmitAnswers(answers.toList())
    }

    fun advanceToNextOrSubmit() {
        if (isFinishedSubmitted) return
        val next = currentIndex + 1
        if (next >= questions.size) {
            finishAndSubmit()
        } else {
            currentIndex = next
            currentQuestionBudgetMs = perQuestionMs
            timeLeftMs = perQuestionMs
            questionAppearedMonoMs = SystemClock.elapsedRealtime()
            selectedOptionIdx = null
            isSelectionLocked = false
        }
    }

    LaunchedEffect(payload.sessionId, currentIndex) {
        if (questions.isEmpty()) {
            finishAndSubmit()
            return@LaunchedEffect
        }
        val budgetMs = if (currentIndex == initialIndex) initialRemainderMs else perQuestionMs
        currentQuestionBudgetMs = budgetMs
        questionAppearedMonoMs = SystemClock.elapsedRealtime()
        val deadlineMono = questionAppearedMonoMs + budgetMs

        while (true) {
            if (isFinishedSubmitted) return@LaunchedEffect
            if (isSelectionLocked) {
                delay(50L)
                continue
            }
            val remaining = (deadlineMono - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            timeLeftMs = remaining
            if (remaining <= 0L) {
                advanceToNextOrSubmit()
                break
            }
            delay(80L)
        }
    }

    BackHandler(enabled = !isFinishedSubmitted) {
        showLeaveConfirm = true
    }

    val currentQuestion = questions.getOrNull(currentIndex)
    val totalCount = questions.size.coerceAtLeast(1)
    val secondsRemaining = ((timeLeftMs + 999L) / 1000L).toInt().coerceAtLeast(0)
    val progressFraction = (timeLeftMs.toFloat() / currentQuestionBudgetMs.coerceAtLeast(1L).toFloat())
        .coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0B1021), Color(0xFF131B36), Color(0xFF0A0F1E))
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("emoji_song_game_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Question counter + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFFF59E0B).copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "${(currentIndex + 1).coerceAtMost(totalCount)} / $totalCount",
                        color = Color(0xFFFCD34D),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                            .testTag("emoji_song_question_counter")
                    )
                }

                Text(
                    text = "${secondsRemaining}s",
                    color = if (secondsRemaining <= 3) Color(0xFFF87171) else Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.testTag("emoji_song_timer_text")
                )

                IconButton(
                    onClick = { showLeaveConfirm = true },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .testTag("emoji_song_exit_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Leave game",
                        tint = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 12-second progress bar
            LinearProgressIndicator(
                progress = { progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (secondsRemaining <= 3) Color(0xFFF87171) else Color(0xFFF59E0B),
                trackColor = Color.White.copy(alpha = 0.14f)
            )

            Spacer(modifier = Modifier.weight(0.55f))

            // Big emoji clue card in middle (emojis only, nothing else)
            if (currentQuestion != null) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 34.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = currentQuestion.clue,
                            fontSize = 58.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 68.sp,
                            modifier = Modifier.testTag("emoji_song_clue_text")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(0.55f))

            // 4 large option buttons in exact server order
            if (currentQuestion != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    currentQuestion.options.forEachIndexed { idx, songTitle ->
                        val isSelected = selectedOptionIdx == idx
                        val bgColor = if (isSelected) {
                            Color(0xFF38BDF8).copy(alpha = 0.24f)
                        } else {
                            Color(0xFF1E293B).copy(alpha = 0.90f)
                        }
                        val borderColor = if (isSelected) {
                            Color(0xFF38BDF8)
                        } else {
                            Color.White.copy(alpha = 0.15f)
                        }
                        val letters = when (idx) {
                            0 -> "A"
                            1 -> "B"
                            2 -> "C"
                            else -> "D"
                        }

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = bgColor,
                            border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 58.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(enabled = !isSelectionLocked && !isFinishedSubmitted) {
                                    if (isSelectionLocked || isFinishedSubmitted) return@clickable
                                    isSelectionLocked = true
                                    selectedOptionIdx = idx
                                    val elapsedMs = (SystemClock.elapsedRealtime() - questionAppearedMonoMs)
                                        .coerceIn(1L, perQuestionMs)
                                    answers.add(
                                        EmojiSongAnswerSubmit(
                                            q = currentQuestion.q,
                                            a = idx,
                                            ms = elapsedMs
                                        )
                                    )
                                    coroutineScope.launch {
                                        delay(300L)
                                        advanceToNextOrSubmit()
                                    }
                                }
                                .testTag("emoji_song_option_$idx")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.10f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = letters,
                                        color = if (isSelected) Color(0xFF0B1021) else Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = songTitle,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        if (showLeaveConfirm) {
            AlertDialog(
                onDismissRequest = { showLeaveConfirm = false },
                containerColor = Color(0xFF1E293B),
                shape = RoundedCornerShape(22.dp),
                title = {
                    Text(
                        text = "Leave Emoji Song Guess?",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )
                },
                text = {
                    Text(
                        text = "If you exit now, your answers will not be submitted for this round.",
                        color = Color(0xFFCBD5E1),
                        fontSize = 14.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showLeaveConfirm = false
                            onExitRequested()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFEF4444),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.testTag("emoji_song_confirm_leave_button")
                    ) {
                        Text("Leave Round", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showLeaveConfirm = false }) {
                        Text("Keep Playing", color = Color(0xFF38BDF8), fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }
    }
}
