package com.example.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/**
 * Pure Kotlin contract, parser, and cache-merge helper for Supabase `app_bootstrap(p_known, p_extra)`.
 *
 * Uses Moshi (the project's standard JSON stack) so both Android runtime and JVM unit tests
 * behave identically with zero extra dependencies.
 *
 * Rules enforced:
 * 1. A section missing from `data` and NOT in `errors` is unchanged -> keep cached data and version.
 * 2. A section in `errors` keeps old cached data and old cached version -> caller falls back to old RPC.
 * 3. A section present in `data` (and not in `errors`) replaces cached data and version atomically.
 * 4. Malformed / non-object responses return null -> caller falls back to all old RPCs.
 */
object AppBootstrapHelper {
    const val SEC_FLAGS = "flags"
    const val SEC_MODERATION = "moderation"
    const val SEC_ACCOUNT_REVIEW = "account_review"
    const val SEC_BAN = "ban"
    const val SEC_DELETION = "deletion"
    const val SEC_SUPPORT = "support"
    const val SEC_GHOST = "ghost"
    const val SEC_GAMIFICATION = "gamification"
    const val SEC_LEVELS = "levels"
    const val SEC_COSMETICS = "cosmetics"
    const val SEC_GROUPS = "groups"
    const val SEC_ACTIVE_CALL = "active_call"
    const val SEC_UNREAD_NOTIFICATIONS = "unread_notifications"

    const val SEC_MISSIONS = "missions"
    const val SEC_LANGUAGE_PASS = "language_pass"
    const val SEC_REFERRAL = "referral"
    const val SEC_CHESTS = "chests"

    val CORE_SECTIONS: List<String> = listOf(
        SEC_FLAGS,
        SEC_MODERATION,
        SEC_ACCOUNT_REVIEW,
        SEC_BAN,
        SEC_DELETION,
        SEC_SUPPORT,
        SEC_GHOST,
        SEC_GAMIFICATION,
        SEC_LEVELS,
        SEC_COSMETICS,
        SEC_GROUPS,
        SEC_ACTIVE_CALL,
        SEC_UNREAD_NOTIFICATIONS
    )

    val EXTRA_SECTIONS: Set<String> = setOf(
        SEC_MISSIONS,
        SEC_LANGUAGE_PASS,
        SEC_REFERRAL,
        SEC_CHESTS
    )

    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val anyMapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val stringMapType = Types.newParameterizedType(Map::class.java, String::class.java, String::class.java)
    private val anyMapAdapter = moshi.adapter<Map<String, Any?>>(anyMapType).serializeNulls()
    private val stringMapAdapter = moshi.adapter<Map<String, String>>(stringMapType)
    private val anyAdapter = moshi.adapter(Any::class.java).serializeNulls()

    data class BootstrapResponse(
        val versions: Map<String, String>,
        val data: Map<String, String>, // raw JSON representation per section (e.g. "{}", "[]", "3", "null")
        val errors: Set<String>
    )

    data class MergeResult(
        val versions: Map<String, String>,
        val data: Map<String, String>,
        val changedSections: Map<String, String>,
        val erroredSections: Set<String>,
        val unchangedSections: Set<String>
    )

