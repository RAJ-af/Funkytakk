package com.example.mentions

import android.content.Context
import android.util.Log
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.example.BuildConfig
import com.example.MentionUserRow
import com.example.ResolveMentionsRequest
import com.example.SearchMentionableUsersRequest
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.ui.screens.home.tabs.SelfProfileLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class MentionTokenMatch(
    val start: Int,      // Index of '@'
    val endExclusive: Int,
    val username: String // Lowercase username without '@'
)

data class ActiveMentionQuery(
    val atIndex: Int,
    val cursorIndex: Int,
    val query: String    // Lowercase prefix typed after '@'
)

object MentionsHelper {
    const val MENTION_TAG = "mention_username"
    const val MAX_NORMAL_GROUP_MENTIONS = 5

    // Exact regex from spec: (^|[^A-Za-z0-9_.])@([a-z0-9_]{2,30})
    val MENTION_REGEX = Regex("(^|[^A-Za-z0-9_.])@([a-z0-9_]{2,30})")
    private val MENTION_CASE_INSENSITIVE_REGEX = Regex("(^|[^A-Za-z0-9_.])@([A-Za-z0-9_]{2,30})")
    private val VALID_USERNAME_CHARS_REGEX = Regex("^[A-Za-z0-9_]{0,30}$")

    /**
     * Finds all `@username` occurrences matching the backend spec pattern.
     */
    fun findMentionTokens(
        text: String,
        caseSensitiveLowercaseOnly: Boolean = true
    ): List<MentionTokenMatch> {
        if (text.isBlank()) return emptyList()
        val regex = if (caseSensitiveLowercaseOnly) MENTION_REGEX else MENTION_CASE_INSENSITIVE_REGEX
        return regex.findAll(text).map { match ->
            val leadingLen = match.groupValues[1].length
            val atStart = match.range.first + leadingLen
            val endExcl = match.range.last + 1
            val uname = match.groupValues[2].lowercase()
            MentionTokenMatch(start = atStart, endExclusive = endExcl, username = uname)
        }.toList()
    }

    /**
     * Extracts unique lowercase usernames mentioned in `text`, preserving order of appearance.
     */
    fun extractMentionedUsernames(
        text: String,
        includeEveryone: Boolean = true
    ): List<String> {
        return findMentionTokens(text, caseSensitiveLowercaseOnly = false)
            .map { it.username }
            .filter { includeEveryone || it != "everyone" }
            .distinct()
    }

    /**
     * Checks whether [text] mentions [myUsername] or `@everyone` (when [allowEveryone] is true).
     */
    fun containsMentionForUser(
        text: String,
        myUsername: String?,
        allowEveryone: Boolean = true
    ): Boolean {
        if (text.isBlank()) return false
        val tokens = findMentionTokens(text, caseSensitiveLowercaseOnly = false).map { it.username }
        if (tokens.isEmpty()) return false
        if (allowEveryone && tokens.contains("everyone")) return true
        val normalizedSelf = myUsername?.trim()?.lowercase()?.removePrefix("@")
        return !normalizedSelf.isNullOrBlank() && tokens.contains(normalizedSelf)
    }

    /**
     * Determines if the cursor is currently inside an active `@query` token.
     */
    fun extractActiveMentionQuery(text: String, cursorIndex: Int): ActiveMentionQuery? {
        if (text.isEmpty() || cursorIndex <= 0) return null
        val safeCursor = cursorIndex.coerceIn(0, text.length)
        var i = safeCursor - 1
        while (i >= 0) {
            val ch = text[i]
            if (ch == '@') {
                val prevAllowed = if (i == 0) true else !isBoundaryDisallowedBeforeAt(text[i - 1])
                if (!prevAllowed) return null
                val rawPrefix = text.substring(i + 1, safeCursor)
                if (!VALID_USERNAME_CHARS_REGEX.matches(rawPrefix)) return null
                return ActiveMentionQuery(
                    atIndex = i,
                    cursorIndex = safeCursor,
                    query = rawPrefix.lowercase()
                )
            }
            if (ch.isWhitespace() || (!ch.isLetterOrDigit() && ch != '_')) {
                return null
            }
            i--
        }
        return null
    }

    private fun isBoundaryDisallowedBeforeAt(ch: Char): Boolean {
        return ch.isLetterOrDigit() || ch == '_' || ch == '.'
    }

