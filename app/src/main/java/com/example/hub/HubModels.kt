package com.example.hub

import org.json.JSONArray
import org.json.JSONObject

enum class HubAvailability {
    Available,
    Unavailable
}

data class HubTokenResponse(
    val token: String,
    val expiresAtMs: Long,
    val url: String
)

data class HubAck(
    val ok: Boolean,
    val error: String? = null,
    val data: JSONObject? = null
)

data class HubPlayer(
    val uid: String,
    val name: String,
    val avatar: String?,
    val level: Int = 1,
    val seat: Int = 0,
    val isHost: Boolean = false,
    val isBot: Boolean = false
)

data class HubRoomState(
    val code: String,
    val game: String,
    val max: Int,
    val hostUid: String,
    val status: String,
    val players: List<HubPlayer>,
    val voiceRoomId: String? = null,
    val spectators: Int = 0
)

data class VroomGamePlayer(
    val uid: String,
    val name: String,
    val avatar: String?,
    val level: Int = 1,
    val seat: Int = 0,
    val isHost: Boolean = false,
    val isBot: Boolean = false
)

data class VroomGameState(
    val roomId: String,
    val code: String,
    val game: String,
    val max: Int,
    val hostUid: String,
    val status: String,
    val players: List<VroomGamePlayer>,
    val spectators: Int = 0
)

data class HubEmoteEvent(
    val uid: String,
    val name: String,
    val emoji: String,
    val ts: Long = System.currentTimeMillis()
)

data class HubGameOver(
    val winner: Int?,
    val reason: String?,
    val raw: JSONObject? = null
)

// ---------------------------------------------------------------------------
// Game States (server-authoritative referee snapshots)
// ---------------------------------------------------------------------------

data class XoGameState(
    val board: List<Int?>,
    val turn: Int,
    val over: Boolean,
    val winner: Int?,
    val line: List<Int>,
    val deadlineMs: Long,
    val serverNowMs: Long
)

data class SnakesLastMove(
    val seat: Int,
    val from: Int,
    val to: Int,
    val via: String?,
    val dice: Int
)

data class SnakesGameState(
    val n: Int,
    val pos: List<Int>,
    val turn: Int,
    val dice: Int?,
    val last: SnakesLastMove?,
    val over: Boolean,
    val winner: Int?,
    val deadlineMs: Long,
    val serverNowMs: Long
)

data class LudoLastMove(
    val seat: Int,
    val token: Int,
    val from: Int,
    val to: Int,
    val dice: Int,
    val captured: Boolean
)

data class LudoGameState(
    val n: Int,
    val colors: List<Int>,
    val tokens: List<List<Int>>,
    val turn: Int,
    val phase: String,
    val dice: Int?,
    val legal: List<Int>,
    val last: LudoLastMove?,
    val over: Boolean,
    val winner: Int?,
    val deadlineMs: Long,
    val serverNowMs: Long
)

// Carrom models
data class CarromCfg(
    val coinR: Float = 21f,
    val strikerR: Float = 28f,
    val pocketR: Float = 48f,
    val baseY: List<Float> = listOf(865f, 135f),
    val xMin: Float = 210f,
    val xMax: Float = 790f,
    val maxAngle: Float = 1.4f,
    val frameHz: Int = 30
)

data class CarromCoin(
    val id: Int,
    val color: Int, // 0 white, 1 black, 2 queen
    val x: Float,
    val y: Float
)

data class CarromQueenState(
    val st: String = "board", // "board" | "pending" | "pocketed"
    val by: Int? = null
)

data class CarromFrame(
    val f: Int,
    val bodies: List<Triple<Int, Float, Float>> // (bodyIndex, x, y); x == -1f means pocketed
)

data class CarromPocketEvent(
    val id: Int,
    val c: Int?,
    val pocket: Int?,
    val f: Int
)

data class CarromLastShot(
    val seat: Int,
    val shotNo: Int,
    val x: Float,
    val angle: Float,
    val power: Float,
    val sy: Float,
    val frames: List<CarromFrame>,
    val pockets: List<CarromPocketEvent>,
    val strikerPocket: CarromPocketEvent?,
    val events: List<String>,
    val continues: Boolean
)

