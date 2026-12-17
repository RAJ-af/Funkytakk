package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.cloudbackup.CloudBackupEngine
import com.example.crypto.BackupCrypto
import com.example.crypto.ChatLockManager
import com.example.crypto.UnlockRequirement
import com.example.crypto.VaultSecurityManager
import com.example.crypto.VaultStatus
import com.example.hub.HubAvailability
import com.example.stories.StoryAuthor
import com.example.stories.StoryItem
import com.example.stories.UserNote
import com.example.ui.screens.home.components.FollowedStoriesAndPresenceRow
import com.example.ui.screens.home.models.FollowedFriend
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class E2EEAutoUnlockAndStoriesUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ActiveUserManager.clear()
        VaultSecurityManager.resetForLogout()
        SupabaseSessionManager.clearSession(context)
    }

    @After
    fun tearDown() {
        VaultSecurityManager.resetForLogout()
        ActiveUserManager.clear()
        SupabaseSessionManager.clearSession(context)
    }

    @Test
    fun vaultAutoUnlock_and_chatLockDisabled_provideSeamlessWhatsAppStyleE2EE() {
        val uid = "supa-e2ee-auto-uid-1"
        SupabaseSessionManager.setSession(context, "tok", userId = uid)
        ActiveUserManager.setActiveUid(uid)

        // Ensure no manual lock gate is ever required for signed-in users
        assertFalse(ChatLockManager.isChatLockEnabled(context, uid))
        assertFalse(ChatLockManager.is14DayPasswordExpired(context, uid))
        assertEquals(UnlockRequirement.ALREADY_UNLOCKED, ChatLockManager.resolveUnlockRequirement(context, uid))

        // Auto-unlock provisions a 32-byte key and unlocks VaultStatus without user PIN
        val key1 = VaultSecurityManager.ensureAutoUnlocked(context, uid)
        assertNotNull(key1)
        assertEquals(32, key1!!.size)
        assertTrue(VaultSecurityManager.isUnlocked())
        assertEquals(VaultStatus.UNLOCKED, VaultSecurityManager.vaultStatus.value)

        // Repeated calls & background backup/restore helpers return the identical active key
        val key2 = VaultSecurityManager.getActiveVaultKey(context)
        val bgKey = VaultSecurityManager.getVaultKeyForBackgroundBackup(context)
        val restoreKey = VaultSecurityManager.getOrCreateRestoreDbKeyIfUnconfigured(context)
        assertArrayEquals(key1, key2)
        assertArrayEquals(key1, bgKey)
        assertArrayEquals(key1, restoreKey)

        // Foregrounding app keeps chats unlocked without prompting
        ChatLockManager.onAppForegrounded(context)
        assertTrue(VaultSecurityManager.isUnlocked())
        assertEquals(VaultStatus.UNLOCKED, VaultSecurityManager.vaultStatus.value)
    }

    @Test
    fun cloudBackup_candidateUidsAndMasterKeyUnwrap_workWithSupabaseUuid() = runBlocking {
        val supaUid = "11111111-2222-4333-8444-555555555555"
        SupabaseSessionManager.setSession(context, "tok", userId = supaUid)

        val candidates = CloudBackupEngine.resolveCandidateUids(context)
        assertTrue(candidates.contains(supaUid))

        val masterKey = BackupCrypto.generateMasterKey()
        val headerJson = BackupCrypto.wrapMasterKey(masterKey, "BackupPass!2026", supaUid).toJson()
        val unwrapped = BackupCrypto.unwrapMasterKeyForAnyUid(headerJson, "BackupPass!2026", candidates)
        assertArrayEquals(masterKey, unwrapped)
    }

    @Test
    fun storiesAndNotesRow_displaysPageFoldOnStories_and_opensNoteDetailSheet() {
        var openedStoryUid: String? = null
        var openedNoteEditor = false
        var openedChatFriendId: String? = null

        val friendWithStory = FollowedFriend(
            id = "friend_story_1",
            name = "San",
            avatarUrl = "",
            flagCode = "in",
            isSpeaking = false,
            statusText = "Online",
            isOnline = true
        )
        val friendWithoutStory = FollowedFriend(
            id = "friend_plain_2",
            name = "Alex",
            avatarUrl = "",
            flagCode = "us",
            isSpeaking = false,
            statusText = "Online",
            isOnline = true
        )

        val storyAuthors = listOf(
            StoryAuthor(
                uid = "friend_story_1",
                name = "San",
                avatar = null,
                allSeen = false,
                latestMs = 1765000000000L,
                items = listOf(
                    StoryItem(
                        id = "st_1",
                        type = "text",
                        text = "Hello!",
                        tsMs = 1765000000000L,
                        expMs = 1765086400000L,
                        seen = false
                    )
                )
            )
        )

        val notes = listOf(
            UserNote(
                uid = "friend_story_1",
                name = "San",
                avatar = null,
                text = "Coffee & coding",
                emoji = "☕",
                tsMs = 1765000000000L,
                expMs = 1765086400000L
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                FollowedStoriesAndPresenceRow(
                    currentUserId = "self_uid",
                    currentUserAvatarUrl = "",
                    activeFriendsList = listOf(friendWithStory, friendWithoutStory),
                    authors = storyAuthors,
                    notes = notes,
                    hubAvailability = HubAvailability.Available,
                    onOpenStoryViewer = { openedStoryUid = it },
                    onOpenCreateStory = {},
                    onOpenNoteEditor = { openedNoteEditor = true },
                    onFriendClick = { openedChatFriendId = it.id },
                    showNoteQuickChip = true,
                    rowTestTag = "active_friends_row",
                    currentUserCountryCode = "in"
                )
            }
        }
        composeTestRule.waitForIdle()

        // Story friend has folded corner badge and "Watch story" label
        composeTestRule.onNodeWithTag("story_avatar_friend_story_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("story_fold_badge_friend_story_1", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithText("Watch story").assertIsDisplayed()

        // Friend without story uses plain circle without fold badge
        composeTestRule.onNodeWithTag("followed_online_circle_friend_plain_2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("story_fold_badge_friend_plain_2").assertDoesNotExist()

        // Tapping story avatar opens StoryViewer for that friend
        composeTestRule.onNodeWithTag("story_avatar_friend_story_1").performClick()
        composeTestRule.waitForIdle()
        assertEquals("friend_story_1", openedStoryUid)

        // Tapping self note pill opens Note Editor
        composeTestRule.onNodeWithTag("self_note_pill").performClick()
        composeTestRule.waitForIdle()
        assertTrue(openedNoteEditor)

        // Tapping friend note pill opens Note bottom sheet with message action
        composeTestRule.onNodeWithTag("friend_note_pill_friend_story_1").performClick()
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Send message").assertExists()
        composeTestRule.onNodeWithText("Send message").performClick()
        composeTestRule.waitForIdle()
        assertEquals("friend_story_1", openedChatFriendId)
    }
}
