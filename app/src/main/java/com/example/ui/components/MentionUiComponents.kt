package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.MentionUserRow
import com.example.R
import com.example.mentions.MentionsHelper
import com.example.ui.screens.UserProfileFeedScreen

@Composable
fun MentionSuggestionPopup(
    users: List<MentionUserRow>,
    isLoading: Boolean = false,
    showEveryoneOption: Boolean = false,
    surfaceColor: Color,
    textColor: Color,
    secondaryTextColor: Color,
    accentColor: Color = Color(0xFFFF8F00),
    borderColor: Color,
    onSelectUser: (MentionUserRow) -> Unit,
    onSelectEveryone: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (!showEveryoneOption && users.isEmpty() && !isLoading) return

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = surfaceColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("mention_suggestion_popup")
    ) {
        if (isLoading && users.isEmpty() && !showEveryoneOption) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = accentColor
                )
                Text(
                    text = "Searching users...",
                    color = secondaryTextColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 216.dp)
            ) {
                if (showEveryoneOption) {
                    item(key = "__everyone__") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("mention_suggestion_item_everyone")
                                .clickable {
                                    if (onSelectEveryone != null) {
                                        onSelectEveryone()
                                    } else {
                                        onSelectUser(
                                            MentionUserRow(
                                                user_id = "__everyone__",
                                                username = "everyone",
                                                profile_name = "Everyone"
                                            )
                                        )
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(accentColor.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "@",
                                    color = accentColor,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.mention_everyone_title),
                                    color = accentColor,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                Text(
                                    text = stringResource(R.string.mention_everyone_subtitle),
                                    color = secondaryTextColor,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (users.isNotEmpty()) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = borderColor.copy(alpha = 0.7f)
                            )
                        }
                    }
                }

                items(users, key = { it.user_id.ifBlank { it.username } }) { user ->
                    val cleanUsername = user.username.trim().lowercase()
                    val displayName = user.profile_name?.takeIf { it.isNotBlank() } ?: cleanUsername
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("mention_suggestion_item_$cleanUsername")
                            .clickable { onSelectUser(user.copy(username = cleanUsername)) }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!user.avatar_url.isNullOrBlank()) {
                            AsyncImage(
                                model = user.avatar_url,
                                contentDescription = displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(accentColor.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = displayName.take(1).uppercase().ifBlank { "@" },
                                    color = accentColor,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayName,
                                color = textColor,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "@$cleanUsername",
                                color = accentColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ClickableMentionText(
    text: String,
    style: TextStyle,
    accentColor: Color,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    inlineEmojis: List<Pair<String, String>>? = null,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
    onMentionClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val annotated = remember(text, accentColor, inlineEmojis) {
        MentionsHelper.buildMentionAnnotatedString(
            rawText = text,
            accentColor = accentColor,
            inlineEmojis = inlineEmojis
        )
    }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = annotated,
        inlineContent = inlineContent,
        style = style,
        maxLines = maxLines,
        overflow = overflow,
        onTextLayout = { textLayout = it },
        modifier = modifier.pointerInput(annotated) {
            detectTapGestures(
                onTap = { pos ->
                    val layout = textLayout ?: return@detectTapGestures
                    val offset = layout.getOffsetForPosition(pos)
                    val uname = MentionsHelper.mentionUsernameAt(annotated, offset)
                    if (!uname.isNullOrBlank()) {
                        onMentionClick(uname)
                    }
                }
            )
        }
    )
}

@Composable
fun ResolvedUserProfileDialog(
    user: MentionUserRow,
    onDismiss: () -> Unit,
    onOpenFullProfile: ((MentionUserRow) -> Unit)? = null,
    onStartChat: ((MentionUserRow) -> Unit)? = null
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler { onDismiss() }
        val displayName = user.profile_name?.takeIf { it.isNotBlank() } ?: user.username
        UserProfileFeedScreen(
            userId = user.user_id,
            username = user.username,
            profileName = displayName,
            avatarUrl = user.avatar_url.orEmpty(),
            onBack = onDismiss,
            onStartChat = {
                onDismiss()
                onStartChat?.invoke(user) ?: onOpenFullProfile?.invoke(user)
            }
        )
    }
}
