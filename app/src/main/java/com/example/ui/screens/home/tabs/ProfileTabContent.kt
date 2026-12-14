package com.example.ui.screens.home.tabs

import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.AuthViewModel
import com.example.BuildConfig
import com.example.GiftTransactionItem
import com.example.ModerationManager
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.UserProfile
import com.example.gifting.AnimatedGiftMedia
import com.example.gifting.CuteCoinIcon
import com.example.gifting.GiftManager
import com.example.repository.MomentsRepository
import com.example.ui.components.CircleFlag
import com.example.ui.components.DynamicHobbyChip
import com.example.ui.components.LanguageItem
import com.example.ui.components.LanguageResolver
import com.example.ui.components.MultiLanguageExchangeCard
import com.example.ui.components.PresetAvatarList
import com.example.ui.theme.minimalAmbientBackground
import com.example.ui.components.ProfileBadgesRow
import com.example.ui.components.MomentsV2FeedViewerDialog
import com.example.ui.components.toFallbackMomentDto
import com.example.ui.components.SoftBlockIcon
import com.example.ui.components.Soft3DCloudIcon
import com.example.ui.components.resolveAvatarModel
import com.example.ui.screens.*
import com.example.ui.screens.profile.ChatBackupScreen
import com.example.ui.screens.home.dialogs.BlockedUsersBottomSheet
import com.example.ui.screens.home.dialogs.ModerationReviewDialog
import com.example.ui.screens.home.models.DarkText
import com.example.ui.screens.profile.EditProfileScreen
import com.example.ui.screens.home.models.GraySubtitle
import com.example.ui.theme.GoldAccent
import com.example.ui.screens.profile.SettingsScreen
import com.example.ui.screens.store.CoinStoreScreen
import com.example.data.SelfProfileCachePayload
import com.example.ui.components.AppNetworkManager
import com.example.ui.components.FriendlyErrorRetryCard
import com.example.ui.components.ProfileSkeleton
import com.example.ui.components.ShimmerBox
import com.example.ui.theme.LocalFunkyColors
import com.example.util.ErrorMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ProfileTabContent(
    currentUserProfile: UserProfile,
    onLogoutClick: () -> Unit,
    viewModel: AuthViewModel? = null,
    onOpenSupportChat: (reportId: String?) -> Unit = {},
    onOpenHelpSupport: () -> Unit = {},
    onOpenFeedbackHub: (initialKind: String?) -> Unit = {},
    onDeleteAccountClick: () -> Unit = {},
    onOverlayVisibilityChange: (Boolean) -> Unit = {},
    onOpenStoryViewer: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    var selectedMainTab by remember { mutableStateOf(0) } // 0 = About Me, 1 = Feed
    var selectedFeedTab by remember { mutableStateOf(0) } // 0 = Grid, 1 = Video, 2 = Tagged
    var activeFullPost by remember { mutableStateOf<FeedPost?>(null) }
    var isFollowing by remember { mutableStateOf(false) }

    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showModerationDialog by remember { mutableStateOf(false) }
    var showBlockedUsersSheet by remember { mutableStateOf(false) }
    var showBlockedGroupsSheet by remember { mutableStateOf(false) }
    var showChatBackupScreen by remember { mutableStateOf(false) }
    var showChatAppearanceSheet by remember { mutableStateOf(false) }
    var showThemeStoreSheet by remember { mutableStateOf(false) }
    var showCoinStoreScreen by remember { mutableStateOf(false) }
    var showChatKitGalleryDebug by remember { mutableStateOf(false) }
    var showSettingsScreen by remember { mutableStateOf(false) }
    var settingsInitialTab by remember { mutableIntStateOf(0) }
    var showSavedMomentsScreen by remember { mutableStateOf(false) }
    var showLoggedInDevicesScreen by remember { mutableStateOf(false) }
    var showBadgesScreen by remember { mutableStateOf(false) }
    var showMysteryChestScreen by remember { mutableStateOf(false) }
    var showLanguagePassScreen by remember { mutableStateOf(false) }
    var showInviteFriendsScreen by remember { mutableStateOf(false) }
    var isAdmin by remember { mutableStateOf(false) }
    val isModernProfile = com.example.ui.theme.LocalUiExperiments.current.useModernProfile

    var activeFollowerUserId by remember { mutableStateOf<String?>(null) }
    var activeFollowersMode by remember { mutableStateOf(true) } // true = followers, false = following
    var activeClickedProfile by remember { mutableStateOf<com.example.DiscoverableProfile?>(null) }
    var localStoryAuthorUid by remember { mutableStateOf<String?>(null) }
    val storyAuthors by com.example.stories.StoriesNotesRepository.authors.collectAsState()

    val anyOverlayOpen = showEditProfileDialog ||
        showSettingsScreen ||
        showSavedMomentsScreen ||
        showLoggedInDevicesScreen ||
        showBadgesScreen ||
        showMysteryChestScreen ||
        showLanguagePassScreen ||
        showInviteFriendsScreen ||
        showModerationDialog ||
        showBlockedUsersSheet ||
        showBlockedGroupsSheet ||
        showChatBackupScreen ||
        showChatAppearanceSheet ||
        showThemeStoreSheet ||
        showCoinStoreScreen ||
        showChatKitGalleryDebug ||
        activeFullPost != null ||
        activeFollowerUserId != null ||
        activeClickedProfile != null ||
        localStoryAuthorUid != null

    LaunchedEffect(anyOverlayOpen) {
        onOverlayVisibilityChange(anyOverlayOpen)
    }

    DisposableEffect(Unit) {
        onDispose { onOverlayVisibilityChange(false) }
    }

    val userId = currentUserProfile.uid
    val isNetworkOnline by AppNetworkManager.isOnline.collectAsState()
    val prefs = remember { context.getSharedPreferences("funky_talk_prefs", android.content.Context.MODE_PRIVATE) }
    val supaUid = remember(userId) { com.example.SupabaseSessionManager.getUserId(context) ?: userId }
    val cachedSelfProfile = remember(userId) { SelfProfileLoader.loadCached(context) }
    val cachedPayload = cachedSelfProfile?.payload
    var existingPayload by remember(userId) { mutableStateOf<SelfProfileCachePayload?>(cachedPayload) }

    val savedBio = remember(userId) { prefs.getString("profile_bio_${userId}", null) }
    val savedCity = remember(userId) { prefs.getString("profile_city_${userId}", null) }
    val savedAge = remember(userId) { prefs.getInt("profile_age_${userId}", 0).takeIf { it > 0 } }
    val savedNativeLang = remember(userId, supaUid) {
        prefs.getString("profile_native_lang_${userId}", null)
            ?: (if (supaUid != userId) prefs.getString("profile_native_lang_${supaUid}", null) else null)
    }
    val savedLearningLang = remember(userId, supaUid) {
        prefs.getString("profile_learning_lang_${userId}", null)
            ?: (if (supaUid != userId) prefs.getString("profile_learning_lang_${supaUid}", null) else null)
    }
    val savedCover = remember(userId, supaUid) {
        prefs.getString("profile_cover_${userId}", null)
            ?: (if (supaUid != userId) prefs.getString("profile_cover_${supaUid}", null) else null)
    }

    var currentProfileName by remember(userId) {
        mutableStateOf(
            cachedPayload?.displayName?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.displayName?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.username?.takeIf { it.isNotBlank() }
                ?: "FunkyTalk User"
        )
    }
    var currentUsername by remember(userId) {
        mutableStateOf(
            cachedPayload?.username?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.username?.takeIf { it.isNotBlank() }
                ?: "user"
        )
    }
    var currentAvatarUrl by remember(userId) {
        mutableStateOf(
            cachedPayload?.avatarUrl?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.avatar.orEmpty()
        )
    }
    var currentCoverUrl by remember(userId) {
        mutableStateOf(
            cachedPayload?.coverUrl?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.coverUrl?.takeIf { it.isNotBlank() }
                ?: savedCover.orEmpty()
        )
    }
    var currentBio by remember(userId) {
        mutableStateOf(
            cachedPayload?.bio?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.bio?.takeIf { it.isNotBlank() }
                ?: savedBio.orEmpty()
        )
    }
    var currentCountry by remember(userId) {
        mutableStateOf(
            cachedPayload?.country?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.country.orEmpty()
        )
    }
    var currentCountryCode by remember(userId) {
        mutableStateOf(
            cachedPayload?.countryCode?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.countryCode.orEmpty()
        )
    }
    var currentCity by remember(userId) {
        mutableStateOf(
            cachedPayload?.city?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.city
                ?: savedCity.orEmpty()
        )
    }
    var currentAge by remember(userId) {
        mutableStateOf(
            cachedPayload?.age?.takeIf { it > 0 }
                ?: currentUserProfile.age?.takeIf { it > 0 }
                ?: savedAge
                ?: 0
        )
    }
    var currentGender by remember(userId) {
        mutableStateOf(
            cachedPayload?.gender?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.gender.orEmpty()
        )
    }
    var currentNativeLanguage by remember(userId) {
        mutableStateOf(
            cachedPayload?.nativeLanguage?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.nativeLanguage?.takeIf { it.isNotBlank() }
                ?: savedNativeLang.orEmpty()
        )
    }
    var currentLearningLanguage by remember(userId) {
        mutableStateOf(
            cachedPayload?.learningLanguage?.takeIf { it.isNotBlank() }
                ?: currentUserProfile.learningLanguage?.takeIf { it.isNotBlank() }
                ?: savedLearningLang.orEmpty()
        )
    }
    var isVerified by remember(userId) {
        mutableStateOf(cachedPayload?.isVerified ?: currentUserProfile.isEmailVerified)
    }
    var isOnline by remember(userId) { mutableStateOf(cachedPayload?.isOnline ?: true) }
    var postsCount by remember(userId) { mutableStateOf(cachedPayload?.postsCount ?: 0) }
    var followersCount by remember(userId) { mutableStateOf(cachedPayload?.followersCount ?: 0) }
    var followingCount by remember(userId) { mutableStateOf(cachedPayload?.followingCount ?: 0) }
    var currentJoinedText by remember(userId) {
        mutableStateOf(cachedPayload?.joinedText ?: "Joined recently")
    }

    var hasProfileContent by remember(userId) {
        mutableStateOf(
            cachedPayload != null ||
                ((!currentUserProfile.displayName.isNullOrBlank() || !currentUserProfile.username.isNullOrBlank()) &&
                    currentUserProfile.uid != "guest")
        )
    }
    var isProfileLoading by remember(userId) { mutableStateOf(!hasProfileContent) }
    var profileError by remember(userId) { mutableStateOf<String?>(null) }
    var profileRetryTrigger by remember { mutableIntStateOf(0) }

    val supportUnread by com.example.SupportChatManager.unreadCount.collectAsState()
    val feedbackUpdates by com.example.repository.FeedbackRepository.myUpdatesCount.collectAsState()
    val helpTotalBadge = supportUnread + feedbackUpdates

    val momentsList = remember(userId) {
        mutableStateListOf<FeedPost>().apply {
            cachedSelfProfile?.posts?.let(::addAll)
        }
    }
    var isMomentsLoading by remember { mutableStateOf(false) }

    val walletBalance by GiftManager.walletBalance.collectAsState()
    val gamificationStatus by com.example.repository.GamificationRepository.myStatus.collectAsState()
    val chestsState by com.example.repository.AchievementsChestReferralRepository.chestsState.collectAsState()
    val step2Badges by com.example.repository.AchievementsChestReferralRepository.badges.collectAsState()
    val languagePassState by com.example.repository.MissionsAndPassRepository.passState.collectAsState()
    val giftsReceived = remember(userId) {
        mutableStateListOf<GiftTransactionItem>().apply {
            cachedPayload?.gifts?.let(::addAll)
        }
    }
    val userBadges = remember(userId) {
        mutableStateListOf<com.example.ProfileBadge>().apply {
            cachedPayload?.badges?.let(::addAll)
        }
    }
    var isGiftsLoading by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()

    val applyFetchResult: (SelfProfileFetchResult) -> Unit = { res ->
        val p = res.payload
        existingPayload = p
        currentProfileName = p.displayName
        currentUsername = p.username
        currentAvatarUrl = p.avatarUrl
        currentCoverUrl = p.coverUrl
        currentBio = p.bio
        currentCountry = p.country
        currentCountryCode = p.countryCode
        currentCity = p.city
        currentAge = p.age
        currentGender = p.gender
        currentNativeLanguage = p.nativeLanguage
        currentLearningLanguage = p.learningLanguage
        isVerified = p.isVerified
        isOnline = p.isOnline
        currentJoinedText = p.joinedText
        postsCount = p.postsCount
        followersCount = p.followersCount
        followingCount = p.followingCount
        userBadges.clear()
        userBadges.addAll(p.badges)
        giftsReceived.clear()
        giftsReceived.addAll(p.gifts)
        momentsList.clear()
        momentsList.addAll(res.posts)
        hasProfileContent = true
        profileError = null
    }

    // Keep locally-held state synced when currentUserProfile prop updates from parent
    LaunchedEffect(currentUserProfile.avatar) {
        if (!currentUserProfile.avatar.isNullOrBlank()) {
            currentAvatarUrl = currentUserProfile.avatar
        }
    }
    LaunchedEffect(currentUserProfile.coverUrl) {
        if (!currentUserProfile.coverUrl.isNullOrBlank()) {
            currentCoverUrl = currentUserProfile.coverUrl.orEmpty()
        }
    }
    LaunchedEffect(currentUserProfile.displayName) {
        if (!currentUserProfile.displayName.isNullOrBlank()) {
            currentProfileName = currentUserProfile.displayName
        }
    }
    LaunchedEffect(currentUserProfile.username) {
        if (!currentUserProfile.username.isNullOrBlank()) {
            currentUsername = currentUserProfile.username
        }
    }

    val refreshUserMoments: suspend () -> Unit = {
        try {
            if (momentsList.isEmpty()) isMomentsLoading = true
            com.example.util.withLoadingTimeout {
                MomentsRepository.getUserMoments(context, userId = null, limit = 20, offset = 0)
            }.onSuccess { moments ->
                momentsList.clear()
                momentsList.addAll(moments.map { it.toFeedPost() })
                postsCount = momentsList.size
            }.onFailure { err ->
                android.util.Log.e("ProfileTabContent", "Error loading moments: ${ErrorMapper.map(err)}")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            android.util.Log.e("ProfileTabContent", "Error loading moments", t)
        } finally {
            isMomentsLoading = false
        }
    }

    LaunchedEffect(selectedMainTab) {
        if (selectedMainTab == 1) {
            refreshUserMoments()
        }
    }

    val refreshProfileData: suspend () -> Unit = {
        try {
            SelfProfileLoader.fetchParallel(
                context = context,
                userId = userId,
                fallbackProfile = currentUserProfile,
                existingPayload = existingPayload
            ).onSuccess { res ->
                applyFetchResult(res)
            }.onFailure { err ->
                if (!hasProfileContent) {
                    profileError = ErrorMapper.map(err)
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            android.util.Log.w("ProfileTabContent", "Profile refresh failed: ${t.javaClass.simpleName}")
        }
    }

    LaunchedEffect(userId, profileRetryTrigger) {
        if (userId.isBlank()) {
            isProfileLoading = false
            return@LaunchedEffect
        }
        if (!hasProfileContent) {
            isProfileLoading = true
            profileError = null
        }
        try {
            coroutineScope {
                val adminJob = async {
                    runCatching { ModerationManager.checkIsAdmin(context) }.getOrDefault(false)
                }
                val walletJob = async { runCatching { GiftManager.refreshWallet(context) } }
                val catalogJob = async { runCatching { GiftManager.fetchCatalog(context) } }
                val feedbackJob = async {
                    runCatching { com.example.repository.FeedbackRepository.refreshMyUpdatesCount(context) }
                }
                val gamificationJob = async {
                    runCatching { com.example.repository.GamificationRepository.refreshMyGamification(context) }
                    runCatching { com.example.repository.AchievementsChestReferralRepository.refreshMyChests(context) }
                    runCatching { com.example.repository.AchievementsChestReferralRepository.refreshMyBadges(context) }
                    runCatching { com.example.repository.AchievementsChestReferralRepository.refreshMyReferral(context) }
                    runCatching { com.example.repository.MissionsAndPassRepository.refreshLanguagePass(context) }
                }
                val cosmeticsJob = async {
                    val effectiveCosmeticsUid = SupabaseSessionManager.getUserId(context)
                        ?.takeIf { it.isNotBlank() } ?: userId
                    runCatching {
                        com.example.store.CosmeticsManager.refreshMyCosmetics(context, effectiveCosmeticsUid)
                        com.example.store.CosmeticsManager.batchFetchUserCosmetics(context, listOf(effectiveCosmeticsUid))
                    }
                }
                val profileJob = async {
                    SelfProfileLoader.fetchParallel(
                        context = context,
                        userId = userId,
                        fallbackProfile = currentUserProfile,
                        existingPayload = existingPayload
                    )
                }

                isAdmin = adminJob.await()
                profileJob.await()
                    .onSuccess { applyFetchResult(it) }
                    .onFailure { err ->
                        if (!hasProfileContent) {
                            profileError = ErrorMapper.map(err)
                        }
                    }
                walletJob.await()
                catalogJob.await()
                feedbackJob.await()
                gamificationJob.await()
                cosmeticsJob.await()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!hasProfileContent) {
                profileError = ErrorMapper.map(t)
            }
        } finally {
            isProfileLoading = false
        }
    }

    val profileDisplayName = currentProfileName
    val profileUsername = currentUsername
    val profileAvatar = currentAvatarUrl
    val profileCover = currentCoverUrl.ifBlank { "https://images.unsplash.com/photo-1517245386807-bb43f82c33c4?w=800" }
    val profileCountryCode = currentCountryCode
    val profileCountry = currentCountry
    val profileCity = remember(currentCity, profileCountry) {
        when {
            currentCity.isNotBlank() && profileCountry.isNotBlank() -> {
                if (profileCountry.contains(currentCity, ignoreCase = true)) profileCountry
                else "$currentCity, $profileCountry"
            }
            currentCity.isNotBlank() -> currentCity
            profileCountry.isNotBlank() -> profileCountry
            else -> "Location not set"
        }
    }
    val profileAge = if (currentAge > 0) currentAge.toString() else "Not set"
    val profileGender = currentGender.ifBlank { "Not set" }

    // Multi-language parsing (supports up to 3 stacked flags)
    val parsedNative = remember(currentNativeLanguage, profileCountryCode) {
        LanguageResolver.parseLanguages(
            currentNativeLanguage,
            listOf(LanguageItem("Hindi", "HI", "in"), LanguageItem("English", "EN", "us"), LanguageItem("Marathi", "MR", "in"))
        )
    }

    val parsedLearning = remember(currentLearningLanguage) {
        LanguageResolver.parseLanguages(
            currentLearningLanguage,
            listOf(LanguageItem("Chinese", "ZH", "cn"), LanguageItem("Korean", "KO", "kr"), LanguageItem("Japanese", "JA", "jp"))
        )
    }

    val userHobbies = remember(currentUserProfile.hobbies) {
        if (currentUserProfile.hobbies.isNotEmpty()) currentUserProfile.hobbies
        else listOf("Music", "Photography", "Travel", "K-Drama", "Food", "Movies", "Gaming", "Yoga")
    }

    val profileBio = currentBio.ifBlank { "No bio added yet." }

    val displayedPosts by remember {
        derivedStateOf {
            when (selectedFeedTab) {
                1 -> momentsList.filter { it.isVideo }
                2 -> momentsList.toList()
                else -> momentsList.toList()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (funkyColors.isMinimalGradient) Modifier.minimalAmbientBackground(funkyColors)
                else Modifier.background(funkyColors.bg)
            )
    ) {
        if (isProfileLoading && !hasProfileContent) {
            ProfileSkeleton()
        } else if (profileError != null && !hasProfileContent) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                FriendlyErrorRetryCard(
                    message = profileError!!,
                    onRetry = { profileRetryTrigger++ },
                    isOnline = isNetworkOnline,
                    testTagPrefix = "profile"
                )
            }
        } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(if (funkyColors.isMinimalGradient) Color.Transparent else funkyColors.bg),
            contentPadding = PaddingValues(bottom = 90.dp)
        ) {
            // -----------------------------------------------------------------
            // 1. COVER PHOTO & FLOATING ACTION BUTTONS (Share, Menu)
            // -----------------------------------------------------------------
            item {
                val myUid = remember(userId) {
                    SupabaseSessionManager.getUserId(context)?.takeIf { it.isNotBlank() } ?: userId
                }
                val myCosmetics by com.example.store.CosmeticsManager.myCosmetics.collectAsState()
                val userCosmeticsMap by com.example.store.CosmeticsManager.userCosmeticsMap.collectAsState()
                val ownFrameConfig = remember(myUid, myCosmetics, userCosmeticsMap) {
                    val row = userCosmeticsMap[myUid]
                        ?: com.example.store.CosmeticsManager.getCachedCosmetics(myUid)
                        ?: myCosmetics
                    row?.avatar_frame?.config?.let {
                        runCatching { com.example.store.CosmeticsConfigParser.parseAvatarFrame(it) }.getOrNull()
                    }
                }
                val contentMargin = 16.dp
                val avatarPhotoSize = com.example.ui.components.FramedAvatar.PROFILE_AVATAR_SIZE
                val avatarOuterSize = com.example.ui.components.FramedAvatar.outerSize(avatarPhotoSize, ownFrameConfig)
                val ownStoryAuthor = remember(storyAuthors, myUid, userId) {
                    storyAuthors.firstOrNull {
                        (it.uid == myUid || it.uid == userId) && it.items.isNotEmpty()
                    }
                }
                val hasActiveStory = ownStoryAuthor != null
                val storyRingPadding = if (hasActiveStory) 5.dp else 0.dp
                val ringBoxSize = avatarOuterSize + storyRingPadding * 2
                val coverHeight = if (isModernProfile) 152.dp else 185.dp
                val headerBoxHeight = coverHeight + ringBoxSize * 0.60f

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(headerBoxHeight)
                ) {
                    // Sunset / City Cover Image with smooth gradient blend into bg
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(coverHeight)
                            .align(Alignment.TopStart)
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(profileCover)
                                .crossfade(true)
                                .build(),
                            contentDescription = "Cover Image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(88.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, funkyColors.bg)
                                    )
                                )
                        )
                    }

                    // Circular Avatar with Frame & Bottom-End Photo-Anchored Country Flag + optional outside story ring
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = contentMargin)
                            .size(ringBoxSize)
                            .then(
                                if (hasActiveStory) {
                                    Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            val uid = ownStoryAuthor!!.uid
                                            if (onOpenStoryViewer != null) {
                                                onOpenStoryViewer(uid)
                                            } else {
                                                localStoryAuthorUid = uid
                                            }
                                        }
                                        .testTag("profile_avatar_story_trigger")
                                } else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (hasActiveStory) {
                            val allSeen = ownStoryAuthor?.allSeen == true
                            Canvas(modifier = Modifier.matchParentSize()) {
                                val strokePx = 3.dp.toPx()
                                val ringBrush: Brush = if (allSeen) {
                                    SolidColor(com.example.ui.stories.StoryStyle.seenRing)
                                } else {
                                    Brush.sweepGradient(
                                        listOf(
                                            com.example.ui.stories.StoryStyle.lime,
                                            com.example.ui.stories.StoryStyle.orange,
                                            com.example.ui.stories.StoryStyle.lime
                                        )
                                    )
                                }
                                drawCircle(
                                    brush = ringBrush,
                                    radius = size.minDimension / 2f - strokePx / 2f,
                                    style = Stroke(width = strokePx)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier.padding(storyRingPadding),
                            contentAlignment = Alignment.Center
                        ) {
                            com.example.ui.components.PresenceAvatar(
                                avatarUrl = resolveAvatarModel(profileAvatar)?.toString(),
                                size = avatarPhotoSize,
                                isSpeaking = false,
                                isOnline = true,
                                countryCode = profileCountryCode,
                                userId = myUid,
                                frameConfig = ownFrameConfig,
                                showFlagBadge = true,
                                enableFrameAnimation = true,
                                reserveOuterSpace = true
                            )
                        }
                    }

                    localStoryAuthorUid?.let { uid ->
                        com.example.ui.screens.stories.StoryViewerDialogHost(
                            authors = storyAuthors,
                            initialAuthorUid = uid,
                            currentUserId = myUid,
                            onDismiss = { localStoryAuthorUid = null }
                        )
                    }

                    // Floating Frosted Round Actions (Labs, Share & Settings Menu) (Top Right)
                    val actionBtnShape = if (isModernProfile) RoundedCornerShape(12.dp) else CircleShape
                    Row(
                        modifier = Modifier
                            .padding(end = contentMargin, top = 12.dp)
                            .align(Alignment.TopEnd),
                        horizontalArrangement = Arrangement.spacedBy(if (isModernProfile) 4.dp else 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Quick Experiments / Labs pill when Modern Profile is active
                        if (isModernProfile) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        settingsInitialTab = 1
                                        showSettingsScreen = true
                                    }
                                    .testTag("profile_experiments_pill_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = funkyColors.glassSurfaceColor(),
                                    border = BorderStroke(0.8.dp, funkyColors.line),
                                    shadowElevation = 0.dp
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.5.dp)
                                                .clip(CircleShape)
                                                .background(funkyColors.accentBrush())
                                        )
                                        Text(
                                            text = "Labs",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = funkyColors.ink
                                        )
                                    }
                                }
                            }
                        }

                        // Share Button
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(actionBtnShape)
                                .clickable {
                                    Toast.makeText(context, "Profile link copied to clipboard!", Toast.LENGTH_SHORT).show()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (isModernProfile) 38.dp else 46.dp)
                                    .then(
                                        if (isModernProfile) Modifier
                                        else Modifier.shadow(elevation = 6.dp, shape = actionBtnShape)
                                    )
                                    .clip(actionBtnShape)
                                    .background(
                                        if (isModernProfile) funkyColors.glassSurfaceColor() else funkyColors.surface.copy(alpha = 0.88f),
                                        actionBtnShape
                                    )
                                    .border(
                                        0.8.dp,
                                        if (isModernProfile) funkyColors.line else Color.White.copy(alpha = 0.45f),
                                        actionBtnShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                ProfileShareIcon(modifier = Modifier.size(16.dp), color = funkyColors.ink)
                            }
                        }

                        // Three Dots Menu Button (opens full-screen SettingsScreen)
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(actionBtnShape)
                                .clickable {
                                    settingsInitialTab = 0
                                    showSettingsScreen = true
                                }
                                .testTag("profile_more_options_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (isModernProfile) 38.dp else 46.dp)
                                    .then(
                                        if (isModernProfile) Modifier
                                        else Modifier.shadow(elevation = 6.dp, shape = actionBtnShape)
                                    )
                                    .clip(actionBtnShape)
                                    .background(
                                        if (isModernProfile) funkyColors.glassSurfaceColor() else funkyColors.surface.copy(alpha = 0.88f),
                                        actionBtnShape
                                    )
                                    .border(
                                        0.8.dp,
                                        if (isModernProfile) funkyColors.line else Color.White.copy(alpha = 0.45f),
                                        actionBtnShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                ProfileMoreDotsIcon(modifier = Modifier.size(16.dp), color = funkyColors.ink)
                            }
                        }
                    }
                }
            }

            // -----------------------------------------------------------------
            // 2. USER HEADER & STATS CONTAINER
            // -----------------------------------------------------------------
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Spacer(modifier = Modifier.height(8.dp))

                    // Row: Name, Verified Tick, and "Online" Pill Badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val myUid = SupabaseSessionManager.getUserId(context)
                        com.example.store.DecoratedUserName(
                            userId = myUid,
                            name = profileDisplayName,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            defaultColor = funkyColors.ink
                        )

                        // Blue Verified Badge (Custom Canvas Drawn)
                        if (isVerified) {
                            ProfileVerifiedBadge(modifier = Modifier.size(18.dp))
                        }

                        // Profile Badges (e.g. Founder, Early Adopter, etc.)
                        if (userBadges.isNotEmpty()) {
                            ProfileBadgesRow(badges = userBadges, badgeSize = 20.dp)
                        }

                        // Green "Online" Status Pill
                        Box(
                            modifier = Modifier
                                .background(
                                    if (funkyColors.isDark) Color(0xFF143523) else Color(0xFFEBFDF2),
                                    RoundedCornerShape(100.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(Color(0xFF16A34A), CircleShape)
                                )
                                Text(
                                    text = "Online",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF22C55E)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    // Handle + level title
                    val ownLevelInfo = gamificationStatus
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "@${profileUsername.ifBlank { "user" }}",
                            fontSize = 13.sp,
                            color = funkyColors.mute,
                            fontWeight = FontWeight.Medium
                        )
                        if (ownLevelInfo != null) {
                            Text(
                                text = "· Lv ${ownLevelInfo.level} ${ownLevelInfo.title}",
                                fontSize = 12.5.sp,
                                color = funkyColors.mute,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Location & Join Date Row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ProfileLocationPinIcon(modifier = Modifier.size(13.dp), color = funkyColors.mute)
                            Text(
                                text = profileCity,
                                fontSize = 12.sp,
                                color = funkyColors.mute,
                                fontWeight = FontWeight.Normal
                            )
                        }

                        Text(
                            text = "·",
                            fontSize = 14.sp,
                            color = funkyColors.mute,
                            fontWeight = FontWeight.Bold
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ProfileCalendarIcon(modifier = Modifier.size(13.dp), color = funkyColors.mute)
                            Text(
                                text = currentJoinedText,
                                fontSize = 12.sp,
                                color = funkyColors.mute,
                                fontWeight = FontWeight.Normal
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // ---------------------------------------------------------
                    // 3. ELEVATED STATS CARD (Posts | Followers | Following)
                    // ---------------------------------------------------------
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(if (isModernProfile) 18.dp else 22.dp),
                        color = if (isModernProfile) funkyColors.glassSurfaceColor() else funkyColors.surface,
                        border = BorderStroke(1.dp, funkyColors.line),
                        shadowElevation = if (isModernProfile) 0.dp else 3.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatItemExact(count = postsCount.toString(), label = "Posts", modifier = Modifier.weight(1f))
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(28.dp)
                                    .background(funkyColors.line)
                            )
                            StatItemExact(
                                count = followersCount.toString(),
                                label = "Followers",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    activeFollowerUserId = userId
                                    activeFollowersMode = true
                                }
                            )
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(28.dp)
                                    .background(funkyColors.line)
                            )
                            StatItemExact(
                                count = followingCount.toString(),
                                label = "Following",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    activeFollowerUserId = userId
                                    activeFollowersMode = false
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // ---------------------------------------------------------
                    // 4. ACTION BUTTONS: "Say Hi" & "Edit Profile"
                    // ---------------------------------------------------------
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Glossy Mango Gradient Button: Say Hi
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .shadow(if (isNetworkOnline) 4.dp else 0.dp, RoundedCornerShape(100.dp))
                                .clip(RoundedCornerShape(100.dp))
                                .background(
                                    if (isNetworkOnline) {
                                        if (isModernProfile || funkyColors.isMinimalGradient) {
                                            funkyColors.accentBrush()
                                        } else {
                                            Brush.horizontalGradient(listOf(Color(0xFFFFD54F), funkyColors.mango))
                                        }
                                    } else {
                                        Brush.horizontalGradient(listOf(funkyColors.soft, funkyColors.soft))
                                    }
                                )
                                .clickable {
                                    if (!isNetworkOnline) {
                                        Toast.makeText(
                                            context,
                                            "You're offline. Connect to the internet to say hi.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        Toast.makeText(context, "Sent a friendly wave!", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .testTag("profile_say_hi_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ProfileWavingHandIcon(
                                    modifier = Modifier.size(18.dp),
                                    color = if (isNetworkOnline) funkyColors.onMango else funkyColors.mute
                                )
                                Text(
                                    text = "Say Hi",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isNetworkOnline) funkyColors.onMango else funkyColors.mute
                                )
                            }
                        }

                        // Outlined Pill Button: Edit Profile
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(100.dp))
                                .background(funkyColors.surface, RoundedCornerShape(100.dp))
                                .border(
                                    width = 1.dp,
                                    color = funkyColors.line,
                                    shape = RoundedCornerShape(100.dp)
                                )
                                .clickable { showEditProfileDialog = true }
                                .testTag("profile_edit_follow_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ProfileAddPersonIcon(
                                    modifier = Modifier.size(18.dp),
                                    color = funkyColors.ink
                                )
                                Text(
                                    text = "Edit Profile",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = funkyColors.ink
                                )
                            }
                        }
                    }

                    gamificationStatus?.let { status ->
                        Spacer(modifier = Modifier.height(12.dp))
                        com.example.ui.components.ProfileLevelCard(status = status)
                    }

                    if (languagePassState?.active == true) {
                        Spacer(modifier = Modifier.height(10.dp))
                        com.example.ui.screens.gamification.LanguagePassEntryCard(
                            passState = languagePassState,
                            onClick = { showLanguagePassScreen = true },
                            horizontalPadding = false
                        )
                    }

                    if (chestsState.unopenedCount > 0) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(if (isModernProfile) 16.dp else 18.dp))
                                .clickable { showMysteryChestScreen = true }
                                .testTag("profile_mystery_chest_card"),
                            shape = RoundedCornerShape(if (isModernProfile) 16.dp else 18.dp),
                            color = if (isModernProfile) funkyColors.glassSurfaceColor() else funkyColors.surface,
                            border = BorderStroke(
                                1.dp,
                                if (isModernProfile) funkyColors.line else funkyColors.mango.copy(alpha = 0.5f)
                            ),
                            shadowElevation = if (isModernProfile) 0.dp else 1.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(funkyColors.mango.copy(alpha = if (funkyColors.isDark) 0.14f else 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        com.example.ui.components.SoftGiftBoxIcon(
                                            size = 19.dp,
                                            color = funkyColors.inkAccent
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = "Mystery Chest",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = funkyColors.ink
                                        )
                                        Text(
                                            text = "Tap to open your reward chests",
                                            fontSize = 11.5.sp,
                                            color = funkyColors.mute
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(100.dp),
                                        color = funkyColors.mango
                                    ) {
                                        Text(
                                            text = "${chestsState.unopenedCount} unopened",
                                            color = funkyColors.onMango,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                    com.example.ui.components.FunkyChevronRightIcon(
                                        color = funkyColors.mute,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val earnedBadgesCount = remember(step2Badges) { step2Badges.count { it.earned } }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(if (isModernProfile) 16.dp else 18.dp))
                            .clickable { showBadgesScreen = true }
                            .testTag("profile_badges_card"),
                        shape = RoundedCornerShape(if (isModernProfile) 16.dp else 18.dp),
                        color = if (isModernProfile) funkyColors.glassSurfaceColor() else funkyColors.surface,
                        border = BorderStroke(1.dp, funkyColors.line),
                        shadowElevation = 0.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(funkyColors.mango.copy(alpha = if (funkyColors.isDark) 0.14f else 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    com.example.ui.components.SoftStarIcon(
                                        size = 19.dp,
                                        color = funkyColors.inkAccent
                                    )
                                }
                                Column {
                                    Text(
                                        text = "Badges",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = funkyColors.ink
                                    )
                                    Text(
                                        text = if (step2Badges.isNotEmpty()) {
                                            "$earnedBadgesCount of ${step2Badges.size} unlocked"
                                        } else {
                                            "View achievement badges & progress"
                                        },
                                        fontSize = 11.5.sp,
                                        color = funkyColors.mute
                                    )
                                }
                            }
                            com.example.ui.components.FunkyChevronRightIcon(
                                color = funkyColors.mute,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Chat Theme Store & Bubbles Banner Card
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(if (isModernProfile) 16.dp else 18.dp))
                            .clickable { showThemeStoreSheet = true },
                        shape = RoundedCornerShape(if (isModernProfile) 16.dp else 18.dp),
                        color = if (isModernProfile) funkyColors.glassSurfaceColor() else funkyColors.soft,
                        border = BorderStroke(
                            1.dp,
                            if (isModernProfile) funkyColors.line else funkyColors.mango.copy(alpha = 0.55f)
                        ),
                        shadowElevation = if (isModernProfile) 0.dp else 1.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(
                                            if (isModernProfile || funkyColors.isMinimalGradient) funkyColors.accentBrush()
                                            else Brush.linearGradient(listOf(funkyColors.mango.copy(alpha = 0.22f), funkyColors.mango.copy(alpha = 0.22f)))
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(id = com.example.R.drawable.ic_palette),
                                        contentDescription = null,
                                        tint = if (isModernProfile || funkyColors.isMinimalGradient) funkyColors.onMango else Color(0xFFD97706),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "Theme & Cosmetics Store",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = funkyColors.ink
                                    )
                                    Text(
                                        text = "Minimal gradient themes, frames, bubbles & effects",
                                        fontSize = 11.5.sp,
                                        color = funkyColors.mute
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(funkyColors.accentBrush())
                                    .padding(horizontal = 11.dp, vertical = 5.5.dp)
                            ) {
                                Text(
                                    text = "Store",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = funkyColors.onMango
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Help & Support + Feedback Entry Card
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(if (isModernProfile) 16.dp else 18.dp))
                            .clickable { onOpenHelpSupport() }
                            .testTag("profile_help_support_card"),
                        shape = RoundedCornerShape(if (isModernProfile) 16.dp else 18.dp),
                        color = if (isModernProfile) funkyColors.glassSurfaceColor() else funkyColors.surface,
                        border = BorderStroke(1.dp, funkyColors.line)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (funkyColors.isDark) Color(0xFF2563EB).copy(alpha = 0.2f) else Color(0xFFDBEAFE)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    com.example.ui.components.SoftHeadsetIcon(
                                        size = 20.dp,
                                        color = if (funkyColors.isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "Help & Support",
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = funkyColors.ink
                                    )
                                    Text(
                                        text = "24/7 support chat, bug reports & feature requests",
                                        fontSize = 11.5.sp,
                                        color = funkyColors.mute
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (helpTotalBadge > 0) {
                                    Box(
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFEF4444))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (helpTotalBadge > 99) "99+" else "$helpTotalBadge",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Black
                                        )
                                    }
                                }
                                com.example.ui.components.FunkyChevronRightIcon(
                                    color = funkyColors.mute,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // ---------------------------------------------------------
                    // 5. SEGMENTED TAB SELECTOR: "About Me" | "Feed"
                    // ---------------------------------------------------------
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isModernProfile) 42.dp else 46.dp)
                            .background(funkyColors.soft, RoundedCornerShape(100.dp))
                            .padding(3.5.dp)
                    ) {
                        // About Me Tab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(100.dp))
                                .background(if (selectedMainTab == 0) funkyColors.surface else Color.Transparent)
                                .border(
                                    width = if (selectedMainTab == 0) 1.dp else 0.dp,
                                    color = if (selectedMainTab == 0) {
                                        if (isModernProfile) funkyColors.line else funkyColors.mango.copy(alpha = 0.6f)
                                    } else {
                                        Color.Transparent
                                    },
                                    shape = RoundedCornerShape(100.dp)
                                )
                                .clickable { selectedMainTab = 0 }
                                .testTag("tab_about_me"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "About Me",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selectedMainTab == 0) funkyColors.ink else funkyColors.mute
                            )
                        }

                        // Feed Tab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(100.dp))
                                .background(if (selectedMainTab == 1) funkyColors.surface else Color.Transparent)
                                .border(
                                    width = if (selectedMainTab == 1) 1.dp else 0.dp,
                                    color = if (selectedMainTab == 1) {
                                        if (isModernProfile) funkyColors.line else funkyColors.mango.copy(alpha = 0.6f)
                                    } else {
                                        Color.Transparent
                                    },
                                    shape = RoundedCornerShape(100.dp)
                                )
                                .clickable { selectedMainTab = 1 }
                                .testTag("tab_feed"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Feed",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selectedMainTab == 1) funkyColors.ink else funkyColors.mute
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }
            }

            // -----------------------------------------------------------------
            // 6. CONDITIONAL VIEW: "ABOUT ME" CARDS VS "FEED" 3-COLUMN GRID
            // -----------------------------------------------------------------
            if (selectedMainTab == 0) {
                // -------------------------------------------------------------
                // CARD 1: ABOUT CARD
                // -------------------------------------------------------------
                item {
                    ProfileCardContainer(
                        title = "About",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = profileBio,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            color = funkyColors.ink.copy(alpha = 0.85f),
                            fontWeight = FontWeight.Normal
                        )
                    }
                }

                // -------------------------------------------------------------
                // CARD 2: LANGUAGES CARD (Multi-Language Stacked Flags & Exchange)
                // -------------------------------------------------------------
                item {
                    ProfileCardContainer(
                        title = "Languages",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
                    ) {
                        MultiLanguageExchangeCard(
                            nativeLanguages = parsedNative,
                            learningLanguages = parsedLearning
                        )
                    }
                }

                // -------------------------------------------------------------
                // CARD 3: INTERESTS CARD (Dynamic 50+ Canvas Hobby Chips)
                // -------------------------------------------------------------
                item {
                    ProfileCardContainer(
                        title = "Interests",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
                    ) {
                        val hobbyChunks = userHobbies.chunked(3)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            hobbyChunks.forEach { rowList ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    rowList.forEach { hobby ->
                                        DynamicHobbyChip(hobby = hobby)
                                    }
                                }
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // CARD 4: BASIC INFO CARD (Age, Gender, Location)
                // -------------------------------------------------------------
                item {
                    ProfileCardContainer(
                        title = "Basic Info",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Age
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                ProfileCakeIcon(modifier = Modifier.size(20.dp), color = funkyColors.mute)
                                Column {
                                    Text("Age", fontSize = 11.sp, color = funkyColors.mute, fontWeight = FontWeight.Medium)
                                    Text(profileAge, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = funkyColors.ink)
                                }
                            }

                            // Divider
                            Box(modifier = Modifier.width(1.dp).height(24.dp).background(funkyColors.line))

                            // Gender
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1.2f).padding(horizontal = 8.dp)
                            ) {
                                ProfileGenderFemaleIcon(modifier = Modifier.size(20.dp), color = funkyColors.mute)
                                Column {
                                    Text("Gender", fontSize = 11.sp, color = funkyColors.mute, fontWeight = FontWeight.Medium)
                                    Text(profileGender, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = funkyColors.ink)
                                }
                            }

                            // Divider
                            Box(modifier = Modifier.width(1.dp).height(24.dp).background(funkyColors.line))

                            // Location
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1.8f).padding(start = 8.dp)
                            ) {
                                ProfileLocationPinIcon(modifier = Modifier.size(20.dp), color = funkyColors.mute)
                                Column {
                                    Text("Location", fontSize = 11.sp, color = funkyColors.mute, fontWeight = FontWeight.Medium)
                                    Text(
                                        profileCity,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = funkyColors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // CARD 5: COIN WALLET & REWARDS (Tap to open CoinStoreScreen when enabled)
                // -------------------------------------------------------------
                item {
                    val appFlags by com.example.AppFlagsRepository.flags.collectAsState()
                    ProfileCardContainer(
                        title = "Coin Wallet",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(funkyColors.soft)
                                    .border(
                                        BorderStroke(
                                            1.dp,
                                            if (isModernProfile) funkyColors.line else funkyColors.mango.copy(alpha = 0.5f)
                                        ),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .then(
                                        if (appFlags.coinStoreEnabled) {
                                            Modifier.clickable {
                                                if (!isNetworkOnline) {
                                                    Toast.makeText(
                                                        context,
                                                        "No internet connection. Connect to open the Coin Store.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                } else {
                                                    showCoinStoreScreen = true
                                                }
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(14.dp)
                                    .testTag("profile_coin_wallet_card"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CuteCoinIcon(modifier = Modifier.size(24.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "$walletBalance coins",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = funkyColors.ink
                                        )
                                        Text(
                                            text = if (appFlags.coinStoreEnabled) "Tap to open Coin Store" else "Coins balance",
                                            fontSize = 11.5.sp,
                                            color = funkyColors.mute
                                        )
                                    }
                                }

                                if (appFlags.coinStoreEnabled) {
                                    Surface(
                                        shape = RoundedCornerShape(50.dp),
                                        color = funkyColors.mango
                                    ) {
                                        Text(
                                            text = "+ Top Up",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = funkyColors.onMango,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = "Use coins to send animated gifts, unlock avatar frames, entry rockets & chat themes!",
                                fontSize = 12.sp,
                                color = funkyColors.mute,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }

                // -------------------------------------------------------------
                // CARD 6: GIFTS RECEIVED & HISTORY
                // -------------------------------------------------------------
                item {
                    ProfileCardContainer(
                        title = "Gifts Received (${giftsReceived.size})",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
                    ) {
                        if (isGiftsLoading && giftsReceived.isEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ShimmerBox(modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(12.dp))
                                ShimmerBox(modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(12.dp))
                            }
                        } else if (giftsReceived.isEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "No gifts received yet.",
                                    fontSize = 13.sp,
                                    color = funkyColors.ink,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Chat and practice languages to receive animated gifts from friends!",
                                    fontSize = 11.5.sp,
                                    color = funkyColors.mute,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            val distinctGifts = giftsReceived.groupBy { it.gift_name ?: "Gift" }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                distinctGifts.entries.chunked(2).forEach { rowPairs ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowPairs.forEach { (name, items) ->
                                            val first = items.first()
                                            Surface(
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(12.dp),
                                                color = funkyColors.soft,
                                                border = BorderStroke(1.dp, funkyColors.line)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        if (!first.gift_icon_url.isNullOrBlank()) {
                                                            AnimatedGiftMedia(
                                                                url = first.gift_icon_url!!,
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        } else {
                                                            Icon(
                                                                painter = painterResource(id = com.example.R.drawable.ic_sparkle),
                                                                contentDescription = null,
                                                                tint = funkyColors.inkAccent,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Column {
                                                        Text(
                                                            text = name,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = funkyColors.ink,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "x${items.size}",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = funkyColors.inkAccent
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        if (rowPairs.size == 1) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // -------------------------------------------------------------
                // FEED TAB CONTENT: SUB-TABS (Grid, Video, Tagged) & 3-COLUMN GRID
                // -------------------------------------------------------------
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .border(width = 0.5.dp, color = funkyColors.line),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 1. Grid icon for Posts
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable { selectedFeedTab = 0 },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CustomGridIcon(color = if (selectedFeedTab == 0) funkyColors.inkAccent else funkyColors.mute)
                                    Spacer(modifier = Modifier.height(3.dp))
                                    if (selectedFeedTab == 0) {
                                        Box(
                                            modifier = Modifier
                                                .width(20.dp)
                                                .height(2.5.dp)
                                                .background(funkyColors.inkAccent, CircleShape)
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.height(2.5.dp))
                                    }
                                }
                            }

                            // 2. Video/Reels-style icon
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable { selectedFeedTab = 1 },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CustomReelsIcon(color = if (selectedFeedTab == 1) funkyColors.inkAccent else funkyColors.mute)
                                    Spacer(modifier = Modifier.height(3.dp))
                                    if (selectedFeedTab == 1) {
                                        Box(
                                            modifier = Modifier
                                                .width(20.dp)
                                                .height(2.5.dp)
                                                .background(funkyColors.inkAccent, CircleShape)
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.height(2.5.dp))
                                    }
                                }
                            }

                            // 3. Tagged/posts icon
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable { selectedFeedTab = 2 },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CustomTaggedIcon(color = if (selectedFeedTab == 2) funkyColors.inkAccent else funkyColors.mute)
                                    Spacer(modifier = Modifier.height(3.dp))
                                    if (selectedFeedTab == 2) {
                                        Box(
                                            modifier = Modifier
                                                .width(20.dp)
                                                .height(2.5.dp)
                                                .background(funkyColors.inkAccent, CircleShape)
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.height(2.5.dp))
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))
                    }
                }

                if (isMomentsLoading && displayedPosts.isEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            repeat(3) {
                                ShimmerBox(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                            }
                        }
                    }
                } else if (displayedPosts.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No posts shared yet",
                                fontSize = 14.sp,
                                color = funkyColors.mute,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                // Photo Grid in chunks of 3 for LazyColumn
                val chunkedPosts = displayedPosts.chunked(3)
                items(chunkedPosts.size) { chunkIndex ->
                    val rowPosts = chunkedPosts[chunkIndex]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (i in 0 until 3) {
                            if (i < rowPosts.size) {
                                val post = rowPosts[i]
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { activeFullPost = post }
                                ) {
                                    if (post.type == PostType.IMAGE && post.imageUrl != null) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(post.imageUrl)
                                                .crossfade(true)
                                                .build(),
                                            contentDescription = "Post",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )

                                        if (post.isVideo) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                                                    .size(18.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Canvas(modifier = Modifier.size(7.dp)) {
                                                    val path = Path().apply {
                                                        moveTo(0f, 0f)
                                                        lineTo(size.width, size.height / 2f)
                                                        lineTo(0f, size.height)
                                                        close()
                                                    }
                                                    drawPath(path, Color.White)
                                                }
                                            }
                                        } else if (post.isCarousel) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                                                    .size(18.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Canvas(modifier = Modifier.size(8.dp)) {
                                                    drawRoundRect(
                                                        color = Color.White,
                                                        topLeft = Offset(0f, 0f),
                                                        size = Size(size.width * 0.8f, size.height * 0.8f),
                                                        cornerRadius = CornerRadius(1.dp.toPx())
                                                    )
                                                    drawRoundRect(
                                                        color = Color.White.copy(alpha = 0.8f),
                                                        topLeft = Offset(size.width * 0.2f, size.height * 0.2f),
                                                        size = Size(size.width * 0.8f, size.height * 0.8f),
                                                        cornerRadius = CornerRadius(1.dp.toPx()),
                                                        style = Stroke(width = 1.dp.toPx())
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        val preset = MomentsRepository.resolveBgPreset(post.bgKey)
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    if (!post.bgKey.isNullOrBlank()) Brush.linearGradient(preset.colors)
                                                    else Brush.linearGradient(listOf(post.textBgColor, post.textBgColor))
                                                )
                                                .padding(8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = post.textContent.orEmpty(),
                                                color = if (!post.bgKey.isNullOrBlank()) {
                                                    if (preset.isDarkText) Color(0xFF0F172A) else Color.White
                                                } else post.textTextColor,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                textAlign = TextAlign.Center,
                                                maxLines = 5,
                                                overflow = TextOverflow.Ellipsis,
                                                lineHeight = 15.sp
                                            )
                                        }
                                    }

                                    if (post.status == "hidden") {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(4.dp)
                                                .background(Color(0xCC0F172A), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "Hidden by moderators",
                                                color = Color(0xFFFDE047),
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                }
            }
        }
        }

        // Full Screen Moments v2 Feed Viewer when a feed post is clicked
        activeFullPost?.let { post ->
            val feedMoments = remember(momentsList.toList(), selectedFeedTab) {
                val subset = if (selectedFeedTab == 1) momentsList.filter { it.isVideo } else momentsList
                subset.map { fp ->
                    fp.toFallbackMomentDto(
                        fallbackAuthorId = supaUid,
                        fallbackAuthorName = profileDisplayName,
                        fallbackAvatarUrl = profileAvatar,
                        fallbackCountryCode = currentUserProfile.countryCode.orEmpty(),
                        isSelfAuthor = true
                    )
                }.ifEmpty {
                    listOf(
                        post.toFallbackMomentDto(
                            fallbackAuthorId = supaUid,
                            fallbackAuthorName = profileDisplayName,
                            fallbackAvatarUrl = profileAvatar,
                            fallbackCountryCode = currentUserProfile.countryCode.orEmpty(),
                            isSelfAuthor = true
                        )
                    )
                }
            }

            MomentsV2FeedViewerDialog(
                moments = feedMoments,
                initialMomentId = post.id,
                currentUserNativeLanguage = currentUserProfile.nativeLanguage.orEmpty(),
                isSelfProfile = true,
                onDismiss = { activeFullPost = null },
                onMomentUpdated = { updatedDto ->
                    val idx = momentsList.indexOfFirst { it.id == updatedDto.id }
                    if (idx >= 0) {
                        val existingBookmark = momentsList[idx].isBookmarkedByUser
                        momentsList[idx] = updatedDto.toFeedPost().copy(isBookmarkedByUser = existingBookmark)
                    }
                },
                onMomentDeleted = { deletedId ->
                    momentsList.removeAll { it.id == deletedId }
                    postsCount = momentsList.size
                    if (activeFullPost?.id == deletedId) {
                        activeFullPost = null
                    }
                },
                onBookmarkToggled = { momentId, isBookmarked ->
                    val idx = momentsList.indexOfFirst { it.id == momentId }
                    if (idx >= 0) {
                        momentsList[idx] = momentsList[idx].copy(isBookmarkedByUser = isBookmarked)
                    }
                }
            )
        }
    }

    // Full-screen Settings Screen (Triggered by 3 dots on top right)
    if (showSettingsScreen) {
        SettingsScreen(
            walletBalance = walletBalance,
            isAdmin = isAdmin,
            onBack = { showSettingsScreen = false },
            onEditProfile = {
                showSettingsScreen = false
                showEditProfileDialog = true
            },
            onOpenCoinStore = {
                if (com.example.AppFlagsRepository.flags.value.coinStoreEnabled) {
                    showSettingsScreen = false
                    showCoinStoreScreen = true
                }
            },
            onOpenDecorationStore = {
                showSettingsScreen = false
                showThemeStoreSheet = true
            },
            onOpenHelpSupport = {
                showSettingsScreen = false
                onOpenHelpSupport()
            },
            onOpenFeedbackHub = {
                showSettingsScreen = false
                onOpenFeedbackHub(null)
            },
            onOpenSupportChat = {
                showSettingsScreen = false
                onOpenSupportChat(null)
            },
            onOpenModerationHub = {
                showSettingsScreen = false
                showModerationDialog = true
            },
            onOpenBlockedUsers = {
                showSettingsScreen = false
                showBlockedUsersSheet = true
            },
            onOpenBlockedGroups = {
                showSettingsScreen = false
                showBlockedGroupsSheet = true
            },
            onOpenChatBackup = {
                showSettingsScreen = false
                showChatBackupScreen = true
            },
            onOpenSavedMoments = {
                showSettingsScreen = false
                showSavedMomentsScreen = true
            },
            onOpenChatAppearance = {
                showSettingsScreen = false
                showChatAppearanceSheet = true
            },
            onOpenLoggedInDevices = {
                showSettingsScreen = false
                showLoggedInDevicesScreen = true
            },
            onOpenInviteFriends = {
                showSettingsScreen = false
                showInviteFriendsScreen = true
            },
            onOpenDebugGallery = {
                if (com.example.BuildConfig.DEBUG) {
                    showSettingsScreen = false
                    showChatKitGalleryDebug = true
                }
            },
            onLogout = {
                showSettingsScreen = false
                onLogoutClick()
            },
            onDeleteAccount = {
                showSettingsScreen = false
                onDeleteAccountClick()
            },
            initialTab = settingsInitialTab
        )
    }

    if (showBadgesScreen) {
        com.example.ui.screens.gamification.BadgesScreen(
            onBack = { showBadgesScreen = false }
        )
    }

    if (showMysteryChestScreen) {
        com.example.ui.screens.gamification.MysteryChestScreen(
            onBack = { showMysteryChestScreen = false }
        )
    }

    if (showLanguagePassScreen) {
        com.example.ui.screens.gamification.LanguagePassScreen(
            onBack = { showLanguagePassScreen = false }
        )
    }

    if (showInviteFriendsScreen) {
        com.example.ui.screens.gamification.InviteFriendsScreen(
            onBack = {
                showInviteFriendsScreen = false
                showSettingsScreen = true
            }
        )
    }

    if (showSavedMomentsScreen) {
        com.example.ui.screens.moments.SavedMomentsScreen(
            currentUserNativeLanguage = currentNativeLanguage,
            onBack = {
                showSavedMomentsScreen = false
                showSettingsScreen = true
            },
            onOpenMomentAuthorProfile = { author ->
                showSavedMomentsScreen = false
                activeClickedProfile = com.example.DiscoverableProfile(
                    auth_user_id = author.id,
                    username = author.username,
                    profile_name = author.name ?: author.username,
                    avatar_url = author.avatar_url,
                    country_code = author.country_code
                )
            }
        )
    }

    if (showLoggedInDevicesScreen) {
        com.example.ui.screens.profile.LoggedInDevicesScreen(
            onBack = {
                showLoggedInDevicesScreen = false
                showSettingsScreen = true
            },
            onSignedOutCurrentDevice = {
                showLoggedInDevicesScreen = false
                showSettingsScreen = false
            }
        )
    }

    val profileAppFlags by com.example.AppFlagsRepository.flags.collectAsState()
    // Full-screen Coin Store Screen
    if (showCoinStoreScreen && profileAppFlags.coinStoreEnabled) {
        CoinStoreScreen(
            currentBalance = walletBalance,
            onDismiss = { showCoinStoreScreen = false },
            onPurchaseCoins = { addedCoins ->
                com.example.store.CosmeticsManager.updateWalletBalance(walletBalance + addedCoins)
            }
        )
    }

    if (showChatAppearanceSheet) {
        com.example.ui.chat.ChatAppearanceBottomSheet(
            onDismiss = { showChatAppearanceSheet = false },
            onOpenDebugGallery = {
                if (com.example.BuildConfig.DEBUG) {
                    showChatAppearanceSheet = false
                    showChatKitGalleryDebug = true
                }
            }
        )
    }

    if (com.example.BuildConfig.DEBUG && showChatKitGalleryDebug) {
        com.example.ui.chat.ChatKitGalleryDebugDialog(
            onDismiss = { showChatKitGalleryDebug = false }
        )
    }

    // Blocked Users Bottom Sheet
    if (showBlockedUsersSheet) {
        BlockedUsersBottomSheet(
            onDismiss = { showBlockedUsersSheet = false }
        )
    }

    if (showBlockedGroupsSheet) {
        com.example.ui.screens.home.dialogs.BlockedGroupsBottomSheet(
            onDismiss = { showBlockedGroupsSheet = false }
        )
    }

    // Edit Profile Dialog Fullscreen Redesign
    if (showEditProfileDialog) {
        EditProfileScreen(
            currentUserProfile = currentUserProfile.copy(
                displayName = currentProfileName,
                username = currentUsername,
                avatar = currentAvatarUrl,
                coverUrl = currentCoverUrl.ifBlank { null },
                bio = currentBio,
                city = currentCity,
                country = currentCountry,
                countryCode = currentCountryCode,
                age = currentAge,
                gender = currentGender,
                nativeLanguage = currentNativeLanguage.ifBlank { currentUserProfile.nativeLanguage },
                learningLanguage = currentLearningLanguage.ifBlank { currentUserProfile.learningLanguage }
            ),
            viewModel = viewModel,
            onDismiss = {
                showEditProfileDialog = false
                try {
                    val loader = coil.Coil.imageLoader(context)
                    loader.memoryCache?.clear()
                    loader.diskCache?.clear()
                } catch (_: Exception) {}

                coroutineScope.launch {
                    try {
                        refreshProfileData()
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                }

                val supaUid = com.example.SupabaseSessionManager.getUserId(context) ?: userId
                val p = context.getSharedPreferences("funky_talk_prefs", android.content.Context.MODE_PRIVATE)
                val updatedBio = p.getString("profile_bio_${userId}", null)
                    ?: p.getString("profile_bio_${supaUid}", null)
                val updatedCity = p.getString("profile_city_${userId}", null)
                    ?: p.getString("profile_city_${supaUid}", null)
                val updatedAge = (p.getInt("profile_age_${userId}", 0).takeIf { it > 0 })
                    ?: (p.getInt("profile_age_${supaUid}", 0).takeIf { it > 0 })
                val updatedCountry = p.getString("profile_country_${userId}", null)
                    ?: p.getString("profile_country_${supaUid}", null)
                val updatedCountryCode = p.getString("profile_countryCode_${userId}", null)
                    ?: p.getString("profile_countryCode_${supaUid}", null)
                val updatedDisplayName = p.getString("profile_displayName_${userId}", null)
                    ?: p.getString("profile_displayName_${supaUid}", null)
                val updatedUsername = p.getString("profile_username_${userId}", null)
                    ?: p.getString("profile_username_${supaUid}", null)
                val updatedCover = p.getString("profile_cover_${userId}", null)
                    ?: p.getString("profile_cover_${supaUid}", null)
                val updatedNative = p.getString("profile_native_lang_${userId}", null)
                    ?: p.getString("profile_native_lang_${supaUid}", null)
                val updatedLearning = p.getString("profile_learning_lang_${userId}", null)
                    ?: p.getString("profile_learning_lang_${supaUid}", null)

                if (!updatedCover.isNullOrBlank()) currentCoverUrl = updatedCover
                if (!updatedBio.isNullOrBlank()) currentBio = updatedBio
                if (!updatedCity.isNullOrBlank()) currentCity = updatedCity
                if (updatedAge != null) currentAge = updatedAge
                if (!updatedCountry.isNullOrBlank()) currentCountry = updatedCountry
                if (!updatedCountryCode.isNullOrBlank()) currentCountryCode = updatedCountryCode
                if (!updatedDisplayName.isNullOrBlank()) currentProfileName = updatedDisplayName
                if (!updatedUsername.isNullOrBlank()) currentUsername = updatedUsername
                if (!updatedNative.isNullOrBlank()) currentNativeLanguage = updatedNative
                if (!updatedLearning.isNullOrBlank()) currentLearningLanguage = updatedLearning
            }
        )
    }

    if (showModerationDialog) {
        val supabaseProfiles by (viewModel?.supabaseProfiles ?: MutableStateFlow(emptyList())).collectAsState()
        ModerationReviewDialog(
            onDismiss = {
                showModerationDialog = false
                com.example.ModerationManager.showModerationHubDialog = false
                com.example.ModerationManager.pendingReportIdToOpen = null
            },
            currentUserProfile = currentUserProfile,
            supabaseProfiles = supabaseProfiles,
            initialReportId = com.example.ModerationManager.pendingReportIdToOpen
        )
    }

    if (activeFollowerUserId != null) {
        com.example.ui.screens.profile.FollowersListBottomSheet(
            userId = activeFollowerUserId!!,
            showFollowers = activeFollowersMode,
            onDismiss = { activeFollowerUserId = null },
            onUserClick = { user ->
                activeClickedProfile = user
            }
        )
    }

    if (activeClickedProfile != null) {
        val user = activeClickedProfile!!
        com.example.ui.screens.UserProfileFeedScreen(
            userId = user.auth_user_id,
            username = user.username ?: "anonymous",
            profileName = user.profile_name ?: user.username ?: "Anonymous",
            avatarUrl = user.avatar_url ?: "",
            coverUrl = user.cover_url ?: "",
            countryCode = user.country_code ?: "us",
            bio = user.bio ?: "",
            onBack = { activeClickedProfile = null },
            onStartChat = {
                activeClickedProfile = null
            }
        )
    }

    if (showChatBackupScreen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(funkyColors.bg)
        ) {
            ChatBackupScreen(
                onBackClick = { showChatBackupScreen = false }
            )
        }
    }

    if (showThemeStoreSheet) {
        val myCardProfile = remember(
            supaUid,
            currentProfileName,
            currentUsername,
            currentAge,
            currentGender,
            isOnline,
            currentAvatarUrl,
            currentCountryCode,
            currentCountry,
            currentCity,
            currentNativeLanguage,
            currentLearningLanguage,
            currentBio,
            userHobbies,
            isVerified
        ) {
            com.example.card.PeopleCardProfile(
                userId = supaUid,
                name = currentProfileName,
                username = currentUsername,
                age = currentAge.takeIf { it > 0 },
                gender = currentGender.takeIf { it.isNotBlank() },
                isOnline = isOnline,
                avatarUrl = currentAvatarUrl,
                countryCode = currentCountryCode,
                country = currentCountry,
                city = currentCity,
                nativeLang = currentNativeLanguage,
                learningLang = currentLearningLanguage,
                bio = currentBio,
                hobbies = userHobbies,
                isWaved = false,
                isVerified = isVerified
            )
        }
        com.example.ui.screens.store.DecorationStoreScreen(
            onDismiss = {
                showThemeStoreSheet = false
                val effectiveCosmeticsUid = com.example.SupabaseSessionManager.getUserId(context)
                    ?.takeIf { it.isNotBlank() } ?: userId
                coroutineScope.launch {
                    try {
                        com.example.store.CosmeticsManager.refreshMyCosmetics(context, effectiveCosmeticsUid)
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                }
            },
            currentUserAvatar = currentAvatarUrl,
            currentUserName = currentProfileName,
            currentUserCardProfile = myCardProfile
        )
    }
}
