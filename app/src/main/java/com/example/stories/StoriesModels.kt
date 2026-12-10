package com.example.stories

import androidx.compose.ui.graphics.Color
import com.example.hub.HubParsers
import org.json.JSONArray
import org.json.JSONObject

data class StoryItem(
    val id: String,
    val type: String, // "image" | "video" | "text"
    val url: String? = null,
    val text: String? = null,
    val bg: Int = 0,
    val caption: String? = null,
    val durSec: Int? = null,
    val tsMs: Long = 0L,
    val expMs: Long = 0L,
    val seen: Boolean = false,
    val reactions: Map<String, Int> = emptyMap(),
    val mine: String? = null,
    val views: Int? = null
)

data class StoryAuthor(
    val uid: String,
    val name: String,
    val avatar: String? = null,
    val allSeen: Boolean = false,
    val latestMs: Long = 0L,
    val items: List<StoryItem> = emptyList()
)

data class UserNote(
    val uid: String,
    val name: String,
    val avatar: String? = null,
    val text: String = "",
    val emoji: String = "",
    val tsMs: Long = 0L,
    val expMs: Long = 0L
)

data class StoryViewerEntry(
    val uid: String,
    val name: String,
    val avatar: String? = null,
    val tsMs: Long = 0L,
    val reaction: String? = null
)

data class StoryReplyQuote(
    val authorUid: String,
    val authorName: String,
    val storyId: String,
    val preview: String
)

val STORY_QUICK_EMOJIS = listOf("❤️", "😂", "🔥", "😮", "😭", "👏")

val STORY_GRADIENT_PRESETS: List<Pair<Color, Color>> = listOf(
    Color(0xFFFF7A18) to Color(0xFFAF002D), // 0: Sunset Flame
    Color(0xFF6366F1) to Color(0xFFEC4899), // 1: Indigo Berry
    Color(0xFF0EA5E9) to Color(0xFF22C55E), // 2: Ocean Mint
    Color(0xFF8B5CF6) to Color(0xFF06B6D4), // 3: Aurora
    Color(0xFFF59E0B) to Color(0xFFEF4444), // 4: Amber Coral
    Color(0xFF14B8A6) to Color(0xFF3B82F6), // 5: Lagoon
    Color(0xFFD946EF) to Color(0xFFF43F5E), // 6: Magenta Pulse
    Color(0xFF1E293B) to Color(0xFF475569), // 7: Slate Minimal
    Color(0xFF059669) to Color(0xFF10B981), // 8: Jade
    Color(0xFFE11D48) to Color(0xFFFB923C)  // 9: Rose Tangelo
)