data class CarromGameState(
    val cfg: CarromCfg,
    val coins: List<CarromCoin>,
    val done: List<List<Int>>, // [whiteIds, blackIds]
    val queen: CarromQueenState,
    val turn: Int,
    val shots: Int,
    val shotNo: Int,
    val last: CarromLastShot?,
    val over: Boolean,
    val winner: Int?,
    val deadlineMs: Long,
    val serverNowMs: Long
)

object HubParsers {
    fun normalizeEpochMs(raw: Long): Long {
        if (raw <= 0L) return 0L
        return if (raw < 10_000_000_000L) raw * 1000L else raw
    }

    fun parseRoomState(obj: JSONObject?): HubRoomState? {
        if (obj == null) return null
        val code = obj.optString("code").ifBlank { obj.optString("roomCode") }
        val game = obj.optString("game")
        if (code.isBlank() || game.isBlank()) return null
        val max = obj.optInt("max", 2).coerceAtLeast(2)
        val hostUid = obj.optString("hostUid").ifBlank { obj.optString("host") }
        val rawStatus = obj.optString("status", "waiting")
        val status = when (rawStatus.lowercase()) {
            "lobby" -> "waiting"
            "ended" -> "over"
            else -> rawStatus
        }
        val playersArr = obj.optJSONArray("players") ?: JSONArray()
        val players = mutableListOf<HubPlayer>()
        for (i in 0 until playersArr.length()) {
            val p = playersArr.optJSONObject(i) ?: continue
            val uid = p.optString("uid").ifBlank { p.optString("id") }
            if (uid.isBlank()) continue
            val seat = if (p.has("seat")) p.optInt("seat", i) else i
            val isBot = p.optBoolean("bot", false)
            val isHost = !isBot && p.optBoolean("isHost", uid == hostUid || i == 0)
            val defaultName = if (isBot) "Practice Bot" else "Player"
            players.add(
                HubPlayer(
                    uid = uid,
                    name = p.optString("name").ifBlank { defaultName },
                    avatar = if (isBot) null else p.optString("avatar").takeIf { it.isNotBlank() && it != "null" },
                    level = p.optInt("level", 1).coerceAtLeast(1),
                    seat = seat,
                    isHost = isHost,
                    isBot = isBot
                )
            )
        }
        val voiceRoomId = obj.optString("voiceRoomId")
            .ifBlank { obj.optString("link") }
            .ifBlank { obj.optString("roomId") }
            .takeIf { it.isNotBlank() && it != "null" }
        val spectators = when {
            obj.has("spectators") && !obj.isNull("spectators") -> obj.optInt("spectators", 0)
            obj.has("spectatorCount") && !obj.isNull("spectatorCount") -> obj.optInt("spectatorCount", 0)
            else -> 0
        }.coerceAtLeast(0)
        return HubRoomState(
            code = code,
            game = game,
            max = max,
            hostUid = hostUid.ifBlank { players.firstOrNull { it.isHost }?.uid.orEmpty() },
            status = status,
            players = players.sortedBy { it.seat },
            voiceRoomId = voiceRoomId,
            spectators = spectators
        )
    }

