package com.example.ui.screens.profile

import android.app.Activity
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.AppFlagsRepository
import com.example.cloudbackup.BackupKeyManager
import com.example.cloudbackup.CloudBackupEngine
import com.example.cloudbackup.CloudBackupError
import com.example.cloudbackup.CloudBackupProbeResult
import com.example.crypto.BackupCrypto
import com.example.crypto.DriveBackupEngine
import com.example.crypto.VaultSecurityManager
import com.example.service.ChatBackupScheduler
import com.example.ui.components.FunkyLightbulbIcon
import com.example.ui.components.SecureWindow
import com.example.ui.components.Soft3DCloudIcon
import com.example.ui.components.Soft3DShieldIcon
import com.example.ui.components.SoftArrowRightIcon
import com.example.ui.components.SoftBackIcon
import com.example.ui.components.SoftCloseIcon
import com.example.ui.components.SoftEyeIcon
import com.example.ui.components.SoftWarningIcon
import com.example.ui.screens.chat.RestoreChatBackupScreen
import com.example.ui.theme.LocalFunkyColors
import com.example.util.BackupProvider
import com.example.util.ChatBackupPreferencesManager
import com.example.util.StorageQuotaExceededException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val EXACT_PASSWORD_WARNING =
    "You need your backup password to restore. If you forget it, the backup cannot be opened by anyone, including us."
private const val EXACT_STORAGE_FULL_BANNER =
    "Your cloud storage is full. Messages are still backed up. Photos and videos are paused."
private const val EXACT_BACKUP_PAUSED_BANNER =
    "Backup paused. We will try again soon."