    fun parseResponse(rawJson: String?): BootstrapResponse? {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isBlank() || !trimmed.startsWith("{")) return null
        return try {
            val root = anyMapAdapter.fromJson(trimmed) ?: return null

            val versions = LinkedHashMap<String, String>()
            val versionsRaw = root["versions"]
            if (versionsRaw is Map<*, *>) {
                for ((k, v) in versionsRaw) {
                    val key = k?.toString()?.trim().orEmpty()
                    val hash = v?.toString()?.trim().orEmpty()
                    if (key.isNotBlank() && hash.isNotBlank()) {
                        versions[key] = hash
                    }
                }
            }

            val data = LinkedHashMap<String, String>()
            val dataRaw = root["data"]
            if (dataRaw is Map<*, *>) {
                for ((k, v) in dataRaw) {
                    val key = k?.toString()?.trim().orEmpty()
                    if (key.isBlank()) continue
                    data[key] = serializeJsonValue(v)
                }
            }

            val errors = LinkedHashSet<String>()
            val errorsRaw = root["errors"]
            if (errorsRaw is Iterable<*>) {
                for (item in errorsRaw) {
                    val name = item?.toString()?.trim().orEmpty()
                    if (name.isNotBlank()) errors.add(name)
                }
            }

            BootstrapResponse(versions = versions, data = data, errors = errors)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Merges a parsed `app_bootstrap` response into the cached versions & data maps.
     *
     * Note:
     * - Sections in [response.errors] NEVER overwrite cached data or cached version.
     * - Sections in [response.data] (and not errored) atomically update BOTH data and version.
     * - Sections missing from `data` and not in `errors` keep their cached data & version.
     */
    fun merge(
        cachedVersions: Map<String, String>,
        cachedData: Map<String, String>,
        response: BootstrapResponse,
        requestedSections: Collection<String> = CORE_SECTIONS
    ): MergeResult {
        val nextVersions = LinkedHashMap<String, String>(cachedVersions)
        val nextData = LinkedHashMap<String, String>(cachedData)
        val changed = LinkedHashMap<String, String>()
        val errored = LinkedHashSet<String>()
        val unchanged = LinkedHashSet<String>()

        val allSections = LinkedHashSet<String>().apply {
            addAll(requestedSections)
            addAll(response.data.keys)
            addAll(response.errors)
        }

        for (section in allSections) {
            if (section in response.errors) {
                // Keep old cached data and old cached version intact!
                errored.add(section)
                continue
            }
            if (response.data.containsKey(section)) {
                val rawVal = response.data.getValue(section)
                nextData[section] = rawVal
                val newHash = response.versions[section]
                if (!newHash.isNullOrBlank()) {
                    nextVersions[section] = newHash
                } else {
                    nextVersions.remove(section)
                }
                changed[section] = rawVal
            } else {
                // Unchanged: keep old cached data & version (do not erase existing version)
                unchanged.add(section)
                if (!nextVersions.containsKey(section) && nextData.containsKey(section)) {
                    val serverHash = response.versions[section]
                    if (!serverHash.isNullOrBlank()) {
                        nextVersions[section] = serverHash
                    }
                }
            }
        }

        return MergeResult(
            versions = nextVersions,
            data = nextData,
            changedSections = changed,
            erroredSections = errored,
            unchangedSections = unchanged
        )
    }

    fun buildKnownMap(
        cachedVersions: Map<String, String>,
        cachedData: Map<String, String>,
        extraRequested: Collection<String>
    ): Map<String, String> {
        val allowed = HashSet<String>(CORE_SECTIONS.size + extraRequested.size).apply {
            addAll(CORE_SECTIONS)
            addAll(extraRequested.filter { it in EXTRA_SECTIONS })
        }
        val known = LinkedHashMap<String, String>()
        for ((section, hash) in cachedVersions) {
            // Only claim a version as known if we actually still have cached data for it
            if (section in allowed && hash.isNotBlank() && cachedData.containsKey(section)) {
                known[section] = hash
            }
        }
        return known
    }

    fun parseStringMap(rawJson: String?): Map<String, String> {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isBlank() || !trimmed.startsWith("{")) return emptyMap()
        return try {
            val parsed = stringMapAdapter.fromJson(trimmed) ?: return emptyMap()
            LinkedHashMap(parsed)
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun serializeStringMap(map: Map<String, String>): String =
        stringMapAdapter.toJson(map)

    fun parseUnreadCount(rawJson: String?): Int? {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isBlank() || trimmed == "null") return null
        return trimmed.toDoubleOrNull()?.toInt()?.coerceAtLeast(0)
    }

    private fun serializeJsonValue(value: Any?): String {
        if (value == null) return "null"
        return when (value) {
            is Number -> {
                val d = value.toDouble()
                if (d.isFinite() && d == kotlin.math.floor(d) && d >= Long.MIN_VALUE.toDouble() && d <= Long.MAX_VALUE.toDouble()) {
                    d.toLong().toString()
                } else {
                    anyAdapter.toJson(value)
                }
            }
            else -> anyAdapter.toJson(value)
        }
    }
}
