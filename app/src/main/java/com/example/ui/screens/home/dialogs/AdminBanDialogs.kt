package com.example.ui.screens.home.dialogs

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.security.AdminBanRecord
import com.example.security.DeviceBanManager
import com.example.ui.components.SoftBlockIcon
import com.example.ui.components.SoftCopyIcon
import com.example.ui.components.SoftShieldIcon
import androidx.compose.runtime.collectAsState
import com.example.ModerationManager
import com.example.security.BanPermissionDecision
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.launch

private data class BanDurationOption(
    val label: String,
    val hours: Int?
)

private val BAN_DURATION_OPTIONS = listOf(
    BanDurationOption("1 week", 168),
    BanDurationOption("2 weeks", 336),
    BanDurationOption("1 month", 720),
    BanDurationOption("3 months", 2160),
    BanDurationOption("6 months", 4320),
    BanDurationOption("1 year", 8760),
    BanDurationOption("Permanent", null)
)

@Composable
fun AdminBanUserDialog(
    targetUserId: String,
    targetUserName: String? = null,
    targetRole: String? = null,
    isViewerOwner: Boolean? = null,
    onDismiss: () -> Unit,
    onBanCompleted: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val funkyColors = LocalFunkyColors.current

    var resolvedIsOwner by remember(isViewerOwner) { mutableStateOf(isViewerOwner ?: false) }
    var resolvedTargetRole by remember(targetUserId, targetRole) { mutableStateOf(targetRole) }
    var isCheckingPermissions by remember(targetUserId, targetRole, isViewerOwner) {
        mutableStateOf(isViewerOwner == null || targetRole == null)
    }

    LaunchedEffect(targetUserId, targetRole, isViewerOwner) {
        if (isViewerOwner == null || targetRole == null) {
            isCheckingPermissions = true
            try {
                if (isViewerOwner == null) {
                    resolvedIsOwner = ModerationManager.checkIsSuperAdmin(context)
                }
                if (targetRole == null) {
                    resolvedTargetRole = ModerationManager.fetchUserRole(context, targetUserId)
                }
            } finally {
                isCheckingPermissions = false
            }
        }
    }

    val banPermission = remember(resolvedIsOwner, resolvedTargetRole) {
        DeviceBanManager.evaluateBanPermission(
            isViewerOwner = resolvedIsOwner,
            targetRole = resolvedTargetRole
        )
    }

    var selectedDuration by remember { mutableStateOf(BAN_DURATION_OPTIONS.first()) }
    var reasonInput by remember { mutableStateOf("") }
    var banAccount by remember { mutableStateOf(true) }
    var banDevice by remember { mutableStateOf(true) }
    var isSubmitting by remember { mutableStateOf(false) }
    var inlineError by remember { mutableStateOf<String?>(null) }
    var outcomeMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = funkyColors.surface,
        titleContentColor = funkyColors.ink,
        textContentColor = funkyColors.ink,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(funkyColors.danger.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    SoftBlockIcon(size = 18.dp, color = funkyColors.danger)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(id = R.string.admin_ban_dialog_title),
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp,
                        color = funkyColors.ink
                    )
                    val subtitle = targetUserName?.takeIf { it.isNotBlank() }
                        ?: targetUserId.take(12)
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = funkyColors.mute,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isCheckingPermissions) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = funkyColors.mango,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                } else if (banPermission == BanPermissionDecision.OWNER_CANNOT_BE_BANNED) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = funkyColors.danger.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, funkyColors.danger.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(id = R.string.admin_ban_cannot_ban_owner),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.danger,
                            modifier = Modifier
                                .padding(14.dp)
                                .testTag("admin_ban_owner_blocked_text")
                        )
                    }
                } else if (banPermission == BanPermissionDecision.ONLY_OWNERS_CAN_BAN_ADMINS) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = funkyColors.mango.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, funkyColors.mango.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(id = R.string.admin_ban_only_owners_can_ban_admins),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.ink,
                            modifier = Modifier
                                .padding(14.dp)
                                .testTag("admin_ban_admin_blocked_text")
                        )
                    }
                } else if (outcomeMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = funkyColors.mango.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, funkyColors.mango.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = outcomeMessage!!,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.ink,
                            modifier = Modifier
                                .padding(14.dp)
                                .testTag("admin_ban_outcome_text")
                        )
                    }
                } else {
                    Text(
                        text = stringResource(id = R.string.admin_ban_duration_label),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )

                    // Duration chips wrapped across 2 scrollable rows so every chip stays >= 48.dp touch height
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BAN_DURATION_OPTIONS.take(4).forEach { option ->
                            val selected = selectedDuration == option
                            FilterChip(
                                selected = selected,
                                onClick = { selectedDuration = option },
                                label = {
                                    Text(
                                        text = "${option.label} (${option.hours}h)",
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = funkyColors.danger.copy(alpha = 0.16f),
                                    selectedLabelColor = funkyColors.danger
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("ban_duration_${option.hours ?: "permanent"}")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BAN_DURATION_OPTIONS.drop(4).forEach { option ->
                            val selected = selectedDuration == option
                            val label = if (option.hours != null) {
                                "${option.label} (${option.hours}h)"
                            } else {
                                option.label
                            }
                            FilterChip(
                                selected = selected,
                                onClick = { selectedDuration = option },
                                label = {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = funkyColors.danger.copy(alpha = 0.16f),
                                    selectedLabelColor = funkyColors.danger
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("ban_duration_${option.hours ?: "permanent"}")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = reasonInput,
                        onValueChange = { reasonInput = it },
                        label = { Text(stringResource(id = R.string.admin_ban_reason_label)) },
                        placeholder = { Text(stringResource(id = R.string.admin_ban_reason_hint)) },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_ban_reason_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(id = R.string.admin_ban_account_toggle),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.ink,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = banAccount,
                            onCheckedChange = { checked ->
                                if (checked || banDevice) {
                                    banAccount = checked
                                    inlineError = null
                                } else {
                                    inlineError = "At least one of account or device ban must stay on."
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = funkyColors.danger
                            ),
                            modifier = Modifier.testTag("admin_ban_account_switch")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(id = R.string.admin_ban_device_toggle),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.ink,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = banDevice,
                            onCheckedChange = { checked ->
                                if (checked || banAccount) {
                                    banDevice = checked
                                    inlineError = null
                                } else {
                                    inlineError = "At least one of account or device ban must stay on."
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = funkyColors.danger
                            ),
                            modifier = Modifier.testTag("admin_ban_device_switch")
                        )
                    }

                    if (!inlineError.isNullOrBlank()) {
                        Text(
                            text = inlineError!!,
                            fontSize = 12.5.sp,
                            color = funkyColors.danger,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.testTag("admin_ban_error_text")
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (outcomeMessage != null) {
                Button(
                    onClick = {
                        onBanCompleted(outcomeMessage!!)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = funkyColors.mango,
                        contentColor = funkyColors.onMango
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("admin_ban_done_button")
                ) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            } else if (!isCheckingPermissions && banPermission == BanPermissionDecision.ALLOWED) {
                Button(
                    enabled = !isSubmitting && (banAccount || banDevice),
                    onClick = {
                        inlineError = null
                        isSubmitting = true
                        scope.launch {
                            val result = DeviceBanManager.adminBanUser(
                                context = context,
                                targetUserId = targetUserId,
                                durationHours = selectedDuration.hours,
                                reason = reasonInput.trim().takeIf { it.isNotEmpty() },
                                banAccount = banAccount,
                                banDevice = banDevice
                            )
                            isSubmitting = false
                            result.onSuccess { res ->
                                val msg = DeviceBanManager.formatAdminBanOutcome(res)
                                outcomeMessage = msg
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }.onFailure { err ->
                                inlineError = err.message ?: "Failed to ban user."
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = funkyColors.danger,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("admin_ban_submit_button")
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Text(
                            text = stringResource(id = R.string.admin_ban_submit),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        dismissButton = {
            if (outcomeMessage == null) {
                TextButton(
                    enabled = !isSubmitting,
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("admin_ban_cancel_button")
                ) {
                    Text(
                        text = stringResource(id = R.string.admin_ban_cancel),
                        color = funkyColors.mute,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    )
}

@Composable
fun AdminBansTabView(
    refreshSignal: Int = 0
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val funkyColors = LocalFunkyColors.current

    val sessionEpoch by ModerationManager.sessionEpoch.collectAsState()
    var bansList by remember(sessionEpoch) { mutableStateOf<List<AdminBanRecord>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var unbanCandidate by remember { mutableStateOf<AdminBanRecord?>(null) }
    var isUnbanning by remember { mutableStateOf(false) }

    fun loadBans() {
        isLoading = true
        errorMessage = null
        scope.launch {
            val res = DeviceBanManager.adminListBans(context)
            isLoading = false
            res.onSuccess { list ->
                bansList = list
            }.onFailure { err ->
                errorMessage = err.message ?: "Could not load bans."
            }
        }
    }

    LaunchedEffect(refreshSignal, sessionEpoch) {
        bansList = emptyList()
        loadBans()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_bans_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Bans (${bansList.size})",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )
                    Text(
                        text = "Active account and device bans across FunkyTalk.",
                        fontSize = 12.sp,
                        color = funkyColors.mute
                    )
                }
                OutlinedButton(
                    onClick = { loadBans() },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("admin_bans_refresh_button")
                ) {
                    Text("Refresh", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = funkyColors.ink)
                }
            }
        }

        if (isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = funkyColors.mango, modifier = Modifier.size(32.dp))
                }
            }
        } else if (errorMessage != null) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = funkyColors.surface),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, funkyColors.danger.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = errorMessage!!,
                            color = funkyColors.danger,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Button(
                            onClick = { loadBans() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = funkyColors.mango,
                                contentColor = funkyColors.onMango
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Retry", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else if (bansList.isEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    colors = CardDefaults.cardColors(containerColor = funkyColors.surface),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, funkyColors.line)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(funkyColors.soft),
                            contentAlignment = Alignment.Center
                        ) {
                            SoftShieldIcon(size = 28.dp, color = funkyColors.ok)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(id = R.string.admin_bans_empty_title),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = funkyColors.ink
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(id = R.string.admin_bans_empty_sub),
                            fontSize = 12.sp,
                            color = funkyColors.mute
                        )
                    }
                }
            }
        } else {
            items(bansList, key = { it.userId }) { ban ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_ban_card_${ban.userId}"),
                    colors = CardDefaults.cardColors(containerColor = funkyColors.surface),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, funkyColors.line)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (!ban.avatarUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = ban.avatarUrl,
                                        contentDescription = ban.profileName ?: ban.username ?: "User avatar",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(funkyColors.soft)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(funkyColors.danger.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        SoftBlockIcon(size = 18.dp, color = funkyColors.danger)
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ban.profileName ?: ban.username ?: "Banned User",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = funkyColors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val handle = ban.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
                                        ?: ban.userId.take(12)
                                    Text(
                                        text = handle,
                                        fontSize = 12.sp,
                                        color = funkyColors.mute,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Button(
                                onClick = { unbanCandidate = ban },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = funkyColors.ok,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("admin_unban_button_${ban.userId}")
                            ) {
                                Text(
                                    text = stringResource(id = R.string.admin_bans_unban_action),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = funkyColors.danger.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = if (ban.expiresAt.isNullOrBlank()) {
                                        stringResource(id = R.string.admin_bans_permanent_chip)
                                    } else {
                                        "Until ${DeviceBanManager.formatBanTimestamp(ban.expiresAt)}"
                                    },
                                    color = funkyColors.danger,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }

                            if (ban.deviceBanned) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = funkyColors.mango.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = stringResource(id = R.string.admin_bans_device_chip),
                                        color = funkyColors.mango,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (!ban.reason.isNullOrBlank()) {
                            Text(
                                text = "Reason: ${ban.reason}",
                                fontSize = 12.5.sp,
                                color = funkyColors.ink
                            )
                        }

                        val linkBlue = if (funkyColors.isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (!ban.bannedAt.isNullOrBlank()) {
                                    "Since ${DeviceBanManager.formatBanTimestamp(ban.bannedAt)}"
                                } else {
                                    "Since unknown"
                                },
                                fontSize = 11.sp,
                                color = funkyColors.mute
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        clipboard.setText(AnnotatedString(ban.userId))
                                        Toast.makeText(context, "User ID copied", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = ban.userId.take(8),
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = linkBlue
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                SoftCopyIcon(size = 11.dp, color = linkBlue)
                            }
                        }
                    }
                }
            }
        }
    }

    val targetToUnban = unbanCandidate
    if (targetToUnban != null) {
        AlertDialog(
            onDismissRequest = { if (!isUnbanning) unbanCandidate = null },
            containerColor = funkyColors.surface,
            titleContentColor = funkyColors.ink,
            textContentColor = funkyColors.ink,
            title = {
                Text(
                    text = stringResource(id = R.string.admin_bans_unban_confirm_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                val label = targetToUnban.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
                    ?: targetToUnban.profileName
                    ?: targetToUnban.userId.take(12)
                Text(
                    text = "$label\n\n${context.getString(R.string.admin_bans_unban_confirm_body)}",
                    fontSize = 13.5.sp,
                    color = funkyColors.mute
                )
            },
            confirmButton = {
                Button(
                    enabled = !isUnbanning,
                    onClick = {
                        isUnbanning = true
                        scope.launch {
                            val res = DeviceBanManager.adminUnbanUser(context, targetToUnban.userId)
                            isUnbanning = false
                            res.onSuccess {
                                Toast.makeText(context, "User unbanned", Toast.LENGTH_SHORT).show()
                                unbanCandidate = null
                                loadBans()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.message ?: "Failed to unban user.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = funkyColors.ok,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("admin_unban_confirm_button")
                ) {
                    if (isUnbanning) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text(
                            text = stringResource(id = R.string.admin_bans_unban_action),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isUnbanning,
                    onClick = { unbanCandidate = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(stringResource(id = R.string.admin_ban_cancel), color = funkyColors.mute)
                }
            }
        )
    }
}
