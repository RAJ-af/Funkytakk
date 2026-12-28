package com.example.ui.screens.gamification

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.repository.AchievementsChestReferralRepository
import com.example.repository.Step2GamificationParser
import com.example.ui.components.SoftGiftBoxIcon
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.minimalAmbientBackground
import kotlinx.coroutines.launch

@Composable
fun InviteFriendsScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val funkyColors = LocalFunkyColors.current
    val scope = rememberCoroutineScope()

    val referralInfo by AchievementsChestReferralRepository.referralInfo.collectAsState()
    var isLoading by remember { mutableStateOf(referralInfo == null) }
    var codeInput by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var redeemSuccessMsg by remember { mutableStateOf<String?>(null) }
    var redeemErrorMsg by remember { mutableStateOf<String?>(null) }

    BackHandler { onBack() }

    LaunchedEffect(Unit) {
        isLoading = referralInfo == null
        com.example.data.AppBootstrapManager.runExtraBootstrap(
            context = context,
            sections = listOf(com.example.data.AppBootstrapHelper.SEC_REFERRAL)
        )
        val loaded = AchievementsChestReferralRepository.referralInfo.value
        isLoading = false
        if (loaded != null && !loaded.enabled) {
            onBack()
        }
    }

    val info = referralInfo

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (funkyColors.isMinimalGradient) Modifier.minimalAmbientBackground(funkyColors)
                else Modifier.background(funkyColors.bg)
            )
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
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = funkyColors.surface,
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("invite_friends_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_back),
                            contentDescription = "Back",
                            tint = funkyColors.ink,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Text(
                    text = "Invite friends",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink,
                    letterSpacing = (-0.3).sp
                )

                Spacer(modifier = Modifier.size(48.dp))
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = funkyColors.mango)
                }
            } else if (info != null && !info.enabled) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Invites are not available right now.",
                        fontSize = 14.sp,
                        color = funkyColors.mute,
                        textAlign = TextAlign.Center
                    )
                }
            } else if (info != null) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .align(Alignment.CenterHorizontally)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Own Invite Code Card
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = funkyColors.surface,
                        border = BorderStroke(1.dp, funkyColors.line),
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .background(funkyColors.mango.copy(alpha = 0.14f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                SoftGiftBoxIcon(size = 28.dp, color = funkyColors.mango)
                            }

                            Text(
                                text = "Your invite code",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.mute
                            )

                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = funkyColors.soft,
                                border = BorderStroke(1.dp, funkyColors.mango.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = info.code.ifBlank { "--------" },
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Black,
                                    color = funkyColors.ink,
                                    letterSpacing = 4.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .padding(vertical = 16.dp)
                                        .testTag("referral_own_code_text")
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = funkyColors.mango.copy(alpha = 0.12f)
                            ) {
                                val count = info.referredCount
                                Text(
                                    text = if (count == 1) "1 friend joined" else "$count friends joined",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = funkyColors.mango,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (info.code.isNotBlank()) {
                                            clipboard.setText(AnnotatedString(info.code))
                                            Toast.makeText(context, "Invite code copied", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(100.dp),
                                    border = BorderStroke(1.dp, funkyColors.line),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("referral_copy_button")
                                ) {
                                    Text(
                                        text = "Copy",
                                        fontWeight = FontWeight.Bold,
                                        color = funkyColors.ink
                                    )
                                }

                                Button(
                                    onClick = {
                                        if (info.code.isNotBlank()) {
                                            val shareText = "Join me on FunkyTalk! Use my invite code ${info.code} after you sign up."
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, shareText)
                                            }
                                            context.startActivity(Intent.createChooser(intent, "Invite friends"))
                                        }
                                    },
                                    shape = RoundedCornerShape(100.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = funkyColors.mango,
                                        contentColor = funkyColors.onMango
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("referral_share_button")
                                ) {
                                    Text(
                                        text = "Share",
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }

                    // Success confirmation banner if redeemed in this session
                    if (!redeemSuccessMsg.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = funkyColors.ok.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, funkyColors.ok.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = redeemSuccessMsg!!,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = funkyColors.ok,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }

                    // Redeem Invite Code section (only shown when can_enter_code is true & not just redeemed)
                    if (info.canEnterCode && redeemSuccessMsg == null) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = funkyColors.surface,
                            border = BorderStroke(1.dp, funkyColors.line),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "Have an invite code?",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = funkyColors.ink
                                )

                                OutlinedTextField(
                                    value = codeInput,
                                    onValueChange = { raw ->
                                        codeInput = Step2GamificationParser.sanitizeReferralInput(raw)
                                        redeemErrorMsg = null
                                    },
                                    singleLine = true,
                                    placeholder = { Text("Enter 8-character code") },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = funkyColors.mango,
                                        unfocusedBorderColor = funkyColors.line,
                                        focusedTextColor = funkyColors.ink,
                                        unfocusedTextColor = funkyColors.ink
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("referral_enter_code_field")
                                )

                                if (!redeemErrorMsg.isNullOrBlank()) {
                                    Text(
                                        text = redeemErrorMsg!!,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = funkyColors.danger
                                    )
                                }

                                Button(
                                    onClick = {
                                        if (isSubmitting) return@Button
                                        isSubmitting = true
                                        redeemErrorMsg = null
                                        scope.launch {
                                            val outcome = AchievementsChestReferralRepository.redeemReferral(
                                                context,
                                                codeInput
                                            )
                                            isSubmitting = false
                                            if (outcome.ok) {
                                                redeemSuccessMsg = "You got a welcome chest!"
                                            } else {
                                                redeemErrorMsg = Step2GamificationParser.referralErrorMessage(outcome.errorCode)
                                            }
                                        }
                                    },
                                    enabled = codeInput.length == 8 && !isSubmitting,
                                    shape = RoundedCornerShape(100.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = funkyColors.mango,
                                        contentColor = funkyColors.onMango
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("referral_apply_button")
                                ) {
                                    if (isSubmitting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = funkyColors.onMango
                                        )
                                    } else {
                                        Text("Apply", fontWeight = FontWeight.ExtraBold)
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

/**
 * First-time post-onboarding HomeScreen offer when `can_enter_code == true`.
 */
@Composable
fun OnboardingReferralPromptDialog(
    onDismissOrSkip: () -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val scope = rememberCoroutineScope()
    var codeInput by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismissOrSkip,
        containerColor = funkyColors.surface,
        shape = RoundedCornerShape(26.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SoftGiftBoxIcon(size = 24.dp, color = funkyColors.mango)
                Text(
                    text = "Have an invite code?",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter a friend's 8-character code to unlock a welcome Mystery Chest.",
                    fontSize = 13.5.sp,
                    color = funkyColors.mute,
                    lineHeight = 19.sp
                )
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { raw ->
                        codeInput = Step2GamificationParser.sanitizeReferralInput(raw)
                        errorMsg = null
                    },
                    singleLine = true,
                    placeholder = { Text("ABCD1234") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_referral_input")
                )
                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg!!,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = funkyColors.danger
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isSubmitting) return@Button
                    isSubmitting = true
                    errorMsg = null
                    scope.launch {
                        val outcome = AchievementsChestReferralRepository.redeemReferral(context, codeInput)
                        isSubmitting = false
                        if (outcome.ok) {
                            Toast.makeText(context, "You got a welcome chest!", Toast.LENGTH_LONG).show()
                            onDismissOrSkip()
                        } else {
                            errorMsg = Step2GamificationParser.referralErrorMessage(outcome.errorCode)
                        }
                    }
                },
                enabled = codeInput.length == 8 && !isSubmitting,
                shape = RoundedCornerShape(100.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = funkyColors.mango,
                    contentColor = funkyColors.onMango
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("onboarding_referral_apply")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = funkyColors.onMango
                    )
                } else {
                    Text("Apply", fontWeight = FontWeight.ExtraBold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissOrSkip,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("onboarding_referral_skip")
            ) {
                Text("Skip", fontWeight = FontWeight.Bold, color = funkyColors.mute)
            }
        }
    )
}
