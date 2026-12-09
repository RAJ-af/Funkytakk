package com.example.ui.screens.chat

import android.app.Activity
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ActiveUserManager
import com.example.AppFlagsRepository
import com.example.cloudbackup.BackupKeyManager
import com.example.cloudbackup.CloudBackupEngine
import com.example.cloudbackup.CloudBackupError
import com.example.cloudbackup.CloudBackupProbeResult
import com.example.cloudbackup.CloudBackupSummary
import com.example.crypto.BackupCrypto
import com.example.crypto.DriveBackupEngine
import com.example.crypto.DriveBackupInfo
import com.example.crypto.VaultSecurityManager
import com.example.service.ChatBackupScheduler
import com.example.service.ChatRestoreWorker
import com.example.service.RestoreProgressTracker
import com.example.ui.components.GroupLockIcon
import com.example.ui.components.SecureWindow
import com.example.ui.components.Soft3DCloudIcon
import com.example.ui.components.Soft3DShieldIcon
import com.example.ui.components.SoftEyeIcon
import com.example.ui.theme.LocalFunkyColors
import com.example.util.BackupProvider
import com.example.util.ChatBackupPreferencesManager
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val RESTORE_PASSWORD_WARNING =
    "You need your backup password to restore. If you forget it, the backup cannot be opened by anyone, including us."

