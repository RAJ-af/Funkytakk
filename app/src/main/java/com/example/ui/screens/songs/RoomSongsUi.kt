package com.example.ui.screens.songs

import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.hub.GameHubRepository
import com.example.songs.RoomSongLogic
import com.example.songs.RoomSongRepository
import com.example.songs.RoomSongResult
import com.example.songs.RoomSongState
import com.example.songs.SongLibraryLimits
import com.example.songs.UserSong
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SongAccent = Color(0xFFFFB627)
private val SongDarkCard = Color(0xFF131D38)
private val SongDarkSurface = Color(0xFF0C142B)
private val SongMuted = Color(0xFF94A3B8)
private val SongDanger = Color(0xFFEF4444)

// ---------------------------------------------------------------------------
// Custom Canvas Icons (zero Material Icons dependency)
// ---------------------------------------------------------------------------

@Composable
fun SongNoteIcon(
    color: Color = Color.White,
    modifier: Modifier = Modifier.size(20.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.11f
        // Stem 1
        drawLine(
            color = color,
            start = Offset(w * 0.36f, h * 0.72f),
            end = Offset(w * 0.36f, h * 0.24f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        // Stem 2
        drawLine(
            color = color,
            start = Offset(w * 0.78f, h * 0.64f),
            end = Offset(w * 0.78f, h * 0.18f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        // Beam
        drawLine(
            color = color,
            start = Offset(w * 0.36f, h * 0.24f),
            end = Offset(w * 0.78f, h * 0.18f),
            strokeWidth = stroke * 1.25f,
            cap = StrokeCap.Round
        )
        // Heads
        drawCircle(color = color, radius = w * 0.14f, center = Offset(w * 0.26f, h * 0.74f))
        drawCircle(color = color, radius = w * 0.14f, center = Offset(w * 0.68f, h * 0.66f))
    }
}

@Composable
private fun SongPlayIcon(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier = modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.24f, size.height * 0.16f)
            lineTo(size.width * 0.86f, size.height * 0.50f)
            lineTo(size.width * 0.24f, size.height * 0.84f)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
private fun SongPauseIcon(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier = modifier) {
        val barW = size.width * 0.22f
        val barH = size.height * 0.66f
        val top = size.height * 0.17f
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.22f, top),
            size = Size(barW, barH),
            cornerRadius = CornerRadius(4f, 4f)
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.56f, top),
            size = Size(barW, barH),
            cornerRadius = CornerRadius(4f, 4f)
        )
    }
}

@Composable
private fun SongSkipIcon(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier = modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.18f, size.height * 0.20f)
            lineTo(size.width * 0.66f, size.height * 0.50f)
            lineTo(size.width * 0.18f, size.height * 0.80f)
            close()
        }
        drawPath(path, color = color)
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.72f, size.height * 0.20f),
            size = Size(size.width * 0.12f, size.height * 0.60f),
            cornerRadius = CornerRadius(3f, 3f)
        )
    }
}

@Composable
private fun SongStopIcon(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier = modifier) {
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.2f, size.height * 0.2f),
            size = Size(size.width * 0.6f, size.height * 0.6f),
            cornerRadius = CornerRadius(6f, 6f)
        )
    }
}

@Composable
private fun SongTrashIcon(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier = modifier) {
        val s = size.width * 0.09f
        drawLine(color, Offset(size.width * 0.2f, size.height * 0.26f), Offset(size.width * 0.8f, size.height * 0.26f), s, StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.38f, size.height * 0.16f), Offset(size.width * 0.62f, size.height * 0.16f), s, StrokeCap.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.26f, size.height * 0.32f),
            size = Size(size.width * 0.48f, size.height * 0.52f),
            cornerRadius = CornerRadius(4f, 4f),
            style = Stroke(width = s)
        )
    }
}

@Composable
private fun SongBackIcon(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier = modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.65f, size.height * 0.18f)
            lineTo(size.width * 0.30f, size.height * 0.50f)
            lineTo(size.width * 0.65f, size.height * 0.82f)
        }
        drawPath(path, color = color, style = Stroke(width = size.width * 0.12f, cap = StrokeCap.Round))
    }
}

