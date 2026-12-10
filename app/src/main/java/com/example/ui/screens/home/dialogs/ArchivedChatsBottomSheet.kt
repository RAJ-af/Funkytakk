package com.example.ui.screens.home.dialogs

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ChatPreferencesManager
import com.example.R
import com.example.ui.components.PresenceAvatar
import com.example.ui.components.SoftArchiveIcon
import com.example.ui.components.SoftUnarchiveIcon
import com.example.ui.screens.home.models.DirectChat
import com.example.ui.theme.LocalFunkyColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ArchivedChatsBottomSheet(
    archivedChats: List<DirectChat>,
    onDismiss: () -> Unit,
    onOpenChat: (DirectChat) -> Unit,
    onLongPressChat: (DirectChat) -> Unit,
    onUnarchiveChat: (DirectChat) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val funkyColors = LocalFunkyColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    BackHandler { onDismiss() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = funkyColors.surface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = funkyColors.line) },
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(funkyColors.soft),
                    contentAlignment = Alignment.Center
                ) {
                    SoftArchiveIcon(
                        size = 20.dp,
                        color = funkyColors.inkAccent
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.chats_archived_sheet_title),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink
                        )
                        Surface(
                            color = funkyColors.soft,
                            shape = RoundedCornerShape(99.dp)
                        ) {
                            Text(
                                text = "${archivedChats.size}",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.inkAccent
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.chats_archived_sheet_hint),
                        fontSize = 12.sp,
                        color = funkyColors.mute
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = funkyColors.line, thickness = 1.dp)
            Spacer(modifier = Modifier.height(8.dp))

            if (archivedChats.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 44.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        SoftArchiveIcon(size = 34.dp, color = funkyColors.mute)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.chats_archived_empty),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.mute
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(archivedChats.distinctBy { it.id }, key = { it.id }) { chat ->
                        val isGroup = chat.isNativeLanguage.startsWith("Group")
                        val density = LocalDensity.current
                        val dismissState = remember(chat.id, archivedChats.size, density) {
                            SwipeToDismissBoxState(
                                initialValue = SwipeToDismissBoxValue.Settled,
                                density = density,
                                confirmValueChange = { value ->
                                    if (value == SwipeToDismissBoxValue.EndToStart) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onUnarchiveChat(chat)
                                        Toast.makeText(context, "Unarchived ${chat.name}", Toast.LENGTH_SHORT).show()
                                        true
                                    } else {
                                        false
                                    }
                                },
                                positionalThreshold = { totalDistance -> totalDistance * 0.35f }
                            )
                        }

                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = false,
                            enableDismissFromEndToStart = true,
                            backgroundContent = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(funkyColors.ok.copy(alpha = 0.16f))
                                        .padding(horizontal = 18.dp),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        SoftUnarchiveIcon(size = 18.dp, color = funkyColors.ok)
                                        Text(
                                            text = stringResource(R.string.chats_unarchive_action),
                                            color = funkyColors.ok,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .combinedClickable(
                                        onClick = { onOpenChat(chat) },
                                        onLongClick = { onLongPressChat(chat) }
                                    )
                                    .testTag("archived_chat_row_${chat.id}"),
                                shape = RoundedCornerShape(16.dp),
                                color = funkyColors.bg,
                                border = BorderStroke(1.dp, funkyColors.line)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PresenceAvatar(
                                        avatarUrl = chat.avatar,
                                        size = 42.dp,
                                        countryCode = null,
                                        showFlagBadge = false,
                                        userId = if (!isGroup) chat.id else null,
                                        enableFrameAnimation = false
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = chat.name,
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = funkyColors.ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = chat.time,
                                                fontSize = 11.sp,
                                                color = funkyColors.mute
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = chat.lastMsg,
                                                fontSize = 12.5.sp,
                                                color = if (chat.unreadCount > 0) funkyColors.ink else funkyColors.mute,
                                                fontWeight = if (chat.unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (chat.unreadCount > 0) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(18.dp)
                                                        .clip(CircleShape)
                                                        .background(funkyColors.mango),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "${chat.unreadCount}",
                                                        color = funkyColors.onMango,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Black
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    IconButton(
                                        onClick = {
                                            onUnarchiveChat(chat)
                                            Toast.makeText(context, "Unarchived ${chat.name}", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("unarchive_chat_${chat.id}")
                                            .semantics { contentDescription = "Unarchive ${chat.name}" }
                                    ) {
                                        SoftUnarchiveIcon(
                                            size = 19.dp,
                                            color = funkyColors.inkAccent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
