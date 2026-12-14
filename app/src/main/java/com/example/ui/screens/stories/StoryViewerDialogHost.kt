package com.example.ui.screens.stories

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.moderation.ReportUserDialog
import com.example.repository.BlockRepository
import com.example.repository.EncryptedChatRepository
import com.example.repository.USER_BLOCKED_ERROR_MESSAGE
import com.example.repository.UserBlockedException
import com.example.stories.StoriesKitMapper
import com.example.stories.StoriesNotesRepository
import com.example.stories.StoryAuthor
import com.example.ui.stories.StoryAuthor as KitStoryAuthor
import com.example.ui.stories.StoryItem as KitStoryItem
import com.example.ui.stories.StoryViewer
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
        val sorted = StoriesKitMapper.toViewerAuthors(authors, currentUserId)
        val uids = sorted.map { it.uid }
        if (uids.contains(initialAuthorUid)) {
            uids
        } else {
            val fallback = authors.firstOrNull { it.uid == initialAuthorUid && it.items.isNotEmpty() }?.uid
            if (fallback != null) listOf(fallback) + uids else uids
        }
    }

    val viewerAuthors = remember(authors, initialOrderedUids) {
        val byUid = StoriesKitMapper.toViewerAuthors(authors, currentUserId).associateBy { it.uid }
        val ordered = initialOrderedUids.mapNotNull { byUid[it] }
        if (ordered.isNotEmpty()) ordered else byUid.values.toList()
    }

    if (viewerAuthors.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val startAuthor = remember(initialAuthorUid, initialOrderedUids) {
        viewerAuthors.indexOfFirst { it.uid == initialAuthorUid }.coerceAtLeast(0)
    }

    var viewersStoryId by remember { mutableStateOf<String?>(null) }
    var reportTarget by remember { mutableStateOf<Pair<KitStoryAuthor, KitStoryItem>?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("story_viewer_dialog")
        ) {
            StoryViewer(
                authors = viewerAuthors,
                startAuthor = startAuthor,
                myUid = currentUserId,
                onClose = onDismiss,
                onSeen = { uid, itemId ->
                    scope.launch {
                        StoriesNotesRepository.markViewed(uid, itemId)
                    }
                },
                onReact = { author, item, emoji ->
                    scope.launch {
                        val res = StoriesNotesRepository.reactToStory(author.uid, item.id, emoji)
                        if (res.isFailure) {
                            res.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }?.let { msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                onReply = { author, item, text ->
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
                            recipientAvatar = author.avatarUrl,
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
                },
                onDelete = { item ->
                    scope.launch {
                        val res = StoriesNotesRepository.deleteStory(item.id)
                        if (res.isFailure) {
                            Toast.makeText(
                                context,
                                res.exceptionOrNull()?.message
                                    ?: context.getString(R.string.story_upload_failed),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                },
                onShowViewers = { item ->
                    viewersStoryId = item.id
                },
                onReport = { author, item ->
                    reportTarget = author to item
                }
            )

            viewersStoryId?.let { sId ->
                StoryViewersSheet(
                    storyId = sId,
                    onDismiss = { viewersStoryId = null }
                )
            }

            reportTarget?.let { (author, item) ->
                ReportUserDialog(
                    reportedUserId = author.uid,
                    reportedUserName = author.name,
                    contextType = "story",
                    contextId = item.id,
                    onDismiss = { reportTarget = null },
                    onReportSubmitted = { reportTarget = null }
                )
            }
        }
    }
}