@Composable
fun ChatBackupScreen(
    onBackClick: () -> Unit
) {
    SecureWindow(enabled = true)
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val isDark = funkyColors.isDark
    val coroutineScope = rememberCoroutineScope()
    val appFlags by AppFlagsRepository.flags.collectAsState()
    val cloudEnabled = appFlags.cloudBackupEnabled
    val zeroPinEnabled = appFlags.zeroPinBackupEnabled
    val isCloudZeroPin = cloudEnabled && zeroPinEnabled

    var selectedProvider by remember(cloudEnabled) {
        mutableStateOf(ChatBackupPreferencesManager.resolveActiveProvider(context, cloudEnabled))
    }

    // Cloud Backup (Primary B2) state
    var cloudUsedBytes by remember {
        mutableLongStateOf(ChatBackupPreferencesManager.getCloudUsedBytes(context))
    }
    var cloudQuotaBytes by remember {
        mutableLongStateOf(ChatBackupPreferencesManager.getCloudQuotaBytes(context))
    }
    var cloudLastBackupTimestamp by remember {
        mutableLongStateOf(ChatBackupPreferencesManager.getCloudLastBackupTimestamp(context))
    }
    var cloudBannerState by remember {
        mutableStateOf(ChatBackupPreferencesManager.getCloudBannerState(context))
    }
    var hasShownPasswordWarning by remember {
        mutableStateOf(ChatBackupPreferencesManager.hasShownCloudPasswordWarning(context))
    }
    var isRefreshingStatus by remember { mutableStateOf(false) }

    // Google Drive (Secondary) state
    var driveAccountName by remember {
        mutableStateOf(ChatBackupPreferencesManager.getDriveAccountName(context))
    }
    var isReconnectNeeded by remember { mutableStateOf(false) }
    var driveLastBackupTimestamp by remember {
        mutableLongStateOf(ChatBackupPreferencesManager.getLastBackupTimestamp(context))
    }
    var driveLastBackupSizeBytes by remember {
        mutableLongStateOf(ChatBackupPreferencesManager.getLastBackupSizeBytes(context))
    }

    // Shared automatic backup preferences (apply strictly to selectedProvider)
    var autoBackupFreq by remember {
        mutableStateOf(
            ChatBackupPreferencesManager.getAutoBackupFrequency(context).let {
                when (it.uppercase()) {
                    "DAILY" -> "Daily"
                    "WEEKLY" -> "Weekly"
                    else -> "Off"
                }
            }
        )
    }
    var includePhotos by remember {
        mutableStateOf(ChatBackupPreferencesManager.getIncludeMedia(context))
    }
    var wifiOnly by remember {
        mutableStateOf(ChatBackupPreferencesManager.getWifiOnly(context))
    }

    // Active backup progress state
    var isBackingUp by remember { mutableStateOf(false) }
    var backupProgressPercent by remember { mutableIntStateOf(0) }
    var backupProgressText by remember { mutableStateOf("") }
    var backupCancellationRequested by remember { mutableStateOf(false) }
    var userErrorMessage by remember { mutableStateOf<String?>(null) }

    // Dialog & overlay states
    var passwordDialogProvider by remember { mutableStateOf<BackupProvider?>(null) }
    var pendingActionAfterPasswordSetup by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showChangePasswordDialogFor by remember { mutableStateOf<BackupProvider?>(null) }
    var showFreshBackupConfirmDialog by remember { mutableStateOf(false) }
    var showDeleteDriveConfirmDialog by remember { mutableStateOf(false) }
    var restoreOverlayProvider by remember { mutableStateOf<BackupProvider?>(null) }

    BackHandler(enabled = !isBackingUp && restoreOverlayProvider == null) {
        onBackClick()
    }

    LaunchedEffect(Unit) {
        AppFlagsRepository.init(context)
        if (!AppFlagsRepository.flags.value.cloudBackupEnabled ||
            !AppFlagsRepository.flags.value.zeroPinBackupEnabled
        ) {
            runCatching { AppFlagsRepository.refresh(context) }
        }
    }

    // Refresh live B2 quota/status when Cloud Backup flag is active, and default auto-backup ON for Zero-PIN
    LaunchedEffect(cloudEnabled, zeroPinEnabled) {
        if (!cloudEnabled) {
            selectedProvider = BackupProvider.GOOGLE_DRIVE
            return@LaunchedEffect
        }
        if (zeroPinEnabled) {
            ChatBackupPreferencesManager.ensureDefaultDailyAutoBackupIfUnset(context)
            autoBackupFreq = when (ChatBackupPreferencesManager.getAutoBackupFrequency(context).uppercase()) {
                "DAILY" -> "Daily"
                "WEEKLY" -> "Weekly"
                else -> "Off"
            }
            ChatBackupScheduler.updateBackupSchedule(context)
        }
        isRefreshingStatus = true
        try {
            val status = CloudBackupEngine.refreshStatus(context)
            if (status != null) {
                cloudUsedBytes = status.usedBytes
                cloudQuotaBytes = status.quotaBytes
                cloudLastBackupTimestamp = ChatBackupPreferencesManager.getCloudLastBackupTimestamp(context)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("ChatBackupScreen", "Status refresh failed: ${t.javaClass.simpleName}")
        } finally {
            isRefreshingStatus = false
        }
    }

    fun refreshLocalCloudStats() {
        cloudUsedBytes = ChatBackupPreferencesManager.getCloudUsedBytes(context)
        cloudQuotaBytes = ChatBackupPreferencesManager.getCloudQuotaBytes(context)
        cloudLastBackupTimestamp = ChatBackupPreferencesManager.getCloudLastBackupTimestamp(context)
        cloudBannerState = ChatBackupPreferencesManager.getCloudBannerState(context)
        hasShownPasswordWarning = ChatBackupPreferencesManager.hasShownCloudPasswordWarning(context)
    }

    fun selectProvider(provider: BackupProvider) {
        val target = if (cloudEnabled) provider else BackupProvider.GOOGLE_DRIVE
        selectedProvider = target
        userErrorMessage = null
        ChatBackupPreferencesManager.setSelectedProvider(context, target)
        ChatBackupScheduler.updateBackupSchedule(context)
    }

    fun triggerCloudBackupNow() {
        if (isBackingUp || !cloudEnabled) return
        coroutineScope.launch {
            isBackingUp = true
            backupCancellationRequested = false
            backupProgressPercent = 0
            backupProgressText = "Preparing backup..."
            userErrorMessage = null

            try {
                val success = CloudBackupEngine.performBackup(
                    context = context,
                    onProgress = { percent, text ->
                        backupProgressPercent = percent
                        backupProgressText = text
                    },
                    isCancelled = { backupCancellationRequested }
                )
                refreshLocalCloudStats()
                if (success) {
                    if (!hasShownPasswordWarning) {
                        ChatBackupPreferencesManager.setShownCloudPasswordWarning(context, true)
                        hasShownPasswordWarning = true
                    }
                    CloudBackupEngine.refreshStatus(context)
                    refreshLocalCloudStats()
                    Toast.makeText(context, "Cloud backup complete!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Backup cancelled.", Toast.LENGTH_SHORT).show()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: CloudBackupError.BackupDisabled) {
                ChatBackupScheduler.cancelBackup(context)
                userErrorMessage = "Cloud backup is currently unavailable."
            } catch (_: CloudBackupError.QuotaExceeded) {
                ChatBackupPreferencesManager.setCloudBannerState(context, ChatBackupPreferencesManager.BANNER_STORAGE_FULL)
                cloudBannerState = ChatBackupPreferencesManager.BANNER_STORAGE_FULL
            } catch (_: CloudBackupError.StorageFull) {
                ChatBackupPreferencesManager.setCloudBannerState(context, ChatBackupPreferencesManager.BANNER_STORAGE_FULL)
                cloudBannerState = ChatBackupPreferencesManager.BANNER_STORAGE_FULL
            } catch (e: CloudBackupError.Unauthenticated) {
                Log.w("ChatBackupScreen", "Cloud backup unauthenticated http=${e.httpCode}")
                userErrorMessage = mapCloudBackupInitError(e)
            } catch (e: CloudBackupError.ServiceUnavailable) {
                Log.w("ChatBackupScreen", "Cloud backup service unavailable code=${e.code} http=${e.httpCode}")
                userErrorMessage = mapCloudBackupInitError(e)
            } catch (e: CloudBackupError.RateLimited) {
                Log.w("ChatBackupScreen", "Cloud backup rate limited http=${e.httpCode}")
                userErrorMessage = mapCloudBackupInitError(e)
            } catch (e: CloudBackupError.DecryptionFailed) {
                Log.w("ChatBackupScreen", "Cloud backup key/decryption error")
                userErrorMessage = mapCloudBackupInitError(e)
            } catch (e: CloudBackupError.NetworkError) {
                Log.w("ChatBackupScreen", "Cloud backup network error")
                userErrorMessage = mapCloudBackupInitError(e)
            } catch (t: Throwable) {
                val msg = t.message.orEmpty()
                Log.w("ChatBackupScreen", "Cloud backup failed err=${t.javaClass.simpleName}")
                if (!zeroPinEnabled && (msg.contains("password", ignoreCase = true) || msg.contains("header", ignoreCase = true) || msg.contains("master key", ignoreCase = true))) {
                    passwordDialogProvider = BackupProvider.CLOUD_B2
                } else {
                    if (zeroPinEnabled) {
                        userErrorMessage = mapCloudBackupInitError(t)
                    }
                    ChatBackupPreferencesManager.setCloudBannerState(context, ChatBackupPreferencesManager.BANNER_BACKUP_PAUSED)
                    cloudBannerState = ChatBackupPreferencesManager.BANNER_BACKUP_PAUSED
                }
            } finally {
                isBackingUp = false
                backupCancellationRequested = false
            }
        }
    }

    fun onCloudBackUpNowClicked() {
        if (!cloudEnabled) return
        if (zeroPinEnabled) {
            triggerCloudBackupNow()
            return
        }
        val hasLocalHeader = CloudBackupEngine.hasMasterKeyAndHeaderReady(context)
        val cachedPw = ChatBackupPreferencesManager.getCachedVaultPassword(context)
        if (hasLocalHeader && hasShownPasswordWarning) {
            triggerCloudBackupNow()
            return
        }
        if (!hasLocalHeader && !cachedPw.isNullOrBlank() && hasShownPasswordWarning) {
            coroutineScope.launch {
                try {
                    CloudBackupEngine.initializeCloudBackupHeader(context, cachedPw)
                    triggerCloudBackupNow()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    val codeInfo = (t as? CloudBackupError)?.let { " code=${it.code} http=${it.httpCode}" }.orEmpty()
                    Log.w("ChatBackupScreen", "Auto-init cloud header failed err=${t.javaClass.simpleName}$codeInfo")
                    val msg = t.message.orEmpty()
                    if (t is javax.crypto.AEADBadTagException || msg.contains("password", ignoreCase = true)) {
                        pendingActionAfterPasswordSetup = { triggerCloudBackupNow() }
                        passwordDialogProvider = BackupProvider.CLOUD_B2
                    } else {
                        userErrorMessage = mapCloudBackupInitError(t)
                    }
                }
            }
            return
        }
        pendingActionAfterPasswordSetup = { triggerCloudBackupNow() }
        passwordDialogProvider = BackupProvider.CLOUD_B2
    }

    fun triggerDriveBackupNow() {
        if (driveAccountName.isNullOrBlank() || isBackingUp) return

        coroutineScope.launch {
            isBackingUp = true
            backupCancellationRequested = false
            backupProgressPercent = 0
            backupProgressText = "Preparing Google Drive backup..."
            userErrorMessage = null

            try {
                val success = DriveBackupEngine.performBackup(
                    context = context,
                    onProgress = { percent, text ->
                        backupProgressPercent = percent
                        backupProgressText = text
                    },
                    isCancelled = { backupCancellationRequested }
                )

                if (success) {
                    driveLastBackupTimestamp = ChatBackupPreferencesManager.getLastBackupTimestamp(context)
                    driveLastBackupSizeBytes = ChatBackupPreferencesManager.getLastBackupSizeBytes(context)
                    userErrorMessage = null
                    Toast.makeText(context, "Google Drive backup complete!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Backup cancelled.", Toast.LENGTH_SHORT).show()
                }
            } catch (_: StorageQuotaExceededException) {
                userErrorMessage = "Your Google Drive storage is full. Please free up space to continue."
            } catch (_: SecurityException) {
                isReconnectNeeded = true
                userErrorMessage = "Google Drive access expired. Please reconnect."
            } catch (_: IOException) {
                userErrorMessage = "No network connection. Please check your internet connection."
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                when {
                    msg.contains("quota", ignoreCase = true) ->
                        userErrorMessage = "Your Google Drive storage is full. Please free up space to continue."
                    msg.contains("network", ignoreCase = true) || msg.contains("connect", ignoreCase = true) || msg.contains("timeout", ignoreCase = true) ->
                        userErrorMessage = "No network connection. Please check your internet connection."
                    msg.contains("401", ignoreCase = true) || msg.contains("unauthorized", ignoreCase = true) || msg.contains("expired", ignoreCase = true) -> {
                        isReconnectNeeded = true
                        userErrorMessage = "Google Drive access expired. Please reconnect."
                    }
                    msg.contains("password", ignoreCase = true) || msg.contains("key", ignoreCase = true) || msg.contains("header", ignoreCase = true) -> {
                        pendingActionAfterPasswordSetup = { triggerDriveBackupNow() }
                        passwordDialogProvider = BackupProvider.GOOGLE_DRIVE
                    }
                    else ->
                        userErrorMessage = "Backup paused. We will try again soon."
                }
            } finally {
                isBackingUp = false
                backupCancellationRequested = false
            }
        }
    }

    fun onDriveBackUpNowClicked() {
        val email = driveAccountName
        if (email.isNullOrBlank()) return
        val hasLocalBk = BackupCrypto.loadMasterKeyFromKeystore(context) != null
        if (!hasLocalBk) {
            pendingActionAfterPasswordSetup = { triggerDriveBackupNow() }
            passwordDialogProvider = BackupProvider.GOOGLE_DRIVE
            return
        }
        coroutineScope.launch {
            try {
                val hasHeader = DriveBackupEngine.hasBackupHeaderOnDrive(context, email)
                if (!hasHeader) {
                    pendingActionAfterPasswordSetup = { triggerDriveBackupNow() }
                    passwordDialogProvider = BackupProvider.GOOGLE_DRIVE
                } else {
                    triggerDriveBackupNow()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w("ChatBackupScreen", "Drive header check failed: ${t.javaClass.simpleName}")
                userErrorMessage = mapCloudBackupInitError(t)
            }
        }
    }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(Exception::class.java)
                if (account != null && !account.email.isNullOrBlank()) {
                    val emailStr = account.email!!
                    driveAccountName = emailStr
                    isReconnectNeeded = false
                    ChatBackupPreferencesManager.setDriveAccountName(context, emailStr)
                    Toast.makeText(context, "Connected: $emailStr", Toast.LENGTH_SHORT).show()

                    coroutineScope.launch {
                        try {
                            val hasLocalBk = BackupCrypto.loadMasterKeyFromKeystore(context) != null
                            val hasHeader = DriveBackupEngine.hasBackupHeaderOnDrive(context, emailStr)
                            if (!hasLocalBk || !hasHeader) {
                                passwordDialogProvider = BackupProvider.GOOGLE_DRIVE
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            Log.w("ChatBackupScreen", "Post-signin Drive header check failed: ${t.javaClass.simpleName}")
                        }
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Google Drive sign-in failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun initiateDriveConnection() {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope("https://www.googleapis.com/auth/drive.appdata"))
            .build()
        val client = GoogleSignIn.getClient(context, gso)
        googleSignInLauncher.launch(client.signInIntent)
    }

    val cloudLastBackupDisplay = remember(cloudLastBackupTimestamp) {
        formatTimestampDisplay(cloudLastBackupTimestamp)
    }
    val driveLastBackupDisplay = remember(driveLastBackupTimestamp) {
        formatTimestampDisplay(driveLastBackupTimestamp)
    }
    val driveFormattedSize = remember(driveLastBackupSizeBytes) {
        formatSizeShort(driveLastBackupSizeBytes)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(funkyColors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        // Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(funkyColors.surface)
                    .border(1.dp, funkyColors.line, CircleShape)
                    .clickable { onBackClick() }
                    .testTag("backup_back_button"),
                contentAlignment = Alignment.Center
            ) {
                SoftBackIcon(color = funkyColors.ink, size = 18.dp)
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (cloudEnabled) "Cloud Backup" else "Chat Backup",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Your chats are backed up automatically and ready to restore on a new phone.",
                    fontSize = 12.sp,
                    color = funkyColors.mute,
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))
            CloudHeroVaultGraphic(
                accent = funkyColors.mango,
                tint = funkyColors.soft,
                modifier = Modifier.size(60.dp)
            )
        }

        // Encryption info badge (on-phone encryption copy — strictly avoids forbidden terms)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            funkyColors.soft,
                            funkyColors.surface
                        )
                    )
                )
                .border(1.dp, funkyColors.mango.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Soft3DShieldIcon(size = 38.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Backups are encrypted on your phone before they are uploaded.",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = funkyColors.ink,
                    lineHeight = 17.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Provider Selector (Primary: Cloud Backup | Secondary: Google Drive)
        if (cloudEnabled) {
            Spacer(modifier = Modifier.height(16.dp))
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Backup Provider",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )
                    Text(
                        text = "Only selected runs automatically",
                        fontSize = 11.sp,
                        color = funkyColors.mute
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(funkyColors.surface)
                        .border(1.dp, funkyColors.line, RoundedCornerShape(20.dp))
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProviderSelectorPill(
                        title = "Cloud Backup",
                        badgeText = "Primary",
                        isSelected = selectedProvider == BackupProvider.CLOUD_B2,
                        enabled = !isBackingUp,
                        testTag = "provider_cloud_b2",
                        modifier = Modifier.weight(1f),
                        icon = { tint ->
                            CloudBackupProviderGraphic(
                                accent = tint,
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        onClick = { selectProvider(BackupProvider.CLOUD_B2) }
                    )
                    ProviderSelectorPill(
                        title = "Google Drive",
                        badgeText = "Secondary",
                        isSelected = selectedProvider == BackupProvider.GOOGLE_DRIVE,
                        enabled = !isBackingUp,
                        testTag = "provider_google_drive",
                        modifier = Modifier.weight(1f),
                        icon = { tint ->
                            DriveStorageProviderGraphic(
                                accent = tint,
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        onClick = { selectProvider(BackupProvider.GOOGLE_DRIVE) }
                    )
                }
            }
        }

        // Transient user error banner
        if (userErrorMessage != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = funkyColors.danger.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, funkyColors.danger.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SoftWarningIcon(color = funkyColors.danger, size = 20.dp)
                    Text(
                        text = userErrorMessage!!,
                        fontSize = 13.sp,
                        color = funkyColors.danger,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { userErrorMessage = null },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(32.dp)
                    ) {
                        SoftCloseIcon(color = funkyColors.danger, size = 14.dp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Provider Detail Section with smooth transition
        AnimatedContent(
            targetState = if (cloudEnabled) selectedProvider else BackupProvider.GOOGLE_DRIVE,
            transitionSpec = {
                fadeIn(tween(220)) togetherWith fadeOut(tween(180))
            },
            label = "backup_provider_content"
        ) { activeTab ->
            if (activeTab == BackupProvider.CLOUD_B2) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Status banners specific to Cloud Backup
                    if (cloudBannerState == ChatBackupPreferencesManager.BANNER_STORAGE_FULL) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFFFEF3C7).copy(alpha = if (isDark) 0.18f else 1f),
                            border = BorderStroke(1.dp, funkyColors.mango.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .testTag("cloud_storage_full_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SoftWarningIcon(
                                    color = if (isDark) funkyColors.mango else Color(0xFFB45309),
                                    size = 20.dp
                                )
                                Text(
                                    text = EXACT_STORAGE_FULL_BANNER,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isDark) funkyColors.mango else Color(0xFF92400E),
                                    lineHeight = 17.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else if (cloudBannerState == ChatBackupPreferencesManager.BANNER_BACKUP_PAUSED) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = funkyColors.danger.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, funkyColors.danger.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .testTag("cloud_backup_paused_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SoftWarningIcon(color = funkyColors.danger, size = 20.dp)
                                Text(
                                    text = EXACT_BACKUP_PAUSED_BANNER,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = funkyColors.danger,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // One-time password reminder before first backup completes (legacy PBKDF2 mode only)
                    AnimatedVisibility(visible = !zeroPinEnabled && !hasShownPasswordWarning) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = funkyColors.soft,
                            border = BorderStroke(1.dp, funkyColors.line),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SoftWarningIcon(color = funkyColors.mango, size = 20.dp)
                                Text(
                                    text = EXACT_PASSWORD_WARNING,
                                    fontSize = 12.sp,
                                    color = funkyColors.ink,
                                    lineHeight = 17.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Cloud Storage Quota & Last Backup Card
                    val quotaSafe = cloudQuotaBytes.coerceAtLeast(1L)
                    val targetFraction = (cloudUsedBytes.toFloat() / quotaSafe.toFloat()).coerceIn(0f, 1f)
                    val animatedFraction by animateFloatAsState(
                        targetValue = targetFraction,
                        animationSpec = spring(stiffness = Spring.StiffnessLow),
                        label = "cloud_quota_bar"
                    )
                    val barColor = when {
                        targetFraction >= 0.95f -> funkyColors.danger
                        targetFraction >= 0.80f -> Color(0xFFF59E0B)
                        else -> funkyColors.mango
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(funkyColors.surface)
                            .border(1.dp, funkyColors.line, RoundedCornerShape(22.dp))
                            .padding(18.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(funkyColors.soft),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CloudBackupProviderGraphic(
                                            accent = funkyColors.mango,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "Cloud Backup",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = funkyColors.ink
                                        )
                                        if (isCloudZeroPin) {
                                            Text(
                                                text = if (autoBackupFreq != "Off") "Automatic backup: ON" else "Automatic backup: OFF",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (autoBackupFreq != "Off") funkyColors.ok else funkyColors.mute
                                            )
                                        }
                                        Text(
                                            text = "Last backup: $cloudLastBackupDisplay",
                                            fontSize = 12.sp,
                                            color = funkyColors.mute
                                        )
                                    }
                                }

                                if (isRefreshingStatus) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = funkyColors.mango
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50.dp))
                                            .background(funkyColors.ok.copy(alpha = 0.14f))
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = if (isCloudZeroPin && autoBackupFreq != "Off") "Auto ON" else "Active",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = funkyColors.ok
                                        )
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val usedMb = formatMbDecimal(cloudUsedBytes)
                                val quotaMb = formatMbWholeOrDecimal(cloudQuotaBytes)
                                Text(
                                    text = "$usedMb MB of $quotaMb MB used",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = funkyColors.ink
                                )
                                LinearProgressIndicator(
                                    progress = { animatedFraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = barColor,
                                    trackColor = funkyColors.soft
                                )
                            }

                            if (isBackingUp) {
                                BackupProgressSection(
                                    progressPercent = backupProgressPercent,
                                    progressText = backupProgressText,
                                    onCancel = {
                                        backupCancellationRequested = true
                                        backupProgressText = "Cancelling..."
                                    }
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(24.dp))
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(Color(0xFFFFD000), funkyColors.mango)
                                                )
                                            )
                                            .clickable { onCloudBackUpNowClicked() }
                                            .testTag("cloud_backup_now_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Back up now",
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = funkyColors.onMango
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { restoreOverlayProvider = BackupProvider.CLOUD_B2 },
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, funkyColors.line),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("cloud_restore_button")
                                        ) {
                                            Text(
                                                text = "Restore from cloud",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = funkyColors.ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        if (zeroPinEnabled) {
                                            OutlinedButton(
                                                onClick = { showFreshBackupConfirmDialog = true },
                                                shape = RoundedCornerShape(14.dp),
                                                border = BorderStroke(1.dp, funkyColors.line),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("cloud_fresh_backup_button")
                                            ) {
                                                Text(
                                                    text = "Start a fresh backup",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = funkyColors.ink,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        } else {
                                            OutlinedButton(
                                                onClick = { showChangePasswordDialogFor = BackupProvider.CLOUD_B2 },
                                                shape = RoundedCornerShape(14.dp),
                                                border = BorderStroke(1.dp, funkyColors.line),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("cloud_change_password_button")
                                            ) {
                                                Text(
                                                    text = "Change password",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = funkyColors.ink,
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
                }
            } else {
                // Google Drive Secondary Card
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(funkyColors.surface)
                            .border(1.dp, funkyColors.line, RoundedCornerShape(22.dp))
                            .padding(18.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(funkyColors.soft),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        DriveStorageProviderGraphic(
                                            accent = funkyColors.mango,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "Google Drive",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = funkyColors.ink
                                        )
                                        val statusText = when {
                                            isReconnectNeeded -> "Reconnect needed"
                                            !driveAccountName.isNullOrBlank() -> "Connected: $driveAccountName"
                                            else -> "Not connected"
                                        }
                                        val statusColor = when {
                                            isReconnectNeeded -> funkyColors.danger
                                            !driveAccountName.isNullOrBlank() -> funkyColors.ok
                                            else -> funkyColors.mute
                                        }
                                        Text(
                                            text = statusText,
                                            fontSize = 12.sp,
                                            color = statusColor,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (cloudEnabled) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50.dp))
                                            .background(funkyColors.soft)
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "Active",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = funkyColors.mango
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = funkyColors.line)

                            Row(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(funkyColors.soft, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BackupClockGraphic(
                                            color = if (isDark) funkyColors.mango else Color(0xFF854D0E),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text("Last backup", fontSize = 11.sp, color = funkyColors.mute)
                                        Text(
                                            text = driveLastBackupDisplay,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = funkyColors.ink
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(funkyColors.soft, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BackupInfoGraphic(
                                            color = if (isDark) funkyColors.mango else Color(0xFF854D0E),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text("Backup size", fontSize = 11.sp, color = funkyColors.mute)
                                        Text(
                                            text = driveFormattedSize,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = funkyColors.ink
                                        )
                                    }
                                }
                            }

                            if (driveAccountName.isNullOrBlank() || isReconnectNeeded) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(Color(0xFFFFD000), funkyColors.mango)
                                            )
                                        )
                                        .clickable { initiateDriveConnection() }
                                        .testTag("drive_connect_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = if (isReconnectNeeded) "Reconnect Google Drive" else "Connect Google Drive",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = funkyColors.onMango
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        SoftArrowRightIcon(color = funkyColors.onMango, size = 16.dp)
                                    }
                                }
                            } else if (isBackingUp) {
                                BackupProgressSection(
                                    progressPercent = backupProgressPercent,
                                    progressText = backupProgressText,
                                    onCancel = {
                                        backupCancellationRequested = true
                                        backupProgressText = "Cancelling..."
                                    }
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(24.dp))
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(Color(0xFFFFD000), funkyColors.mango)
                                                )
                                            )
                                            .clickable { onDriveBackUpNowClicked() }
                                            .testTag("drive_backup_now_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Back up now",
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = funkyColors.onMango
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { restoreOverlayProvider = BackupProvider.GOOGLE_DRIVE },
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, funkyColors.line),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("drive_restore_button")
                                        ) {
                                            Text(
                                                text = "Restore from Drive",
                                                fontSize = 12.sp,
                                                color = funkyColors.ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        OutlinedButton(
                                            onClick = { showChangePasswordDialogFor = BackupProvider.GOOGLE_DRIVE },
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, funkyColors.line),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Text(
                                                text = "Change password",
                                                fontSize = 12.sp,
                                                color = funkyColors.ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(
                                            onClick = {
                                                driveAccountName = null
                                                ChatBackupPreferencesManager.setDriveAccountName(context, null)
                                                Toast.makeText(context, "Google Drive disconnected.", Toast.LENGTH_SHORT).show()
                                            }
                                        ) {
                                            Text("Disconnect", fontSize = 12.sp, color = funkyColors.mute)
                                        }

                                        TextButton(onClick = { showDeleteDriveConfirmDialog = true }) {
                                            Text("Delete backup from Drive", fontSize = 12.sp, color = funkyColors.danger)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Shared Automatic Backup Controls Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(funkyColors.surface)
                .border(1.dp, funkyColors.line, RoundedCornerShape(22.dp))
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val activeLabel = if (!cloudEnabled || selectedProvider == BackupProvider.GOOGLE_DRIVE) {
                    "Google Drive"
                } else {
                    "Cloud Backup"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Automatic backup",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.ink
                        )
                        Text(
                            text = "Runs automatically via $activeLabel only.",
                            fontSize = 11.5.sp,
                            color = funkyColors.mute
                        )
                    }
                    Switch(
                        checked = autoBackupFreq != "Off",
                        onCheckedChange = { enabled ->
                            val newFreqLabel = if (enabled) "Daily" else "Off"
                            autoBackupFreq = newFreqLabel
                            ChatBackupPreferencesManager.setAutoBackupFrequency(context, newFreqLabel.uppercase())
                            ChatBackupScheduler.updateBackupSchedule(context)
                            if (enabled && selectedProvider == BackupProvider.CLOUD_B2 && cloudEnabled) {
                                if (zeroPinEnabled || CloudBackupEngine.hasMasterKeyAndHeaderReady(context)) {
                                    ChatBackupScheduler.scheduleDebouncedAutoBackup(context)
                                } else {
                                    val cachedPw = ChatBackupPreferencesManager.getCachedVaultPassword(context)
                                    if (!cachedPw.isNullOrBlank()) {
                                        coroutineScope.launch {
                                            try {
                                                CloudBackupEngine.initializeCloudBackupHeader(context, cachedPw)
                                                ChatBackupScheduler.scheduleDebouncedAutoBackup(context)
                                            } catch (ce: CancellationException) {
                                                throw ce
                                            } catch (t: Throwable) {
                                                Log.w("ChatBackupScreen", "Auto backup toggle init failed: ${t.javaClass.simpleName}")
                                                userErrorMessage = mapCloudBackupInitError(t)
                                            }
                                        }
                                    } else {
                                        pendingActionAfterPasswordSetup = { ChatBackupScheduler.scheduleDebouncedAutoBackup(context) }
                                        passwordDialogProvider = BackupProvider.CLOUD_B2
                                    }
                                }
                            } else if (enabled && selectedProvider == BackupProvider.GOOGLE_DRIVE && !driveAccountName.isNullOrBlank()) {
                                ChatBackupScheduler.scheduleDebouncedAutoBackup(context)
                            }
                        },
                        modifier = Modifier.testTag("cloud_auto_backup_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = funkyColors.surface,
                            checkedTrackColor = funkyColors.mango,
                            uncheckedThumbColor = funkyColors.mute,
                            uncheckedTrackColor = funkyColors.bg
                        )
                    )
                }

                AnimatedVisibility(visible = autoBackupFreq != "Off") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Daily", "Weekly").forEach { freq ->
                            val isSelected = autoBackupFreq == freq
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSelected) funkyColors.mango else funkyColors.bg)
                                    .border(
                                        1.dp,
                                        if (isSelected) funkyColors.mango else funkyColors.line,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        autoBackupFreq = freq
                                        ChatBackupPreferencesManager.setAutoBackupFrequency(context, freq.uppercase())
                                        ChatBackupScheduler.updateBackupSchedule(context)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = freq,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) funkyColors.onMango else funkyColors.ink
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = funkyColors.line)

                // Mobile data toggle (default OFF: wifiOnly = true)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Also use mobile data",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.ink
                        )
                        Text(
                            text = "Allow automatic backups when Wi-Fi is unavailable.",
                            fontSize = 11.5.sp,
                            color = funkyColors.mute
                        )
                    }
                    Switch(
                        checked = !wifiOnly,
                        onCheckedChange = { allowMobile ->
                            val newWifiOnly = !allowMobile
                            wifiOnly = newWifiOnly
                            ChatBackupPreferencesManager.setWifiOnly(context, newWifiOnly)
                            ChatBackupScheduler.updateBackupSchedule(context)
                        },
                        modifier = Modifier.testTag("cloud_mobile_data_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = funkyColors.surface,
                            checkedTrackColor = funkyColors.mango,
                            uncheckedThumbColor = funkyColors.mute,
                            uncheckedTrackColor = funkyColors.bg
                        )
                    )
                }

                HorizontalDivider(color = funkyColors.line)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Include photos, audio & videos",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.ink
                        )
                        Text(
                            text = "Messages always back up first, followed by images, audio and video.",
                            fontSize = 11.5.sp,
                            color = funkyColors.mute
                        )
                    }
                    Switch(
                        checked = includePhotos,
                        onCheckedChange = {
                            includePhotos = it
                            ChatBackupPreferencesManager.setIncludeMedia(context, it)
                        },
                        modifier = Modifier.testTag("cloud_include_media_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = funkyColors.surface,
                            checkedTrackColor = funkyColors.mango,
                            uncheckedThumbColor = funkyColors.mute,
                            uncheckedTrackColor = funkyColors.bg
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Tip Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(funkyColors.soft)
                .border(1.dp, funkyColors.line, RoundedCornerShape(20.dp))
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FunkyLightbulbIcon(
                    color = funkyColors.mango,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tip", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = funkyColors.ink)
                    Text(
                        text = "Regular backups keep your conversations ready to restore on a new phone.",
                        fontSize = 11.5.sp,
                        color = funkyColors.mute,
                        lineHeight = 15.sp
                    )
                }
                Soft3DCloudIcon(size = 46.dp)
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
    }

    // Full-screen Restore Modal Dialog
    if (restoreOverlayProvider != null) {
        Dialog(
            onDismissRequest = { restoreOverlayProvider = null },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = false
            )
        ) {
            Surface(modifier = Modifier.fillMaxSize()) {
                RestoreChatBackupScreen(
                    onRestoreSuccess = {
                        restoreOverlayProvider = null
                        refreshLocalCloudStats()
                    },
                    onSkipRestore = {
                        restoreOverlayProvider = null
                    },
                    initialProvider = restoreOverlayProvider
                )
            }
        }
    }

    // Dialog: Protect your backup (Enter existing backup password or create a new backup password)
    val setupProvider = passwordDialogProvider
    if (setupProvider != null) {
        var isCheckingRemoteHeader by remember(setupProvider, driveAccountName) { mutableStateOf(true) }
        var hasRemoteBackupHeader by remember(setupProvider, driveAccountName) { mutableStateOf(false) }

        LaunchedEffect(setupProvider, driveAccountName) {
            isCheckingRemoteHeader = true
            hasRemoteBackupHeader = try {
                if (setupProvider == BackupProvider.GOOGLE_DRIVE) {
                    val email = driveAccountName.orEmpty()
                    email.isNotBlank() && DriveBackupEngine.hasBackupHeaderOnDrive(context, email)
                } else {
                    when (val res = CloudBackupEngine.probeCloudBackup(context)) {
                        is CloudBackupProbeResult.Found -> !res.summary.headerJson.isNullOrBlank()
                        else -> false
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                false
            }
            isCheckingRemoteHeader = false
        }

        if (isCheckingRemoteHeader) {
            AlertDialog(
                onDismissRequest = {
                    passwordDialogProvider = null
                    pendingActionAfterPasswordSetup = null
                },
                containerColor = funkyColors.surface,
                titleContentColor = funkyColors.ink,
                textContentColor = funkyColors.ink,
                title = { Text("Checking backup status", fontWeight = FontWeight.Bold, color = funkyColors.ink) },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = funkyColors.mango
                        )
                        Text(
                            text = "Checking encrypted backup header...",
                            fontSize = 13.sp,
                            color = funkyColors.mute
                        )
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(
                        onClick = {
                            passwordDialogProvider = null
                            pendingActionAfterPasswordSetup = null
                        }
                    ) {
                        Text("Cancel", color = funkyColors.mute)
                    }
                }
            )
        } else if (hasRemoteBackupHeader) {
            var enteredPassword by remember { mutableStateOf("") }
            var isPasswordVisible by remember { mutableStateOf(false) }
            var isVerifying by remember { mutableStateOf(false) }
            var dialogError by remember { mutableStateOf<String?>(null) }

            AlertDialog(
                onDismissRequest = { if (!isVerifying) passwordDialogProvider = null },
                containerColor = funkyColors.surface,
                titleContentColor = funkyColors.ink,
                textContentColor = funkyColors.ink,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(funkyColors.soft, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            SoftWarningIcon(color = funkyColors.mango, size = 20.dp)
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Protect your backup", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = funkyColors.ink)
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = EXACT_PASSWORD_WARNING,
                            fontSize = 12.5.sp,
                            color = funkyColors.ink,
                            lineHeight = 18.sp
                        )

                        OutlinedTextField(
                            value = enteredPassword,
                            onValueChange = {
                                enteredPassword = it
                                dialogError = null
                            },
                            label = { Text("Enter your backup password", color = funkyColors.mute) },
                            visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                                    SoftEyeIcon(visible = isPasswordVisible, tint = funkyColors.mute, size = 20.dp)
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = funkyColors.mango,
                                unfocusedBorderColor = funkyColors.line,
                                focusedTextColor = funkyColors.ink,
                                unfocusedTextColor = funkyColors.ink
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            isError = dialogError != null,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (dialogError != null) {
                            Text(
                                text = dialogError!!,
                                color = funkyColors.danger,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (enteredPassword.isBlank()) {
                                dialogError = "Please enter your backup password."
                                return@Button
                            }
                            coroutineScope.launch {
                                isVerifying = true
                                dialogError = null
                                try {
                                    VaultSecurityManager.ensureAutoUnlocked(context)
                                    if (setupProvider == BackupProvider.CLOUD_B2) {
                                        CloudBackupEngine.initializeCloudBackupHeader(context, enteredPassword)
                                        ChatBackupPreferencesManager.setShownCloudPasswordWarning(context, true)
                                        hasShownPasswordWarning = true
                                    } else {
                                        DriveBackupEngine.initializeBackupKeyHeader(
                                            context = context,
                                            accountEmail = driveAccountName ?: "",
                                            vaultPassword = enteredPassword
                                        )
                                    }
                                    ChatBackupPreferencesManager.setCachedVaultPassword(context, enteredPassword)
                                    ChatBackupPreferencesManager.ensureDefaultDailyAutoBackupIfUnset(context)
                                    autoBackupFreq = when (ChatBackupPreferencesManager.getAutoBackupFrequency(context).uppercase()) {
                                        "DAILY" -> "Daily"
                                        "WEEKLY" -> "Weekly"
                                        else -> "Off"
                                    }
                                    ChatBackupScheduler.updateBackupSchedule(context)
                                    passwordDialogProvider = null
                                    userErrorMessage = null
                                    pendingActionAfterPasswordSetup?.invoke()
                                    pendingActionAfterPasswordSetup = null
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    val errDetail = (t as? CloudBackupError)?.let { " code=${it.code} http=${it.httpCode}" }.orEmpty()
                                    Log.w("ChatBackupScreen", "Backup protect init failed err=${t.javaClass.simpleName}$errDetail")
                                    dialogError = mapCloudBackupInitError(t)
                                } finally {
                                    isVerifying = false
                                }
                            }
                        },
                        enabled = !isVerifying,
                        colors = ButtonDefaults.buttonColors(containerColor = funkyColors.mango)
                    ) {
                        if (isVerifying) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = funkyColors.onMango)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Continue", color = funkyColors.onMango, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            passwordDialogProvider = null
                            pendingActionAfterPasswordSetup = null
                        },
                        enabled = !isVerifying
                    ) {
                        Text("Cancel", color = funkyColors.mute)
                    }
                }
            )
        } else {
            var newPassword by remember { mutableStateOf("") }
            var confirmPassword by remember { mutableStateOf("") }
            var isNewPasswordVisible by remember { mutableStateOf(false) }
            var isConfirmPasswordVisible by remember { mutableStateOf(false) }
            var understandChecked by remember { mutableStateOf(false) }
            var isSubmitting by remember { mutableStateOf(false) }
            var dialogError by remember { mutableStateOf<String?>(null) }

            val (strengthLabel, strengthColor) = remember(newPassword) {
                calculatePasswordStrength(newPassword)
            }

            AlertDialog(
                onDismissRequest = { if (!isSubmitting) passwordDialogProvider = null },
                containerColor = funkyColors.surface,
                titleContentColor = funkyColors.ink,
                textContentColor = funkyColors.ink,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(funkyColors.soft, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            SoftWarningIcon(color = funkyColors.mango, size = 20.dp)
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Create backup password", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = funkyColors.ink)
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = EXACT_PASSWORD_WARNING,
                            fontSize = 12.5.sp,
                            color = funkyColors.ink,
                            lineHeight = 18.sp
                        )

                        OutlinedTextField(
                            value = newPassword,
                            onValueChange = {
                                newPassword = it
                                dialogError = null
                            },
                            label = { Text("Create a backup password", color = funkyColors.mute) },
                            visualTransformation = if (isNewPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { isNewPasswordVisible = !isNewPasswordVisible }) {
                                    SoftEyeIcon(visible = isNewPasswordVisible, tint = funkyColors.mute, size = 20.dp)
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = funkyColors.mango,
                                unfocusedBorderColor = funkyColors.line,
                                focusedTextColor = funkyColors.ink,
                                unfocusedTextColor = funkyColors.ink
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            isError = dialogError != null,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (newPassword.isNotEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Password strength:", fontSize = 12.sp, color = funkyColors.mute)
                                Text(
                                    text = strengthLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = strengthColor
                                )
                            }
                        }

                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = {
                                confirmPassword = it
                                dialogError = null
                            },
                            label = { Text("Confirm password", color = funkyColors.mute) },
                            visualTransformation = if (isConfirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { isConfirmPasswordVisible = !isConfirmPasswordVisible }) {
                                    SoftEyeIcon(visible = isConfirmPasswordVisible, tint = funkyColors.mute, size = 20.dp)
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = funkyColors.mango,
                                unfocusedBorderColor = funkyColors.line,
                                focusedTextColor = funkyColors.ink,
                                unfocusedTextColor = funkyColors.ink
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            isError = dialogError != null,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { understandChecked = !understandChecked }
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(
                                checked = understandChecked,
                                onCheckedChange = { understandChecked = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = funkyColors.mango,
                                    checkmarkColor = funkyColors.onMango
                                )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "I saved my password and know I will need it to restore",
                                fontSize = 12.sp,
                                color = funkyColors.ink,
                                lineHeight = 16.sp
                            )
                        }

                        if (dialogError != null) {
                            Text(
                                text = dialogError!!,
                                color = funkyColors.danger,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                },
                confirmButton = {
                    val canSubmit = newPassword.length >= 4 &&
                        newPassword == confirmPassword &&
                        understandChecked &&
                        !isSubmitting

                    Button(
                        onClick = {
                            if (newPassword.length < 4) {
                                dialogError = "Password must be at least 4 characters."
                                return@Button
                            }
                            if (newPassword != confirmPassword) {
                                dialogError = "Passwords do not match."
                                return@Button
                            }
                            if (!understandChecked) {
                                dialogError = "Please check the confirmation box."
                                return@Button
                            }

                            coroutineScope.launch {
                                isSubmitting = true
                                dialogError = null
                                try {
                                    VaultSecurityManager.ensureAutoUnlocked(context)
                                    if (setupProvider == BackupProvider.CLOUD_B2) {
                                        CloudBackupEngine.initializeCloudBackupHeader(context, newPassword)
                                        ChatBackupPreferencesManager.setShownCloudPasswordWarning(context, true)
                                        hasShownPasswordWarning = true
                                    } else {
                                        DriveBackupEngine.initializeBackupKeyHeader(
                                            context = context,
                                            accountEmail = driveAccountName ?: "",
                                            vaultPassword = newPassword
                                        )
                                    }
                                    ChatBackupPreferencesManager.setCachedVaultPassword(context, newPassword)
                                    ChatBackupPreferencesManager.ensureDefaultDailyAutoBackupIfUnset(context)
                                    autoBackupFreq = when (ChatBackupPreferencesManager.getAutoBackupFrequency(context).uppercase()) {
                                        "DAILY" -> "Daily"
                                        "WEEKLY" -> "Weekly"
                                        else -> "Off"
                                    }
                                    ChatBackupScheduler.updateBackupSchedule(context)
                                    passwordDialogProvider = null
                                    userErrorMessage = null
                                    pendingActionAfterPasswordSetup?.invoke()
                                    pendingActionAfterPasswordSetup = null
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    val errDetail = (t as? CloudBackupError)?.let { " code=${it.code} http=${it.httpCode}" }.orEmpty()
                                    Log.w("ChatBackupScreen", "Create backup password failed err=${t.javaClass.simpleName}$errDetail")
                                    dialogError = mapCloudBackupInitError(t)
                                } finally {
                                    isSubmitting = false
                                }
                            }
                        },
                        enabled = canSubmit,
                        colors = ButtonDefaults.buttonColors(containerColor = funkyColors.mango)
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = funkyColors.onMango)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Create backup", color = funkyColors.onMango, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            passwordDialogProvider = null
                            pendingActionAfterPasswordSetup = null
                        },
                        enabled = !isSubmitting
                    ) {
                        Text("Cancel", color = funkyColors.mute)
                    }
                }
            )
        }
    }

    // Dialog: Change Backup Password (Re-wrap only)
    val changePwProvider = showChangePasswordDialogFor
    if (changePwProvider != null) {
        var currentPasswordInput by remember { mutableStateOf("") }
        var newPasswordInput by remember { mutableStateOf("") }
        var isSubmitting by remember { mutableStateOf(false) }
        var dialogError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { if (!isSubmitting) showChangePasswordDialogFor = null },
            containerColor = funkyColors.surface,
            titleContentColor = funkyColors.ink,
            textContentColor = funkyColors.ink,
            title = { Text("Change backup password", fontWeight = FontWeight.Bold, color = funkyColors.ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "This updates your backup password without re-uploading your chats.",
                        fontSize = 12.sp,
                        color = funkyColors.mute
                    )

                    OutlinedTextField(
                        value = currentPasswordInput,
                        onValueChange = {
                            currentPasswordInput = it
                            dialogError = null
                        },
                        label = { Text("Current password", color = funkyColors.mute) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = funkyColors.mango,
                            unfocusedBorderColor = funkyColors.line,
                            focusedTextColor = funkyColors.ink,
                            unfocusedTextColor = funkyColors.ink
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = newPasswordInput,
                        onValueChange = {
                            newPasswordInput = it
                            dialogError = null
                        },
                        label = { Text("New password", color = funkyColors.mute) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = funkyColors.mango,
                            unfocusedBorderColor = funkyColors.line,
                            focusedTextColor = funkyColors.ink,
                            unfocusedTextColor = funkyColors.ink
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (dialogError != null) {
                        Text(dialogError!!, color = funkyColors.danger, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (currentPasswordInput.isBlank() || newPasswordInput.isBlank()) {
                            dialogError = "Both fields are required."
                            return@Button
                        }
                        if (newPasswordInput.length < 4) {
                            dialogError = "New password must be at least 4 characters."
                            return@Button
                        }

                        coroutineScope.launch {
                            isSubmitting = true
                            dialogError = null
                            try {
                                if (changePwProvider == BackupProvider.CLOUD_B2) {
                                    CloudBackupEngine.changeBackupPassword(
                                        context = context,
                                        oldPassword = currentPasswordInput,
                                        newPassword = newPasswordInput
                                    )
                                } else {
                                    DriveBackupEngine.changeBackupPassword(
                                        context = context,
                                        oldPassword = currentPasswordInput,
                                        newPassword = newPasswordInput
                                    )
                                }
                                Toast.makeText(context, "Backup password updated!", Toast.LENGTH_SHORT).show()
                                showChangePasswordDialogFor = null
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (t: Throwable) {
                                val errDetail = (t as? CloudBackupError)?.let { " code=${it.code} http=${it.httpCode}" }.orEmpty()
                                Log.w("ChatBackupScreen", "Change backup password failed err=${t.javaClass.simpleName}$errDetail")
                                dialogError = mapCloudBackupInitError(t)
                            } finally {
                                isSubmitting = false
                            }
                        }
                    },
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.buttonColors(containerColor = funkyColors.mango)
                ) {
                    Text("Update Password", color = funkyColors.onMango, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showChangePasswordDialogFor = null },
                    enabled = !isSubmitting
                ) {
                    Text("Cancel", color = funkyColors.mute)
                }
            }
        )
    }

    // Dialog: Delete Backup From Google Drive
    if (showDeleteDriveConfirmDialog) {
        var isDeleting by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!isDeleting) showDeleteDriveConfirmDialog = false },
            containerColor = funkyColors.surface,
            titleContentColor = funkyColors.ink,
            textContentColor = funkyColors.ink,
            title = { Text("Delete Backup from Drive?", fontWeight = FontWeight.Bold, color = funkyColors.ink) },
            text = {
                Text(
                    "Are you sure you want to delete your backup from Google Drive? This action cannot be undone.",
                    fontSize = 13.sp,
                    color = funkyColors.mute,
                    lineHeight = 18.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            isDeleting = true
                            try {
                                DriveBackupEngine.deleteBackupFromDrive(context)
                                driveLastBackupTimestamp = 0L
                                driveLastBackupSizeBytes = 0L
                                Toast.makeText(context, "Backup deleted from Google Drive.", Toast.LENGTH_SHORT).show()
                                showDeleteDriveConfirmDialog = false
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (t: Throwable) {
                                Toast.makeText(context, "Failed to delete backup: ${t.message ?: "Please try again"}", Toast.LENGTH_LONG).show()
                            } finally {
                                isDeleting = false
                            }
                        }
                    },
                    enabled = !isDeleting,
                    colors = ButtonDefaults.buttonColors(containerColor = funkyColors.danger)
                ) {
                    Text("Delete Backup", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteDriveConfirmDialog = false },
                    enabled = !isDeleting
                ) {
                    Text("Cancel", color = funkyColors.mute)
                }
            }
        )
    }

    // Dialog: Start a fresh backup (Zero-PIN Cloud Backup)
    if (showFreshBackupConfirmDialog) {
        var isReplacingKey by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!isReplacingKey) showFreshBackupConfirmDialog = false },
            containerColor = funkyColors.surface,
            titleContentColor = funkyColors.ink,
            textContentColor = funkyColors.ink,
            title = {
                Text(
                    text = "Start a fresh backup?",
                    fontWeight = FontWeight.Bold,
                    color = funkyColors.ink
                )
            },
            text = {
                Text(
                    text = "This replaces your backup encryption key and starts a new cloud backup from this phone. Old cloud backups will be replaced and can no longer be restored.",
                    fontSize = 13.sp,
                    color = funkyColors.mute,
                    lineHeight = 18.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            isReplacingKey = true
                            userErrorMessage = null
                            try {
                                BackupKeyManager.startFreshBackupKey(context)
                                refreshLocalCloudStats()
                                showFreshBackupConfirmDialog = false
                                triggerCloudBackupNow()
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (t: Throwable) {
                                showFreshBackupConfirmDialog = false
                                userErrorMessage = mapCloudBackupInitError(t)
                            } finally {
                                isReplacingKey = false
                            }
                        }
                    },
                    enabled = !isReplacingKey,
                    colors = ButtonDefaults.buttonColors(containerColor = funkyColors.mango),
                    modifier = Modifier.testTag("confirm_fresh_backup_button")
                ) {
                    if (isReplacingKey) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = funkyColors.onMango
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Start fresh backup", color = funkyColors.onMango, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showFreshBackupConfirmDialog = false },
                    enabled = !isReplacingKey
                ) {
                    Text("Cancel", color = funkyColors.mute)
                }
            }
        )
    }
}

