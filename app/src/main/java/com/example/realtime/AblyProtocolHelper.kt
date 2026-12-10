package com.example.realtime

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure Kotlin helpers for Ably inbox channel naming, event serialization/parsing,
 * offline read-receipt batch merging, and non-regressing status transitions.
 */
object AblyProtocolHelper {
    const val INBOX_PREFIX = "inbox:"
    const val EVENT_MSG = "msg"
    const val EVENT_TYPING = "typing"
    const val EVENT_ACK = "ack"
    const val EVENT_READ = "read"

    val ALL_EVENT_NAMES: Array<String> = arrayOf(
        EVENT_MSG,
        EVENT_TYPING,
        EVENT_ACK,
        EVENT_READ
    )

    const val MAX_READ_BATCH_CIDS = 50

    data class ParsedReadPayload(
        val upToCid: String,
        val cids: List<String>
    )

    fun normalizeUid(uid: String?): String = uid?.trim()?.lowercase().orEmpty()

    fun formatInboxChannel(uid: String): String {
        val normalized = normalizeUid(uid)
        return if (normalized.isBlank()) "" else "$INBOX_PREFIX$normalized"
    }

    fun buildReadPayloadJson(upToCid: String, cids: List<String> = emptyList()): String {
        val cleanUpTo = upToCid.trim()
        val cleanCids = cids
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .takeLast(MAX_READ_BATCH_CIDS)
        return JSONObject().apply {
            if (cleanUpTo.isNotBlank()) {
                put("upToCid", cleanUpTo)
            }
            if (cleanCids.isNotEmpty()) {
                put("cids", JSONArray().apply {
                    cleanCids.forEach { put(it) }
                })
            }
        }.toString()
    }

    fun parseReadPayload(json: JSONObject?): ParsedReadPayload? {
        if (json == null) return null
        val cids = mutableListOf<String>()
        val arr = json.optJSONArray("cids")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotBlank() && item !in cids) {
                    cids.add(item)
                }
            }
        }
        val upToCid = json.optString("upToCid").trim()
            .ifBlank { json.optString("cid").trim() }
            .ifBlank { cids.lastOrNull().orEmpty() }
        if (upToCid.isBlank() && cids.isEmpty()) return null
        return ParsedReadPayload(
            upToCid = upToCid,
            cids = if (upToCid.isNotBlank() && upToCid !in cids) cids + upToCid else cids
        )
    }

    fun mergePendingRead(
        existing: ParsedReadPayload?,
        upToCid: String,
        cids: List<String>
    ): ParsedReadPayload? {
        val cleanUpTo = upToCid.trim().ifBlank { existing?.upToCid.orEmpty() }
        val mergedCids = ((existing?.cids ?: emptyList()) + cids.map { it.trim() })
            .filter { it.isNotBlank() }
            .distinct()
            .let { list ->
                if (cleanUpTo.isNotBlank() && cleanUpTo !in list) list + cleanUpTo else list
            }
            .takeLast(MAX_READ_BATCH_CIDS)
        if (cleanUpTo.isBlank() && mergedCids.isEmpty()) return null
        return ParsedReadPayload(
            upToCid = cleanUpTo.ifBlank { mergedCids.lastOrNull().orEmpty() },
            cids = mergedCids
        )
    }

    /**
     * Outgoing status rank guarantees strict monotonic progression:
     * FAILED/SENDING < SENT < DELIVERED < READ
     * A message already marked READ must never revert to DELIVERED or SENT.
     */
    fun statusRank(status: String): Int = when (status.uppercase()) {
        "FAILED", "SENDING" -> 0
        "SENT" -> 1
        "DELIVERED" -> 2
        "READ" -> 3
        else -> 0
    }

    fun canAdvanceOutgoingStatus(currentStatus: String, targetStatus: String): Boolean =
        statusRank(targetStatus) > statusRank(currentStatus)

    fun effectiveOutgoingDisplayStatus(rawStatus: String, readReceiptsEnabled: Boolean): String {
        val upper = rawStatus.uppercase()
        return if (upper == "READ" && !readReceiptsEnabled) {
            "DELIVERED"
        } else {
            upper
        }
    }
}