object StoriesParsers {
    fun parseAuthorsArray(arr: JSONArray?): List<StoryAuthor> {
        if (arr == null) return emptyList()
        val list = mutableListOf<StoryAuthor>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            parseAuthor(obj)?.let { list.add(it) }
        }
        return list
    }

    fun parseAuthor(obj: JSONObject?): StoryAuthor? {
        if (obj == null) return null
        val uid = obj.optString("uid").ifBlank { obj.optString("id") }
        if (uid.isBlank()) return null
        val name = obj.optString("name").ifBlank { "Friend" }
        val avatar = obj.optString("avatar").takeIf { it.isNotBlank() && it != "null" }
        val latestMs = HubParsers.normalizeEpochMs(obj.optLong("latest", 0L))
        val itemsArr = obj.optJSONArray("items") ?: JSONArray()
        val items = mutableListOf<StoryItem>()
        for (j in 0 until itemsArr.length()) {
            val itemObj = itemsArr.optJSONObject(j) ?: continue
            parseStoryItem(itemObj)?.let { items.add(it) }
        }
        val computedAllSeen = if (obj.has("allSeen")) {
            obj.optBoolean("allSeen", false)
        } else {
            items.isNotEmpty() && items.all { it.seen }
        }
        return StoryAuthor(
            uid = uid,
            name = name,
            avatar = avatar,
            allSeen = computedAllSeen,
            latestMs = if (latestMs > 0L) latestMs else items.maxOfOrNull { it.tsMs } ?: 0L,
            items = items.sortedBy { it.tsMs }
        )
    }

    fun parseStoryItem(obj: JSONObject?): StoryItem? {
        if (obj == null) return null
        val id = obj.optString("id")
        if (id.isBlank()) return null
        val type = obj.optString("type", "image")
        val url = obj.optString("url").takeIf { it.isNotBlank() && it != "null" }
        val text = obj.optString("text").takeIf { it.isNotBlank() && it != "null" }
        val caption = obj.optString("caption").takeIf { it.isNotBlank() && it != "null" }
        val bg = obj.optInt("bg", 0).coerceIn(0, STORY_GRADIENT_PRESETS.lastIndex)
        val dur = if (obj.has("dur") && !obj.isNull("dur")) obj.optInt("dur") else null
        val tsMs = HubParsers.normalizeEpochMs(obj.optLong("ts", 0L))
        val expMs = HubParsers.normalizeEpochMs(obj.optLong("exp", 0L))
        val seen = obj.optBoolean("seen", false)
        val mine = obj.optString("mine").takeIf { it.isNotBlank() && it != "null" }
        val views = if (obj.has("views") && !obj.isNull("views")) obj.optInt("views") else null
        val reactObj = obj.optJSONObject("reactions")
        val reactions = mutableMapOf<String, Int>()
        if (reactObj != null) {
            val keys = reactObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val cnt = reactObj.optInt(k, 0)
                if (cnt > 0) reactions[k] = cnt
            }
        }
        return StoryItem(
            id = id,
            type = type,
            url = url,
            text = text,
            bg = bg,
            caption = caption,
            durSec = dur,
            tsMs = tsMs,
            expMs = expMs,
            seen = seen,
            reactions = reactions,
            mine = mine,
            views = views
        )
    }

    fun parseNotesArray(arr: JSONArray?): List<UserNote> {
        if (arr == null) return emptyList()
        val list = mutableListOf<UserNote>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            parseNote(obj)?.let { list.add(it) }
        }
        return list
    }

    fun parseNote(obj: JSONObject?): UserNote? {
        if (obj == null) return null
        val uid = obj.optString("uid")
        if (uid.isBlank()) return null
        val text = obj.optString("text").takeIf { it != "null" }.orEmpty()
        val emoji = obj.optString("emoji").takeIf { it != "null" }.orEmpty()
        if (text.isBlank() && emoji.isBlank()) return null
        return UserNote(
            uid = uid,
            name = obj.optString("name").ifBlank { "Friend" },
            avatar = obj.optString("avatar").takeIf { it.isNotBlank() && it != "null" },
            text = text,
            emoji = emoji,
            tsMs = HubParsers.normalizeEpochMs(obj.optLong("ts", 0L)),
            expMs = HubParsers.normalizeEpochMs(obj.optLong("exp", 0L))
        )
    }

    fun parseViewersArray(arr: JSONArray?): List<StoryViewerEntry> {
        if (arr == null) return emptyList()
        val list = mutableListOf<StoryViewerEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val uid = obj.optString("uid")
            if (uid.isBlank()) continue
            list.add(
                StoryViewerEntry(
                    uid = uid,
                    name = obj.optString("name").ifBlank { "Friend" },
                    avatar = obj.optString("avatar").takeIf { it.isNotBlank() && it != "null" },
                    tsMs = HubParsers.normalizeEpochMs(obj.optLong("ts", 0L)),
                    reaction = obj.optString("reaction").takeIf { it.isNotBlank() && it != "null" }
                        ?: obj.optString("emoji").takeIf { it.isNotBlank() && it != "null" }
                )
            )
        }
        return list.sortedByDescending { it.tsMs }
    }

    fun authorToJson(author: StoryAuthor): JSONObject = JSONObject().apply {
        put("uid", author.uid)
        put("name", author.name)
        if (!author.avatar.isNullOrBlank()) put("avatar", author.avatar)
        put("allSeen", author.allSeen)
        put("latest", author.latestMs)
        put("items", JSONArray().apply {
            author.items.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("type", item.type)
                    if (!item.url.isNullOrBlank()) put("url", item.url)
                    if (!item.text.isNullOrBlank()) put("text", item.text)
                    put("bg", item.bg)
                    if (!item.caption.isNullOrBlank()) put("caption", item.caption)
                    if (item.durSec != null) put("dur", item.durSec)
                    put("ts", item.tsMs)
                    put("exp", item.expMs)
                    put("seen", item.seen)
                    if (!item.mine.isNullOrBlank()) put("mine", item.mine)
                    if (item.views != null) put("views", item.views)
                    put("reactions", JSONObject().apply {
                        item.reactions.forEach { (k, v) -> put(k, v) }
                    })
                })
            }
        })
    }

    fun noteToJson(note: UserNote): JSONObject = JSONObject().apply {
        put("uid", note.uid)
        put("name", note.name)
        if (!note.avatar.isNullOrBlank()) put("avatar", note.avatar)
        put("text", note.text)
        put("emoji", note.emoji)
        put("ts", note.tsMs)
        put("exp", note.expMs)
    }
}