@Composable
private fun ProviderSelectorPill(
    title: String,
    badgeText: String,
    isSelected: Boolean,
    enabled: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit,
    onClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) funkyColors.mango else Color.Transparent,
        animationSpec = tween(220),
        label = "pill_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) funkyColors.onMango else funkyColors.ink,
        animationSpec = tween(220),
        label = "pill_content"
    )
    val subColor by animateColorAsState(
        targetValue = if (isSelected) funkyColors.onMango.copy(alpha = 0.78f) else funkyColors.mute,
        animationSpec = tween(220),
        label = "pill_sub"
    )

    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(bgColor)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        icon(contentColor)
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = badgeText,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = subColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BackupProgressSection(
    progressPercent: Int,
    progressText: String,
    onCancel: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = progressText,
                fontSize = 12.sp,
                color = funkyColors.ink,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "$progressPercent%",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.mango
            )
        }

        LinearProgressIndicator(
            progress = { progressPercent / 100f },
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = funkyColors.mango,
            trackColor = funkyColors.soft
        )

        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, funkyColors.danger.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
        ) {
            Text("Cancel backup", color = funkyColors.danger, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun CloudHeroVaultGraphic(
    accent: Color,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.28f), Color.Transparent)
                ),
                radius = size.minDimension * 0.5f,
                center = Offset(size.width / 2f, size.height / 2f)
            )
            drawRoundRect(
                color = tint.copy(alpha = 0.6f),
                topLeft = Offset(size.width * 0.1f, size.height * 0.1f),
                size = Size(size.width * 0.8f, size.height * 0.8f),
                cornerRadius = CornerRadius(18.dp.toPx())
            )
        }
        Soft3DCloudIcon(size = 44.dp)
    }
}

