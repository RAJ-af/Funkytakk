package com.example.ui.screens

import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ReportUserRequest
import com.example.SupabaseClient
import com.example.SupabaseMediaResolver
import com.example.SupabaseRoomParticipant
import com.example.SupabaseSessionManager
import com.example.UserProfile
import com.example.realtime.VoiceRoomProfileManager
import com.example.realtime.VoiceRoomRealtimeManager
import com.example.repository.BlockRepository
import com.example.repository.LevelRepository
import com.example.ui.screens.voiceroom.YeetalkDrawerParticipant
import com.example.util.ErrorMapper
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

internal fun uploadRoomReportEvidence(
    context: Context,
    scope: CoroutineScope,
    uri: Uri,
    activeRoomId: String,
    isAudio: Boolean,
    onLoadingChange: (Boolean) -> Unit,
    onUploaded: (String) -> Unit
) {
    onLoadingChange(true)
    scope.launch(Dispatchers.IO) {
        try {
            val inputStream = context.contentResolver.openInputStream(uri)
            val bytes = inputStream?.readBytes()
            inputStream?.close()
            if (bytes != null && bytes.isNotEmpty()) {
                val filename = if (isAudio) "report_clip_${System.currentTimeMillis()}.mp3" else "report_shot_${System.currentTimeMillis()}.jpg"
                val mime = if (isAudio) "audio/mpeg" else "image/jpeg"
                val reqBody = bytes.toRequestBody(mime.toMediaTypeOrNull(), 0, bytes.size)

                SupabaseSessionManager.ensureActiveSession(context)
                val bearerAuth = SupabaseSessionManager.getBearerToken(context)
                var usedBucket = "avatars"
                var isUploadSuccess = false

                val rawRes = SupabaseClient.api.uploadStorageRawBytes(
                    auth = bearerAuth,
                    bucket = "avatars",
                    path = filename,
                    body = reqBody
                )
                if (rawRes.isSuccessful) {
                    isUploadSuccess = true
                    usedBucket = "avatars"
                } else {
                    val multiPart = MultipartBody.Part.createFormData("file", filename, reqBody)
                    val multiRes = SupabaseClient.api.uploadStorageFile(
                        auth = bearerAuth,
                        bucket = "avatars",
                        filename = filename,
                        file = multiPart
                    )
                    if (multiRes.isSuccessful) {
                        isUploadSuccess = true
                        usedBucket = "avatars"
                    } else {
                        val repRes = SupabaseClient.api.uploadStorageRawBytes(
                            auth = bearerAuth,
                            bucket = "reports",
                            path = filename,
                            body = reqBody
                        )
                        if (repRes.isSuccessful) {
                            isUploadSuccess = true
                            usedBucket = "reports"
                        }
                    }
                }

                if (isUploadSuccess) {
                    val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
                    val url = if (baseUrl.startsWith("http")) baseUrl else "https://$baseUrl"
                    val directUrl = "$url/storage/v1/object/public/$usedBucket/$filename"
                    val finalUrl = if (usedBucket == "reports") {
                        SupabaseMediaResolver.resolveMediaUrl(directUrl) ?: directUrl
                    } else {
                        directUrl
                    }
                    withContext(Dispatchers.Main) {
                        onUploaded(finalUrl)
                        Toast.makeText(
                            context,
                            if (isAudio) "Clip attached successfully" else "Screenshot attached successfully",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    logVoiceRoomDiagnostic(
                        true,
                        if (isAudio) "VoiceRoomScreen.reportClip" else "VoiceRoomScreen.reportScreenshot",
                        "Failed uploading report evidence",
                        "roomId=$activeRoomId"
                    )
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            if (isAudio) "Failed to upload clip. Please check connection." else "Failed to upload screenshot. Please check connection.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("VoiceRoomScreen", "Report media upload failed", e)
            logVoiceRoomDiagnostic(
                true,
                if (isAudio) "VoiceRoomScreen.reportClip" else "VoiceRoomScreen.reportScreenshot",
                "Exception uploading report evidence",
                "roomId=$activeRoomId",
                e
            )
            withContext(Dispatchers.Main) {
                Toast.makeText(context, ErrorMapper.map(e), Toast.LENGTH_SHORT).show()
            }
        } finally {
            withContext(Dispatchers.Main) {
                onLoadingChange(false)
            }
        }
    }
}

internal fun submitVoiceRoomReport(
    context: Context,
    scope: CoroutineScope,
    activeRoomId: String,
    roomHostId: String?,
    participantsData: List<SupabaseRoomParticipant>,
    category: String,
    additionalDetails: String,
    screenshotUrl: String?,
    shouldBlockToo: Boolean,
    onSubmittingChange: (Boolean) -> Unit,
    onSubmitted: () -> Unit
) {
    onSubmittingChange(true)
    scope.launch(Dispatchers.IO) {
        try {
            val reporterId = SupabaseSessionManager.ensureActiveSession(context)
            val firebaseUid = FirebaseAuth.getInstance().currentUser?.uid
            val hasSession = SupabaseSessionManager.hasValidAuthenticatedSession(context)
            val token = SupabaseSessionManager.getAccessToken(context)
            val jwtSub = SupabaseSessionManager.extractUserIdFromJwt(token)
            val effectiveReporterId = if (SupabaseSessionManager.isValidUuid(jwtSub)) jwtSub!! else (reporterId ?: "")

            Log.d("VoiceRoomReport", "=== Report Submission Diagnostic ===")
            Log.d("VoiceRoomReport", "1. Firebase UID: $firebaseUid")
            Log.d("VoiceRoomReport", "2. Supabase session exists: $hasSession")
            Log.d("VoiceRoomReport", "3. Supabase session user.id: $effectiveReporterId")
            Log.d("VoiceRoomReport", "4. reporter_id being inserted: $effectiveReporterId")
            Log.d("VoiceRoomReport", "5. room_id: $activeRoomId")

            val bearerAuth = SupabaseSessionManager.getAuthenticatedBearerToken(context)
            if (bearerAuth == null || effectiveReporterId.isBlank() || !SupabaseSessionManager.isValidUuid(effectiveReporterId)) {
                Log.e("VoiceRoomReport", "Report blocked: No valid Supabase auth UUID or active JWT available")
                logVoiceRoomDiagnostic(false, "VoiceRoomReport", "Report blocked: missing Supabase auth session", "roomId=$activeRoomId")
                withContext(Dispatchers.Main) {
                    onSubmittingChange(false)
                    Toast.makeText(
                        context,
                        "Authentication error: Active Supabase session required to submit report. Please log in again.",
                        Toast.LENGTH_LONG
                    ).show()
                }
                return@launch
            }

            val details = additionalDetails.trim().ifEmpty { null }
            val targetReportedUserId = roomHostId?.takeIf { it.isNotBlank() && it != effectiveReporterId }
                ?: participantsData.firstOrNull { it.user_id != effectiveReporterId }?.user_id
                ?: roomHostId.orEmpty()

            val reportReq = ReportUserRequest(
                p_reported_user_id = targetReportedUserId,
                p_context_type = "room",
                p_category = category,
                p_reason = details ?: category,
                p_context_id = activeRoomId,
                p_screenshot_url = screenshotUrl
            )
            val res = SupabaseClient.api.reportUser(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = bearerAuth,
                body = reportReq
            )

            if (res.isSuccessful) {
                Log.i("VoiceRoomReport", "Report room persisted successfully: code=${res.code()}")
                if (shouldBlockToo && targetReportedUserId.isNotBlank() && targetReportedUserId != effectiveReporterId) {
                    BlockRepository.blockUser(context, targetReportedUserId)
                }
                VoiceRoomRealtimeManager.broadcastRoomReport(
                    roomId = activeRoomId,
                    reporterId = effectiveReporterId,
                    category = category,
                    reason = category,
                    details = details
                )
                withContext(Dispatchers.Main) {
                    onSubmittingChange(false)
                    onSubmitted()
                    Toast.makeText(context, "Report submitted to moderation team", Toast.LENGTH_SHORT).show()
                }
            } else {
                val errBody = res.errorBody()?.string() ?: res.message()
                Log.e("VoiceRoomReport", "6. Supabase error code=${res.code()}: $errBody")
                logVoiceRoomDiagnostic(res.code() >= 500, "VoiceRoomReport", "Report room HTTP ${res.code()}", "roomId=$activeRoomId, err=$errBody")
                withContext(Dispatchers.Main) {
                    onSubmittingChange(false)
                    Toast.makeText(context, ErrorMapper.mapHttp(res.code(), errBody), Toast.LENGTH_LONG).show()
                }
            }
        } catch (e: Exception) {
            Log.e("VoiceRoomReport", "Report submission exception", e)
            logVoiceRoomDiagnostic(true, "VoiceRoomReport", "Report submission exception", "roomId=$activeRoomId", e)
            withContext(Dispatchers.Main) {
                onSubmittingChange(false)
                Toast.makeText(context, ErrorMapper.map(e), Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoiceRoomReportSheetsHost(
    context: Context,
    scope: CoroutineScope,
    showReportDialog: Boolean,
    showReportSubmittedSheet: Boolean,
    selectedThemeIndex: Int,
    selectedReportReasonIndex: Int,
    onReasonIndexChange: (Int) -> Unit,
    messages: List<ChillRoomMessage>,
    participantsData: List<SupabaseRoomParticipant>,
    supabaseProfiles: List<UserProfile>,
    currentUserId: String,
    roomHostId: String?,
    activeRoomId: String,
    reportScreenshotUrl: String?,
    isUploadingScreenshot: Boolean,
    onAttachScreenshot: () -> Unit,
    onRemoveScreenshot: () -> Unit,
    reportAudioClipUrl: String?,
    isUploadingClip: Boolean,
    onAttachClip: () -> Unit,
    onRemoveClip: () -> Unit,
    reportAdditionalDetails: String,
    onDetailsChange: (String) -> Unit,
    reportBlockHostToo: Boolean,
    onBlockUserTooChange: (Boolean) -> Unit,
    isSubmittingReport: Boolean,
    onSubmittingChange: (Boolean) -> Unit,
    onDismissReport: () -> Unit,
    onReportSubmittedSuccess: () -> Unit,
    onDismissSubmitted: () -> Unit
) {
    if (showReportDialog) {
        val reportSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val currentThemeForReport = roomThemes.getOrElse(selectedThemeIndex) { roomThemes[0] }
        val sheetContainerColor = if (currentThemeForReport.isDark) Color(0xFF0F172A) else Color.White
        val dragHandleColor = if (currentThemeForReport.isDark) Color.White.copy(alpha = 0.25f) else Color(0xFFE2E8F0)

        ModalBottomSheet(
            onDismissRequest = onDismissReport,
            sheetState = reportSheetState,
            containerColor = sheetContainerColor,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 6.dp)
                        .width(44.dp)
                        .height(5.dp)
                        .background(dragHandleColor, CircleShape)
                )
            }
        ) {
            val reportCategories = listOf(
                "Harassment / Abuse",
                "Spam / Promotion",
                "Hate Speech",
                "Sexual / Inappropriate",
                "Dangerous Activity",
                "Other Concerns"
            )
            val showReportBlockHost = !roomHostId.isNullOrBlank() && roomHostId != currentUserId
            ReportRoomBottomSheetContent(
                selectedThemeIndex = selectedThemeIndex,
                selectedReasonIndex = selectedReportReasonIndex,
                onReasonIndexChange = onReasonIndexChange,
                recentMessageCount = messages.takeLast(20).size,
                activeParticipantsCount = participantsData.size,
                screenshotUrl = reportScreenshotUrl,
                isUploadingScreenshot = isUploadingScreenshot,
                onAttachScreenshot = onAttachScreenshot,
                onRemoveScreenshot = onRemoveScreenshot,
                clipUrl = reportAudioClipUrl,
                isUploadingClip = isUploadingClip,
                onAttachClip = onAttachClip,
                onRemoveClip = onRemoveClip,
                additionalDetails = reportAdditionalDetails,
                onDetailsChange = onDetailsChange,
                showBlockUserToo = showReportBlockHost,
                blockUserToo = reportBlockHostToo,
                onBlockUserTooChange = onBlockUserTooChange,
                isSubmitting = isSubmittingReport,
                onDismiss = onDismissReport,
                onSubmit = {
                    val category = reportCategories.getOrElse(selectedReportReasonIndex) { "Other Concerns" }
                    submitVoiceRoomReport(
                        context = context,
                        scope = scope,
                        activeRoomId = activeRoomId,
                        roomHostId = roomHostId,
                        participantsData = participantsData,
                        category = category,
                        additionalDetails = reportAdditionalDetails,
                        screenshotUrl = reportScreenshotUrl,
                        shouldBlockToo = reportBlockHostToo,
                        onSubmittingChange = onSubmittingChange,
                        onSubmitted = onReportSubmittedSuccess
                    )
                }
            )
        }
    }

    if (showReportSubmittedSheet) {
        val submittedSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val currentThemeForSubmitted = roomThemes.getOrElse(selectedThemeIndex) { roomThemes[0] }
        val sheetContainerColor = if (currentThemeForSubmitted.isDark) Color(0xFF0F172A) else Color.White
        val dragHandleColor = if (currentThemeForSubmitted.isDark) Color.White.copy(alpha = 0.25f) else Color(0xFFE2E8F0)

        ModalBottomSheet(
            onDismissRequest = onDismissSubmitted,
            sheetState = submittedSheetState,
            containerColor = sheetContainerColor,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 6.dp)
                        .width(44.dp)
                        .height(5.dp)
                        .background(dragHandleColor, CircleShape)
                )
            }
        ) {
            ReportSubmittedBottomSheetContent(
                selectedThemeIndex = selectedThemeIndex,
                onDismiss = onDismissSubmitted
            )
        }
    }
}

internal fun buildYeetalkDrawerTalkers(
    hostSeat: ChillRoomSpeaker,
    speakerSeats: List<ChillRoomSpeaker>,
    supabaseProfiles: List<UserProfile>,
    voiceProfilesState: Map<String, com.example.realtime.CachedVoiceProfile>
): List<YeetalkDrawerParticipant> {
    return (listOf(hostSeat) + speakerSeats).distinctBy { it.userId.ifBlank { it.name } }.map { sp ->
        val pProfile = supabaseProfiles.find { it.uid == sp.userId }
        val cachedProf = voiceProfilesState[sp.userId] ?: VoiceRoomProfileManager.getCachedProfile(sp.userId)
        val nativeList = pProfile?.nativeLanguage?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
            ?: cachedProf?.nativeLanguages
            ?: emptyList()
        val learningList = pProfile?.learningLanguage?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
            ?: cachedProf?.learningLanguages
            ?: emptyList()
        val lvl = if (sp.userId.isNotBlank()) {
            LevelRepository.getCachedLevel(sp.userId)?.level ?: 1
        } else 1
        YeetalkDrawerParticipant(
            userId = sp.userId,
            name = sp.name,
            avatarUrl = sp.imageUrl,
            countryCode = sp.flagCode,
            level = lvl,
            isHost = sp.isHost,
            isSpeaker = true,
            isMuted = sp.isMuted,
            nativeLanguages = nativeList,
            learningLanguages = learningList
        )
    }
}

internal fun buildYeetalkDrawerAudience(
    participantsData: List<SupabaseRoomParticipant>,
    supabaseProfiles: List<UserProfile>,
    voiceProfilesState: Map<String, com.example.realtime.CachedVoiceProfile>,
    roomHostId: String?,
    blockedUserIds: Set<String>,
    currentUserId: String,
    currentUserProfile: UserProfile?
): List<YeetalkDrawerParticipant> {
    return participantsData.filter { p ->
        val isHost = (p.role == "host") || (p.user_id == roomHostId)
        !isHost && p.role != "speaker" && !blockedUserIds.contains(p.user_id)
    }.map { p ->
        val pProfile = supabaseProfiles.find { it.uid == p.user_id }
        val cachedProf = voiceProfilesState[p.user_id] ?: VoiceRoomProfileManager.getCachedProfile(p.user_id)
        val snippet = VoiceRoomRealtimeManager.getUserSnippet(p.user_id)
        val name = pProfile?.displayName?.ifBlank { null }
            ?: pProfile?.username?.ifBlank { null }
            ?: cachedProf?.name?.ifBlank { null }
            ?: snippet?.name?.ifBlank { null }
            ?: if (p.user_id == currentUserId) (currentUserProfile?.displayName?.ifBlank { null } ?: currentUserProfile?.username?.ifBlank { null } ?: "Me") else "Listener"
        val avatar = pProfile?.avatar?.ifBlank { null }
            ?: cachedProf?.avatar?.ifBlank { null }
            ?: snippet?.avatar?.ifBlank { null }
            ?: "https://images.unsplash.com/photo-1517841905240-472988babdf9?w=400"
        val flag = pProfile?.countryCode?.ifBlank { null }
            ?: cachedProf?.countryCode
            ?: snippet?.countryCode
            ?: "in"
        val nativeList = pProfile?.nativeLanguage?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
            ?: cachedProf?.nativeLanguages
            ?: emptyList()
        val learningList = pProfile?.learningLanguage?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
            ?: cachedProf?.learningLanguages
            ?: emptyList()
        val lvl = if (p.user_id.isNotBlank()) {
            LevelRepository.getCachedLevel(p.user_id)?.level ?: 1
        } else 1
        YeetalkDrawerParticipant(
            userId = p.user_id,
            name = name,
            avatarUrl = avatar,
            countryCode = flag,
            level = lvl,
            isHost = false,
            isSpeaker = false,
            isMuted = true,
            nativeLanguages = nativeList,
            learningLanguages = learningList
        )
    }
}
