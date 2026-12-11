package com.example.hub

import android.content.Context
import com.example.R

object HubErrorMapper {
    /**
     * Maps known server ack error codes to friendly localized strings.
     * Unknown internal errors return null so the UI never displays raw error codes.
     */
    fun mapAckError(context: Context, rawError: String?): String? {
        val code = rawError?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return when (code) {
            "not_your_turn" -> context.getString(R.string.hub_err_not_your_turn)
            "room_not_found" -> context.getString(R.string.hub_err_room_not_found)
            "room_full" -> context.getString(R.string.hub_err_room_full)
            "already_started" -> context.getString(R.string.hub_err_already_started)
            "need_players" -> context.getString(R.string.hub_err_need_players)
            "too_large" -> context.getString(R.string.hub_err_too_large)
            "too_many" -> context.getString(R.string.hub_err_too_many)
            "daily_limit" -> context.getString(R.string.hub_err_daily_limit)
            "not_found" -> context.getString(R.string.hub_err_not_found)
            "blocked" -> context.getString(R.string.carrom_blocked_move)
            "bad_move", "invalid_move", "illegal_move" -> context.getString(R.string.hub_err_invalid_move)
            "timeout" -> context.getString(R.string.hub_err_timeout)
            "bad_shot", "media_not_configured", "games_disabled",
            "not_in_voice_room", "game_in_voice_room", "already_in_room", "not_host" -> null
            else -> null
        }
    }
}
