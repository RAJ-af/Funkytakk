package com.example.ui.screens.home.tabs

import android.content.Context
import com.example.BadgeManager
import com.example.BuildConfig
import com.example.GiftTransactionItem
import com.example.MomentDto
import com.example.ProfileBadge
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.UserProfile
import com.example.data.AppCacheStore
import com.example.data.SelfProfileCachePayload
import com.example.gifting.GiftManager
import com.example.repository.MomentsRepository
import com.example.ui.screens.FeedPost
import com.example.ui.screens.formatJoinedDate
import com.example.ui.screens.toFeedPost
import com.example.util.ErrorMapper
import com.example.util.MappedErrorException
import com.example.util.StartupTimingTracker
import com.example.util.withLoadingTimeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class SelfProfileFetchResult(
    val payload: SelfProfileCachePayload,
    val posts: List<FeedPost>
)

object SelfProfileDecisionHelper {
    fun hasUsableFallbackIdentity(
        uid: String,
        displayName: String?,
        username: String?
    ): Boolean {
        return uid.isNotBlank() &&
            !uid.equals("guest", ignoreCase = true) &&
            (!displayName.isNullOrBlank() || !username.isNullOrBlank())
    }

    fun shouldFailWithoutFallback(
        hasPrimaryRow: Boolean,
        hasDiscoverableRow: Boolean,
        hasExistingPayload: Boolean,
        hasRemoteFailure: Boolean,
        hasUsableFallback: Boolean
    ): Boolean {
        if (hasPrimaryRow || hasDiscoverableRow || hasExistingPayload) return false
        if (hasUsableFallback) return false
        return hasRemoteFailure
    }
}

object SelfProfileLoader {
    private const val CACHE_KEY_SELF_PROFILE = "self_profile_v1"

    fun loadCached(context: Context): SelfProfileFetchResult? {
        val cached = AppCacheStore.getSync<SelfProfileCachePayload>(
            context = context,
            key = CACHE_KEY_SELF_PROFILE,
            type = SelfProfileCachePayload::class.java
        ) ?: return null
        val payload = cached.data
        return SelfProfileFetchResult(
            payload = payload,
            posts = payload.moments.map { it.toFeedPost() }
        )
    }

