package com.example

import com.example.mentions.MentionsHelper
import com.example.repository.GroupChatRepository
import com.example.service.PendingChatNavigationTarget
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MentionsHelperTest {

    @Test
    fun findMentionTokens_matchesLowercaseHandlesAndIgnoresEmailsOrDotPrefixes() {
        val text = "Hey @alice_1 and @bob22 check foo.bar@baz.com and email@domain.com plus @UpperCase and @everyone!"
        val tokens = MentionsHelper.findMentionTokens(text, caseSensitiveLowercaseOnly = true)

        assertEquals(listOf("alice_1", "bob22", "everyone"), tokens.map { it.username })

        // Verify start/end indices point strictly to '@username' without leading separator
        val first = tokens[0]
        assertEquals("@alice_1", text.substring(first.start, first.endExclusive))
        val second = tokens[1]
        assertEquals("@bob22", text.substring(second.start, second.endExclusive))
        val third = tokens[2]
        assertEquals("@everyone", text.substring(third.start, third.endExclusive))

        // Extract case-insensitively strips @everyone when includeEveryone = false
        val normalOnly = MentionsHelper.extractMentionedUsernames(text, includeEveryone = false)
        assertEquals(listOf("alice_1", "bob22", "uppercase"), normalOnly)
    }

    @Test
    fun extractActiveMentionQuery_andInsertMention_forcesLowercaseAndTrailingSpace() {
        val input1 = "Hello @Al"
        val active1 = MentionsHelper.extractActiveMentionQuery(input1, input1.length)
        assertNotNull(active1)
        assertEquals(6, active1?.atIndex)
        assertEquals("al", active1?.query)

        val (insertedText, newCursor) = MentionsHelper.insertMention(input1, input1.length, "Alice_Pro")
        assertEquals("Hello @alice_pro ", insertedText)
        assertEquals(insertedText.length, newCursor)

        // Mid-string insertion preserves suffix
        val input2 = "Hi @bo check this"
        val (midText, midCursor) = MentionsHelper.insertMention(input2, 6, "Bob_99")
        assertEquals("Hi @bob_99  check this", midText)
        assertEquals(11, midCursor)

        // Boundary check: email prefix must NOT trigger active mention
        assertNull(MentionsHelper.extractActiveMentionQuery("mail@al", 7))
        assertNull(MentionsHelper.extractActiveMentionQuery("first.last@al", 13))
    }

    @Test
    fun containsMentionForUser_respectsAllowEveryoneFlag() {
        val everyoneMsg = "Meeting starts now @everyone"
        assertTrue(MentionsHelper.containsMentionForUser(everyoneMsg, "alice", allowEveryone = true))
        assertFalse(MentionsHelper.containsMentionForUser(everyoneMsg, "alice", allowEveryone = false))

        val directMsg = "Hey @Alice_1 please review"
        assertTrue(MentionsHelper.containsMentionForUser(directMsg, "alice_1", allowEveryone = false))
        assertFalse(MentionsHelper.containsMentionForUser(directMsg, "bob", allowEveryone = false))
    }

    @Test
    fun groupRecipientPayload_omitsMentionedWhenNullAndIncludesWhenTrue() {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter(GroupRecipientPayload::class.java)

        val normalPayload = GroupRecipientPayload(
            recipient_id = "user-1",
            ciphertext = "abc",
            nonce = "n1",
            storage_path = null,
            mentioned = null
        )
        val normalJson = adapter.toJson(normalPayload)
        assertFalse("Expected null 'mentioned' to be omitted: $normalJson", normalJson.contains("mentioned"))

        val mentionedPayload = GroupRecipientPayload(
            recipient_id = "user-2",
            ciphertext = "def",
            nonce = "n2",
            storage_path = null,
            mentioned = true
        )
        val mentionedJson = adapter.toJson(mentionedPayload)
        assertTrue("Expected true 'mentioned' to be serialized: $mentionedJson", mentionedJson.contains("\"mentioned\":true"))
    }

    @Test
    fun groupChatRepository_mapsTooManyMentionsErrorAndPendingTargetCarriesIsMention() {
        val mapped = GroupChatRepository.mapGroupError("""{"message":"too_many_mentions"}""")
        assertEquals("You can mention up to 5 people in one message", mapped)

        val target = PendingChatNavigationTarget(
            kind = "group",
            groupId = "grp-123",
            isMention = true
        )
        assertTrue(target.isMention)
        assertEquals("grp-123", target.groupId)
    }
}