@Composable
private fun VinylDiscArt(
    isPlaying: Boolean,
    sizeDp: Dp = 36.dp
) {
    val rotation = if (isPlaying) {
        val inf = rememberInfiniteTransition(label = "vinylSpin")
        val deg by inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "vinylAngle"
        )
        deg
    } else {
        0f
    }

    Box(
        modifier = Modifier
            .size(sizeDp)
            .graphicsLayer { rotationZ = rotation }
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF1F2937), Color(0xFF090D16))
                )
            )
            .border(1.2.dp, SongAccent.copy(alpha = 0.65f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = r * 0.72f,
                style = Stroke(width = 1.4f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.12f),
                radius = r * 0.52f,
                style = Stroke(width = 1.4f)
            )
            drawCircle(color = SongAccent, radius = r * 0.30f)
            drawCircle(color = Color(0xFF0B1020), radius = r * 0.10f)
        }
    }
}

// ---------------------------------------------------------------------------
// 1. Compact Collapsible Now Playing Card (Voice Room Overlay)
// ---------------------------------------------------------------------------

@Composable
fun NowPlayingRoomCard(
    songState: RoomSongState?,
    onOpenMusicSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Spec: hidden when queue is empty and nothing playing.
    if (songState == null || !songState.hasActiveOrQueued) return

    var expanded by remember { mutableStateOf(false) }
    var displayPosMs by remember(songState.trackId, songState.positionMs, songState.status) {
        mutableLongStateOf(
            RoomSongLogic.computeTargetPositionMs(songState, SystemClock.elapsedRealtime())
        )
    }

    LaunchedEffect(songState.trackId, songState.status, songState.positionMs, songState.updatedAtMs) {
        while (true) {
            displayPosMs = RoomSongLogic.computeTargetPositionMs(songState, SystemClock.elapsedRealtime())
            if (!songState.isPlaying) break
            delay(500L)
        }
    }

    val progress = if (songState.durationMs > 0L) {
        (displayPosMs.toFloat() / songState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xCC0C142B),
        border = BorderStroke(1.dp, SongAccent.copy(alpha = 0.30f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clickable { expanded = !expanded }
            .testTag("room_now_playing_card")
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                VinylDiscArt(isPlaying = songState.isPlaying, sizeDp = if (expanded) 38.dp else 28.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = songState.title.ifBlank { stringResource(R.string.room_song_title_music) },
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (expanded && songState.startedBy.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.room_song_added_by_format, songState.startedBy),
                            color = SongMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = RoomSongLogic.formatDurationMs(displayPosMs),
                    color = SongAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable { onOpenMusicSheet() }
                        .testTag("room_now_playing_open_sheet"),
                    contentAlignment = Alignment.Center
                ) {
                    SongNoteIcon(color = SongAccent, modifier = Modifier.size(16.dp))
                }
            }

            AnimatedVisibility(visible = expanded && !songState.isStopped) {
                Column(modifier = Modifier.padding(top = 6.dp)) {
                    LinearProgressIndicator(
                        progress = { progress },
                        color = SongAccent,
                        trackColor = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (songState.isPlaying) {
                                stringResource(R.string.room_song_status_playing)
                            } else {
                                stringResource(R.string.room_song_status_paused)
                            },
                            color = SongMuted,
                            fontSize = 10.sp
                        )
                        Text(
                            text = "${RoomSongLogic.formatDurationMs(displayPosMs)} / ${RoomSongLogic.formatDurationMs(songState.durationMs)}",
                            color = SongMuted,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 2. Voice Room Music Sheet (Host/Staff Controls + Listener Mute/Volume)
// ---------------------------------------------------------------------------

@Composable
fun RoomMusicSheetContent(
    roomId: String,
    canControl: Boolean,
    songState: RoomSongState?,
    localMuted: Boolean,
    localVolume: Float,
    onSetLocalMuted: (Boolean) -> Unit,
    onSetLocalVolume: (Float) -> Unit,
    onOpenFullLibrary: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var librarySongs by remember { mutableStateOf<List<UserSong>>(emptyList()) }
    var libraryLimits by remember { mutableStateOf(SongLibraryLimits()) }
    var isLoadingLib by remember { mutableStateOf(canControl) }
    var busySongId by remember { mutableStateOf<String?>(null) }

    var seekingPosMs by remember { mutableStateOf<Long?>(null) }
    var livePosMs by remember(songState?.trackId, songState?.positionMs, songState?.status) {
        mutableLongStateOf(
            songState?.let { RoomSongLogic.computeTargetPositionMs(it, SystemClock.elapsedRealtime()) } ?: 0L
        )
    }

    LaunchedEffect(songState?.trackId, songState?.status, songState?.positionMs, songState?.updatedAtMs) {
        if (songState == null) return@LaunchedEffect
        while (true) {
            if (seekingPosMs == null) {
                livePosMs = RoomSongLogic.computeTargetPositionMs(songState, SystemClock.elapsedRealtime())
            }
            if (!songState.isPlaying) break
            delay(500L)
        }
    }

    LaunchedEffect(canControl) {
        if (!canControl) return@LaunchedEffect
        isLoadingLib = true
        when (val res = RoomSongRepository.listLibrary(context)) {
            is RoomSongResult.Ok -> {
                librarySongs = res.data.songs
                libraryLimits = res.data.limits
            }
            is RoomSongResult.Err -> {
                Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
            }
        }
        isLoadingLib = false
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SongDarkSurface)
            .padding(horizontal = 16.dp)
            .padding(bottom = 18.dp)
            .navigationBarsPadding()
            .testTag("room_music_sheet")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SongNoteIcon(color = SongAccent, modifier = Modifier.size(20.dp))
                Text(
                    text = stringResource(R.string.room_song_title_music),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            TextButton(
                onClick = {
                    onDismiss()
                    onOpenFullLibrary()
                },
                modifier = Modifier.testTag("music_sheet_open_library_button")
            ) {
                Text(stringResource(R.string.room_song_manage_library), color = SongAccent, fontSize = 13.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        // Local listener audio controls (always available to everyone in room)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SongDarkCard,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.room_song_mute_music),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Switch(
                        checked = localMuted,
                        onCheckedChange = onSetLocalMuted,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = SongAccent
                        ),
                        modifier = Modifier.testTag("room_song_mute_switch")
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${(localVolume * 100).toInt()}%",
                        color = SongMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.width(36.dp)
                    )
                    Slider(
                        value = if (localMuted) 0f else localVolume,
                        onValueChange = {
                            if (localMuted && it > 0f) onSetLocalMuted(false)
                            onSetLocalVolume(it)
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = SongAccent,
                            activeTrackColor = SongAccent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("room_song_volume_slider")
                    )
                }
            }
        }

        // Active Track Controls (host/staff only)
        if (songState != null && !songState.isStopped) {
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SongDarkCard,
                border = BorderStroke(1.dp, SongAccent.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        VinylDiscArt(isPlaying = songState.isPlaying, sizeDp = 42.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = songState.title.ifBlank { "Now Playing" },
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (songState.startedBy.isNotBlank()) {
                                Text(
                                    text = stringResource(R.string.room_song_added_by_format, songState.startedBy),
                                    color = SongMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    if (canControl) {
                        val dur = songState.durationMs.coerceAtLeast(1L).toFloat()
                        val sliderPos = (seekingPosMs ?: livePosMs).toFloat().coerceIn(0f, dur)
                        Slider(
                            value = sliderPos,
                            onValueChange = { seekingPosMs = it.toLong() },
                            onValueChangeFinished = {
                                val target = seekingPosMs ?: return@Slider
                                seekingPosMs = null
                                scope.launch {
                                    GameHubRepository.emitSongControl(roomId, "seek", positionMs = target)
                                }
                            },
                            valueRange = 0f..dur,
                            colors = SliderDefaults.colors(
                                thumbColor = SongAccent,
                                activeTrackColor = SongAccent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                            ),
                            modifier = Modifier.testTag("room_song_seek_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(RoomSongLogic.formatDurationMs((seekingPosMs ?: livePosMs)), color = SongMuted, fontSize = 11.sp)
                            Text(RoomSongLogic.formatDurationMs(songState.durationMs), color = SongMuted, fontSize = 11.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = SongAccent,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(48.dp)
                                    .clickable {
                                        val action = if (songState.isPlaying) "pause" else "play"
                                        scope.launch { GameHubRepository.emitSongControl(roomId, action) }
                                    }
                                    .testTag("room_song_play_pause_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (songState.isPlaying) {
                                        SongPauseIcon(color = Color.Black, modifier = Modifier.size(20.dp))
                                    } else {
                                        SongPlayIcon(color = Color.Black, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.12f),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(48.dp)
                                    .clickable {
                                        scope.launch { GameHubRepository.emitSongControl(roomId, "skip") }
                                    }
                                    .testTag("room_song_skip_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    SongSkipIcon(color = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = SongDanger.copy(alpha = 0.22f),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(48.dp)
                                    .clickable {
                                        scope.launch {
                                            val res = RoomSongRepository.stop(context, roomId)
                                            if (res is RoomSongResult.Err) {
                                                Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                    .testTag("room_song_stop_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    SongStopIcon(color = SongDanger, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Queue list
        val queue = songState?.queue.orEmpty()
        if (queue.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.room_song_queue_header, queue.size),
                color = SongMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            queue.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${item.addedBy} · ${RoomSongLogic.formatDurationMs(item.durationMs)}",
                            color = SongMuted,
                            fontSize = 11.sp
                        )
                    }
                    if (canControl) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable {
                                    scope.launch {
                                        GameHubRepository.emitSongControl(roomId, "remove", queueId = item.id)
                                    }
                                }
                                .padding(8.dp)
                                .testTag("room_song_queue_remove_${item.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            SongTrashIcon(color = SongDanger, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
            }
        }

        // Host/Staff Library picker
        if (canControl) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.room_song_your_library),
                color = SongMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            if (isLoadingLib) {
                Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = SongAccent, modifier = Modifier.size(26.dp))
                }
            } else if (librarySongs.isEmpty()) {
                Text(
                    text = stringResource(R.string.room_song_empty_library_hint),
                    color = SongMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(librarySongs, key = { it.id }) { song ->
                        val isBusy = busySongId == song.id
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SongDarkCard,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${song.ext.uppercase()} · ${RoomSongLogic.formatDurationMs(song.durationMs)}",
                                        color = SongMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                TextButton(
                                    enabled = !isBusy,
                                    onClick = {
                                        busySongId = song.id
                                        scope.launch {
                                            val res = RoomSongRepository.playNow(context, roomId, song.id)
                                            busySongId = null
                                            if (res is RoomSongResult.Err) {
                                                Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("room_song_play_now_${song.id}")
                                ) {
                                    Text(stringResource(R.string.room_song_play_now), color = SongAccent, fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    enabled = !isBusy,
                                    onClick = {
                                        busySongId = song.id
                                        scope.launch {
                                            val res = RoomSongRepository.enqueue(context, roomId, song.id)
                                            busySongId = null
                                            if (res is RoomSongResult.Err) {
                                                Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                                    modifier = Modifier.testTag("room_song_queue_${song.id}")
                                ) {
                                    Text(stringResource(R.string.room_song_enqueue), color = Color.White, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 3. Full Song Library Screen (Profile/Settings + Room Sheet)
// ---------------------------------------------------------------------------

@Composable
fun SongLibraryScreen(
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val funkyColors = LocalFunkyColors.current

    var songs by remember { mutableStateOf<List<UserSong>>(emptyList()) }
    var limits by remember { mutableStateOf(SongLibraryLimits()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var isUploading by remember { mutableStateOf(false) }
    var uploadProgress by remember { mutableFloatStateOf(0f) }
    var lastFailedUri by remember { mutableStateOf<Uri?>(null) }
    var deleteCandidate by remember { mutableStateOf<UserSong?>(null) }

    suspend fun reload() {
        isLoading = true
        errorMessage = null
        when (val res = RoomSongRepository.listLibrary(context)) {
            is RoomSongResult.Ok -> {
                songs = res.data.songs
                limits = res.data.limits
            }
            is RoomSongResult.Err -> {
                errorMessage = res.message
            }
        }
        isLoading = false
    }

    fun startUpload(uri: Uri) {
        if (isUploading) return
        isUploading = true
        uploadProgress = 0f
        lastFailedUri = null
        scope.launch {
            val res = RoomSongRepository.uploadSong(
                context = context,
                uri = uri,
                limits = limits,
                onProgress = { uploadProgress = it }
            )
            isUploading = false
            when (res) {
                is RoomSongResult.Ok -> {
                    Toast.makeText(context, "Song uploaded", Toast.LENGTH_SHORT).show()
                    reload()
                }
                is RoomSongResult.Err -> {
                    lastFailedUri = if (res.code == "upload_failed" || res.code == "network_error") uri else null
                    Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            startUpload(uri)
        }
    }

    LaunchedEffect(Unit) { reload() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(funkyColors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("song_library_screen")
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { onBack() }
                    .testTag("song_library_back_button"),
                contentAlignment = Alignment.Center
            ) {
                SongBackIcon(color = funkyColors.ink, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.room_song_library_title),
                color = funkyColors.ink,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Button(
                enabled = !isUploading,
                onClick = {
                    filePickerLauncher.launch(arrayOf("audio/mpeg", "audio/mp4", "audio/ogg"))
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = funkyColors.mango,
                    contentColor = funkyColors.onMango
                ),
                modifier = Modifier.testTag("song_library_upload_button")
            ) {
                Text(stringResource(R.string.room_song_upload_btn), fontWeight = FontWeight.SemiBold)
            }
        }

        // Quota chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = funkyColors.surface,
                border = BorderStroke(1.dp, funkyColors.line)
            ) {
                Text(
                    text = stringResource(R.string.room_song_quota_songs_format, songs.size, limits.maxSongs),
                    color = funkyColors.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            val dailyMax = limits.dailyMax
            if (dailyMax != null) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = funkyColors.surface,
                    border = BorderStroke(1.dp, funkyColors.line)
                ) {
                    Text(
                        text = stringResource(
                            R.string.room_song_quota_daily_format,
                            limits.uploadedToday,
                            dailyMax
                        ),
                        color = funkyColors.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (isUploading) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Uploading… ${(uploadProgress * 100).toInt()}%",
                    color = funkyColors.ink,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { uploadProgress },
                    color = funkyColors.mango,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }
        } else if (lastFailedUri != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Upload interrupted.", color = SongDanger, fontSize = 12.sp)
                TextButton(
                    onClick = { lastFailedUri?.let { startUpload(it) } },
                    modifier = Modifier.testTag("song_library_retry_upload_button")
                ) {
                    Text("Retry", color = funkyColors.mango)
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = funkyColors.mango)
                }
            }
            errorMessage != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(errorMessage.orEmpty(), color = funkyColors.ink, fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { scope.launch { reload() } }) {
                        Text("Retry")
                    }
                }
            }
            songs.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    SongNoteIcon(color = funkyColors.mango, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.room_song_empty_library_title),
                        color = funkyColors.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.room_song_formats_hint, limits.maxFileMb),
                        color = funkyColors.ink.copy(alpha = 0.62f),
                        fontSize = 13.sp
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(songs, key = { it.id }) { song ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = funkyColors.surface,
                            border = BorderStroke(1.dp, funkyColors.line),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("song_library_row_${song.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                VinylDiscArt(isPlaying = false, sizeDp = 36.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        color = funkyColors.ink,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${song.ext.uppercase()} · ${RoomSongLogic.formatDurationMs(song.durationMs)}",
                                        color = funkyColors.ink.copy(alpha = 0.62f),
                                        fontSize = 12.sp
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .clickable { deleteCandidate = song }
                                        .testTag("song_library_delete_${song.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    SongTrashIcon(color = SongDanger, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }

    val pendingDelete = deleteCandidate
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.room_song_delete_title)) },
            text = { Text(stringResource(R.string.room_song_delete_confirm_format, pendingDelete.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteCandidate = null
                        scope.launch {
                            when (val res = RoomSongRepository.deleteSong(context, pendingDelete.id)) {
                                is RoomSongResult.Ok -> {
                                    Toast.makeText(context, "Song deleted", Toast.LENGTH_SHORT).show()
                                    reload()
                                }
                                is RoomSongResult.Err -> {
                                    Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    modifier = Modifier.testTag("song_delete_confirm_button")
                ) {
                    Text(stringResource(R.string.room_song_delete_action), color = SongDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

object RoomSongsUiState {
    val showMusicSheet = kotlinx.coroutines.flow.MutableStateFlow(false)
    val showLibrary = kotlinx.coroutines.flow.MutableStateFlow(false)

    fun openMusicSheet() {
        showMusicSheet.value = true
    }

    fun dismissMusicSheet() {
        showMusicSheet.value = false
    }

    fun openLibrary() {
        showLibrary.value = true
    }

    fun dismissLibrary() {
        showLibrary.value = false
    }

    fun reset() {
        showMusicSheet.value = false
        showLibrary.value = false
    }
}

@Composable
fun NowPlayingRoomCardHost(
    modifier: Modifier = Modifier
) {
    val roomSongState by GameHubRepository.songState.collectAsState()
    NowPlayingRoomCard(
        songState = roomSongState,
        onOpenMusicSheet = { RoomSongsUiState.openMusicSheet() },
        modifier = modifier
    )
}

/**
 * Self-contained Room Songs host composable (lifecycle, player controller, music sheet, library overlay).
 * Extracted from VoiceRoomScreen to keep VoiceRoomScreen comfortably below the JVM 64KB method limit.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun VoiceRoomSongsHost(
    activeRoomId: String,
    roomSongsEnabled: Boolean,
    isCurrentUserHost: Boolean
) {
    val context = LocalContext.current
    val roomSongState by GameHubRepository.songState.collectAsState()
    val hasStaffRoomClaim by GameHubRepository.hasStaffRoomClaim.collectAsState()
    val showMusicSheet by RoomSongsUiState.showMusicSheet.collectAsState()
    val showSongLibraryFullScreen by RoomSongsUiState.showLibrary.collectAsState()

    val songPlayerController = remember(activeRoomId) {
        if (activeRoomId.isNotBlank()) {
            com.example.songs.RoomSongPlayerController(context, activeRoomId)
        } else null
    }
    androidx.compose.runtime.DisposableEffect(songPlayerController) {
        songPlayerController?.attach()
        onDispose {
            RoomSongsUiState.reset()
            songPlayerController?.release()
        }
    }

    val emptyMuted = remember { kotlinx.coroutines.flow.MutableStateFlow(false) }
    val emptyVolume = remember { kotlinx.coroutines.flow.MutableStateFlow(0.85f) }
    val songLocalMuted by (songPlayerController?.localMuted ?: emptyMuted).collectAsState()
    val songLocalVolume by (songPlayerController?.localVolume ?: emptyVolume).collectAsState()

    if (showMusicSheet && roomSongsEnabled && activeRoomId.isNotBlank()) {
        val musicSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { RoomSongsUiState.dismissMusicSheet() },
            sheetState = musicSheetState,
            containerColor = SongDarkSurface,
            dragHandle = {
                androidx.compose.material3.BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.28f))
            },
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            RoomMusicSheetContent(
                roomId = activeRoomId,
                canControl = isCurrentUserHost || hasStaffRoomClaim,
                songState = roomSongState,
                localMuted = songLocalMuted,
                localVolume = songLocalVolume,
                onSetLocalMuted = { songPlayerController?.setLocalMuted(it) },
                onSetLocalVolume = { songPlayerController?.setLocalVolume(it) },
                onOpenFullLibrary = { RoomSongsUiState.openLibrary() },
                onDismiss = { RoomSongsUiState.dismissMusicSheet() }
            )
        }
    }

    if (showSongLibraryFullScreen) {
        SongLibraryScreen(
            onBack = { RoomSongsUiState.dismissLibrary() }
        )
    }
}