    suspend fun fetchParallel(
        context: Context,
        userId: String,
        fallbackProfile: UserProfile,
        existingPayload: SelfProfileCachePayload?
    ): Result<SelfProfileFetchResult> = withContext(Dispatchers.IO) {
        try {
            val result = withLoadingTimeout {
                coroutineScope {
                    SupabaseSessionManager.ensureActiveSession(context)
                    val supaUid = SupabaseSessionManager.getUserId(context) ?: userId
                    val effectiveUid = supaUid.takeIf { SupabaseSessionManager.isValidUuid(it) }
                        ?: (if (SupabaseSessionManager.isValidUuid(userId)) userId else null)

                    if (effectiveUid == null) {
                        val fallbackPayload = existingPayload ?: SelfProfileCachePayload(
                            userId = userId,
                            displayName = fallbackProfile.displayName ?: fallbackProfile.username ?: "FunkyTalk User",
                            username = fallbackProfile.username ?: "user",
                            avatarUrl = fallbackProfile.avatar.orEmpty(),
                            coverUrl = fallbackProfile.coverUrl.orEmpty(),
                            bio = fallbackProfile.bio.orEmpty(),
                            country = fallbackProfile.country.orEmpty(),
                            countryCode = fallbackProfile.countryCode.orEmpty(),
                            city = fallbackProfile.city.orEmpty(),
                            age = fallbackProfile.age ?: 0,
                            gender = fallbackProfile.gender.orEmpty(),
                            nativeLanguage = fallbackProfile.nativeLanguage.orEmpty(),
                            learningLanguage = fallbackProfile.learningLanguage.orEmpty(),
                            isVerified = fallbackProfile.isEmailVerified,
                            isOnline = false,
                            joinedText = "Joined recently",
                            postsCount = 0,
                            followersCount = 0,
                            followingCount = 0,
                            badges = emptyList(),
                            gifts = emptyList(),
                            moments = emptyList()
                        )
                        return@coroutineScope SelfProfileFetchResult(
                            payload = fallbackPayload,
                            posts = fallbackPayload.moments.map { it.toFeedPost() }
                        )
                    }

                    val profileDeferred = async {
                        StartupTimingTracker.measure("profile_get_profile") {
                            val authed = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                            if (authed.isNullOrBlank()) {
                                Result.failure(MappedErrorException(ErrorMapper.MSG_UNAUTHORIZED, 401))
                            } else {
                                ErrorMapper.executeWithSingle401Retry(context) { auth ->
                                    SupabaseClient.api.getProfile(
                                        apiKey = BuildConfig.SUPABASE_ANON_KEY,
                                        auth = auth,
                                        authUserIdEq = "eq.$effectiveUid"
                                    )
                                }
                            }
                        }
                    }

                    val discoverableDeferred = async {
                        StartupTimingTracker.measure("profile_discoverable") {
                            ErrorMapper.executeWithSingle401Retry(context) { auth ->
                                SupabaseClient.api.getDiscoverableProfiles(
                                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                                    auth = auth,
                                    options = mapOf("auth_user_id" to "eq.$effectiveUid")
                                )
                            }
                        }
                    }

                    val badgesDeferred = async {
                        StartupTimingTracker.measure("profile_badges") {
                            runCatching { BadgeManager.getBadgesForUser(effectiveUid) }.getOrNull()
                        }
                    }

                    val giftsDeferred = async {
                        StartupTimingTracker.measure("profile_gifts") {
                            runCatching { GiftManager.fetchGiftsReceived(context, effectiveUid) }.getOrNull()
                        }
                    }

                    val followersDeferred = async {
                        StartupTimingTracker.measure("profile_followers_count") {
                            ErrorMapper.executeWithSingle401Retry(context) { auth ->
                                SupabaseClient.api.countFollowers(
                                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                                    auth = auth,
                                    followingIdEq = "eq.$effectiveUid"
                                )
                            }
                        }
                    }

                    val followingDeferred = async {
                        StartupTimingTracker.measure("profile_following_count") {
                            ErrorMapper.executeWithSingle401Retry(context) { auth ->
                                SupabaseClient.api.countFollowing(
                                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                                    auth = auth,
                                    followerIdEq = "eq.$effectiveUid"
                                )
                            }
                        }
                    }

                    val momentsDeferred = async {
                        StartupTimingTracker.measure("profile_user_moments") {
                            runCatching {
                                MomentsRepository.getUserMoments(context, userId = null, limit = 20, offset = 0)
                            }.getOrNull()
                        }
                    }

                    val profileRes = profileDeferred.await()
                    val discoverableRes = discoverableDeferred.await()

                    val primaryRow = profileRes.getOrNull()?.body()?.firstOrNull()
                    val discRow = discoverableRes.getOrNull()?.body()?.firstOrNull()

                    val prefs = context.getSharedPreferences("funky_talk_prefs", Context.MODE_PRIVATE)
                    val prefDisplayName = prefs.getString("profile_displayName_$userId", null)
                        ?: prefs.getString("profile_displayName_$supaUid", null)
                    val prefUsername = prefs.getString("profile_username_$userId", null)
                        ?: prefs.getString("profile_username_$supaUid", null)
                    val hasUsableFallback = SelfProfileDecisionHelper.hasUsableFallbackIdentity(
                        uid = effectiveUid,
                        displayName = fallbackProfile.displayName ?: prefDisplayName,
                        username = fallbackProfile.username ?: prefUsername
                    )
                    val failure = profileRes.exceptionOrNull() ?: discoverableRes.exceptionOrNull()

                    if (SelfProfileDecisionHelper.shouldFailWithoutFallback(
                            hasPrimaryRow = primaryRow != null,
                            hasDiscoverableRow = discRow != null,
                            hasExistingPayload = existingPayload != null,
                            hasRemoteFailure = failure != null,
                            hasUsableFallback = hasUsableFallback
                        )
                    ) {
                        throw (failure as? MappedErrorException ?: MappedErrorException(ErrorMapper.map(failure)))
                    }

                    if (primaryRow != null) {
                        val prefsEditor = prefs.edit()
                        primaryRow.avatar_url?.let {
                            prefsEditor.putString("profile_avatar_$userId", it)
                            if (supaUid != userId) prefsEditor.putString("profile_avatar_$supaUid", it)
                        } ?: run {
                            prefsEditor.remove("profile_avatar_$userId")
                            if (supaUid != userId) prefsEditor.remove("profile_avatar_$supaUid")
                        }
                        primaryRow.cover_url?.let {
                            prefsEditor.putString("profile_cover_$userId", it)
                            if (supaUid != userId) prefsEditor.putString("profile_cover_$supaUid", it)
                        } ?: run {
                            prefsEditor.remove("profile_cover_$userId")
                            if (supaUid != userId) prefsEditor.remove("profile_cover_$supaUid")
                        }
                        prefsEditor.apply()
                    }

                    val badges: List<ProfileBadge> = badgesDeferred.await() ?: existingPayload?.badges.orEmpty()
                    val gifts: List<GiftTransactionItem> = giftsDeferred.await() ?: existingPayload?.gifts.orEmpty()
                    val moments: List<MomentDto> = momentsDeferred.await()?.getOrNull() ?: existingPayload?.moments.orEmpty()

                    val followersRes = followersDeferred.await().getOrNull()
                    val followersCount = if (followersRes != null && followersRes.isSuccessful) {
                        val cr = followersRes.headers()["Content-Range"]
                        cr?.substringAfter("/")?.toIntOrNull() ?: followersRes.body()?.size ?: 0
                    } else {
                        existingPayload?.followersCount ?: 0
                    }

                    val followingRes = followingDeferred.await().getOrNull()
                    val followingCount = if (followingRes != null && followingRes.isSuccessful) {
                        val cr = followingRes.headers()["Content-Range"]
                        cr?.substringAfter("/")?.toIntOrNull() ?: followingRes.body()?.size ?: 0
                    } else {
                        existingPayload?.followingCount ?: 0
                    }

                    val prefCountry = prefs.getString("profile_country_$userId", null)
                        ?: prefs.getString("profile_country_$supaUid", null)
                    val prefCountryCode = prefs.getString("profile_country_code_$userId", null)
                        ?: prefs.getString("profile_country_code_$supaUid", null)
                    val prefAvatar = prefs.getString("profile_avatar_$userId", null)
                        ?: prefs.getString("profile_avatar_$supaUid", null)
                    val prefCover = prefs.getString("profile_cover_$userId", null)
                        ?: prefs.getString("profile_cover_$supaUid", null)
                    val prefBio = prefs.getString("profile_bio_$userId", null)
                        ?: prefs.getString("profile_bio_$supaUid", null)
                    val prefCity = prefs.getString("profile_city_$userId", null)
                        ?: prefs.getString("profile_city_$supaUid", null)
                    val prefAge = prefs.getInt("profile_age_$userId", 0).takeIf { it > 0 }
                        ?: prefs.getInt("profile_age_$supaUid", 0).takeIf { it > 0 }
                    val prefNative = prefs.getString("profile_native_lang_$userId", null)
                        ?: prefs.getString("profile_native_lang_$supaUid", null)
                    val prefLearning = prefs.getString("profile_learning_lang_$userId", null)
                        ?: prefs.getString("profile_learning_lang_$supaUid", null)

                    val resolvedCountry = primaryRow?.country?.takeIf { it.isNotBlank() }
                        ?: discRow?.country?.takeIf { it.isNotBlank() }
                        ?: existingPayload?.country?.takeIf { it.isNotBlank() }
                        ?: prefCountry?.takeIf { it.isNotBlank() }
                        ?: fallbackProfile.country.orEmpty()

                    val resolvedCountryCode = resolveCountryCode(
                        resolvedCountry,
                        primaryRow?.country_code ?: discRow?.country_code ?: existingPayload?.countryCode ?: prefCountryCode ?: fallbackProfile.countryCode
                    )

                    val resolvedName = primaryRow?.profile_name?.takeIf { it.isNotBlank() }
                        ?: discRow?.profile_name?.takeIf { it.isNotBlank() }
                        ?: primaryRow?.username?.takeIf { it.isNotBlank() }
                        ?: discRow?.username?.takeIf { it.isNotBlank() }
                        ?: existingPayload?.displayName?.takeIf { it.isNotBlank() }
                        ?: prefDisplayName?.takeIf { it.isNotBlank() }
                        ?: fallbackProfile.displayName?.takeIf { it.isNotBlank() }
                        ?: fallbackProfile.username?.takeIf { it.isNotBlank() }
                        ?: "FunkyTalk User"

                    val resolvedUsername = primaryRow?.username?.takeIf { it.isNotBlank() }
                        ?: discRow?.username?.takeIf { it.isNotBlank() }
                        ?: existingPayload?.username?.takeIf { it.isNotBlank() }
                        ?: prefUsername?.takeIf { it.isNotBlank() }
                        ?: fallbackProfile.username?.takeIf { it.isNotBlank() }
                        ?: resolvedName.lowercase().replace(" ", "")

                    val resolvedBio = primaryRow?.bio?.takeIf { it.isNotBlank() }
                        ?: discRow?.bio?.takeIf { it.isNotBlank() }
                        ?: existingPayload?.bio?.takeIf { it.isNotBlank() }
                        ?: prefBio?.takeIf { it.isNotBlank() }
                        ?: fallbackProfile.bio.orEmpty()

                    val payload = SelfProfileCachePayload(
                        userId = effectiveUid,
                        displayName = resolvedName,
                        username = resolvedUsername,
                        avatarUrl = primaryRow?.avatar_url ?: discRow?.avatar_url ?: existingPayload?.avatarUrl?.takeIf { it.isNotBlank() } ?: prefAvatar ?: fallbackProfile.avatar.orEmpty(),
                        coverUrl = primaryRow?.cover_url ?: discRow?.cover_url ?: existingPayload?.coverUrl?.takeIf { it.isNotBlank() } ?: prefCover ?: fallbackProfile.coverUrl.orEmpty(),
                        bio = resolvedBio,
                        country = resolvedCountry,
                        countryCode = resolvedCountryCode,
                        city = primaryRow?.city?.takeIf { it.isNotBlank() }
                            ?: discRow?.city?.takeIf { it.isNotBlank() }
                            ?: existingPayload?.city?.takeIf { it.isNotBlank() }
                            ?: prefCity
                            ?: fallbackProfile.city.orEmpty(),
                        age = primaryRow?.age?.takeIf { it > 0 }
                            ?: discRow?.age?.takeIf { it > 0 }
                            ?: existingPayload?.age?.takeIf { it > 0 }
                            ?: prefAge
                            ?: fallbackProfile.age
                            ?: 0,
                        gender = primaryRow?.gender?.takeIf { it.isNotBlank() }
                            ?: discRow?.gender?.takeIf { it.isNotBlank() }
                            ?: existingPayload?.gender
                            ?: fallbackProfile.gender.orEmpty(),
                        nativeLanguage = primaryRow?.native_languages?.takeIf { it.isNotEmpty() }?.joinToString(", ")
                            ?: existingPayload?.nativeLanguage?.takeIf { it.isNotBlank() }
                            ?: prefNative?.takeIf { it.isNotBlank() }
                            ?: fallbackProfile.nativeLanguage.orEmpty(),
                        learningLanguage = primaryRow?.learning_languages?.takeIf { it.isNotEmpty() }?.joinToString(", ")
                            ?: existingPayload?.learningLanguage?.takeIf { it.isNotBlank() }
                            ?: prefLearning?.takeIf { it.isNotBlank() }
                            ?: fallbackProfile.learningLanguage.orEmpty(),
                        isVerified = discRow?.is_verified ?: existingPayload?.isVerified ?: fallbackProfile.isEmailVerified,
                        isOnline = discRow?.is_online ?: existingPayload?.isOnline ?: true,
                        joinedText = discRow?.created_at?.let { formatJoinedDate(it) }
                            ?: existingPayload?.joinedText
                            ?: "Joined recently",
                        postsCount = moments.size,
                        followersCount = followersCount,
                        followingCount = followingCount,
                        badges = badges,
                        gifts = gifts,
                        moments = moments
                    )

                    AppCacheStore.put(
                        context = context,
                        key = CACHE_KEY_SELF_PROFILE,
                        value = payload,
                        type = SelfProfileCachePayload::class.java
                    )

                    SelfProfileFetchResult(
                        payload = payload,
                        posts = moments.map { it.toFeedPost() }
                    )
                }
            }
            Result.success(result)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(MappedErrorException(ErrorMapper.map(t)))
        }
    }
}