    fun parseVroomGameState(obj: JSONObject?): VroomGameState? {
        if (obj == null) return null
        if (obj.optBoolean("closed", false)) return null
        val roomId = obj.optString("link")
            .ifBlank { obj.optString("roomId") }
            .ifBlank { obj.optString("voiceRoomId") }
            .takeIf { it != "null" }
            .orEmpty()
        val code = obj.optString("code").ifBlank { obj.optString("roomCode") }
        val game = obj.optString("game")
        val rawStatus = obj.optString("status", "waiting")
        val status = when (rawStatus.lowercase()) {
            "lobby" -> "waiting"
            "ended" -> "over"
            else -> rawStatus
        }
        if (code.isBlank() || game.isBlank() || status == "none" || status == "closed") return null
        val max = obj.optInt("max", 2).coerceAtLeast(2)
        val hostUid = obj.optString("hostUid").ifBlank { obj.optString("host") }
        val playersArr = obj.optJSONArray("players") ?: JSONArray()
        val players = mutableListOf<VroomGamePlayer>()
        for (i in 0 until playersArr.length()) {
            val p = playersArr.optJSONObject(i) ?: continue
            val uid = p.optString("uid").ifBlank { p.optString("id") }
            if (uid.isBlank()) continue
            val seat = if (p.has("seat")) p.optInt("seat", i) else i
            val isBot = p.optBoolean("bot", false)
            val isHost = !isBot && p.optBoolean("isHost", uid == hostUid || i == 0)
            val defaultName = if (isBot) "Practice Bot" else "Player"
            players.add(
                VroomGamePlayer(
                    uid = uid,
                    name = p.optString("name").ifBlank { defaultName },
                    avatar = if (isBot) null else p.optString("avatar").takeIf { it.isNotBlank() && it != "null" },
                    level = p.optInt("level", 1).coerceAtLeast(1),
                    seat = seat,
                    isHost = isHost,
                    isBot = isBot
                )
            )
        }
        val spectators = when {
            obj.has("spectators") && !obj.isNull("spectators") -> obj.optInt("spectators", 0)
            obj.has("spectatorCount") && !obj.isNull("spectatorCount") -> obj.optInt("spectatorCount", 0)
            else -> 0
        }.coerceAtLeast(0)
        return VroomGameState(
            roomId = roomId,
            code = code,
            game = game,
            max = max,
            hostUid = hostUid.ifBlank { players.firstOrNull { it.isHost }?.uid.orEmpty() },
            status = status,
            players = players.sortedBy { it.seat },
            spectators = spectators
        )
    }

    fun parseXoState(obj: JSONObject): XoGameState {
        val state = obj.optJSONObject("state") ?: obj
        val boardArr = state.optJSONArray("board") ?: JSONArray()
        val board = MutableList<Int?>(9) { null }
        for (i in 0 until minOf(9, boardArr.length())) {
            if (!boardArr.isNull(i)) {
                board[i] = boardArr.optInt(i)
            }
        }
        val lineArr = state.optJSONArray("line")
        val line = if (lineArr != null) {
            List(lineArr.length()) { idx -> lineArr.optInt(idx, -1) }.filter { it in 0..8 }
        } else emptyList()
        val serverNow = normalizeEpochMs(obj.optLong("serverNow", state.optLong("serverNow", System.currentTimeMillis())))
        val deadline = normalizeEpochMs(obj.optLong("deadline", state.optLong("deadline", 0L)))
        return XoGameState(
            board = board,
            turn = state.optInt("turn", 0),
            over = state.optBoolean("over", false),
            winner = if (state.has("winner") && !state.isNull("winner")) state.optInt("winner") else null,
            line = line,
            deadlineMs = deadline,
            serverNowMs = serverNow
        )
    }

    fun parseSnakesState(obj: JSONObject): SnakesGameState {
        val state = obj.optJSONObject("state") ?: obj
        val posArr = state.optJSONArray("pos") ?: JSONArray()
        val pos = List(posArr.length()) { idx -> posArr.optInt(idx, 1) }
        val lastObj = state.optJSONObject("last")
        val last = if (lastObj != null) {
            SnakesLastMove(
                seat = lastObj.optInt("seat", 0),
                from = lastObj.optInt("from", 1),
                to = lastObj.optInt("to", 1),
                via = lastObj.optString("via").takeIf { it.isNotBlank() && it != "null" },
                dice = lastObj.optInt("dice", 0)
            )
        } else null
        val serverNow = normalizeEpochMs(obj.optLong("serverNow", state.optLong("serverNow", System.currentTimeMillis())))
        val deadline = normalizeEpochMs(obj.optLong("deadline", state.optLong("deadline", 0L)))
        return SnakesGameState(
            n = state.optInt("n", pos.size.coerceAtLeast(2)),
            pos = pos,
            turn = state.optInt("turn", 0),
            dice = if (state.has("dice") && !state.isNull("dice")) state.optInt("dice") else null,
            last = last,
            over = state.optBoolean("over", false),
            winner = if (state.has("winner") && !state.isNull("winner")) state.optInt("winner") else null,
            deadlineMs = deadline,
            serverNowMs = serverNow
        )
    }