@Composable
fun RestoreChatBackupScreen(
    onRestoreSuccess: () -> Unit,
    onSkipRestore: () -> Unit,
    initialProvider: BackupProvider? = null
) {
    SecureWindow(enabled = true)
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val coroutineScope = rememberCoroutineScope()
    val appFlags by AppFlagsRepository.flags.collectAsState()
    val cloudEnabled = appFlags.cloudBackupEnabled
    val zeroPinEnabled = appFlags.zeroPinBackupEnabled

    var selectedProvider by remember(cloudEnabled, initialProvider) {
        mutableStateOf(
            if (!cloudEnabled) BackupProvider.GOOGLE_DRIVE
            else initialProvider ?: BackupProvider.CLOUD_B2
        )
    }
    val isCloudZeroPin = cloudEnabled && zeroPinEnabled && selectedProvider == BackupProvider.CLOUD_B2

    // Cloud Backup (B2) probe state
    var flagsReady by remember { mutableStateOf(cloudEnabled && zeroPinEnabled) }
    var isCheckingCloud by remember { mutableStateOf(false) }
    var cloudSummary by remember { mutableStateOf<CloudBackupSummary?>(null) }
    var noCloudBackupFound by remember { mutableStateOf(false) }
    var isLegacyUnsupportedBackup by remember { mutableStateOf(false) }
    var cloudProbeError by remember { mutableStateOf<String?>(null) }

    // Google Drive probe state
    var googleAccountName by remember {
        mutableStateOf(ChatBackupPreferencesManager.getDriveAccountName(context))
    }
    var isCheckingDrive by remember { mutableStateOf(false) }
    var driveBackupInfo by remember { mutableStateOf<DriveBackupInfo?>(null) }
    var noDriveBackupFound by remember { mutableStateOf(false) }

    // Shared password verification & lockout state (used only for Google Drive or legacy PBKDF2 mode)
    var vaultPasswordInput by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var isVerifyingPassword by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var pendingLocalVaultResetRestore by remember { mutableStateOf<Pair<BackupProvider, ByteArray>?>(null) }
    var showForgotBackupResetDialog by remember { mutableStateOf(false) }
    var showFreshBackupConfirmDialog by remember { mutableStateOf(false) }
    var isStartingFreshBackup by remember { mutableStateOf(false) }

    var failedAttemptsCount by remember { mutableIntStateOf(0) }
    var lockoutSecondsRemaining by remember { mutableIntStateOf(0) }

    val restoreState by RestoreProgressTracker.progress.collectAsState()

    BackHandler(enabled = !restoreState.isRestoring && !isVerifyingPassword && !isStartingFreshBackup) {
        onSkipRestore()
    }

    LaunchedEffect(Unit) {
        if (!RestoreProgressTracker.progress.value.isRestoring) {
            RestoreProgressTracker.reset()
        }
        AppFlagsRepository.init(context)
        if (!AppFlagsRepository.flags.value.cloudBackupEnabled ||
            !AppFlagsRepository.flags.value.zeroPinBackupEnabled
        ) {
            runCatching { AppFlagsRepository.refresh(context) }
        }
        flagsReady = true
    }

    LaunchedEffect(lockoutSecondsRemaining) {
        if (lockoutSecondsRemaining > 0) {
            delay(1000L)
            lockoutSecondsRemaining--
        }
    }

    fun probeCloudBackup() {
        if (!cloudEnabled) return
        coroutineScope.launch {
            isCheckingCloud = true
            errorMessage = null
            cloudProbeError = null
            noCloudBackupFound = false
            isLegacyUnsupportedBackup = false
            cloudSummary = null
            try {
                when (val result = CloudBackupEngine.probeCloudBackup(context)) {
                    is CloudBackupProbeResult.Found -> {
                        cloudSummary = result.summary
                        noCloudBackupFound = false
                        isLegacyUnsupportedBackup = false
                        cloudProbeError = null
                    }
                    is CloudBackupProbeResult.NotFound -> {
                        cloudSummary = null
                        noCloudBackupFound = true
                        isLegacyUnsupportedBackup = false
                        cloudProbeError = null
                    }
                    is CloudBackupProbeResult.LegacyUnsupported -> {
                        cloudSummary = null
                        noCloudBackupFound = false
                        isLegacyUnsupportedBackup = true
                        cloudProbeError = null
                    }
                    is CloudBackupProbeResult.Error -> {
                        cloudSummary = null
                        noCloudBackupFound = false
                        isLegacyUnsupportedBackup = false
                        cloudProbeError = result.message
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("FT_RESTORE", "UI probeCloudBackup failed: ${t.javaClass.simpleName}: ${t.message}", t)
                cloudProbeError = t.message?.takeIf { it.isNotBlank() } ?: "Download failed"
            } finally {
                isCheckingCloud = false
            }
        }
    }

    fun checkDriveForBackup(accountEmail: String) {
        coroutineScope.launch {
            isCheckingDrive = true
            errorMessage = null
            noDriveBackupFound = false
            driveBackupInfo = null
            try {
                val info = DriveBackupEngine.checkBackupOnDrive(context, accountEmail)
                if (info != null && info.hasBackup) {
                    driveBackupInfo = info
                    noDriveBackupFound = false
                } else {
                    driveBackupInfo = null
                    noDriveBackupFound = true
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("FT_RESTORE", "UI checkDriveForBackup failed: ${t.javaClass.simpleName}: ${t.message}", t)
                errorMessage = "Could not check Google Drive: ${t.message ?: "Please try again"}"
            } finally {
                isCheckingDrive = false
            }
        }
    }

    LaunchedEffect(flagsReady, selectedProvider, cloudEnabled, zeroPinEnabled, googleAccountName) {
        if (!flagsReady) return@LaunchedEffect
        if (restoreState.isRestoring || restoreState.isComplete) return@LaunchedEffect
        if (selectedProvider == BackupProvider.CLOUD_B2 && cloudEnabled) {
            val summaryMismatch = zeroPinEnabled && cloudSummary != null &&
                cloudSummary?.keyScheme != CloudBackupEngine.KEY_SCHEME_BACKUP_KEY_V1
            if (summaryMismatch || (cloudSummary == null && !noCloudBackupFound && !isLegacyUnsupportedBackup && cloudProbeError == null && !isCheckingCloud)) {
                probeCloudBackup()
            }
        } else if (selectedProvider == BackupProvider.GOOGLE_DRIVE) {
            val email = googleAccountName
            if (!email.isNullOrBlank() && driveBackupInfo == null && !noDriveBackupFound && !isCheckingDrive) {
                checkDriveForBackup(email)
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
                    googleAccountName = account.email
                    ChatBackupPreferencesManager.setDriveAccountName(context, account.email)
                    Toast.makeText(context, "Connected: ${account.email}", Toast.LENGTH_SHORT).show()
                    checkDriveForBackup(account.email!!)
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to connect Google Drive: ${e.message}", Toast.LENGTH_LONG).show()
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

    fun enqueueValidatedRestore(provider: BackupProvider, masterKey: ByteArray) {
        BackupCrypto.saveMasterKeyToKeystore(context, masterKey)
        ChatBackupPreferencesManager.setCachedVaultPassword(context, vaultPasswordInput)
        ChatBackupPreferencesManager.setHasSkippedRestore(context, false)
        if (cloudEnabled) {
            ChatBackupPreferencesManager.setSelectedProvider(context, provider)
        }
        ChatBackupPreferencesManager.ensureDefaultDailyAutoBackupIfUnset(context)
        ChatBackupScheduler.updateBackupSchedule(context)
        ChatRestoreWorker.enqueueRestore(context, vaultPasswordInput, provider)
    }

    fun startZeroPinCloudRestore() {
        coroutineScope.launch {
            isVerifyingPassword = true
            errorMessage = null
            RestoreProgressTracker.reset()
            try {
                Log.i("FT_RESTORE", "UI startZeroPinCloudRestore clicked")
                BackupKeyManager.ensureKey(context)
                ChatBackupPreferencesManager.setHasSkippedRestore(context, false)
                ChatBackupPreferencesManager.setSelectedProvider(context, BackupProvider.CLOUD_B2)
                ChatBackupPreferencesManager.ensureDefaultDailyAutoBackupIfUnset(context)
                ChatBackupScheduler.updateBackupSchedule(context)
                RestoreProgressTracker.update(2, "Starting Cloud Backup restore...")
                ChatRestoreWorker.enqueueRestore(context, "", BackupProvider.CLOUD_B2)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("FT_RESTORE", "UI startZeroPinCloudRestore failed: ${t.javaClass.simpleName}: ${t.message}", t)
                val msg = when (t) {
                    is CloudBackupError.Unauthenticated -> "Session expired. Please sign in again."
                    is CloudBackupError.RateLimited -> t.message
                    is CloudBackupError.ServiceUnavailable -> t.message
                    is CloudBackupError.DecryptionFailed -> t.message
                    is CloudBackupError.LegacyBackupUnsupported -> t.message
                    is CloudBackupError.NetworkError -> t.message
                    is CloudBackupError -> t.message
                    else -> t.message?.takeIf { it.isNotBlank() } ?: "Backup is temporarily unavailable"
                }
                errorMessage = msg
                RestoreProgressTracker.fail(msg)
            } finally {
                isVerifyingPassword = false
            }
        }
    }

    fun startRestore(provider: BackupProvider, headerJson: String?) {
        if (lockoutSecondsRemaining > 0) return
        if (vaultPasswordInput.isBlank()) {
            errorMessage = "Please enter your backup password."
            return
        }
        val candidateUids = CloudBackupEngine.resolveCandidateUids(context)
        if (candidateUids.isEmpty()) {
            errorMessage = "User not authenticated."
            return
        }
        if (headerJson.isNullOrBlank()) {
            errorMessage = "Backup header is missing."
            return
        }

        coroutineScope.launch {
            isVerifyingPassword = true
            errorMessage = null

            try {
                val masterKey = try {
                    BackupCrypto.unwrapMasterKeyForAnyUid(headerJson, vaultPasswordInput, candidateUids)
                } catch (e: IllegalArgumentException) {
                    if (e.message?.contains("another FunkyTalk account", ignoreCase = true) == true) {
                        throw IllegalArgumentException("This backup belongs to another FunkyTalk account")
                    }
                    throw IllegalArgumentException("Wrong password or damaged backup")
                } catch (_: javax.crypto.AEADBadTagException) {
                    throw IllegalArgumentException("Wrong password or damaged backup")
                } catch (e: Exception) {
                    val msg = e.message.orEmpty()
                    if (msg.contains("another FunkyTalk account", ignoreCase = true)) {
                        throw IllegalArgumentException("This backup belongs to another FunkyTalk account")
                    }
                    throw IllegalArgumentException("Wrong password or damaged backup")
                }

                BackupCrypto.saveMasterKeyToKeystore(context, masterKey)
                val localVaultReady = if (!VaultSecurityManager.isVaultConfigured(context)) {
                    VaultSecurityManager.setupVaultWithPassword(context, vaultPasswordInput).isSuccess
                } else if (VaultSecurityManager.getVaultKeyForBackgroundBackup(context) != null) {
                    true
                } else {
                    VaultSecurityManager.unlockWithPassword(context, vaultPasswordInput).isSuccess
                }

                if (!localVaultReady) {
                    pendingLocalVaultResetRestore = provider to masterKey
                    return@launch
                }

                enqueueValidatedRestore(provider, masterKey)
            } catch (e: IllegalArgumentException) {
                Log.w("FT_RESTORE", "UI startRestore arg error: ${e.message}")
                if (e.message == "This backup belongs to another FunkyTalk account") {
                    errorMessage = "This backup belongs to another FunkyTalk account"
                } else {
                    failedAttemptsCount++
                    val lockout = when (failedAttemptsCount) {
                        1, 2 -> 0
                        3 -> 3
                        4 -> 10
                        else -> 30
                    }
                    lockoutSecondsRemaining = lockout
                    errorMessage = if (lockout > 0) {
                        "Wrong password or damaged backup. Please wait $lockout seconds."
                    } else {
                        "Wrong password or damaged backup"
                    }
                }
            } catch (e: Exception) {
                Log.e("FT_RESTORE", "UI startRestore failed: ${e.javaClass.simpleName}: ${e.message}", e)
                errorMessage = "Verification error: ${e.message}"
            } finally {
                isVerifyingPassword = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(funkyColors.bg)
            .systemBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(funkyColors.soft),
                contentAlignment = Alignment.Center
            ) {
                Soft3DCloudIcon(size = 64.dp)
            }

            Text(
                text = "Restore your chats",
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = funkyColors.ink
            )

            Text(
                text = "Backups are encrypted on your phone before they are uploaded.",
                fontSize = 13.sp,
                color = funkyColors.mute,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            // Exact Password Warning Banner (only shown in legacy PBKDF2 / Google Drive mode)
            if (!isCloudZeroPin && !isLegacyUnsupportedBackup) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = funkyColors.soft,
                    border = BorderStroke(1.dp, funkyColors.mango.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Soft3DShieldIcon(size = 28.dp)
                        Text(
                            text = RESTORE_PASSWORD_WARNING,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (funkyColors.isDark) funkyColors.mango else Color(0xFFB45309),
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            // Provider tabs when Cloud Backup is enabled and not currently restoring/finished
            if (cloudEnabled && !restoreState.isRestoring && !restoreState.isComplete) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(funkyColors.surface)
                        .border(1.dp, funkyColors.line, RoundedCornerShape(18.dp))
                        .padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RestoreProviderTab(
                        label = "Cloud Backup",
                        selected = selectedProvider == BackupProvider.CLOUD_B2,
                        enabled = !isVerifyingPassword,
                        testTag = "restore_tab_cloud",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            selectedProvider = BackupProvider.CLOUD_B2
                            errorMessage = null
                        }
                    )
                    RestoreProviderTab(
                        label = "Google Drive",
                        selected = selectedProvider == BackupProvider.GOOGLE_DRIVE,
                        enabled = !isVerifyingPassword,
                        testTag = "restore_tab_drive",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            selectedProvider = BackupProvider.GOOGLE_DRIVE
                            errorMessage = null
                        }
                    )
                }
            }

            if (restoreState.isRestoring) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = funkyColors.surface,
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Restoring Chats (${restoreState.percent}%)",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.ink
                        )

                        LinearProgressIndicator(
                            progress = { restoreState.percent / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = funkyColors.mango,
                            trackColor = funkyColors.soft
                        )

                        Text(
                            text = restoreState.statusText,
                            fontSize = 12.sp,
                            color = funkyColors.mute
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "You can leave this screen and start using FunkyTalk while restoration finishes in the background.",
                            fontSize = 12.sp,
                            color = funkyColors.mute,
                            lineHeight = 16.sp
                        )

                        Button(
                            onClick = onRestoreSuccess,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = funkyColors.mango,
                                contentColor = funkyColors.onMango
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Continue to FunkyTalk", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else if (restoreState.isComplete) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = funkyColors.surface,
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Chats restored successfully!",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.ok
                        )

                        Button(
                            onClick = onRestoreSuccess,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = funkyColors.mango,
                                contentColor = funkyColors.onMango
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Open FunkyTalk", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else if (selectedProvider == BackupProvider.CLOUD_B2 && cloudEnabled) {
                if (isCheckingCloud) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = funkyColors.surface,
                        border = BorderStroke(1.dp, funkyColors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = funkyColors.mango)
                            Text("Checking Cloud Backup...", fontSize = 13.sp, color = funkyColors.mute)
                        }
                    }
                } else if (isLegacyUnsupportedBackup) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = funkyColors.surface,
                        border = BorderStroke(1.dp, funkyColors.mango.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("restore_legacy_unsupported_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "This old test backup can't be restored",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.ink
                            )
                            Text(
                                text = "This cloud backup used an older test format before automatic cloud backup keys. Start a fresh backup to protect your new chats automatically.",
                                fontSize = 12.sp,
                                color = funkyColors.mute,
                                lineHeight = 17.sp
                            )

                            Button(
                                onClick = { showFreshBackupConfirmDialog = true },
                                enabled = !isStartingFreshBackup,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = funkyColors.mango,
                                    contentColor = funkyColors.onMango
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("restore_start_fresh_backup_button")
                            ) {
                                Text("Start a fresh backup", fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = { selectedProvider = BackupProvider.GOOGLE_DRIVE },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, funkyColors.line),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Check Google Drive instead", color = funkyColors.ink, fontWeight = FontWeight.SemiBold)
                            }

                            TextButton(
                                onClick = {
                                    ChatBackupPreferencesManager.setHasSkippedRestore(context, true)
                                    onSkipRestore()
                                },
                                modifier = Modifier.testTag("restore_skip_button")
                            ) {
                                Text("Skip for now", color = funkyColors.mute)
                            }
                        }
                    }
                } else if (cloudSummary != null) {
                    if (zeroPinEnabled) {
                        ZeroPinRestoreCard(
                            headline = "Backup found: ${cloudSummary!!.dateString}, ${cloudSummary!!.sizeString}",
                            subline = "FunkyTalk Cloud Backup",
                            isPreparing = isVerifyingPassword,
                            errorMessage = errorMessage ?: restoreState.error,
                            onRestoreClick = { startZeroPinCloudRestore() },
                            onSkipClick = {
                                ChatBackupPreferencesManager.setHasSkippedRestore(context, true)
                                onSkipRestore()
                            }
                        )
                    } else {
                        RestorePasswordFormCard(
                            headline = "Backup found: ${cloudSummary!!.dateString}, ${cloudSummary!!.sizeString}",
                            subline = "FunkyTalk Cloud Backup",
                            password = vaultPasswordInput,
                            onPasswordChange = {
                                vaultPasswordInput = it
                                errorMessage = null
                            },
                            isPasswordVisible = isPasswordVisible,
                            onTogglePasswordVisibility = { isPasswordVisible = !isPasswordVisible },
                            isVerifying = isVerifyingPassword,
                            lockoutSecondsRemaining = lockoutSecondsRemaining,
                            errorMessage = errorMessage ?: restoreState.error,
                            onRestoreClick = {
                                startRestore(BackupProvider.CLOUD_B2, cloudSummary!!.headerJson)
                            },
                            onSkipClick = {
                                ChatBackupPreferencesManager.setHasSkippedRestore(context, true)
                                onSkipRestore()
                            },
                            onForgotPasswordClick = { showForgotBackupResetDialog = true }
                        )
                    }
                } else if (cloudProbeError != null) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = funkyColors.surface,
                        border = BorderStroke(1.dp, funkyColors.danger.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = cloudProbeError!!,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.danger
                            )
                            Text(
                                text = "Your cloud backup is untouched. Check your connection and try downloading again.",
                                fontSize = 12.sp,
                                color = funkyColors.mute,
                                lineHeight = 16.sp
                            )

                            Button(
                                onClick = { probeCloudBackup() },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = funkyColors.mango,
                                    contentColor = funkyColors.onMango
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("restore_cloud_retry_button")
                            ) {
                                Text("Retry", fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = { selectedProvider = BackupProvider.GOOGLE_DRIVE },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, funkyColors.line),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Check Google Drive instead", color = funkyColors.ink, fontWeight = FontWeight.SemiBold)
                            }

                            TextButton(
                                onClick = {
                                    ChatBackupPreferencesManager.setHasSkippedRestore(context, true)
                                    onSkipRestore()
                                }
                            ) {
                                Text("Skip for now", color = funkyColors.mute)
                            }
                        }
                    }
                } else {
                    // No Cloud Backup found
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = funkyColors.surface,
                        border = BorderStroke(1.dp, funkyColors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "No cloud backup found",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.ink
                            )
                            Text(
                                text = "We did not find an existing backup on Cloud Backup for this account.",
                                fontSize = 12.sp,
                                color = funkyColors.mute,
                                lineHeight = 16.sp
                            )

                            OutlinedButton(
                                onClick = { selectedProvider = BackupProvider.GOOGLE_DRIVE },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, funkyColors.line),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Check Google Drive instead", color = funkyColors.ink, fontWeight = FontWeight.SemiBold)
                            }

                            Button(
                                onClick = {
                                    ChatBackupPreferencesManager.setHasSkippedRestore(context, true)
                                    onSkipRestore()
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = funkyColors.mango,
                                    contentColor = funkyColors.onMango
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Continue", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else if (googleAccountName.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = funkyColors.surface,
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "Connect Google Drive",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.ink
                        )

                        Button(
                            onClick = { initiateDriveConnection() },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = funkyColors.mango,
                                contentColor = funkyColors.onMango
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text("Connect Google Drive", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        ChatBackupPreferencesManager.setHasSkippedRestore(context, true)
                        onSkipRestore()
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text("Skip for now", color = funkyColors.mute)
                }
            } else if (isCheckingDrive) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = funkyColors.surface,
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = funkyColors.mango)
                        Text("Searching for backups on Google Drive...", fontSize = 13.sp, color = funkyColors.mute)
                    }
                }
            } else if (noDriveBackupFound) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = funkyColors.surface,
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No backup found",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.ink
                        )

                        Text(
                            text = "No chat backup was found in Google Drive ($googleAccountName).",
                            fontSize = 12.sp,
                            color = funkyColors.mute,
                            lineHeight = 16.sp
                        )

                        Button(
                            onClick = {
                                ChatBackupPreferencesManager.setHasSkippedRestore(context, true)
                                onSkipRestore()
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = funkyColors.mango,
                                contentColor = funkyColors.onMango
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Continue", fontWeight = FontWeight.Bold)
                        }

                        TextButton(onClick = { initiateDriveConnection() }) {
                            Text("Connect a different Google account", fontSize = 12.sp, color = funkyColors.mute)
                        }
                    }
                }
            } else if (driveBackupInfo != null) {
                RestorePasswordFormCard(
                    headline = "Backup found: ${driveBackupInfo!!.dateString}, ${driveBackupInfo!!.sizeString}",
                    subline = "Account: $googleAccountName",
                    password = vaultPasswordInput,
                    onPasswordChange = {
                        vaultPasswordInput = it
                        errorMessage = null
                    },
                    isPasswordVisible = isPasswordVisible,
                    onTogglePasswordVisibility = { isPasswordVisible = !isPasswordVisible },
                    isVerifying = isVerifyingPassword,
                    lockoutSecondsRemaining = lockoutSecondsRemaining,
                    errorMessage = errorMessage ?: restoreState.error,
                    onRestoreClick = {
                        startRestore(BackupProvider.GOOGLE_DRIVE, driveBackupInfo!!.headerJson)
                    },
                    onSkipClick = {
                        ChatBackupPreferencesManager.setHasSkippedRestore(context, true)
                        onSkipRestore()
                    },
                    onForgotPasswordClick = { showForgotBackupResetDialog = true }
                )
            }
        }

        val resetPair = pendingLocalVaultResetRestore
        if (resetPair != null) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { pendingLocalVaultResetRestore = null },
                containerColor = funkyColors.surface,
                title = {
                    Text(
                        text = "Reset Local Chat Lock?",
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )
                },
                text = {
                    Text(
                        text = "Your backup password is correct, but the local chat lock on this device uses an older password. Reset local lock and restore your cloud backup with this password?",
                        fontSize = 13.sp,
                        color = funkyColors.mute,
                        lineHeight = 18.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val (provider, masterKey) = resetPair
                            pendingLocalVaultResetRestore = null
                            coroutineScope.launch {
                                isVerifyingPassword = true
                                try {
                                    VaultSecurityManager.resetVault(context)
                                    VaultSecurityManager.setupVaultWithPassword(context, vaultPasswordInput).getOrThrow()
                                    enqueueValidatedRestore(provider, masterKey)
                                } catch (e: Exception) {
                                    errorMessage = "Could not reset local chat lock: ${e.message}"
                                } finally {
                                    isVerifyingPassword = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = funkyColors.mango)
                    ) {
                        Text("Reset & Restore", color = funkyColors.onMango, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingLocalVaultResetRestore = null }) {
                        Text("Cancel", color = funkyColors.mute)
                    }
                }
            )
        }

        if (showForgotBackupResetDialog) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showForgotBackupResetDialog = false },
                containerColor = funkyColors.surface,
                title = {
                    Text(
                        text = "Reset Chat Vault?",
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.danger
                    )
                },
                text = {
                    Text(
                        text = "If you cannot remember your backup password, resetting starts fresh on this device. Your cloud backup file is not deleted if you remember it later.",
                        fontSize = 13.sp,
                        color = funkyColors.mute,
                        lineHeight = 18.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showForgotBackupResetDialog = false
                            VaultSecurityManager.resetVault(context)
                            ChatBackupPreferencesManager.setHasSkippedRestore(context, true)
                            onSkipRestore()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = funkyColors.danger)
                    ) {
                        Text("Reset & Start Fresh", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showForgotBackupResetDialog = false }) {
                        Text("Cancel", color = funkyColors.mute)
                    }
                }
            )
        }

        if (showFreshBackupConfirmDialog) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { if (!isStartingFreshBackup) showFreshBackupConfirmDialog = false },
                containerColor = funkyColors.surface,
                title = {
                    Text(
                        text = "Start a fresh backup?",
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )
                },
                text = {
                    Text(
                        text = "This replaces your previous cloud backup key so new chats can back up automatically. The old backup will be replaced.",
                        fontSize = 13.sp,
                        color = funkyColors.mute,
                        lineHeight = 18.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            coroutineScope.launch {
                                isStartingFreshBackup = true
                                try {
                                    BackupKeyManager.startFreshBackupKey(context)
                                    ChatBackupPreferencesManager.setHasSkippedRestore(context, true)
                                    showFreshBackupConfirmDialog = false
                                    onRestoreSuccess()
                                } catch (ce: kotlinx.coroutines.CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    Log.e("FT_RESTORE", "UI startFreshBackupKey failed: ${t.javaClass.simpleName}: ${t.message}", t)
                                    showFreshBackupConfirmDialog = false
                                    cloudProbeError = t.message?.takeIf { it.isNotBlank() }
                                        ?: "Backup is temporarily unavailable"
                                } finally {
                                    isStartingFreshBackup = false
                                }
                            }
                        },
                        enabled = !isStartingFreshBackup,
                        colors = ButtonDefaults.buttonColors(containerColor = funkyColors.mango),
                        modifier = Modifier.testTag("restore_confirm_fresh_backup_button")
                    ) {
                        if (isStartingFreshBackup) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = funkyColors.onMango
                            )
                        } else {
                            Text("Start fresh backup", color = funkyColors.onMango, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showFreshBackupConfirmDialog = false },
                        enabled = !isStartingFreshBackup
                    ) {
                        Text("Cancel", color = funkyColors.mute)
                    }
                }
            )
        }
    }
}

