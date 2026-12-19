package com.example

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.hub.HubAvailability
import com.example.hub.HubRoomState
import com.example.hub.VroomGamePlayer
import com.example.hub.VroomGameState
import com.example.stories.StoriesNotesRepository
import com.example.stories.StoryAuthor
import com.example.stories.StoryItem
import com.example.ui.components.RoyalLevelBadge
import com.example.ui.components.royalTierIndexForLevel
import com.example.ui.screens.ChillRoomSpeaker
import com.example.ui.screens.SpeakerSeatsGrid
import com.example.ui.screens.home.components.StoriesAndNotesRow
import com.example.ui.screens.home.models.FollowedFriend
import com.example.ui.screens.roomThemes
import com.example.ui.screens.stories.CreateStorySheet
import com.example.ui.screens.voiceroom.InRoomGameStage
import com.example.ui.screens.voiceroom.YeetalkClearScreenOverlay
import com.example.ui.screens.voiceroom.YeetalkEmojiDrawerContent
import com.example.ui.screens.voiceroom.YeetalkHotRankingSheetContent
import com.example.ui.screens.voiceroom.YeetalkRoomMenuSheetContent
import com.example.ui.screens.voiceroom.YeetalkStarryNightBackdrop
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YeetalkRedesignAndRoomUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        StoriesNotesRepository.clearOnSignOut()
    }

    @After
    fun tearDown() {
        StoriesNotesRepository.clearOnSignOut()
    }

    @Test
    fun createStorySheet_hidesCaptionUntilMediaSelected_andShowsShareControls() {
        StoriesNotesRepository.init(context)
        StoriesNotesRepository.updateSelfProfileMeta("u_self", "Raj", null)

        composeTestRule.setContent {
            MyApplicationTheme {
                CreateStorySheet(onDismiss = {})
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("story_top_share_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("story_media_post_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("story_caption_input").assertDoesNotExist()
        composeTestRule.onNodeWithTag("story_photo_camera_btn").assertExists()
        composeTestRule.onNodeWithTag("story_photo_gallery_btn").assertExists()
    }

    @Test
    fun storiesAndNotesRow_rendersRightSideFlag_andAddButton() {
        val now = System.currentTimeMillis()
        val selfProfile = UserProfile(
            uid = "self_1",
            email = "raj@example.com",
            displayName = "Raj",
            isEmailVerified = true,
            username = "raj",
            avatar = "",
            countryCode = "in"
        )
        val friends = listOf(
            FollowedFriend(
                id = "friend_story",
                name = "Aanya",
                avatarUrl = "",
                flagCode = "us",
                isSpeaking = false,
                statusText = "",
                isOnline = true
            )
        )
        val authors = listOf(
            StoryAuthor(
                uid = "friend_story",
                name = "Aanya",
                avatar = "",
                items = listOf(
                    StoryItem(
                        id = "s1",
                        type = "text",
                        text = "Hello world",
                        bg = 1,
                        tsMs = now - 60_000L,
                        expMs = now + 3_600_000L,
                        seen = false
                    )
                ),
                allSeen = false,
                latestMs = now - 60_000L
            )
        )

        var addClicked = false
        composeTestRule.setContent {
            MyApplicationTheme {
                StoriesAndNotesRow(
                    currentUserProfile = selfProfile,
                    activeFriendsList = friends,
                    authors = authors,
                    notes = emptyList(),
                    hubAvailability = HubAvailability.Available,
                    onOpenStoryViewer = {},
                    onOpenCreateStory = { addClicked = true },
                    onOpenNoteEditor = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("active_friends_row").assertExists()
        composeTestRule.onNodeWithTag("your_story_flag_badge").assertExists()
        composeTestRule.onNodeWithTag("friends_strip_add_button").assertExists().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(context.getString(R.string.friends_add_story_option)).performClick()
        assertTrue(addClicked)
    }

    @Test
    fun royalLevelBadge_mapsTiersAndRendersLevelText() {
        assertEquals(0, royalTierIndexForLevel(1))
        assertEquals(0, royalTierIndexForLevel(10))
        assertEquals(1, royalTierIndexForLevel(11))
        assertEquals(9, royalTierIndexForLevel(99))
        assertEquals(9, royalTierIndexForLevel(100))

        composeTestRule.setContent {
            MyApplicationTheme {
                Box(modifier = Modifier.size(120.dp)) {
                    RoyalLevelBadge(level = 25, badgeWidth = 60.dp)
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("royal_level_badge_25").assertExists()
        composeTestRule.onNodeWithText("Lv.25", substring = true).assertExists()
    }

    @Test
    fun speakerSeatsGrid_rendersGoldHostOne_transparentTwoThree_andEightSeatSlots() {
        val starryTheme = roomThemes.firstOrNull { it.isStarryNight } ?: roomThemes.first()
        val host = ChillRoomSpeaker(
            name = "HostRaj",
            imageUrl = "",
            flagCode = "in",
            isMuted = false,
            isCenter = true,
            gradientColors = listOf(Color(0xFF060B18), Color(0xFF17274C)),
            isHost = true,
            userId = "u_host"
        )
        val others = listOf(
            ChillRoomSpeaker(
                name = "Mira",
                imageUrl = "",
                flagCode = "us",
                isMuted = true,
                gradientColors = listOf(Color(0xFF060B18), Color(0xFF17274C)),
                isHost = false,
                userId = "u_2"
            ),
            ChillRoomSpeaker(
                name = "Ken",
                imageUrl = "",
                flagCode = "jp",
                isMuted = false,
                gradientColors = listOf(Color(0xFF060B18), Color(0xFF17274C)),
                isHost = false,
                userId = "u_3"
            )
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        composeTestRule.setContent {
            MyApplicationTheme {
                SpeakerSeatsGrid(
                    hostSeat = host,
                    speakerSeats = others,
                    speakerReactions = mutableMapOf(),
                    currentTheme = starryTheme,
                    isRoomDarkMode = true,
                    activeRoomId = "room_test_1",
                    currentUserId = "u_host",
                    scope = scope,
                    onHostClick = {},
                    onSpeakerClick = { _, _ -> },
                    isCurrentUserSpeakerOrHost = true,
                    isCurrentUserHostOrModerator = true,
                    isEightSeatLayout = true
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("room_speaker_stage").assertExists()
        composeTestRule.onNodeWithTag("seat_badge_number_1", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("seat_badge_number_2", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("seat_badge_number_3", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("room_empty_seat_4").assertExists()
        composeTestRule.onNodeWithTag("room_empty_seat_8").assertExists()
    }

    @Test
    fun yeetalkBackdrop_andClearScreenOverlay_restoreHud() {
        var restored = false
        composeTestRule.setContent {
            MyApplicationTheme {
                Box(modifier = Modifier.size(360.dp, 640.dp)) {
                    YeetalkStarryNightBackdrop()
                    YeetalkClearScreenOverlay(onRestoreHud = { restored = true })
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("yeetalk_starry_night_backdrop").assertExists()
        composeTestRule.onNodeWithTag("room_clear_screen_return_button").assertIsDisplayed().performClick()
        assertTrue(restored)
    }

    @Test
    fun yeetalkEmojiDrawer_displaysAll15ReactionsAndFiresCallback() {
        var pickedUnicode = ""
        composeTestRule.setContent {
            MyApplicationTheme {
                YeetalkEmojiDrawerContent(
                    onReactionSelect = { _, unicode -> pickedUnicode = unicode }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("yeetalk_emoji_drawer").assertExists()
        val expectedSlugs = listOf(
            "sleep", "sad", "worship", "love_you", "bored",
            "rainbow_vomit", "cool", "cheer", "angry", "applause",
            "laugh", "thanks", "follow_me", "crazy", "crush"
        )
        expectedSlugs.forEach { slug ->
            composeTestRule.onNodeWithTag("yeetalk_emoji_item_$slug").assertExists()
        }
        composeTestRule.onNodeWithTag("yeetalk_emoji_item_cool").performClick()
        assertEquals("😎", pickedUnicode)
    }

    @Test
    fun yeetalkRoomMenuSheet_hasRealControls_noFakeVip_andTogglesLayoutAndClearScreen() {
        var layoutToggled = false
        var clearScreenClicked = false

        composeTestRule.setContent {
            MyApplicationTheme {
                YeetalkRoomMenuSheetContent(
                    currentThemeIndex = 0,
                    isDarkMode = true,
                    isCurrentUserHost = true,
                    screenShareEnabled = true,
                    isScreenSharing = false,
                    roomGamesEnabled = true,
                    realPeopleCount = 3,
                    pendingRequestsCount = 0,
                    unreadDmCount = 1,
                    isEightSeatLayout = false,
                    onThemeSelect = {},
                    onToggleLayoutSwitch = { layoutToggled = true },
                    onClearScreenClick = { clearScreenClicked = true },
                    onInviteClick = {},
                    onPeopleClick = {},
                    onMessagesClick = {},
                    onBubbleClick = {},
                    onEditRoomClick = {},
                    onScreenShareClick = {},
                    onGamesClick = {},
                    onReportClick = {},
                    onLeaveClick = {},
                    onDismiss = {},
                    hubBoardGamesAvailable = true
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("yeetalk_room_menu_sheet").assertExists()
        composeTestRule.onNodeWithTag("more_action_layout_switch").performScrollTo().performClick()
        assertTrue(layoutToggled)

        composeTestRule.onNodeWithTag("more_action_clear_screen").performScrollTo().performClick()
        assertTrue(clearScreenClicked)

        composeTestRule.onNodeWithText("VIP", ignoreCase = false).assertDoesNotExist()
    }

    @Test
    fun yeetalkHotRankingSheet_rendersActiveRoomAndGiftCta() {
        var giftClicked = false
        composeTestRule.setContent {
            MyApplicationTheme {
                YeetalkHotRankingSheetContent(
                    currentRoomId = "room_active_1",
                    currentRoomTitle = "Starry Chat Lounge",
                    currentRoomShortId = "FT1234",
                    currentRoomTag = "English",
                    currentRoomAvatarUrl = "",
                    currentRoomHeat = 25,
                    onRoomClick = {},
                    onSendGiftClick = { giftClicked = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("yeetalk_hot_ranking_sheet").assertExists()
        composeTestRule.onNodeWithTag("hot_ranking_help_button").performClick()
        composeTestRule.onNodeWithTag("hot_ranking_gift_cta").performClick()
        assertTrue(giftClicked)
    }

    @Test
    fun inRoomGameStage_lobbyShowsJoinTheGameAndClassicHeader() {
        val vroom = VroomGameState(
            roomId = "vr_1",
            code = "ABCD",
            game = "ludo",
            max = 4,
            hostUid = "host_1",
            status = "lobby",
            players = listOf(
                VroomGamePlayer(uid = "host_1", name = "Host", avatar = null, seat = 0, isHost = true)
            ),
            spectators = 1
        )
        var joinClicked = false

        composeTestRule.setContent {
            MyApplicationTheme {
                InRoomGameStage(
                    vroom = vroom,
                    room = null,
                    gameStateJson = null,
                    gameOver = null,
                    recentEmote = null,
                    hubAvailability = HubAvailability.Available,
                    currentUserId = "spectator_1",
                    soundEnabled = true,
                    hubHasBots = false,
                    onToggleSound = {},
                    onMinimize = {},
                    onTakeSeat = { joinClicked = true },
                    onStartGame = {},
                    onLeaveSeat = {},
                    onCloseGame = {},
                    onSendAction = { _, _ -> },
                    onSendEmote = {},
                    onPlayAgain = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("in_room_game_stage").assertExists()
        composeTestRule.onNodeWithTag("in_room_game_mode_header").assertExists()
        composeTestRule.onNodeWithTag("in_room_take_seat_button").performClick()
        assertTrue(joinClicked)
    }

    @Test
    fun inRoomGameStage_playingSpectatorShowsWatchingBanner() {
        val vroom = VroomGameState(
            roomId = "vr_2",
            code = "WXYZ",
            game = "ludo",
            max = 4,
            hostUid = "host_1",
            status = "playing",
            players = listOf(
                VroomGamePlayer(uid = "host_1", name = "Host", avatar = null, seat = 0, isHost = true),
                VroomGamePlayer(uid = "p_2", name = "P2", avatar = null, seat = 1, isHost = false)
            ),
            spectators = 2
        )
        val room = HubRoomState(
            code = "WXYZ",
            game = "ludo",
            max = 4,
            hostUid = "host_1",
            status = "playing",
            players = emptyList(),
            voiceRoomId = "vr_2",
            spectators = 2
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                InRoomGameStage(
                    vroom = vroom,
                    room = room,
                    gameStateJson = null,
                    gameOver = null,
                    recentEmote = null,
                    hubAvailability = HubAvailability.Available,
                    currentUserId = "spectator_99",
                    soundEnabled = true,
                    hubHasBots = false,
                    onToggleSound = {},
                    onMinimize = {},
                    onTakeSeat = {},
                    onStartGame = {},
                    onLeaveSeat = {},
                    onCloseGame = {},
                    onSendAction = { _, _ -> },
                    onSendEmote = {},
                    onPlayAgain = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("in_room_watching_banner").assertExists()
    }
}