    /**
     * Replaces the active `@query` token ending at [cursorIndex] with `@username ` in lowercase.
     * Returns `(newText, newCursorPosition)`.
     */
    fun insertMention(text: String, cursorIndex: Int, username: String): Pair<String, Int> {
        val active = extractActiveMentionQuery(text, cursorIndex)
        return if (active != null) {
            insertMention(
                text = text,
                atStartIndex = active.atIndex,
                cursorIndex = active.cursorIndex,
                username = username
            )
        } else {
            val normalized = username.trim().removePrefix("@").lowercase()
            if (normalized.isEmpty()) return text to cursorIndex
            val replacement = "@$normalized "
            val safeCursor = cursorIndex.coerceIn(0, text.length)
            val before = text.substring(0, safeCursor)
            val after = text.substring(safeCursor)
            val needsSpace = before.isNotEmpty() && !before.last().isWhitespace()
            val prefix = if (needsSpace) " $replacement" else replacement
            val newText = before + prefix + after
            val newCursor = before.length + prefix.length
            newText to newCursor
        }
    }

    fun insertMention(
        text: String,
        atStartIndex: Int,
        cursorIndex: Int,
        username: String
    ): Pair<String, Int> {
        val normalized = username.trim().removePrefix("@").lowercase()
        if (normalized.isEmpty()) return text to cursorIndex
        val safeStart = atStartIndex.coerceIn(0, text.length)
        val safeCursor = cursorIndex.coerceIn(safeStart, text.length)
        val replacement = "@$normalized "
        val before = text.substring(0, safeStart)
        val after = text.substring(safeCursor)
        val newText = before + replacement + after
        val newCursor = before.length + replacement.length
        return newText to newCursor
    }

    /**
     * Builds an [AnnotatedString] with clickable `@username` highlight spans and optional Fluent emoji inline content.
     */
    fun buildMentionAnnotatedString(
        rawText: String,
        accentColor: Color,
        inlineEmojis: List<Pair<String, String>>? = null,
        extraMentionNames: List<String> = emptyList(),
        searchQuery: String = "",
        searchHighlightBg: Color = Color.Transparent,
        baseColor: Color? = null
    ): AnnotatedString = buildAnnotatedString {
        if (inlineEmojis.isNullOrEmpty()) {
            append(rawText)
        } else {
            var idx = 0
            while (idx < rawText.length) {
                var matchedUnicode: String? = null
                for ((_, unicode) in inlineEmojis) {
                    if (rawText.startsWith(unicode, idx)) {
                        matchedUnicode = unicode
                        break
                    }
                }
                if (matchedUnicode != null) {
                    appendInlineContent(matchedUnicode, matchedUnicode)
                    idx += matchedUnicode.length
                } else {
                    append(rawText[idx])
                    idx++
                }
            }
        }

        // Apply mention styles using MENTION_REGEX against the built AnnotatedString text
        val rendered = toAnnotatedString().text
        if (baseColor != null && rendered.isNotEmpty()) {
            addStyle(SpanStyle(color = baseColor), start = 0, end = rendered.length)
        }
        val tokens = findMentionTokens(rendered, caseSensitiveLowercaseOnly = true)
        for (token in tokens) {
            addStyle(
                style = SpanStyle(color = accentColor, fontWeight = FontWeight.Bold),
                start = token.start,
                end = token.endExclusive
            )
            addStringAnnotation(
                tag = MENTION_TAG,
                annotation = token.username,
                start = token.start,
                end = token.endExclusive
            )
        }

        // Also softly highlight sender display-name fallback tokens if not already matched as @username
        if (extraMentionNames.isNotEmpty()) {
            for (name in extraMentionNames) {
                if (name.isBlank()) continue
                val t = "@$name"
                var from = 0
                while (true) {
                    val i = rendered.indexOf(t, from)
                    if (i < 0) break
                    val alreadyMentioned = tokens.any { i >= it.start && i < it.endExclusive }
                    if (!alreadyMentioned) {
                        addStyle(
                            SpanStyle(color = accentColor, fontWeight = FontWeight.SemiBold),
                            i,
                            i + t.length
                        )
                    }
                    from = i + t.length
                }
            }
        }

        if (searchQuery.isNotBlank()) {
            var from = 0
            while (true) {
                val i = rendered.indexOf(searchQuery, from, ignoreCase = true)
                if (i < 0) break
                addStyle(SpanStyle(background = searchHighlightBg), i, i + searchQuery.length)
                from = i + searchQuery.length
            }
        }
    }

    /**
     * Extracts the mention username under character [offset] of [annotated].
     */
    fun mentionUsernameAt(annotated: AnnotatedString, offset: Int): String? {
        if (annotated.isEmpty()) return null
        val safeOffset = offset.coerceIn(0, annotated.length - 1)
        return annotated.getStringAnnotations(tag = MENTION_TAG, start = safeOffset, end = safeOffset)
            .firstOrNull()
            ?.item
            ?.takeIf { it.isNotBlank() }
    }
}

