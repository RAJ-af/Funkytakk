package com.example.ui.screens.stories

import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.example.R
import com.example.repository.BlockRepository
import com.example.repository.EncryptedChatRepository
import com.example.repository.USER_BLOCKED_ERROR_MESSAGE
import com.example.repository.UserBlockedException
import com.example.stories.StoryAuthor
import kotlinx.coroutines.launch

@Composable
fun StoryViewerDialogHost(
    authors: List<StoryAuthor>,
    initialAuthorUid: String,
    currentUserId: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Lock author page order on open so marking an item seen doesn't re-sort pages mid-view,
    // while still picking up live updates (mine, reactions, views, deletions).
    val initialOrderedUids = remember(initialAuthorUid) {
        val sorted = authors
            .filter { it.items.isNotEmpty() }
            .sortedWith(
                compareBy<StoryAuthor> { it.uid != currentUserId }
                    .thenBy { it.allSeen }
                    .thenByDescending { it.latestMs }
            )
        val uids = sorted.map { it.uid }
        if (uids.contains(initialAuthorUid)) {
            uids
        } else {
            val fallback = authors.firstOrNull { it.uid == initialAuthorUid && it.items.isNotEmpty() }?.uid
            if (fallback != null) listOf(fallback) + uids else uids
        }
    }

    val viewerAuthors = remember(authors, initialOrderedUids) {
        val byUid = authors.filter { it.items.isNotEmpty() }.associateBy { it.uid }
        val ordered = initialOrderedUids.mapNotNull { byUid[it] }
        if (ordered.isNotEmpty()) ordered else byUid.values.toList()
    }

    if (viewerAuthors.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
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
                win.setLayout(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
                win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                WindowCompat.setDecorFitsSystemWindows(win, false)
                @Suppress("DEPRECATION")
                win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("story_viewer_dialog")
        ) {
            StoryViewerOverlay(
                authors = viewerAuthors,
                initialAuthorUid = initialAuthorUid,
                currentUserId = currentUserId,
                onDismiss = onDismiss,
                onReplyToStory = {},
                onInlineReply = { author, item, text ->
                    scope.launch {
                        val cleanText = text.trim()
                        if (cleanText.isEmpty()) return@launch
                        val preview = when (item.type) {
                            "text" -> item.text.orEmpty()
                            "video" -> item.caption?.takeIf { it.isNotBlank() } ?: "Video story"
                            else -> item.caption?.takeIf { it.isNotBlank() } ?: "Photo story"
                        }.take(90)
                        val storyPrefix = context.getString(R.string.story_reply_prefix)
                        val formattedText = if (preview.isNotBlank()) {
                            "[$storyPrefix: $preview]\n$cleanText"
                        } else {
                            cleanText
                        }
                        EncryptedChatRepository.init(context)
                        val res = EncryptedChatRepository.sendMessage(
                            context = context,
                            recipientUserId = author.uid,
                            recipientName = author.name,
                            recipientAvatar = author.avatar,
                            text = formattedText,
                            replyToText = preview.ifBlank { null },
                            replyToSender = "${author.name}'s Story"
                        )
                        if (res.isSuccess) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.story_reply_sent),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            val err = res.exceptionOrNull()
                            val msg = when {
                                err?.message?.contains("vault", ignoreCase = true) == true ->
                                    context.getString(R.string.story_vault_locked_reply)
                                err is UserBlockedException || BlockRepository.isUserBlockedError(err?.message) ->
                                    USER_BLOCKED_ERROR_MESSAGE
                                else -> err?.message?.takeIf { it.isNotBlank() }
                                    ?: context.getString(R.string.story_upload_failed)
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        }
    }
}
