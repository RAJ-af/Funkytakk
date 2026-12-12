package com.example.ui.screens.profile

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.AppFlagsRepository
import com.example.R
import com.example.hub.HubCallLogEntry
import com.example.hub.HubClient
import com.example.hub.HubProtocolLogic
import com.example.hub.HubState
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.minimalAmbientBackground
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubStatusScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val funkyColors = LocalFunkyColors.current

    val appFlags by AppFlagsRepository.flags.collectAsState()
    val hubState by HubClient.state.collectAsState()
    val socketConnected by HubClient.isConnected.collectAsState()
    val lastConnectError by HubClient.lastConnectError.collectAsState()
    val lastHelloPayload by HubClient.lastHelloPayload.collectAsState()
    val pingLatencyMs by HubClient.pingLatencyMs.collectAsState()
    val tokenTelemetry by HubClient.lastTokenTelemetry.collectAsState()
    val roomPassTelemetry by HubClient.lastRoomPassTelemetry.collectAsState()
    val recentCalls by HubClient.recentCalls.collectAsState()

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }

    BackHandler { onBack() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (funkyColors.isMinimalGradient) Modifier.minimalAmbientBackground(funkyColors)
                else Modifier.background(funkyColors.bg)
            )
            .testTag("hub_status_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(funkyColors.soft)
                        .clickable { onBack() }
                        .testTag("hub_status_back"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_back),
                        contentDescription = "Back",
                        tint = funkyColors.ink,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.hub_status_title),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink
                    )
                    Text(
                        text = HubProtocolLogic.stateLabel(hubState),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = funkyColors.mute,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = { HubClient.reconnectNow() },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, funkyColors.line),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("hub_reconnect_btn")
                ) {
                    Text(
                        text = stringResource(R.string.hub_reconnect_action),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )
                }

                Button(
                    onClick = {
                        val report = HubClient.buildDiagnosticsReport(appFlags)
                        clipboard.setText(AnnotatedString(report))
                        Toast.makeText(
                            context,
                            context.getString(R.string.hub_report_copied),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF0EA5E9),
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("hub_copy_report_btn")
                ) {
                    Text(
                        text = stringResource(R.string.hub_copy_report_action),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "flags") {
                    DiagnosticCard(title = "App Flags") {
                        DiagKeyValue("games_hub_enabled", appFlags.gamesHubEnabled.toString())
                        DiagKeyValue("games_hub_url", appFlags.gamesHubUrl.ifBlank { "(unset)" })
                        tokenTelemetry?.url?.takeIf { it.isNotBlank() }?.let { resolved ->
                            DiagKeyValue("active_hub_url", resolved)
                        }
                        DiagKeyValue("room_games_enabled", appFlags.roomGamesEnabled.toString())
                    }
                }

                item(key = "edge_functions") {
                    DiagnosticCard(title = "Edge Functions") {
                        val tok = tokenTelemetry
                        if (tok == null) {
                            DiagMutedLine("game-token: not called yet")
                        } else {
                            DiagKeyValue(
                                "game-token",
                                "HTTP ${tok.httpCode ?: "-"} · ${tok.latencyMs}ms · ${tok.detail} (${timeFmt.format(Date(tok.timestampMs))})"
                            )
                        }
                        HorizontalDivider(color = funkyColors.line)
                        val pass = roomPassTelemetry
                        if (pass == null) {
                            DiagMutedLine("game-room-pass: not called yet")
                        } else {
                            DiagKeyValue(
                                "game-room-pass",
                                "HTTP ${pass.httpCode ?: "-"} · role=${pass.role ?: "-"} · ${pass.latencyMs}ms · ${pass.detail} (${timeFmt.format(Date(pass.timestampMs))})"
                            )
                        }
                    }
                }

                item(key = "socket_handshake") {
                    val stateColor = when (hubState) {
                        is HubState.Ready -> Color(0xFF10B981)
                        is HubState.Connecting -> Color(0xFF38BDF8)
                        is HubState.Legacy -> Color(0xFFF59E0B)
                        is HubState.Unavailable -> Color(0xFF94A3B8)
                        is HubState.Idle -> funkyColors.mute
                    }
                    DiagnosticCard(title = "Socket & hub:hello") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = stateColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, stateColor.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = HubProtocolLogic.stateLabel(hubState),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = stateColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Text(
                                text = if (socketConnected) "Socket connected" else "Socket disconnected",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (socketConnected) Color(0xFF10B981) else funkyColors.mute
                            )
                        }
                        DiagKeyValue("ping_latency", pingLatencyMs?.let { "${it} ms" } ?: "-")
                        DiagKeyValue("last_connect_error", lastConnectError?.ifBlank { "none" } ?: "none")

                        when (val s = hubState) {
                            is HubState.Ready -> {
                                DiagKeyValue("hello_version", "v${s.version}")
                                if (s.features.isNotEmpty()) {
                                    Text(
                                        text = "Features",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = funkyColors.mute
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        s.features.sorted().forEach { feat ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = funkyColors.soft,
                                                border = BorderStroke(1.dp, funkyColors.line)
                                            ) {
                                                Text(
                                                    text = feat,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = funkyColors.ink,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                if (s.games.isNotEmpty()) {
                                    DiagKeyValue("hello_games", s.games.joinToString(", "))
                                }
                            }
                            is HubState.Legacy -> {
                                DiagKeyValue("hello_version", "v${s.version}")
                                DiagKeyValue("legacy_reason", s.reason)
                            }
                            else -> {}
                        }

                        if (!lastHelloPayload.isNullOrBlank()) {
                            Text(
                                text = lastHelloPayload.orEmpty(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = funkyColors.mute,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(funkyColors.soft)
                                    .padding(10.dp)
                            )
                        }
                    }
                }

                item(key = "rpc_header") {
                    Text(
                        text = "Recent hubCall History (${recentCalls.size}/${HubProtocolLogic.MAX_CALL_HISTORY})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.mute,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }

                if (recentCalls.isEmpty()) {
                    item(key = "rpc_empty") {
                        DiagnosticCard(title = null) {
                            DiagMutedLine("No hub calls recorded yet.")
                        }
                    }
                } else {
                    items(
                        items = recentCalls.asReversed(),
                        key = { "${it.timestampMs}_${it.event}_${it.latencyMs}" }
                    ) { entry ->
                        HubCallRow(entry = entry, timeFmt = timeFmt)
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticCard(
    title: String?,
    content: @Composable () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = funkyColors.surface,
        border = BorderStroke(1.dp, funkyColors.line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
            }
            content()
        }
    }
}

@Composable
private fun DiagKeyValue(label: String, value: String) {
    val funkyColors = LocalFunkyColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = funkyColors.mute
        )
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = funkyColors.ink
        )
    }
}

@Composable
private fun DiagMutedLine(text: String) {
    val funkyColors = LocalFunkyColors.current
    Text(
        text = text,
        fontSize = 12.sp,
        color = funkyColors.mute
    )
}

@Composable
private fun HubCallRow(
    entry: HubCallLogEntry,
    timeFmt: SimpleDateFormat
) {
    val funkyColors = LocalFunkyColors.current
    val resultColor = when {
        entry.result == "ok" -> Color(0xFF10B981)
        entry.result == "timeout" -> Color(0xFFF59E0B)
        else -> funkyColors.mute
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = funkyColors.surface,
        border = BorderStroke(1.dp, funkyColors.line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.event,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = funkyColors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${timeFmt.format(Date(entry.timestampMs))} · ${entry.payloadBytes}B · ${entry.latencyMs}ms",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = funkyColors.mute,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = resultColor.copy(alpha = 0.14f)
            ) {
                Text(
                    text = entry.result,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = resultColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