/**
 * In-field highlight VisualTransformation keeping 1:1 character indexing (OffsetMapping.Identity)
 * so cursor placement and IME composition remain completely unaffected.
 */
class MentionHighlightVisualTransformation(
    private val accentColor: Color
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val styled = buildAnnotatedString {
            append(raw)
            val tokens = MentionsHelper.findMentionTokens(raw, caseSensitiveLowercaseOnly = true)
            for (token in tokens) {
                addStyle(
                    style = SpanStyle(color = accentColor, fontWeight = FontWeight.Bold),
                    start = token.start,
                    end = token.endExclusive
                )
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }
}

object MentionsRepository {
    private const val TAG = "MentionsRepository"
    private val resolvedProfileCache = ConcurrentHashMap<String, MentionUserRow>()

    @Volatile
    private var cachedMyUsername: String? = null

    fun cacheUsers(rows: List<MentionUserRow>) {
        rows.forEach { row ->
            val clean = row.username.trim().lowercase()
            if (clean.isNotBlank() && row.user_id.isNotBlank()) {
                resolvedProfileCache[clean] = row.copy(username = clean)
            }
        }
    }

    fun getCachedMyUsername(context: Context): String? {
        val fromSelf = SelfProfileLoader.loadCached(context)?.payload?.username
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotBlank() }
        if (!fromSelf.isNullOrBlank()) {
            cachedMyUsername = fromSelf
            return fromSelf
        }
        return cachedMyUsername
    }

    suspend fun resolveMyUsername(context: Context): String? = withContext(Dispatchers.IO) {
        val quick = getCachedMyUsername(context)
        if (!quick.isNullOrBlank()) return@withContext quick
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val uid = SupabaseSessionManager.getUserId(context) ?: return@withContext null
            val auth = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: return@withContext null
            val resp = SupabaseClient.api.getProfile(
                auth = auth,
                authUserIdEq = "eq.$uid"
            )
            val uname = resp.body()?.firstOrNull()?.username?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            if (!uname.isNullOrBlank()) {
                cachedMyUsername = uname
            }
            uname
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "resolveMyUsername failed: ${e.message}")
            null
        }
    }

    suspend fun searchMentionableUsers(
        context: Context,
        scope: String,
        scopeId: String?,
        query: String,
        limit: Int = 15
    ): List<MentionUserRow> = withContext(Dispatchers.IO) {
        val cleanScope = scope.trim().lowercase()
        val cleanQuery = query.trim().lowercase()
        if (cleanScope == "global" && cleanQuery.length < 2) {
            return@withContext emptyList()
        }
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val auth = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext emptyList()
            val resp = SupabaseClient.api.searchMentionableUsersRpc(
                auth = auth,
                body = SearchMentionableUsersRequest(
                    p_scope = cleanScope,
                    p_scope_id = if (cleanScope == "global") null else scopeId,
                    p_query = cleanQuery,
                    p_limit = limit
                )
            )
            if (!resp.isSuccessful) {
                val errBody = resp.errorBody()?.string().orEmpty()
                Log.w(TAG, "searchMentionableUsers HTTP ${resp.code()}: $errBody")
                return@withContext emptyList()
            }
            val list = resp.body().orEmpty().map { it.copy(username = it.username.trim().lowercase()) }
            cacheUsers(list)
            list
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "searchMentionableUsers failed ($cleanScope): ${e.message}")
            emptyList()
        }
    }

    suspend fun resolveMentionByUsername(
        context: Context,
        username: String
    ): MentionUserRow? = withContext(Dispatchers.IO) {
        val clean = username.trim().removePrefix("@").lowercase()
        if (clean.isBlank() || clean == "everyone") {
            return@withContext null
        }
        resolvedProfileCache[clean]?.let { cached ->
            return@withContext cached
        }
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val auth = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext null
            val resp = SupabaseClient.api.resolveMentionsRpc(
                auth = auth,
                body = ResolveMentionsRequest(p_usernames = listOf(clean))
            )
            if (!resp.isSuccessful) {
                val errBody = resp.errorBody()?.string().orEmpty()
                Log.w(TAG, "resolveMentionByUsername($clean) HTTP ${resp.code()}: $errBody")
                return@withContext null
            }
            val rows = resp.body().orEmpty().map { it.copy(username = it.username.trim().lowercase()) }
            cacheUsers(rows)
            rows.firstOrNull { it.username == clean } ?: rows.firstOrNull()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "resolveMentionByUsername($clean) failed: ${e.message}")
            null
        }
    }

    fun clearOnLogout() {
        resolvedProfileCache.clear()
        cachedMyUsername = null
    }
}
