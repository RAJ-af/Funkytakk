package com.example.ui.chat

/**
 * Pure-Kotlin helpers to guarantee deterministic message deduplication and strictly unique
 * LazyColumn item keys across DirectChat and GroupChat timelines.
 */
object ChatTimelineSafetyHelper {

    /**
     * Merges [primary] (persisted Room messages) and [secondary] (optimistic/in-flight messages),
     * deduplicating strictly by both [idSelector] and non-blank [clientIdSelector] so the same
     * logical message can never appear twice with colliding LazyColumn keys, then sorts ascending
     * by [timestampSelector].
     */
    inline fun <T> mergeAndDeduplicateMessages(
        primary: List<T>,
        secondary: List<T>,
        idSelector: (T) -> String,
        clientIdSelector: (T) -> String?,
        crossinline timestampSelector: (T) -> Long
    ): List<T> {
        val seenIds = HashSet<String>((primary.size + secondary.size) * 2)
        val seenClientIds = HashSet<String>((primary.size + secondary.size) * 2)
        val merged = ArrayList<T>(primary.size + secondary.size)

        for (item in primary) {
            val id = idSelector(item)
            val cid = clientIdSelector(item)?.takeIf { it.isNotBlank() }
            if (id.isNotBlank() && !seenIds.add(id)) continue
            if (cid != null && !seenClientIds.add(cid)) continue
            merged.add(item)
        }
        for (item in secondary) {
            val id = idSelector(item)
            val cid = clientIdSelector(item)?.takeIf { it.isNotBlank() }
            if (id.isNotBlank() && !seenIds.add(id)) continue
            if (cid != null && !seenClientIds.add(cid)) continue
            merged.add(item)
        }

        merged.sortBy { timestampSelector(it) }
        return merged
    }

    /**
     * Ensures a LazyColumn item key is never reused within the same timeline list,
     * preventing IllegalArgumentException ("Key was already used") even on malformed
     * or duplicated remote records / repeated date headers.
     */
    fun uniqueTimelineKey(baseKey: String, seenKeys: MutableSet<String>): String {
        val sanitized = baseKey.ifBlank { "item" }
        if (seenKeys.add(sanitized)) return sanitized
        var suffix = 2
        while (true) {
            val candidate = "${sanitized}_#$suffix"
            if (seenKeys.add(candidate)) return candidate
            suffix++
        }
    }
}
