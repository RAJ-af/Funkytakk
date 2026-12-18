package com.example.ui.screens.voiceroom

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.util.RoomShareHelper
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.SupabaseVoiceRoom
import com.example.ui.screens.home.HomeFeedLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class YeetalkHotRoomEntry(
    val id: String,
    val title: String,
    val tag: String,
    val shortId: String,
    val thumbUrl: String,
    val heatScore: Int,
    val isCurrentRoom: Boolean = false
)

internal fun computeRoomHeatScore(room: SupabaseVoiceRoom): Int {
    val active = ((room.speaking_count ?: 0) + (room.listening_count ?: 0) + (room.participants ?: 0))
    val joins = (room.last_1h_joins ?: 0) * 18
    val visits = (room.total_visits_24h ?: 0) * 6
    val growth = ((room.last_2h_growth_rate ?: 0.0) * 40.0).toInt().coerceAtLeast(0)
    return (active * 12 + joins + visits + growth).coerceAtLeast(active.coerceAtLeast(1))
}

/**
 * Exact Yeetalk-style "Hot ranking" dark navy bottom sheet:
 * Confetti-streamer header with (?) help toggle, real live ranked rooms with cyan #Tags + ⚡ heat,
 * and sticky footer showing the active room's heat & gift boost CTA.
 */
@Composable
fun YeetalkHotRankingSheetContent(
    currentRoomId: String,
    currentRoomTitle: String,
    currentRoomShortId: String,
    currentRoomTag: String,
    currentRoomAvatarUrl: String,
    currentRoomHeat: Int,
    onRoomClick: (roomId: String) -> Unit,
    onSendGiftClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showHelp by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var rankedRooms by remember(currentRoomId) {
        val cached = HomeFeedLoader.loadCached(context)?.rooms.orEmpty().map { r ->
            val heat = (r.speakingCount + r.listeningCount).coerceAtLeast(1) * 12
            YeetalkHotRoomEntry(
                id = r.id,
                title = r.title,
                tag = r.tag.ifBlank { "Voice" },
                shortId = RoomShareHelper.getDisplayRoomCode(r.id, null),
                thumbUrl = r.avatars.firstOrNull().orEmpty().ifBlank { r.imageUrl },
                heatScore = if (r.id == currentRoomId) maxOf(heat, currentRoomHeat) else heat,
                isCurrentRoom = r.id == currentRoomId
            )
        }
        mutableStateOf(cached.sortedByDescending { it.heatScore })
    }

    LaunchedEffect(currentRoomId) {
        val fetched = withContext(Dispatchers.IO) {
            runCatching {
                val token = SupabaseSessionManager.getBearerToken(context)
                val res = SupabaseClient.api.getVoiceRooms(auth = token)
                if (res.isSuccessful) {
                    res.body().orEmpty().mapNotNull { room ->
                        val rid = room.id?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val computed = computeRoomHeatScore(room)
                        YeetalkHotRoomEntry(
                            id = rid,
                            title = room.title.orEmpty().ifBlank { "Voice Room" },
                            tag = room.tag.orEmpty().ifBlank { room.language.orEmpty().ifBlank { "Chat" } },
                            shortId = RoomShareHelper.getDisplayRoomCode(rid, room.join_code),
                            thumbUrl = room.preview_avatars?.firstOrNull().orEmpty()
                                .ifBlank { room.banner_image_url.orEmpty() },
                            heatScore = if (rid == currentRoomId) maxOf(computed, currentRoomHeat) else computed,
                            isCurrentRoom = rid == currentRoomId
                        )
                    }
                } else {
                    emptyList()
                }
            }.getOrDefault(emptyList())
        }
        val combined = buildList {
            addAll(fetched)
            if (currentRoomId.isNotBlank() && none { it.id == currentRoomId }) {
                add(
                    YeetalkHotRoomEntry(
                        id = currentRoomId,
                        title = currentRoomTitle.ifBlank { "Live Room" },
                        tag = currentRoomTag.ifBlank { "Voice" },
                        shortId = currentRoomShortId,
                        thumbUrl = currentRoomAvatarUrl,
                        heatScore = currentRoomHeat,
                        isCurrentRoom = true
                    )
                )
            }
        }
        if (combined.isNotEmpty()) {
            rankedRooms = combined.sortedByDescending { it.heatScore }
        }
        isLoading = false
    }

    val currentRank = remember(rankedRooms, currentRoomId) {
        val idx = rankedRooms.indexOfFirst { it.id == currentRoomId }
        if (idx >= 0) "${idx + 1}" else "-"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .testTag("yeetalk_hot_ranking_sheet")
    ) {
        // Confetti-streamer title header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            HotRankingConfettiHeaderCanvas(modifier = Modifier.fillMaxSize())
            Text(
                text = stringResource(R.string.room_hot_ranking_title),
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { showHelp = !showHelp }
                    .testTag("hot_ranking_help_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .border(1.4.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "?",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }

        AnimatedVisibility(visible = showHelp) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White.copy(alpha = 0.08f),
                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.room_hot_ranking_help),
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.82f),
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        if (isLoading && rankedRooms.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = Color(0xFF38BDF8),
                    modifier = Modifier.size(28.dp)
                )
            }
        } else if (rankedRooms.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.room_hot_ranking_empty),
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.60f)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 330.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(
                    items = rankedRooms.take(20),
                    key = { _, item -> item.id }
                ) { index, room ->
                    val rank = index + 1
                    val rankColor = when (rank) {
                        1 -> Color(0xFFEC4899)
                        2 -> Color(0xFFF97316)
                        3 -> Color(0xFFF59E0B)
                        else -> Color.White.copy(alpha = 0.72f)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = !room.isCurrentRoom) { onRoomClick(room.id) }
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                            .testTag("hot_ranking_row_$rank"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$rank",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = rankColor,
                            modifier = Modifier.width(28.dp)
                        )
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF1E293B)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (room.thumbUrl.isNotBlank()) {
                                AsyncImage(
                                    model = room.thumbUrl,
                                    contentDescription = room.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = room.title.take(1).uppercase(),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF38BDF8)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(
                                        SpanStyle(
                                            color = Color(0xFF38BDF8),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    ) {
                                        append("#${room.tag} ")
                                    }
                                    withStyle(
                                        SpanStyle(
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    ) {
                                        append(room.title)
                                    }
                                },
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "ID:${room.shortId}",
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.56f),
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "${room.heatScore}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                            YeetalkLightningBoltIcon(
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

        // Bottom status footer: Rank + "Need 1 heat to get a recommendation" + 3D gift CTA
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (currentRoomHeat > 0) currentRank else "-",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.width(26.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = stringResource(R.string.room_hot_ranking_footer_format),
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "$currentRoomHeat",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                    YeetalkLightningBoltIcon(modifier = Modifier.size(12.dp))
                }
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onSendGiftClick() }
                    .testTag("hot_ranking_gift_cta"),
                contentAlignment = Alignment.Center
            ) {
                Yeetalk3DGiftIcon(modifier = Modifier.size(30.dp))
            }
        }
    }
}