@Composable
private fun CloudBackupProviderGraphic(
    accent: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.11f
        val cloudPath = Path().apply {
            moveTo(w * 0.25f, h * 0.72f)
            lineTo(w * 0.76f, h * 0.72f)
            cubicTo(w * 0.90f, h * 0.72f, w * 0.92f, h * 0.50f, w * 0.78f, h * 0.48f)
            cubicTo(w * 0.75f, h * 0.26f, w * 0.44f, h * 0.24f, w * 0.36f, h * 0.42f)
            cubicTo(w * 0.18f, h * 0.40f, w * 0.10f, h * 0.72f, w * 0.25f, h * 0.72f)
            close()
        }
        drawPath(
            path = cloudPath,
            color = accent,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun DriveStorageProviderGraphic(
    accent: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.11f
        val prism = Path().apply {
            moveTo(w * 0.36f, h * 0.20f)
            lineTo(w * 0.64f, h * 0.20f)
            lineTo(w * 0.86f, h * 0.62f)
            lineTo(w * 0.72f, h * 0.82f)
            lineTo(w * 0.28f, h * 0.82f)
            lineTo(w * 0.14f, h * 0.62f)
            close()
        }
        drawPath(
            path = prism,
            color = accent,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawLine(
            color = accent,
            start = Offset(w * 0.26f, h * 0.62f),
            end = Offset(w * 0.74f, h * 0.62f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun BackupClockGraphic(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val sw = size.minDimension * 0.10f
        val r = size.minDimension * 0.38f
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawCircle(color = color, radius = r, center = Offset(cx, cy), style = Stroke(width = sw))
        drawLine(color, Offset(cx, cy), Offset(cx, cy - r * 0.52f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(cx, cy), Offset(cx + r * 0.45f, cy + r * 0.15f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
private fun BackupInfoGraphic(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val sw = size.minDimension * 0.10f
        val r = size.minDimension * 0.38f
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawCircle(color = color, radius = r, center = Offset(cx, cy), style = Stroke(width = sw))
        drawCircle(color = color, radius = sw * 0.65f, center = Offset(cx, cy - r * 0.38f))
        drawLine(color, Offset(cx, cy - r * 0.05f), Offset(cx, cy + r * 0.45f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

private fun formatTimestampDisplay(ts: Long): String {
    if (ts <= 0L) return "Never"
    val sdf = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())
    return sdf.format(Date(ts))
}

private fun formatMbDecimal(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0)
    return if (mb == 0.0) "0" else String.format(Locale.US, "%.1f", mb)
}

private fun formatMbWholeOrDecimal(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0)
    return if (mb % 1.0 == 0.0) mb.toLong().toString() else String.format(Locale.US, "%.1f", mb)
}

private fun formatSizeShort(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val mb = bytes.toDouble() / (1024 * 1024)
    return if (mb < 0.1) {
        "${bytes / 1024} KB"
    } else {
        String.format(Locale.US, "%.2f MB", mb)
    }
}

internal fun calculatePasswordStrength(password: String): Pair<String, Color> {
    if (password.length < 4) {
        return Pair("Too short (min 4 chars)", Color(0xFFDC2626))
    }
    var score = 0
    if (password.any { it.isUpperCase() }) score++
    if (password.any { it.isLowerCase() }) score++
    if (password.any { it.isDigit() }) score++
    if (password.any { !it.isLetterOrDigit() }) score++
    if (password.length >= 8) score++
    if (password.length >= 12) score++

    return when {
        score <= 2 -> Pair("Weak", Color(0xFFEF4444))
        score <= 4 -> Pair("Fair", Color(0xFFF59E0B))
        score == 5 -> Pair("Good", Color(0xFF3B82F6))
        else -> Pair("Strong", Color(0xFF10B981))
    }
}

internal fun mapCloudBackupInitError(t: Throwable): String {
    val msg = t.message.orEmpty()
    if (msg.contains("another FunkyTalk account", ignoreCase = true)) {
        return "This backup belongs to another FunkyTalk account."
    }
    if (t is javax.crypto.AEADBadTagException ||
        msg.contains("wrong password", ignoreCase = true) ||
        (msg.contains("password", ignoreCase = true) && !msg.contains("at least", ignoreCase = true))
    ) {
        return if (msg.contains("at least 4", ignoreCase = true)) {
            "Password must be at least 4 characters."
        } else {
            "Wrong password"
        }
    }
    if (msg.contains("at least 4", ignoreCase = true)) {
        return "Password must be at least 4 characters."
    }
    return when (t) {
        is CloudBackupError.Unauthenticated -> "Session expired. Please sign in again."
        is CloudBackupError.BackupDisabled -> "Cloud Backup is currently unavailable."
        is CloudBackupError.ServiceUnavailable -> {
            when {
                t.code == CloudBackupError.CODE_B2_NOT_CONFIGURED ->
                    "Cloud Backup storage is not configured on the server yet."
                t.code == CloudBackupError.CODE_BACKUP_SERVICE_ERROR ->
                    "Cloud Backup server is temporarily unavailable. Please try again."
                t.message == "Backup is temporarily unavailable" ->
                    "Backup is temporarily unavailable"
                else ->
                    "Cloud Backup server is temporarily unavailable. Please try again."
            }
        }
        is CloudBackupError.RateLimited -> "Too many requests. Please wait a moment and try again."
        is CloudBackupError.QuotaExceeded,
        is CloudBackupError.StorageFull -> "Your cloud storage is full."
        is CloudBackupError.FileTooLarge -> "Backup file exceeds the maximum allowed size."
        is CloudBackupError.LegacyBackupUnsupported -> t.message
        is CloudBackupError.DecryptionFailed -> t.message
        is CloudBackupError.UnsupportedFormat -> "Backup format not supported"
        is CloudBackupError.DownloadFailed -> t.httpCode?.let { "Download failed ($it)" } ?: t.message
        is CloudBackupError.InvalidRequest -> "Invalid backup request (${t.code}). Please try again."
        is CloudBackupError.NetworkError,
        is IOException -> "Network error while contacting Cloud Backup. Please check your connection and try again."
        is CloudBackupError.Unknown -> "Could not initialize Cloud Backup${t.httpCode?.let { " (HTTP $it)" } ?: ""}. Please try again."
        is IllegalStateException -> {
            if (msg.contains("authenticated", ignoreCase = true) || msg.contains("sign in", ignoreCase = true)) {
                "Session expired. Please sign in again."
            } else {
                "Could not initialize backup. Please try again."
            }
        }
        else -> "Could not initialize backup. Please try again."
    }
}