@Composable
private fun RestoreProviderTab(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val bg by animateColorAsState(
        targetValue = if (selected) funkyColors.mango else Color.Transparent,
        animationSpec = tween(200),
        label = "restore_tab_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) funkyColors.onMango else funkyColors.ink,
        animationSpec = tween(200),
        label = "restore_tab_fg"
    )
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .clickable(enabled = enabled) { onClick() }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = fg
        )
    }
}

@Composable
private fun RestorePasswordFormCard(
    headline: String,
    subline: String,
    password: String,
    onPasswordChange: (String) -> Unit,
    isPasswordVisible: Boolean,
    onTogglePasswordVisibility: () -> Unit,
    isVerifying: Boolean,
    lockoutSecondsRemaining: Int,
    errorMessage: String?,
    onRestoreClick: () -> Unit,
    onSkipClick: () -> Unit,
    onForgotPasswordClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = funkyColors.surface,
        border = BorderStroke(1.dp, funkyColors.line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column {
                Text(
                    text = headline,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = funkyColors.ink
                )
                Text(
                    text = subline,
                    fontSize = 12.sp,
                    color = funkyColors.mute
                )
            }

            HorizontalDivider(color = funkyColors.line)

            OutlinedTextField(
                value = password,
                onValueChange = onPasswordChange,
                enabled = !isVerifying && lockoutSecondsRemaining == 0,
                label = { Text("Enter your backup password", color = funkyColors.mute) },
                visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                leadingIcon = { GroupLockIcon(size = 20.dp, color = funkyColors.mute) },
                trailingIcon = {
                    IconButton(onClick = onTogglePasswordVisibility) {
                        SoftEyeIcon(visible = isPasswordVisible, tint = funkyColors.mute, size = 20.dp)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("restore_password_input"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = funkyColors.ink,
                    unfocusedTextColor = funkyColors.ink,
                    focusedBorderColor = funkyColors.mango,
                    unfocusedBorderColor = funkyColors.line,
                    cursorColor = funkyColors.mango
                ),
                isError = !errorMessage.isNullOrBlank()
            )

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    fontSize = 12.sp,
                    color = funkyColors.danger,
                    fontWeight = FontWeight.Medium
                )
            }

            if (lockoutSecondsRemaining > 0) {
                Text(
                    text = "Too many failed attempts. Try again in ${lockoutSecondsRemaining}s",
                    fontSize = 12.sp,
                    color = funkyColors.danger,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (isVerifying) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = funkyColors.mango)
                    Text("Verifying password...", fontSize = 12.sp, color = funkyColors.mute)
                }
            }

            Button(
                onClick = onRestoreClick,
                enabled = !isVerifying && lockoutSecondsRemaining == 0 && password.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = funkyColors.mango,
                    contentColor = funkyColors.onMango
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("restore_start_button")
            ) {
                Text("Restore", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onSkipClick,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, funkyColors.line),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("restore_skip_button")
            ) {
                Text("Skip for now", color = funkyColors.mute)
            }

            TextButton(
                onClick = onForgotPasswordClick,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .testTag("restore_forgot_reset_button")
            ) {
                Text(
                    text = "Forgot password? Reset & start fresh",
                    fontSize = 12.sp,
                    color = funkyColors.danger
                )
            }
        }
    }
}

