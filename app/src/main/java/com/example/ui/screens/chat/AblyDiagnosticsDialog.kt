package com.example.ui.screens.chat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.realtime.AblyDiagnosticEvent
import com.example.realtime.AblyDiagnosticsStore
import com.example.ui.chat.LocalChatColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AblyDiagnosticsDialog(
    onDismiss: () -> Unit
) {
    if (!BuildConfig.DEBUG) return

    val colors = LocalChatColors.current
    val snapshot by AblyDiagnosticsStore.snapshot.collectAsState()
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onDismiss)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.52f))
                .systemBarsPadding()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surface,
                tonalElevation = 6.dp,
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .fillMaxHeight(0.88f)
                    .border(1.dp, colors.text.copy(alpha = 0.08f), RoundedCornerShape(22.dp))
                    .testTag("ably_diagnostics_dialog")
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Ably Diagnostics",
                                    color = colors.text,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFF59E0B).copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        text = "DEBUG",
                                        color = Color(0xFFD97706),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "No tokens or message text are stored or shown.",
                                color = colors.textSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                        TextButton(
                            onClick = { AblyDiagnosticsStore.clearEvents() },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("ably_diagnostics_clear_button")
                        ) {
                            Text("Clear", fontSize = 13.sp, color = colors.accentIn)
                        }
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("ably_diagnostics_close_button")
                        ) {
                            Text("Close", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                        }
                    }

                    HorizontalDivider(color = colors.text.copy(alpha = 0.08f))

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // 1. Connection state + last error
                        item {
                            val connHealthy = snapshot.connectionState.equals("connected", ignoreCase = true)
                            DiagSectionCard(title = "Connection", colorsText = colors.text, cardBg = colors.surfaceVariant) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    StatusPill(
                                        label = snapshot.connectionState,
                                        color = if (connHealthy) Color(0xFF16A34A) else Color(0xFFD97706)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                DiagKeyValueRow(
                                    label = "Last error code",
                                    value = snapshot.lastErrorCode?.toString() ?: "None",
                                    labelColor = colors.textSecondary,
                                    valueColor = if (snapshot.lastErrorCode != null) colors.danger else colors.text
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                DiagKeyValueRow(
                                    label = "Last error",
                                    value = snapshot.lastErrorMessage ?: "None",
                                    labelColor = colors.textSecondary,
                                    valueColor = if (snapshot.lastErrorMessage != null) colors.danger else colors.text
                                )
                            }
                        }

                        // 2. My inbox:<uid> channel attach state
                        item {
                            val attached = snapshot.inboxAttachState.equals("attached", ignoreCase = true)
                            val failed = snapshot.inboxAttachState.equals("failed", ignoreCase = true)
                            val pillColor = when {
                                attached -> Color(0xFF16A34A)
                                failed -> Color(0xFFDC2626)
                                else -> Color(0xFFD97706)
                            }
                            DiagSectionCard(title = "My Inbox Channel", colorsText = colors.text, cardBg = colors.surfaceVariant) {
                                DiagKeyValueRow(
                                    label = "Channel",
                                    value = snapshot.inboxChannelName.ifBlank { "inbox:not-subscribed" },
                                    labelColor = colors.textSecondary,
                                    valueColor = colors.text,
                                    mono = true
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Attach state",
                                        color = colors.textSecondary,
                                        fontSize = 12.5.sp
                                    )
                                    StatusPill(label = snapshot.inboxAttachState, color = pillColor)
                                }
                            }
                        }

                        // 3. Last ably-token time and peers count
                        item {
                            val tokenTimeText = snapshot.lastTokenTimeMs?.let { ts ->
                                val elapsedSec = ((System.currentTimeMillis() - ts).coerceAtLeast(0L)) / 1000L
                                val ago = when {
                                    elapsedSec < 60L -> "${elapsedSec}s ago"
                                    elapsedSec < 3600L -> "${elapsedSec / 60L}m ago"
                                    else -> "${elapsedSec / 3600L}h ago"
                                }
                                "${timeFormatter.format(Date(ts))} ($ago)"
                            } ?: "Never"

                            DiagSectionCard(title = "Token & Peers", colorsText = colors.text, cardBg = colors.surfaceVariant) {
                                DiagKeyValueRow(
                                    label = "Last ably-token",
                                    value = tokenTimeText,
                                    labelColor = colors.textSecondary,
                                    valueColor = colors.text,
                                    mono = true
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                DiagKeyValueRow(
                                    label = "Token status",
                                    value = snapshot.lastTokenStatus ?: "None",
                                    labelColor = colors.textSecondary,
                                    valueColor = colors.text
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                DiagKeyValueRow(
                                    label = "Peers count",
                                    value = snapshot.peersCount?.toString() ?: "Unknown",
                                    labelColor = colors.textSecondary,
                                    valueColor = colors.text,
                                    mono = true
                                )
                            }
                        }

                        // 4. Last 20 events
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Last 20 Events",
                                    color = colors.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${snapshot.events.size}/20",
                                    color = colors.textSecondary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        if (snapshot.events.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.surfaceVariant)
                                        .padding(18.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "No events recorded yet.",
                                        color = colors.textSecondary,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        } else {
                            items(snapshot.events) { evt ->
                                DiagnosticEventRow(
                                    event = evt,
                                    timeFormatter = timeFormatter,
                                    cardBg = colors.surfaceVariant,
                                    textColor = colors.text,
                                    secondaryColor = colors.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagSectionCard(
    title: String,
    colorsText: Color,
    cardBg: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .padding(14.dp)
    ) {
        Text(
            text = title,
            color = colorsText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun DiagKeyValueRow(
    label: String,
    value: String,
    labelColor: Color,
    valueColor: Color,
    mono: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = labelColor,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StatusPill(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(99.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = label,
                color = color,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun DiagnosticEventRow(
    event: AblyDiagnosticEvent,
    timeFormatter: SimpleDateFormat,
    cardBg: Color,
    textColor: Color,
    secondaryColor: Color
) {
    val isPublish = event.direction.equals("publish", ignoreCase = true)
    val dirColor = if (isPublish) Color(0xFF2563EB) else Color(0xFF7C3AED)
    val resultColor = if (event.ok) Color(0xFF16A34A) else Color(0xFFDC2626)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cardBg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = timeFormatter.format(Date(event.timestampMs)),
            color = secondaryColor,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = dirColor.copy(alpha = 0.14f)
        ) {
            Text(
                text = if (isPublish) "PUB" else "REC",
                color = dirColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Text(
            text = event.type,
            color = textColor,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = resultColor.copy(alpha = 0.14f)
        ) {
            Text(
                text = event.detail,
                color = resultColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}
