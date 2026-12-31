package com.example.voice.cf

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ui.theme.LocalFunkyColors

/**
 * Debug-only Cloudflare SFU voice test panel rendered inside SettingsScreen.
 * In release builds, an empty no-op stub with the same signature is compiled instead.
 */
@Composable
fun CfSfuDebugSection() {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current

    LaunchedEffect(Unit) {
        CfSfuDebugConfig.ensureLoaded(context)
    }

    val isEnabled by CfSfuDebugConfig.isEnabled.collectAsState()
    val savedRoomId by CfSfuDebugConfig.lastRoomId.collectAsState()
    val sfuState by CfSfuDebugSession.state.collectAsState()

    var roomIdInput by remember { mutableStateOf("") }
    LaunchedEffect(savedRoomId) {
        if (roomIdInput.isBlank() && savedRoomId.isNotBlank()) {
            roomIdInput = savedRoomId
        }
    }

    val micDeniedMsg = stringResource(R.string.cf_sfu_debug_mic_denied)
    val roomRequiredMsg = stringResource(R.string.cf_sfu_debug_room_required)
    val enableFirstMsg = stringResource(R.string.cf_sfu_debug_enable_first)

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            CfSfuDebugSession.publishMic(context)
        } else {
            Toast.makeText(context, micDeniedMsg, Toast.LENGTH_SHORT).show()
        }
    }

    val isSessionActive = sfuState.phase == CfSfuPhase.CONNECTED ||
        sfuState.phase == CfSfuPhase.CONNECTING ||
        sfuState.phase == CfSfuPhase.LEAVING

    HorizontalDivider(
        modifier = Modifier.padding(vertical = 8.dp),
        color = funkyColors.line
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = stringResource(R.string.cf_sfu_debug_title),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = funkyColors.ink
                )
                Text(
                    text = stringResource(R.string.cf_sfu_debug_subtitle),
                    fontSize = 11.sp,
                    color = funkyColors.mute
                )
            }
            Switch(
                checked = isEnabled,
                onCheckedChange = { enabled ->
                    CfSfuDebugConfig.setEnabled(context, enabled)
                    if (!enabled && isSessionActive) {
                        CfSfuDebugSession.leave(context)
                    }
                },
                modifier = Modifier.testTag("debug_cf_sfu_switch")
            )
        }

        if (isEnabled) {
            OutlinedTextField(
                value = roomIdInput,
                onValueChange = { roomIdInput = it },
                label = { Text(stringResource(R.string.cf_sfu_debug_room_id_label), fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("debug_cf_sfu_room_id_input")
            )

            Surface(
                color = funkyColors.surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, funkyColors.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "Phase: ${sfuState.phase.name} · ICE: ${sfuState.iceState} · PC: ${sfuState.pcState}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = funkyColors.ink
                    )
                    Text(
                        text = "Session: ${sfuState.sessionIdPreview.ifBlank { "—" }} · Mids: ${sfuState.activeMids.size} · Pubs: ${sfuState.subscribedPublisherCount}/${sfuState.remotePublisherCount}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = funkyColors.mute
                    )
                    Text(
                        text = "Step: ${sfuState.lastStep}",
                        fontSize = 11.sp,
                        color = funkyColors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    sfuState.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                        Text(
                            text = "Error: $err",
                            fontSize = 11.sp,
                            color = funkyColors.danger,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (!isEnabled) {
                            Toast.makeText(context, enableFirstMsg, Toast.LENGTH_SHORT).show()
                        } else if (roomIdInput.trim().isBlank()) {
                            Toast.makeText(context, roomRequiredMsg, Toast.LENGTH_SHORT).show()
                        } else {
                            CfSfuDebugSession.connect(context, roomIdInput)
                        }
                    },
                    enabled = sfuState.phase != CfSfuPhase.CONNECTING && sfuState.phase != CfSfuPhase.LEAVING,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = funkyColors.mango,
                        contentColor = funkyColors.ink
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("debug_cf_sfu_connect_button")
                ) {
                    Text(
                        text = stringResource(R.string.cf_sfu_debug_connect),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedButton(
                    onClick = { CfSfuDebugSession.leave(context) },
                    enabled = isSessionActive,
                    border = BorderStroke(1.dp, funkyColors.line),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("debug_cf_sfu_leave_button")
                ) {
                    Text(
                        text = stringResource(R.string.cf_sfu_debug_leave),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val speakLabel = when {
                    !sfuState.isPublishing -> stringResource(R.string.cf_sfu_debug_speak)
                    sfuState.isMicMuted -> stringResource(R.string.cf_sfu_debug_unmute)
                    else -> stringResource(R.string.cf_sfu_debug_mute)
                }
                OutlinedButton(
                    onClick = {
                        if (!sfuState.isPublishing) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                CfSfuDebugSession.publishMic(context)
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        } else {
                            CfSfuDebugSession.toggleMicMute()
                        }
                    },
                    enabled = sfuState.phase == CfSfuPhase.CONNECTED,
                    border = BorderStroke(1.dp, funkyColors.line),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("debug_cf_sfu_speak_button")
                ) {
                    Text(
                        text = speakLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )
                }
                OutlinedButton(
                    onClick = { CfSfuDebugSession.syncSubscriptions(context) },
                    enabled = sfuState.phase == CfSfuPhase.CONNECTED,
                    border = BorderStroke(1.dp, funkyColors.line),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("debug_cf_sfu_sync_button")
                ) {
                    Text(
                        text = stringResource(R.string.cf_sfu_debug_sync),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.cf_sfu_debug_events_title),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = funkyColors.ink
            )
            if (sfuState.events.isEmpty()) {
                Text(
                    text = stringResource(R.string.cf_sfu_debug_events_empty),
                    fontSize = 11.sp,
                    color = funkyColors.mute
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    sfuState.events.forEach { ev ->
                        Text(
                            text = "${ev.timestamp} · ${ev.message}",
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (ev.isError) funkyColors.danger else funkyColors.mute,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