@Composable
private fun ZeroPinRestoreCard(
    headline: String,
    subline: String,
    isPreparing: Boolean,
    errorMessage: String?,
    onRestoreClick: () -> Unit,
    onSkipClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = funkyColors.surface,
        border = BorderStroke(1.dp, funkyColors.line),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("zero_pin_restore_card")
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = headline,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = funkyColors.ink
                )
                Text(
                    text = subline,
                    fontSize = 12.sp,
                    color = funkyColors.mute
                )
            }

            HorizontalDivider(color = funkyColors.line)

            Text(
                text = "Your cloud backup key syncs automatically with your account. No backup password is required.",
                fontSize = 12.5.sp,
                color = funkyColors.mute,
                lineHeight = 17.sp
            )

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    fontSize = 12.sp,
                    color = funkyColors.danger,
                    fontWeight = FontWeight.Medium
                )
            }

            if (isPreparing) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = funkyColors.mango)
                    Text("Syncing backup key...", fontSize = 12.sp, color = funkyColors.mute)
                }
            }

            Button(
                onClick = onRestoreClick,
                enabled = !isPreparing,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = funkyColors.mango,
                    contentColor = funkyColors.onMango
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("restore_start_button")
            ) {
                Text(if (errorMessage.isNullOrBlank()) "Restore" else "Retry", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onSkipClick,
                enabled = !isPreparing,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, funkyColors.line),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("restore_skip_button")
            ) {
                Text("Skip for now", color = funkyColors.mute)
            }
        }
    }
}
