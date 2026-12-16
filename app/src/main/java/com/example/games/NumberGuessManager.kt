package com.example.games

import android.content.Context
import android.util.Log
import com.example.AppFlagsRepository
import com.example.NumberGameIdRequest
import com.example.StartNumberGameRequest
import com.example.SubmitNumberGuessRequest
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.diagnostics.CrashAndErrorReporter
import com.example.realtime.RealtimeTableEvent
import com.example.realtime.VoiceRoomRealtimeManager
import com.example.util.ErrorMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import kotlin.math.max
import kotlin.random.Random

/**
 * Manages turn-based Number Guess party games inside voice rooms.
 * - Uses Realtime (`room_number_games` and `room_number_guesses`) with event-driven `number_game_tick`.
 * - Zero polling loops. Random 0..500ms jitter prevents thundering-herd ticks across room phones.
 * - Never stores, computes, or requests the secret number before game completion.
 */
object NumberGuessManager {
    private const val TAG = "NumberGuessManager"

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + com.example.util.networkOnlyExceptionHandler(TAG)
    )
    private val actionMutex = Mutex()

    private val _state = MutableStateFlow(NumberGuessUiState())
    val state: StateFlow<NumberGuessUiState> = _state.asStateFlow()

    private val _notices = MutableSharedFlow<RoomGameNotice>(extraBufferCapacity = 16)
    val notices: SharedFlow<RoomGameNotice> = _notices.asSharedFlow()

    private var scheduledTickJob: Job? = null
    @Volatile
    private var lastTickedPhaseKey: String? = null

    fun onRoomEntered(context: Context, roomId: String) {
        if (roomId.isBlank()) return
        val ctx = context.applicationContext
        val previousRoomId = _state.value.activeRoomId
        if (!previousRoomId.isNullOrBlank() && previousRoomId != roomId) {
            cancelTickJob()
            lastTickedPhaseKey = null
            VoiceRoomRealtimeManager.leaveNumberGameGuesses()
            _state.value = NumberGuessUiState(activeRoomId = roomId)
        } else {
            _state.update { it.copy(activeRoomId = roomId) }
        }

        scope.launch {
            refreshOpenGameForRoom(ctx, roomId)
        }
    }

    fun startGame(context: Context, roomId: String) {
        val ctx = context.applicationContext
        if (roomId.isBlank() || !AppFlagsRepository.flags.value.roomGamesEnabled) return

        scope.launch {
            actionMutex.withLock {
                if (_state.value.isStarting || _state.value.activeRoomId != roomId) return@withLock
                _state.update { it.copy(isStarting = true) }
                try {
                    val token = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                    if (token == null) {
                        _state.update { it.copy(isStarting = false) }
                        _notices.tryEmit(RoomGameNotice.ReauthRequired("Please sign in again to start a game."))
                        return@withLock
                    }

                    var resp = SupabaseClient.api.startNumberGameRpc(
                        auth = token,
                        body = StartNumberGameRequest(p_room_id = roomId)
                    )
                    if (resp.code() == 401 && !SupabaseSessionManager.forceRefreshSession(ctx).isNullOrBlank()) {
                        val retryToken = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                        if (retryToken != null) {
                            resp = SupabaseClient.api.startNumberGameRpc(
                                auth = retryToken,
                                body = StartNumberGameRequest(p_room_id = roomId)
                            )
                        }
                    }

                    if (!resp.isSuccessful) {
                        val errRaw = resp.errorBody()?.string()
                        val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("start_number_game", resp.code(), errRaw)
                        CrashAndErrorReporter.recordRoomOrGameVerbose(
                            isError = resp.code() >= 500,
                            category = "ROOM_GAME",
                            source = "NumberGuessManager.startGame",
                            message = crumb,
                            detail = "roomId=$roomId http=${resp.code()}"
                        )
                        handleErrorResponse(ctx, roomId, resp.code(), errRaw)
                        _state.update { it.copy(isStarting = false) }
                        return@withLock
                    }

                    val raw = resp.body()?.string().orEmpty()
                    val parsed = parseNumberGuessGameState(raw)
                    if (parsed == null) {
                        CrashAndErrorReporter.recordRoomOrGameVerbose(
                            isError = true,
                            category = "ROOM_GAME",
                            source = "NumberGuessManager.startGame",
                            message = "Failed to parse start_number_game state",
                            detail = "roomId=$roomId body=${raw.take(260)}"
                        )
                        _state.update { it.copy(isStarting = false) }
                        _notices.tryEmit(RoomGameNotice.ToastMessage("Couldn't start Number Guess. Try again"))
                        return@withLock
                    }

                    RoomGamesManager.dismissGamesPicker()
                    RoomGamesManager.dismissResultSheet()
                    _state.update {
                        it.copy(
                            isStarting = false,
                            resultSheetState = null,
                            lastFeedbackResult = null,
                            lastFeedbackTurnNo = -1
                        )
                    }
                    applyGameState(ctx, parsed, autoOpenIfJoinedAndPlaying = true)
                    VoiceRoomRealtimeManager.subscribeNumberGameGuesses(parsed.gameId)
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("start_number_game", throwable = e)
                    CrashAndErrorReporter.recordRoomOrGameVerbose(
                        isError = !ErrorMapper.isNetworkException(e),
                        category = "ROOM_GAME",
                        source = "NumberGuessManager.startGame",
                        message = crumb,
                        detail = "roomId=$roomId",
                        throwable = e
                    )
                    _state.update { it.copy(isStarting = false) }
                    _notices.tryEmit(RoomGameNotice.ToastMessage("Network issue starting game. Try again"))
                }
            }
        }
    }

    fun joinGame(context: Context, gameId: String) {
        val ctx = context.applicationContext
        val roomId = _state.value.activeRoomId
        if (gameId.isBlank() || roomId.isNullOrBlank()) return
        if (!AppFlagsRepository.flags.value.roomGamesEnabled) return

        scope.launch {
            actionMutex.withLock {
                if (_state.value.isJoining) return@withLock
                _state.update { it.copy(isJoining = true) }
                try {
                    val token = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                    if (token == null) {
                        _state.update { it.copy(isJoining = false) }
                        _notices.tryEmit(RoomGameNotice.ReauthRequired("Please sign in again to join."))
                        return@withLock
                    }

                    var resp = SupabaseClient.api.joinNumberGameRpc(
                        auth = token,
                        body = NumberGameIdRequest(p_game_id = gameId)
                    )
                    if (resp.code() == 401 && !SupabaseSessionManager.forceRefreshSession(ctx).isNullOrBlank()) {
                        val retryToken = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                        if (retryToken != null) {
                            resp = SupabaseClient.api.joinNumberGameRpc(
                                auth = retryToken,
                                body = NumberGameIdRequest(p_game_id = gameId)
                            )
                        }
                    }

                    if (!resp.isSuccessful) {
                        val errRaw = resp.errorBody()?.string()
                        val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("join_number_game", resp.code(), errRaw)
                        CrashAndErrorReporter.recordRoomOrGameVerbose(
                            isError = resp.code() >= 500,
                            category = "ROOM_GAME",
                            source = "NumberGuessManager.joinGame",
                            message = crumb,
                            detail = "roomId=$roomId gameId=$gameId http=${resp.code()}"
                        )
                        handleErrorResponse(ctx, roomId, resp.code(), errRaw, gameId)
                        _state.update { it.copy(isJoining = false) }
                        return@withLock
                    }

                    val raw = resp.body()?.string().orEmpty()
                    val parsed = parseNumberGuessGameState(raw)
                    _state.update { it.copy(isJoining = false) }
                    if (parsed != null) {
                        applyGameState(ctx, parsed, autoOpenIfJoinedAndPlaying = true)
                        VoiceRoomRealtimeManager.subscribeNumberGameGuesses(parsed.gameId)
                        loadAllGuessesForGame(ctx, parsed.gameId, roomId)
                    } else {
                        fetchGameStateAndGuesses(ctx, gameId, roomId)
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("join_number_game", throwable = e)
                    CrashAndErrorReporter.recordRoomOrGameVerbose(
                        isError = !ErrorMapper.isNetworkException(e),
                        category = "ROOM_GAME",
                        source = "NumberGuessManager.joinGame",
                        message = crumb,
                        detail = "roomId=$roomId gameId=$gameId",
                        throwable = e
                    )
                    _state.update { it.copy(isJoining = false) }
                    _notices.tryEmit(RoomGameNotice.ToastMessage("Network issue joining game. Try again"))
                }
            }
        }
    }

    fun submitGuess(context: Context, gameId: String, guess: Int) {
        val ctx = context.applicationContext
        val roomId = _state.value.activeRoomId ?: return
        if (gameId.isBlank() || guess !in 1..100) {
            _notices.tryEmit(RoomGameNotice.ToastMessage("Pick a number between 1 and 100"))
            return
        }

        scope.launch {
            actionMutex.withLock {
                if (_state.value.isSubmittingGuess || _state.value.activeRoomId != roomId) return@withLock
                _state.update { it.copy(isSubmittingGuess = true) }
                try {
                    val token = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                    if (token == null) {
                        _state.update { it.copy(isSubmittingGuess = false) }
                        _notices.tryEmit(RoomGameNotice.ReauthRequired("Please sign in again."))
                        return@withLock
                    }

                    var resp = SupabaseClient.api.submitNumberGuessRpc(
                        auth = token,
                        body = SubmitNumberGuessRequest(p_game_id = gameId, p_guess = guess)
                    )
                    if (resp.code() == 401 && !SupabaseSessionManager.forceRefreshSession(ctx).isNullOrBlank()) {
                        val retryToken = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                        if (retryToken != null) {
                            resp = SupabaseClient.api.submitNumberGuessRpc(
                                auth = retryToken,
                                body = SubmitNumberGuessRequest(p_game_id = gameId, p_guess = guess)
                            )
                        }
                    }

                    if (!resp.isSuccessful) {
                        val errRaw = resp.errorBody()?.string()
                        val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("submit_number_guess", resp.code(), errRaw)
                        CrashAndErrorReporter.recordRoomOrGameVerbose(
                            isError = resp.code() >= 500,
                            category = "ROOM_GAME",
                            source = "NumberGuessManager.submitGuess",
                            message = crumb,
                            detail = "roomId=$roomId gameId=$gameId guess=$guess http=${resp.code()}"
                        )
                        handleErrorResponse(ctx, roomId, resp.code(), errRaw, gameId)
                        _state.update { it.copy(isSubmittingGuess = false) }
                        return@withLock
                    }

                    val raw = resp.body()?.string().orEmpty()
                    val outcome = parseSubmitNumberGuessOutcome(raw)
                    val turnForFeedback = _state.value.gameState?.turnNo ?: 0
                    _state.update {
                        it.copy(
                            isSubmittingGuess = false,
                            lastFeedbackResult = outcome?.result,
                            lastFeedbackTurnNo = turnForFeedback
                        )
                    }
                    if (outcome != null) {
                        applyGameState(ctx, outcome.state, autoOpenIfJoinedAndPlaying = false)
                    } else {
                        fetchGameStateAndGuesses(ctx, gameId, roomId)
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("submit_number_guess", throwable = e)
                    CrashAndErrorReporter.recordRoomOrGameVerbose(
                        isError = !ErrorMapper.isNetworkException(e),
                        category = "ROOM_GAME",
                        source = "NumberGuessManager.submitGuess",
                        message = crumb,
                        detail = "roomId=$roomId gameId=$gameId",
                        throwable = e
                    )
                    _state.update { it.copy(isSubmittingGuess = false) }
                    _notices.tryEmit(RoomGameNotice.ToastMessage("Couldn't send guess. Check connection"))
                }
            }
        }
    }

    fun openOverlay() {
        _state.update { it.copy(isOverlayOpen = true) }
    }

    fun minimizeOverlay() {
        _state.update { it.copy(isOverlayOpen = false) }
    }

    fun dismissResultSheet() {
        _state.update { it.copy(resultSheetState = null) }
    }

    fun onRealtimeGameChanged(context: Context, event: RealtimeTableEvent.RoomNumberGameChanged) {
        val ctx = context.applicationContext
        val currentRoomId = _state.value.activeRoomId
        val eventRoomId = event.roomId
        if (!currentRoomId.isNullOrBlank() && !eventRoomId.isNullOrBlank() && eventRoomId != currentRoomId) {
            return
        }

        if (event.eventType.equals("DELETE", ignoreCase = true)) {
            val delId = event.gameId
            if (delId.isNullOrBlank() || _state.value.gameState?.gameId == delId) {
                cancelTickJob()
                VoiceRoomRealtimeManager.leaveNumberGameGuesses(delId)
                _state.update {
                    it.copy(
                        gameState = null,
                        allGuesses = emptyList(),
                        isOverlayOpen = false
                    )
                }
            }
            return
        }

        val record = event.record
        val prevState = _state.value.gameState
        val merged = record?.let { mergeNumberGameRowIntoState(prevState, it) }

        if (merged != null) {
            val prevStatus = prevState?.status
            val autoOpen = prevStatus != "playing" && merged.status == "playing"
            applyGameState(ctx, merged, autoOpenIfJoinedAndPlaying = autoOpen)
            if (merged.status == "open" || merged.status == "playing") {
                VoiceRoomRealtimeManager.subscribeNumberGameGuesses(merged.gameId)
            }
            // Fetch authoritative full JSON state on INSERT, open->playing transition, or empty players
            val needsFullFetch = (event.eventType.equals("INSERT", ignoreCase = true)) ||
                (prevStatus == "open" && merged.status == "playing") ||
                merged.players.isEmpty() ||
                ((merged.status == "finished" || merged.status == "cancelled") && merged.winnerName == null && merged.winnerId != null)
            if (needsFullFetch && !currentRoomId.isNullOrBlank()) {
                scope.launch {
                    fetchGameStateAndGuesses(ctx, merged.gameId, currentRoomId)
                }
            }
        } else if (!currentRoomId.isNullOrBlank()) {
            val gid = event.gameId
            scope.launch {
                if (!gid.isNullOrBlank()) {
                    fetchGameStateAndGuesses(ctx, gid, currentRoomId)
                } else {
                    refreshOpenGameForRoom(ctx, currentRoomId)
                }
            }
        }
    }

    fun onRealtimeGuessInserted(event: RealtimeTableEvent.RoomNumberGuessInserted) {
        val currentGame = _state.value.gameState ?: return
        if (!event.gameId.isNullOrBlank() && event.gameId != currentGame.gameId) return
        val result = event.result ?: return
        val entry = NumberGuessEntry(
            turnNo = event.turnNo,
            userId = event.userId.orEmpty(),
            guess = event.guess,
            result = result
        )
        _state.update {
            val nextGuesses = mergeNumberGuessEntries(it.allGuesses, listOf(entry))
            val feedbackUpdate = if (result in setOf("higher", "lower", "correct")) result else it.lastFeedbackResult
            it.copy(
                allGuesses = nextGuesses,
                lastFeedbackResult = feedbackUpdate,
                lastFeedbackTurnNo = if (feedbackUpdate != it.lastFeedbackResult || result in setOf("higher", "lower", "correct")) {
                    event.turnNo
                } else it.lastFeedbackTurnNo
            )
        }
    }

    fun onRealtimeReconnected(context: Context) {
        val ctx = context.applicationContext
        val cur = _state.value
        val roomId = cur.activeRoomId ?: return
        scope.launch {
            val gid = cur.gameState?.gameId
            if (!gid.isNullOrBlank()) {
                fetchGameStateAndGuesses(ctx, gid, roomId)
            }
            refreshOpenGameForRoom(ctx, roomId)
        }
    }

    fun onRoomExited(roomId: String?) {
        val currentRoomId = _state.value.activeRoomId
        if (!roomId.isNullOrBlank() && !currentRoomId.isNullOrBlank() && roomId != currentRoomId) {
            return
        }
        cancelTickJob()
        lastTickedPhaseKey = null
        VoiceRoomRealtimeManager.leaveNumberGameGuesses()
        _state.value = NumberGuessUiState()
    }

    fun stopForAppExit() {
        cancelTickJob()
        lastTickedPhaseKey = null
        VoiceRoomRealtimeManager.leaveNumberGameGuesses()
        _state.value = NumberGuessUiState()
    }

    private suspend fun refreshOpenGameForRoom(context: Context, roomId: String) {
        if (roomId.isBlank()) return
        try {
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: SupabaseSessionManager.getBearerToken(context)
            val resp = SupabaseClient.api.getOpenNumberGames(
                auth = token,
                roomIdEq = "eq.$roomId"
            )
            if (!resp.isSuccessful || _state.value.activeRoomId != roomId) return
            val raw = resp.body()?.string()?.trim().orEmpty()
            if (!raw.startsWith("[")) return
            val arr = JSONArray(raw)
            val firstObj = arr.optJSONObject(0)
            if (firstObj == null) {
                val trackedId = _state.value.gameState?.gameId
                if (!trackedId.isNullOrBlank()) {
                    fetchGameStateAndGuesses(context, trackedId, roomId)
                }
                return
            }
            val rowGameId = firstObj.optString("id").trim().ifBlank { firstObj.optString("game_id").trim() }
            if (rowGameId.isNotBlank()) {
                VoiceRoomRealtimeManager.subscribeNumberGameGuesses(rowGameId)
                fetchGameStateAndGuesses(context, rowGameId, roomId)
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "ROOM_GAME",
                source = "NumberGuessManager.refreshOpenGame",
                message = "refreshOpenGameForRoom failed (${e.javaClass.simpleName})",
                detail = "roomId=$roomId",
                throwable = e
            )
        }
    }

    private suspend fun fetchGameStateAndGuesses(context: Context, gameId: String, expectedRoomId: String) {
        if (gameId.isBlank() || _state.value.activeRoomId != expectedRoomId) return
        try {
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: SupabaseSessionManager.getBearerToken(context)
            val resp = SupabaseClient.api.getNumberGameStateRpc(
                auth = token,
                body = NumberGameIdRequest(p_game_id = gameId)
            )
            if (resp.isSuccessful && _state.value.activeRoomId == expectedRoomId) {
                val parsed = parseNumberGuessGameState(resp.body()?.string().orEmpty())
                if (parsed != null) {
                    val prevStatus = _state.value.gameState?.status
                    val autoOpen = prevStatus != "playing" && parsed.status == "playing"
                    applyGameState(context, parsed, autoOpenIfJoinedAndPlaying = autoOpen)
                }
            } else if (!resp.isSuccessful) {
                CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = resp.code() >= 500,
                    category = "ROOM_GAME",
                    source = "NumberGuessManager.fetchGameState",
                    message = "getNumberGameStateRpc HTTP ${resp.code()}",
                    detail = "roomId=$expectedRoomId gameId=$gameId"
                )
            }
            loadAllGuessesForGame(context, gameId, expectedRoomId)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "ROOM_GAME",
                source = "NumberGuessManager.fetchGameState",
                message = "fetchGameStateAndGuesses exception (${e.javaClass.simpleName})",
                detail = "roomId=$expectedRoomId gameId=$gameId",
                throwable = e
            )
        }
    }

    private suspend fun loadAllGuessesForGame(context: Context, gameId: String, expectedRoomId: String) {
        if (gameId.isBlank() || _state.value.activeRoomId != expectedRoomId) return
        try {
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: SupabaseSessionManager.getBearerToken(context)
            val resp = SupabaseClient.api.getNumberGameGuesses(
                auth = token,
                gameIdEq = "eq.$gameId"
            )
            if (!resp.isSuccessful) {
                CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = false,
                    category = "ROOM_GAME",
                    source = "NumberGuessManager.loadGuesses",
                    message = "getNumberGameGuesses HTTP ${resp.code()}",
                    detail = "roomId=$expectedRoomId gameId=$gameId"
                )
                return
            }
            if (_state.value.activeRoomId != expectedRoomId) return
            val entries = parseNumberGuessEntriesArrayRaw(resp.body()?.string().orEmpty())
            _state.update {
                if (it.gameState?.gameId == gameId) {
                    it.copy(allGuesses = mergeNumberGuessEntries(it.allGuesses, entries))
                } else it
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "ROOM_GAME",
                source = "NumberGuessManager.loadGuesses",
                message = "loadAllGuessesForGame exception (${e.javaClass.simpleName})",
                detail = "roomId=$expectedRoomId gameId=$gameId",
                throwable = e
            )
        }
    }

    private fun applyGameState(
        context: Context,
        newState: NumberGuessGameState,
        autoOpenIfJoinedAndPlaying: Boolean
    ) {
        val currentRoom = _state.value.activeRoomId
        if (!currentRoom.isNullOrBlank() && newState.roomId != currentRoom) return

        // Update clock offset once from authoritative server_now whenever provided
        parseIsoTimestampMs(newState.serverNow)?.let { serverMs ->
            val offset = serverMs - System.currentTimeMillis()
            _state.update { it.copy(serverClockOffsetMs = offset) }
        }

        val myUid = SupabaseSessionManager.getUserId(context).orEmpty()
        val isJoinedPlayer = myUid.isNotBlank() &&
            newState.players.any { it.userId.equals(myUid, ignoreCase = true) }

        when (newState.status) {
            "open" -> {
                _state.update { cur ->
                    val mergedGuesses = mergeNumberGuessEntries(
                        if (cur.gameState?.gameId == newState.gameId) cur.allGuesses else emptyList(),
                        newState.recentGuesses
                    )
                    cur.copy(
                        gameState = newState,
                        allGuesses = mergedGuesses
                    )
                }
                if (isJoinedPlayer) {
                    scheduleJoinWindowTick(context, newState)
                }
            }
            "playing" -> {
                _state.update { cur ->
                    val mergedGuesses = mergeNumberGuessEntries(
                        if (cur.gameState?.gameId == newState.gameId) cur.allGuesses else emptyList(),
                        newState.recentGuesses
                    )
                    val shouldOpen = cur.isOverlayOpen || (autoOpenIfJoinedAndPlaying && isJoinedPlayer)
                    cur.copy(
                        gameState = newState,
                        allGuesses = mergedGuesses,
                        isOverlayOpen = shouldOpen
                    )
                }
                if (isJoinedPlayer) {
                    scheduleTurnDeadlineTick(context, newState)
                } else {
                    cancelTickJob()
                }
            }
            "finished", "cancelled" -> {
                cancelTickJob()
                VoiceRoomRealtimeManager.leaveNumberGameGuesses(newState.gameId)
                _state.update { cur ->
                    val mergedGuesses = mergeNumberGuessEntries(
                        if (cur.gameState?.gameId == newState.gameId) cur.allGuesses else emptyList(),
                        newState.recentGuesses
                    )
                    cur.copy(
                        gameState = null,
                        allGuesses = mergedGuesses,
                        isOverlayOpen = false,
                        isSubmittingGuess = false,
                        resultSheetState = newState
                    )
                }
            }
        }
    }

    private fun scheduleJoinWindowTick(context: Context, game: NumberGuessGameState) {
        val joinUntilMs = parseIsoTimestampMs(game.joinUntil) ?: return
        val phaseKey = "open_${game.gameId}"
        if (lastTickedPhaseKey == phaseKey && scheduledTickJob?.isActive == true) return
        cancelTickJob()

        scheduledTickJob = scope.launch {
            val serverNowApprox = System.currentTimeMillis() + _state.value.serverClockOffsetMs
            val jitterMs = Random.nextLong(50L, 501L)
            val waitMs = max(200L, (joinUntilMs - serverNowApprox) + jitterMs)
            delay(waitMs)
            if (!isActive || _state.value.activeRoomId != game.roomId) return@launch
            val latest = _state.value.gameState ?: return@launch
            if (latest.gameId != game.gameId || latest.status != "open") return@launch
            if (lastTickedPhaseKey == phaseKey) return@launch
            lastTickedPhaseKey = phaseKey
            callTickAndApply(context, game.gameId, game.roomId)
        }
    }

    private fun scheduleTurnDeadlineTick(context: Context, game: NumberGuessGameState) {
        val deadlineMs = parseIsoTimestampMs(game.turnDeadline) ?: return
        val phaseKey = "turn_${game.gameId}_${game.turnNo}"
        if (lastTickedPhaseKey == phaseKey && scheduledTickJob?.isActive == true) return
        cancelTickJob()

        scheduledTickJob = scope.launch {
            val serverNowApprox = System.currentTimeMillis() + _state.value.serverClockOffsetMs
            val jitterMs = Random.nextLong(50L, 501L)
            val waitMs = max(200L, (deadlineMs - serverNowApprox) + jitterMs)
            delay(waitMs)
            if (!isActive || _state.value.activeRoomId != game.roomId) return@launch
            val latest = _state.value.gameState ?: return@launch
            if (latest.gameId != game.gameId || latest.status != "playing" || latest.turnNo != game.turnNo) {
                return@launch
            }
            if (lastTickedPhaseKey == phaseKey) return@launch
            lastTickedPhaseKey = phaseKey
            callTickAndApply(context, game.gameId, game.roomId)
        }
    }

    private suspend fun callTickAndApply(context: Context, gameId: String, expectedRoomId: String) {
        try {
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: return
            val resp = SupabaseClient.api.numberGameTickRpc(
                auth = token,
                body = NumberGameIdRequest(p_game_id = gameId)
            )
            if (!resp.isSuccessful) {
                CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = resp.code() >= 500,
                    category = "ROOM_GAME",
                    source = "NumberGuessManager.tick",
                    message = "number_game_tick HTTP ${resp.code()}",
                    detail = "roomId=$expectedRoomId gameId=$gameId"
                )
                return
            }
            if (_state.value.activeRoomId != expectedRoomId) return
            val updated = parseNumberGuessGameState(resp.body()?.string().orEmpty()) ?: return
            val prevStatus = _state.value.gameState?.status
            val autoOpen = prevStatus != "playing" && updated.status == "playing"
            applyGameState(context, updated, autoOpenIfJoinedAndPlaying = autoOpen)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "ROOM_GAME",
                source = "NumberGuessManager.tick",
                message = "number_game_tick failed (${e.javaClass.simpleName})",
                detail = "roomId=$expectedRoomId gameId=$gameId",
                throwable = e
            )
        }
    }

    private fun cancelTickJob() {
        scheduledTickJob?.cancel()
        scheduledTickJob = null
    }

    private suspend fun handleErrorResponse(
        context: Context,
        roomId: String,
        httpCode: Int,
        errRaw: String?,
        gameId: String? = null
    ) {
        val code = extractRoomGameErrorCode(errRaw)
        val outcome = mapGameErrorCodeToOutcome(code, httpCode)
        CrashAndErrorReporter.recordRoomOrGameVerbose(
            isError = httpCode >= 500 || outcome.requiresReauth || outcome.hideFeature,
            category = "ROOM_GAME",
            source = "NumberGuessManager.rpcError",
            message = "Number Guess RPC code=${code ?: "unknown"} http=$httpCode",
            detail = "roomId=$roomId gameId=${gameId.orEmpty()} userMsg=${outcome.userMessage.orEmpty()} raw=${errRaw?.take(220).orEmpty()}"
        )
        if (outcome.hideFeature) {
            AppFlagsRepository.refreshAsync(context)
        }
        if (outcome.clearActiveSession) {
            cancelTickJob()
            VoiceRoomRealtimeManager.leaveNumberGameGuesses(gameId)
            _state.update { it.copy(gameState = null, isOverlayOpen = false) }
        }
        if (outcome.refreshSession) {
            if (!gameId.isNullOrBlank()) {
                fetchGameStateAndGuesses(context, gameId, roomId)
            } else {
                refreshOpenGameForRoom(context, roomId)
            }
        }
        if (outcome.requiresReauth) {
            outcome.userMessage?.let { _notices.tryEmit(RoomGameNotice.ReauthRequired(it)) }
        } else {
            outcome.userMessage?.let { _notices.tryEmit(RoomGameNotice.ToastMessage(it)) }
        }
    }
}
