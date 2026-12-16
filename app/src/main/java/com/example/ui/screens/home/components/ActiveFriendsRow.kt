package com.example.ui.screens.home.components

import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.FunJokeDialog
import com.example.ui.components.FunkySmileyIcon
import com.example.ui.components.PresenceAvatar
import com.example.ui.screens.home.models.FollowedFriend
import com.example.ui.screens.home.models.GoldDark
import com.example.ui.theme.LocalAppDarkTheme
import com.example.ui.theme.LocalFunkyColors

@Composable
fun ActiveFriendsRow(
    activeFriendsList: List<FollowedFriend>,
    onFriendClick: (FollowedFriend) -> Unit = {}
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    val onlineCount = activeFriendsList.count { it.isOnline }

    LaunchedEffect(activeFriendsList) {
        val uids = activeFriendsList.map { it.id }.filter { it.isNotBlank() }
        if (uids.isNotEmpty()) {
            try {
                com.example.store.CosmeticsManager.batchFetchUserCosmetics(context, uids)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 18.dp)
            .testTag("active_friends_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Friends you follow",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.mute
            )

            if (onlineCount > 0) {
                Box(
                    modifier = Modifier
                        .background(
                            if (isDark) Color(0xFF143524) else Color(0xFFEBFDF2),
                            RoundedCornerShape(100.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(Color(0xFF16A34A), CircleShape)
                        )
                        Text(
                            text = "$onlineCount Online",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A)
                        )
                    }
                }
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Followed friends list
            itemsIndexed(activeFriendsList) { _, friend ->
                val isOnlineUser = friend.isOnline

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable {
                            if (friend.id.isNotBlank()) {
                                onFriendClick(friend)
                            } else {
                                Toast.makeText(
                                    context,
                                    if (isOnlineUser) "${friend.name} is online now" else "${friend.name} is currently offline",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        .width(78.dp)
                ) {
                    PresenceAvatar(
                        avatarUrl = friend.avatarUrl,
                        size = 56.dp,
                        isSpeaking = friend.isSpeaking,
                        isOnline = isOnlineUser,
                        countryCode = friend.flagCode,
                        showFlagBadge = true,
                        userId = friend.id,
                        enableFrameAnimation = false
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    com.example.store.DecoratedUserName(
                        userId = friend.id,
                        name = friend.name,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        defaultColor = if (isOnlineUser) funkyColors.ink else funkyColors.mute
                    )

                    if (isOnlineUser) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            if (friend.isSpeaking) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_mic),
                                    contentDescription = null,
                                    tint = GoldDark,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                            Text(
                                text = if (friend.isSpeaking) "Speaking" else "Online",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (friend.isSpeaking) GoldDark else if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A),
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