    fun parseLudoState(obj: JSONObject): LudoGameState {
        val state = obj.optJSONObject("state") ?: obj
        val colorsArr = state.optJSONArray("colors") ?: JSONArray()
        val colors = List(colorsArr.length()) { idx -> colorsArr.optInt(idx, idx) }
        val tokensArr = state.optJSONArray("tokens") ?: JSONArray()
        val tokens = List(tokensArr.length()) { sIdx ->
            val seatTokens = tokensArr.optJSONArray(sIdx) ?: JSONArray()
            List(seatTokens.length()) { tIdx -> seatTokens.optInt(tIdx, -1) }
        }
        val legalArr = state.optJSONArray("legal") ?: JSONArray()
        val legal = List(legalArr.length()) { idx -> legalArr.optInt(idx, -1) }.filter { it >= 0 }
        val lastObj = state.optJSONObject("last")
        val last = if (lastObj != null) {
            LudoLastMove(
                seat = lastObj.optInt("seat", 0),
                token = lastObj.optInt("token", 0),
                from = lastObj.optInt("from", -1),
                to = lastObj.optInt("to", -1),
                dice = lastObj.optInt("dice", 0),
                captured = lastObj.optBoolean("captured", false) || lastObj.optBoolean("kick", false)
            )
        } else null
        val serverNow = normalizeEpochMs(obj.optLong("serverNow", state.optLong("serverNow", System.currentTimeMillis())))
        val deadline = normalizeEpochMs(obj.optLong("deadline", state.optLong("deadline", 0L)))
        return LudoGameState(
            n = state.optInt("n", tokens.size.coerceAtLeast(2)),
            colors = if (colors.isNotEmpty()) colors else List(tokens.size.coerceAtLeast(2)) { it },
            tokens = tokens,
            turn = state.optInt("turn", 0),
            phase = state.optString("phase", "roll"),
            dice = if (state.has("dice") && !state.isNull("dice")) state.optInt("dice") else null,
            legal = legal,
            last = last,
            over = state.optBoolean("over", false),
            winner = if (state.has("winner") && !state.isNull("winner")) state.optInt("winner") else null,
            deadlineMs = deadline,
            serverNowMs = serverNow
        )
    }