@Composable
private fun HotRankingConfettiHeaderCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val streamerStroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Left ribbons & confetti
        drawCircle(Color(0xFFEC4899).copy(alpha = 0.55f), radius = 3.dp.toPx(), center = Offset(w * 0.08f, h * 0.35f))
        drawCircle(Color(0xFF38BDF8).copy(alpha = 0.50f), radius = 3.5.dp.toPx(), center = Offset(w * 0.16f, h * 0.68f))
        drawPath(
            path = Path().apply {
                moveTo(w * 0.25f, h * 0.24f)
                quadraticTo(w * 0.31f, h * 0.52f, w * 0.23f, h * 0.74f)
            },
            color = Color(0xFF60A5FA).copy(alpha = 0.45f),
            style = streamerStroke
        )
        // Right ribbons & confetti
        drawPath(
            path = Path().apply {
                moveTo(w * 0.74f, h * 0.24f)
                quadraticTo(w * 0.68f, h * 0.50f, w * 0.75f, h * 0.76f)
            },
            color = Color(0xFF3B82F6).copy(alpha = 0.45f),
            style = streamerStroke
        )
        drawCircle(Color(0xFFF59E0B).copy(alpha = 0.55f), radius = 3.dp.toPx(), center = Offset(w * 0.82f, h * 0.42f))
        drawCircle(Color(0xFFF43F5E).copy(alpha = 0.48f), radius = 2.5.dp.toPx(), center = Offset(w * 0.90f, h * 0.65f))
    }
}

@Composable
private fun YeetalkLightningBoltIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val bolt = Path().apply {
            moveTo(w * 0.58f, h * 0.05f)
            lineTo(w * 0.22f, h * 0.55f)
            lineTo(w * 0.50f, h * 0.55f)
            lineTo(w * 0.38f, h * 0.95f)
            lineTo(w * 0.80f, h * 0.42f)
            lineTo(w * 0.52f, h * 0.42f)
            close()
        }
        drawPath(
            path = bolt,
            brush = Brush.verticalGradient(listOf(Color(0xFFFEF08A), Color(0xFFF59E0B)))
        )
    }
}