    fun parseCarromState(obj: JSONObject): CarromGameState {
        val state = obj.optJSONObject("state") ?: obj
        val cfgObj = state.optJSONObject("cfg")
        val baseYArr = cfgObj?.optJSONArray("baseY")
        val baseY = if (baseYArr != null && baseYArr.length() >= 2) {
            listOf(baseYArr.optDouble(0, 865.0).toFloat(), baseYArr.optDouble(1, 135.0).toFloat())
        } else {
            listOf(865f, 135f)
        }
        val cfg = CarromCfg(
            coinR = cfgObj?.optDouble("coinR", 21.0)?.toFloat() ?: 21f,
            strikerR = cfgObj?.optDouble("strikerR", 28.0)?.toFloat() ?: 28f,
            pocketR = cfgObj?.optDouble("pocketR", 48.0)?.toFloat() ?: 48f,
            baseY = baseY,
            xMin = cfgObj?.optDouble("xMin", 210.0)?.toFloat() ?: 210f,
            xMax = cfgObj?.optDouble("xMax", 790.0)?.toFloat() ?: 790f,
            maxAngle = cfgObj?.optDouble("maxAngle", 1.4)?.toFloat() ?: 1.4f,
            frameHz = cfgObj?.optInt("frameHz", 30)?.coerceAtLeast(1) ?: 30
        )

        val coinsArr = state.optJSONArray("coins") ?: JSONArray()
        val coins = buildList {
            for (i in 0 until coinsArr.length()) {
                val c = coinsArr.optJSONArray(i) ?: continue
                if (c.length() < 4) continue
                add(
                    CarromCoin(
                        id = c.optInt(0, i),
                        color = c.optInt(1, 0),
                        x = c.optDouble(2, 500.0).toFloat(),
                        y = c.optDouble(3, 500.0).toFloat()
                    )
                )
            }
        }

        val doneArr = state.optJSONArray("done")
        val done = if (doneArr != null) {
            List(doneArr.length()) { sIdx ->
                val sub = doneArr.optJSONArray(sIdx) ?: JSONArray()
                List(sub.length()) { k -> sub.optInt(k, 0) }
            }
        } else listOf(emptyList(), emptyList())

        val qObj = state.optJSONObject("queen")
        val queen = CarromQueenState(
            st = qObj?.optString("st", "board") ?: "board",
            by = if (qObj != null && qObj.has("by") && !qObj.isNull("by")) qObj.optInt("by") else null
        )

        val lastObj = state.optJSONObject("last")
        val last = if (lastObj != null) {
            val framesArr = lastObj.optJSONArray("frames") ?: JSONArray()
            val frames = buildList {
                for (fi in 0 until framesArr.length()) {
                    val fEntry = framesArr.optJSONArray(fi) ?: continue
                    if (fEntry.length() < 2) continue
                    val fNum = fEntry.optInt(0, fi + 1)
                    val flat = fEntry.optJSONArray(1) ?: JSONArray()
                    val bodies = buildList {
                        var bi = 0
                        while (bi + 2 < flat.length()) {
                            val id = flat.optInt(bi, -1)
                            val rawX = flat.optInt(bi + 1, -1)
                            val rawY = flat.optInt(bi + 2, -1)
                            val x = if (rawX == -1) -1f else rawX / 10f
                            val y = if (rawY == -1) -1f else rawY / 10f
                            if (id >= 0) add(Triple(id, x, y))
                            bi += 3
                        }
                    }
                    add(CarromFrame(f = fNum, bodies = bodies))
                }
            }
            val pocketsArr = lastObj.optJSONArray("pockets") ?: JSONArray()
            val pockets = buildList {
                for (pi in 0 until pocketsArr.length()) {
                    val p = pocketsArr.optJSONObject(pi) ?: continue
                    add(
                        CarromPocketEvent(
                            id = p.optInt("id", -1),
                            c = if (p.has("c") && !p.isNull("c")) p.optInt("c") else null,
                            pocket = if (p.has("pocket") && !p.isNull("pocket")) p.optInt("pocket") else null,
                            f = p.optInt("f", 1)
                        )
                    )
                }
            }
            val spObj = lastObj.optJSONObject("strikerPocket")
            val strikerPocket = if (spObj != null) {
                CarromPocketEvent(
                    id = 19,
                    c = null,
                    pocket = if (spObj.has("pocket") && !spObj.isNull("pocket")) spObj.optInt("pocket") else null,
                    f = spObj.optInt("f", 1)
                )
            } else null

            val evArr = lastObj.optJSONArray("events") ?: JSONArray()
            val events = List(evArr.length()) { ei -> evArr.optString(ei) }.filter { it.isNotBlank() }

            CarromLastShot(
                seat = lastObj.optInt("seat", 0),
                shotNo = lastObj.optInt("shotNo", 0),
                x = lastObj.optDouble("x", 500.0).toFloat(),
                angle = lastObj.optDouble("angle", 0.0).toFloat(),
                power = lastObj.optDouble("power", 0.0).toFloat(),
                sy = lastObj.optDouble("sy", cfg.baseY.firstOrNull()?.toDouble() ?: 865.0).toFloat(),
                frames = frames,
                pockets = pockets,
                strikerPocket = strikerPocket,
                events = events,
                continues = lastObj.optBoolean("continues", false)
            )
        } else null

        val serverNow = normalizeEpochMs(obj.optLong("serverNow", state.optLong("serverNow", System.currentTimeMillis())))
        val deadline = normalizeEpochMs(obj.optLong("deadline", state.optLong("deadline", 0L)))
        return CarromGameState(
            cfg = cfg,
            coins = coins,
            done = done,
            queen = queen,
            turn = state.optInt("turn", 0),
            shots = state.optInt("shots", 0),
            shotNo = state.optInt("shotNo", last?.shotNo ?: 0),
            last = last,
            over = state.optBoolean("over", false),
            winner = if (state.has("winner") && !state.isNull("winner")) state.optInt("winner") else null,
            deadlineMs = deadline,
            serverNowMs = serverNow
        )
    }
}
