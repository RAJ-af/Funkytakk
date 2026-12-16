package com.example.games

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.AppFlagsRepository
import com.example.EmojiSongAnswerItemRequest
import com.example.FinalizeRoomGameRequest
import com.example.JoinRoomGameRequest
import com.example.StartRoomGameRequest
import com.example.SubmitEmojiSongAnswersRequest
import com.example.SubmitRoomGameScoreRequest
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.diagnostics.CrashAndErrorReporter
import com.example.realtime.RealtimeTableEvent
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
import org.json.JSONObject
import kotlin.math.max

/**
 * Manages Voice Room Party Game sessions, Realtime sync, score submission, and overdue finalizer.
 *
 * Isolation & safety guarantees:
 * - Never touches Agora room audio.
 * - Makes zero server calls or polling loops while a player is mid-run.
 * - Never logs auth tokens, seeds, or sensitive responses.
 * - If the player leaves the room or kills the app mid-run, discards the run without submitting.
 */
object RoomGamesManager {
    private const val TAG = "RoomGamesManager"
    private const val FINALIZE_BUFFER_AFTER_END_MS = 10_000L
    private const val FINALIZE_POLL_INTERVAL_MS = 5_000L
    private const val FINALIZE_MAX_POLL_ATTEMPTS = 4 // 4 * 5s = 20s max
    private const val PREFS_NAME = "room_games_prefs"
    private const val KEY_SOUND_ENABLED = "fruit_slice_sound_enabled"

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + com.example.util.networkOnlyExceptionHandler(TAG)
    )
    private val actionMutex = Mutex()

    private val _state = MutableStateFlow(RoomGameUiState())
    val state: StateFlow<RoomGameUiState> = _state.asStateFlow()

    private val _notices = MutableSharedFlow<RoomGameNotice>(extraBufferCapacity = 16)
    val notices: SharedFlow<RoomGameNotice> = _notices.asSharedFlow()

    @Volatile
    private var appContext: Context? = null

    private var fallbackJob: Job? = null
    private var lastLoadedTypesAtMs: Long = 0L

    fun onRoomEntered(context: Context, roomId: String) {
        if (roomId.isBlank()) return
        val ctx = context.applicationContext
        appContext = ctx
        val soundPref = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SOUND_ENABLED, false)

        val previousRoomId = _state.value.activeRoomId
        if (!previousRoomId.isNullOrBlank() && previousRoomId != roomId) {
            cancelFallbackJob()
            _state.value = RoomGameUiState(activeRoomId = roomId, soundEnabled = soundPref)
        } else {
            _state.update {
                it.copy(
                    activeRoomId = roomId,
                    soundEnabled = soundPref,
                    showGamesPickerSheet = false,
                    resultSheetSession = if (previousRoomId == roomId) it.resultSheetSession else null
                )
            }
        }

        scope.launch {
            refreshOpenSessionForRoom(ctx, roomId)
            if (_state.value.availableGames.isEmpty() && AppFlagsRepository.flags.value.roomGamesEnabled) {
                loadAvailableGamesInternal(ctx, showLoading = false)
            }
        }
        NumberGuessManager.onRoomEntered(ctx, roomId)
    }

    fun openGamesPicker(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (!AppFlagsRepository.flags.value.roomGamesEnabled) return
        _state.update { it.copy(showGamesPickerSheet = true, gamesLoadError = null) }
        val now = System.currentTimeMillis()
        if (_state.value.availableGames.isEmpty() || (now - lastLoadedTypesAtMs) > 60_000L) {
            scope.launch {
                loadAvailableGamesInternal(ctx)
            }
        }
    }

    fun dismissGamesPicker() {
        _state.update { it.copy(showGamesPickerSheet = false) }
    }

    fun dismissResultSheet() {
        _state.update { it.copy(resultSheetSession = null) }
    }

    fun toggleSoundEnabled(context: Context) {
        val ctx = context.applicationContext
        val next = !_state.value.soundEnabled
        _state.update { it.copy(soundEnabled = next) }
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SOUND_ENABLED, next)
            .apply()
    }

    fun startGame(context: Context, roomId: String, gameType: String) {
        val ctx = context.applicationContext
        appContext = ctx
        if (roomId.isBlank() || !AppFlagsRepository.flags.value.roomGamesEnabled) return
        if (!RoomGameRegistry.isSupported(gameType)) {
            _notices.tryEmit(RoomGameNotice.ToastMessage("This game isn't available yet"))
            return
        }
        if (RoomGameRegistry.isHubBoardGame(gameType)) {
            return
        }
        if (RoomGameRegistry.isTurnBased(gameType)) {
            NumberGuessManager.startGame(ctx, roomId)
            return
        }

        scope.launch {
            actionMutex.withLock {
                if (_state.value.isStartingGame || _state.value.activeRoomId != roomId) return@withLock
                _state.update { it.copy(isStartingGame = true) }
                try {
                    val token = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                    if (token == null) {
                        _state.update { it.copy(isStartingGame = false) }
                        _notices.tryEmit(RoomGameNotice.ReauthRequired("Please sign in again to start a game."))
                        return@withLock
                    }

                    var resp = SupabaseClient.api.startRoomGameRpc(
                        auth = token,
                        body = StartRoomGameRequest(p_room_id = roomId, p_game_type = gameType)
                    )
                    if (resp.code() == 401) {
                        val refreshed = SupabaseSessionManager.forceRefreshSession(ctx)
                        if (!refreshed.isNullOrBlank()) {
                            val retryToken = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                            if (retryToken != null) {
                                resp = SupabaseClient.api.startRoomGameRpc(
                                    auth = retryToken,
                                    body = StartRoomGameRequest(p_room_id = roomId, p_game_type = gameType)
                                )
                            }
                        }
                    }

                    updateClockOffsetFromResponse(resp.headers()["Date"])

                    if (!resp.isSuccessful) {
                        val errRaw = resp.errorBody()?.string()
                        val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("start_room_game", resp.code(), errRaw)
                        CrashAndErrorReporter.recordRoomOrGameVerbose(
                            isError = resp.code() >= 500,
                            category = "ROOM_GAME",
                            source = "RoomGamesManager.startGame",
                            message = crumb,
                            detail = "roomId=$roomId gameType=$gameType http=${resp.code()}"
                        )
                        handleErrorResponse(ctx, roomId, resp.code(), errRaw)
                        _state.update { it.copy(isStartingGame = false) }
                        return@withLock
                    }

                    val raw = resp.body()?.string().orEmpty()
                    val payload = parseStartRoomGamePayload(raw)
                    if (payload == null) {
                        CrashAndErrorReporter.recordRoomOrGameVerbose(
                            isError = true,
                            category = "ROOM_GAME",
                            source = "RoomGamesManager.startGame",
                            message = "Failed to parse start_room_game response",
                            detail = "roomId=$roomId gameType=$gameType body=${raw.take(260)}"
                        )
                        _state.update { it.copy(isStartingGame = false) }
                        _notices.tryEmit(RoomGameNotice.ToastMessage("Couldn't start game. Try again"))
                        return@withLock
                    }

                    val myUid = SupabaseSessionManager.getUserId(ctx).orEmpty()
                    val maxScore = _state.value.availableGames.firstOrNull { it.key == payload.gameType }?.maxScore ?: 3000
                    val optimisticSession = RoomGameSession(
                        id = payload.sessionId,
                        roomId = roomId,
                        hostId = myUid,
                        gameType = payload.gameType,
                        title = payload.title,
                        durationSeconds = payload.durationSeconds,
                        maxScore = maxScore,
                        status = "open",
                        joinUntil = payload.joinUntil
                    )

                    _state.update {
                        it.copy(
                            isStartingGame = false,
                            showGamesPickerSheet = false,
                            activeSession = optimisticSession,
                            resultSheetSession = null,
                            emojiSongSummary = if (it.submittedSessionId == payload.sessionId) it.emojiSongSummary else null,
                            submittedSessionId = if (it.submittedSessionId == payload.sessionId) it.submittedSessionId else null,
                            mySubmittedScore = if (it.submittedSessionId == payload.sessionId) it.mySubmittedScore else null,
                            myRankSoFar = if (it.submittedSessionId == payload.sessionId) it.myRankSoFar else null
                        )
                    }
                    scheduleFinalizeFallback(ctx, optimisticSession)
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("start_room_game", throwable = e)
                    CrashAndErrorReporter.recordRoomOrGameVerbose(
                        isError = !ErrorMapper.isNetworkException(e),
                        category = "ROOM_GAME",
                        source = "RoomGamesManager.startGame",
                        message = crumb,
                        detail = "roomId=$roomId gameType=$gameType",
                        throwable = e
                    )
                    _state.update { it.copy(isStartingGame = false) }
                    _notices.tryEmit(RoomGameNotice.ToastMessage("Network issue starting game. Try again"))
                }
            }
        }
    }

    fun joinGame(context: Context, sessionId: String) {
        val ctx = context.applicationContext
        appContext = ctx
        val currentRoomId = _state.value.activeRoomId
        if (sessionId.isBlank() || currentRoomId.isNullOrBlank()) return
        if (!AppFlagsRepository.flags.value.roomGamesEnabled) return

        scope.launch {
            actionMutex.withLock {
                val cur = _state.value
                if (cur.isJoiningGame || cur.phase == RoomGamePhase.PLAYING) return@withLock
                if (cur.submittedSessionId == sessionId) {
                    _notices.tryEmit(RoomGameNotice.ToastMessage("You already played this round"))
                    return@withLock
                }

                _state.update { it.copy(isJoiningGame = true) }
                try {
                    val token = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                    if (token == null) {
                        _state.update { it.copy(isJoiningGame = false) }
                        _notices.tryEmit(RoomGameNotice.ReauthRequired("Please sign in again to join."))
                        return@withLock
                    }

                    var resp = SupabaseClient.api.joinRoomGameRpc(
                        auth = token,
                        body = JoinRoomGameRequest(p_session_id = sessionId)
                    )
                    if (resp.code() == 401) {
                        val refreshed = SupabaseSessionManager.forceRefreshSession(ctx)
                        if (!refreshed.isNullOrBlank()) {
                            val retryToken = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                            if (retryToken != null) {
                                resp = SupabaseClient.api.joinRoomGameRpc(
                                    auth = retryToken,
                                    body = JoinRoomGameRequest(p_session_id = sessionId)
                                )
                            }
                        }
                    }

                    updateClockOffsetFromResponse(resp.headers()["Date"])

                    if (!resp.isSuccessful) {
                        val errRaw = resp.errorBody()?.string()
                        val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("join_room_game", resp.code(), errRaw)
                        CrashAndErrorReporter.recordRoomOrGameVerbose(
                            isError = resp.code() >= 500,
                            category = "ROOM_GAME",
                            source = "RoomGamesManager.joinGame",
                            message = crumb,
                            detail = "roomId=$currentRoomId sessionId=$sessionId http=${resp.code()}"
                        )
                        handleErrorResponse(ctx, currentRoomId, resp.code(), errRaw, sessionId)
                        _state.update { it.copy(isJoiningGame = false) }
                        return@withLock
                    }

                    val raw = resp.body()?.string().orEmpty()
                    val joined = parseJoinedRoomGamePayload(raw)
                    if (joined == null || !RoomGameRegistry.isSupported(joined.gameType)) {
                        CrashAndErrorReporter.recordRoomOrGameVerbose(
                            isError = true,
                            category = "ROOM_GAME",
                            source = "RoomGamesManager.joinGame",
                            message = "Unsupported or unparseable join_room_game payload",
                            detail = "roomId=$currentRoomId sessionId=$sessionId parsedType=${joined?.gameType} body=${raw.take(260)}"
                        )
                        _state.update { it.copy(isJoiningGame = false) }
                        _notices.tryEmit(RoomGameNotice.ToastMessage("Couldn't join this game right now"))
                        return@withLock
                    }

                    // Sync clock offset from authoritative server_now
                    parseIsoTimestampMs(joined.serverNow)?.let { serverMs ->
                        val offset = serverMs - System.currentTimeMillis()
                        _state.update { it.copy(serverClockOffsetMs = offset) }
                    }

                    val alreadyElapsed = computeAlreadyElapsedMs(joined.joinedAt, joined.serverNow)
                    val activeSess = _state.value.activeSession
                    val title = activeSess?.takeIf { it.id == joined.sessionId }?.title
                        ?: resolveTitle(joined.gameType)
                    val maxScore = activeSess?.takeIf { it.id == joined.sessionId }?.maxScore ?: 3000

                    // If the player rejoined way too late beyond server submit window, avoid wasting their time
                    val maxWindowMs = (joined.durationSeconds + 24) * 1000L
                    if (alreadyElapsed >= maxWindowMs) {
                        _state.update { it.copy(isJoiningGame = false) }
                        _notices.tryEmit(RoomGameNotice.ToastMessage("Your run took too long"))
                        refreshOpenSessionForRoom(ctx, currentRoomId)
                        return@withLock
                    }

                    // For server-graded Emoji Song Guess, fetch questions immediately (memory-only, no logging)
                    var emojiQuestionsPayload: EmojiSongQuestionsPayload? = null
                    if (joined.gameType == RoomGameRegistry.KEY_EMOJI_SONG) {
                        val activeToken = SupabaseSessionManager.getAuthenticatedBearerToken(ctx) ?: token
                        var qResp = SupabaseClient.api.getEmojiSongQuestionsRpc(
                            auth = activeToken,
                            body = JoinRoomGameRequest(p_session_id = joined.sessionId)
                        )
                        if (qResp.code() == 401 && !SupabaseSessionManager.forceRefreshSession(ctx).isNullOrBlank()) {
                            val retryToken = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                            if (retryToken != null) {
                                qResp = SupabaseClient.api.getEmojiSongQuestionsRpc(
                                    auth = retryToken,
                                    body = JoinRoomGameRequest(p_session_id = joined.sessionId)
                                )
                            }
                        }
                        if (!qResp.isSuccessful) {
                            val errRaw = qResp.errorBody()?.string()
                            val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("get_emoji_song_questions", qResp.code(), errRaw)
                            CrashAndErrorReporter.recordRoomOrGameVerbose(
                                isError = qResp.code() >= 500,
                                category = "ROOM_GAME",
                                source = "RoomGamesManager.emojiQuestions",
                                message = crumb,
                                detail = "roomId=$currentRoomId sessionId=${joined.sessionId} http=${qResp.code()}"
                            )
                            handleErrorResponse(ctx, currentRoomId, qResp.code(), errRaw, joined.sessionId)
                            _state.update { it.copy(isJoiningGame = false) }
                            return@withLock
                        }
                        val qRaw = qResp.body()?.string().orEmpty()
                        emojiQuestionsPayload = parseEmojiSongQuestionsPayload(qRaw)
                        if (emojiQuestionsPayload == null || emojiQuestionsPayload.questions.isEmpty()) {
                            CrashAndErrorReporter.recordRoomOrGameVerbose(
                                isError = true,
                                category = "ROOM_GAME",
                                source = "RoomGamesManager.emojiQuestions",
                                message = "Empty or invalid emoji song questions payload",
                                detail = "roomId=$currentRoomId sessionId=${joined.sessionId} len=${qRaw.length}"
                            )
                            _state.update { it.copy(isJoiningGame = false) }
                            _notices.tryEmit(RoomGameNotice.ToastMessage("Couldn't load song clues. Try again"))
                            return@withLock
                        }
                    }

                    val activeRun = ActiveGameRun(
                        sessionId = joined.sessionId,
                        roomId = currentRoomId,
                        gameType = joined.gameType,
                        title = title,
                        seed = joined.seed,
                        durationSeconds = joined.durationSeconds,
                        maxScore = maxScore,
                        alreadyElapsedMs = alreadyElapsed,
                        clientJoinedMonoMs = SystemClock.elapsedRealtime(),
                        emojiQuestions = emojiQuestionsPayload
                    )

                    _state.update {
                        it.copy(
                            isJoiningGame = false,
                            phase = RoomGamePhase.PLAYING,
                            activeRun = activeRun,
                            emojiSongSummary = null,
                            resultSheetSession = null
                        )
                    }
                    activeSess?.let { scheduleFinalizeFallback(ctx, it) }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("join_room_game", throwable = e)
                    CrashAndErrorReporter.recordRoomOrGameVerbose(
                        isError = !ErrorMapper.isNetworkException(e),
                        category = "ROOM_GAME",
                        source = "RoomGamesManager.joinGame",
                        message = crumb,
                        detail = "roomId=$currentRoomId sessionId=$sessionId",
                        throwable = e
                    )
                    _state.update { it.copy(isJoiningGame = false) }
                    _notices.tryEmit(RoomGameNotice.ToastMessage("Network issue joining game. Try again"))
                }
            }
        }
    }

    /**
     * Called immediately when the local score-based game run finishes (client-scored, e.g. Fruit Slice).
     * Refuses to call `submit_room_game_score` for server-graded games like `emoji_song`.
     */
    fun submitScore(context: Context, sessionId: String, finalScore: Int) {
        val ctx = context.applicationContext
        appContext = ctx
        val currentState = _state.value
        val activeRun = currentState.activeRun
        val roomId = currentState.activeRoomId
        if (roomId.isNullOrBlank() || activeRun == null || activeRun.sessionId != sessionId) {
            return
        }
        if (activeRun.gameType == RoomGameRegistry.KEY_EMOJI_SONG) {
            return
        }

        val clampedScore = finalScore.coerceIn(0, activeRun.maxScore)

        _state.update {
            it.copy(
                phase = RoomGamePhase.WAITING_RESULTS,
                activeRun = null,
                isSubmittingScore = true,
                submittedSessionId = sessionId,
                mySubmittedScore = clampedScore
            )
        }

        scope.launch {
            actionMutex.withLock {
                // Double check user is still in the same room before sending score
                if (_state.value.activeRoomId != roomId) {
                    _state.update { it.copy(isSubmittingScore = false, phase = RoomGamePhase.IDLE) }
                    return@withLock
                }

                try {
                    val token = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                    if (token == null) {
                        _state.update { it.copy(isSubmittingScore = false, phase = RoomGamePhase.IDLE) }
                        _notices.tryEmit(RoomGameNotice.ReauthRequired("Please sign in again."))
                        return@withLock
                    }

                    var resp = SupabaseClient.api.submitRoomGameScoreRpc(
                        auth = token,
                        body = SubmitRoomGameScoreRequest(p_session_id = sessionId, p_score = clampedScore)
                    )
                    if (resp.code() == 401) {
                        val refreshed = SupabaseSessionManager.forceRefreshSession(ctx)
                        if (!refreshed.isNullOrBlank()) {
                            val retryToken = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                            if (retryToken != null) {
                                resp = SupabaseClient.api.submitRoomGameScoreRpc(
                                    auth = retryToken,
                                    body = SubmitRoomGameScoreRequest(p_session_id = sessionId, p_score = clampedScore)
                                )
                            }
                        }
                    }

                    // If client slightly beat the server's (duration - 2s) mark due to countdown timing,
                    // wait briefly once and retry without user friction.
                    if (!resp.isSuccessful) {
                        val firstErrRaw = resp.errorBody()?.string()
                        val firstCode = extractRoomGameErrorCode(firstErrRaw)
                        if (firstCode == "too_early" && _state.value.activeRoomId == roomId) {
                            delay(2_200L)
                            if (_state.value.activeRoomId != roomId) {
                                _state.update { it.copy(isSubmittingScore = false, phase = RoomGamePhase.IDLE) }
                                return@withLock
                            }
                            val retryAuth = SupabaseSessionManager.getAuthenticatedBearerToken(ctx) ?: token
                            resp = SupabaseClient.api.submitRoomGameScoreRpc(
                                auth = retryAuth,
                                body = SubmitRoomGameScoreRequest(p_session_id = sessionId, p_score = clampedScore)
                            )
                        } else if (!resp.isSuccessful) {
                            val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("submit_room_game_score", resp.code(), firstErrRaw)
                            CrashAndErrorReporter.recordRoomOrGameVerbose(
                                isError = resp.code() >= 500,
                                category = "ROOM_GAME",
                                source = "RoomGamesManager.submitScore",
                                message = crumb,
                                detail = "roomId=$roomId sessionId=$sessionId score=$clampedScore http=${resp.code()}"
                            )
                            handleErrorResponse(ctx, roomId, resp.code(), firstErrRaw, sessionId)
                            _state.update {
                                it.copy(
                                    isSubmittingScore = false,
                                    phase = RoomGamePhase.IDLE
                                )
                            }
                            return@withLock
                        }
                    }

                    if (!resp.isSuccessful) {
                        val errRaw = resp.errorBody()?.string()
                        val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("submit_room_game_score", resp.code(), errRaw)
                        CrashAndErrorReporter.recordRoomOrGameVerbose(
                            isError = resp.code() >= 500,
                            category = "ROOM_GAME",
                            source = "RoomGamesManager.submitScore",
                            message = crumb,
                            detail = "roomId=$roomId sessionId=$sessionId retryScore=$clampedScore http=${resp.code()}"
                        )
                        handleErrorResponse(ctx, roomId, resp.code(), errRaw, sessionId)
                        _state.update { it.copy(isSubmittingScore = false, phase = RoomGamePhase.IDLE) }
                        return@withLock
                    }

                    val raw = resp.body()?.string().orEmpty()
                    val parsed = parseSubmitScoreResult(raw)
                    _state.update {
                        it.copy(
                            isSubmittingScore = false,
                            mySubmittedScore = parsed?.score ?: clampedScore,
                            myRankSoFar = parsed?.rankSoFar
                        )
                    }

                    // Ensure fallback timer is active, and also fetch the session once in case
                    // the server just auto-announced `finished` right as we submitted.
                    _state.value.activeSession?.let { scheduleFinalizeFallback(ctx, it) }
                    fetchSessionByIdAndApply(ctx, sessionId, roomId)
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("submit_room_game_score", throwable = e)
                    CrashAndErrorReporter.recordRoomOrGameVerbose(
                        isError = !ErrorMapper.isNetworkException(e),
                        category = "ROOM_GAME",
                        source = "RoomGamesManager.submitScore",
                        message = crumb,
                        detail = "roomId=$roomId sessionId=$sessionId score=$clampedScore",
                        throwable = e
                    )
                    _state.update { it.copy(isSubmittingScore = false, phase = RoomGamePhase.IDLE) }
                    _notices.tryEmit(RoomGameNotice.ToastMessage("Couldn't submit score. Check connection"))
                }
            }
        }
    }

    /**
     * Submits chosen Emoji Song option indices once for server grading via `submit_emoji_song_answers`.
     */
    fun submitEmojiSongAnswers(context: Context, sessionId: String, answers: List<EmojiSongAnswerSubmit>) {
        val ctx = context.applicationContext
        appContext = ctx
        val currentState = _state.value
        val activeRun = currentState.activeRun
        val roomId = currentState.activeRoomId
        if (roomId.isNullOrBlank() || activeRun == null || activeRun.sessionId != sessionId) {
            return
        }

        val questionOrderIds = activeRun.emojiQuestions?.questions?.map { it.q }.orEmpty()
        val dedupedAnswers = answers
            .distinctBy { it.q }
            .filter { it.a in 0..3 && (questionOrderIds.isEmpty() || questionOrderIds.contains(it.q)) }
            .take(8)
        val totalElapsedApproxMs = activeRun.alreadyElapsedMs +
            (SystemClock.elapsedRealtime() - activeRun.clientJoinedMonoMs).coerceAtLeast(0L)

        _state.update {
            it.copy(
                phase = RoomGamePhase.WAITING_RESULTS,
                activeRun = null,
                isSubmittingScore = true,
                submittedSessionId = sessionId,
                mySubmittedScore = 0,
                emojiSongSummary = null
            )
        }

        scope.launch {
            actionMutex.withLock {
                if (_state.value.activeRoomId != roomId) {
                    _state.update { it.copy(isSubmittingScore = false, phase = RoomGamePhase.IDLE) }
                    return@withLock
                }

                try {
                    val reqBody = SubmitEmojiSongAnswersRequest(
                        p_session_id = sessionId,
                        p_answers = dedupedAnswers.map {
                            EmojiSongAnswerItemRequest(
                                q = it.q,
                                a = it.a,
                                ms = it.ms.coerceAtLeast(1L)
                            )
                        }
                    )

                    val token = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                    if (token == null) {
                        _state.update { it.copy(isSubmittingScore = false, phase = RoomGamePhase.IDLE) }
                        _notices.tryEmit(RoomGameNotice.ReauthRequired("Please sign in again."))
                        return@withLock
                    }

                    var resp = SupabaseClient.api.submitEmojiSongAnswersRpc(auth = token, body = reqBody)
                    if (resp.code() == 401 && !SupabaseSessionManager.forceRefreshSession(ctx).isNullOrBlank()) {
                        val retryToken = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                        if (retryToken != null) {
                            resp = SupabaseClient.api.submitEmojiSongAnswersRpc(auth = retryToken, body = reqBody)
                        }
                    }

                    // If user finished 8 questions faster than the 8s minimum run window, wait remaining time once
                    if (!resp.isSuccessful) {
                        val firstErrRaw = resp.errorBody()?.string()
                        val firstCode = extractRoomGameErrorCode(firstErrRaw)
                        if (firstCode == "too_early" && _state.value.activeRoomId == roomId) {
                            val waitMs = (8_600L - totalElapsedApproxMs).coerceIn(1_500L, 6_500L)
                            delay(waitMs)
                            if (_state.value.activeRoomId != roomId) {
                                _state.update { it.copy(isSubmittingScore = false, phase = RoomGamePhase.IDLE) }
                                return@withLock
                            }
                            val retryAuth = SupabaseSessionManager.getAuthenticatedBearerToken(ctx) ?: token
                            resp = SupabaseClient.api.submitEmojiSongAnswersRpc(auth = retryAuth, body = reqBody)
                        } else if (!resp.isSuccessful) {
                            val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("submit_emoji_song_answers", resp.code(), firstErrRaw)
                            CrashAndErrorReporter.recordRoomOrGameVerbose(
                                isError = resp.code() >= 500,
                                category = "ROOM_GAME",
                                source = "RoomGamesManager.submitEmoji",
                                message = crumb,
                                detail = "roomId=$roomId sessionId=$sessionId count=${dedupedAnswers.size} http=${resp.code()}"
                            )
                            handleErrorResponse(ctx, roomId, resp.code(), firstErrRaw, sessionId)
                            _state.update { it.copy(isSubmittingScore = false, phase = RoomGamePhase.IDLE) }
                            return@withLock
                        }
                    }

                    if (!resp.isSuccessful) {
                        val errRaw = resp.errorBody()?.string()
                        val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("submit_emoji_song_answers", resp.code(), errRaw)
                        CrashAndErrorReporter.recordRoomOrGameVerbose(
                            isError = resp.code() >= 500,
                            category = "ROOM_GAME",
                            source = "RoomGamesManager.submitEmoji",
                            message = crumb,
                            detail = "roomId=$roomId sessionId=$sessionId count=${dedupedAnswers.size} http=${resp.code()}"
                        )
                        handleErrorResponse(ctx, roomId, resp.code(), errRaw, sessionId)
                        _state.update { it.copy(isSubmittingScore = false, phase = RoomGamePhase.IDLE) }
                        return@withLock
                    }

                    val parsed = parseEmojiSongSubmitResult(
                        raw = resp.body()?.string().orEmpty(),
                        questionOrderIds = questionOrderIds
                    )
                    _state.update {
                        it.copy(
                            isSubmittingScore = false,
                            mySubmittedScore = parsed?.score ?: 0,
                            myRankSoFar = parsed?.rankSoFar,
                            emojiSongSummary = parsed
                        )
                    }

                    _state.value.activeSession?.let { scheduleFinalizeFallback(ctx, it) }
                    fetchSessionByIdAndApply(ctx, sessionId, roomId)
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("submit_emoji_song_answers", throwable = e)
                    CrashAndErrorReporter.recordRoomOrGameVerbose(
                        isError = !ErrorMapper.isNetworkException(e),
                        category = "ROOM_GAME",
                        source = "RoomGamesManager.submitEmoji",
                        message = crumb,
                        detail = "roomId=$roomId sessionId=$sessionId",
                        throwable = e
                    )
                    _state.update { it.copy(isSubmittingScore = false, phase = RoomGamePhase.IDLE) }
                    _notices.tryEmit(RoomGameNotice.ToastMessage("Couldn't submit answers. Check connection"))
                }
            }
        }
    }

    /**
     * Player explicitly cancels / backs out mid-run: discards active run WITHOUT submitting.
     */
    fun cancelActiveRunWithoutSubmit() {
        _state.update {
            it.copy(
                phase = RoomGamePhase.IDLE,
                activeRun = null,
                isSubmittingScore = false
            )
        }
    }

    fun onRealtimeSessionEvent(context: Context, event: RealtimeTableEvent.RoomGameSessionChanged) {
        val ctx = context.applicationContext
        appContext = ctx
        val currentRoomId = _state.value.activeRoomId
        val eventRoomId = event.roomId
        if (!currentRoomId.isNullOrBlank() && !eventRoomId.isNullOrBlank() && eventRoomId != currentRoomId) {
            return
        }

        val record = event.record
        val parsed = record?.let { obj ->
            parseRoomGameSession(obj) { key -> resolveTitle(key) }
        }

        if (event.eventType.equals("DELETE", ignoreCase = true)) {
            val delId = event.sessionId
            if (delId.isNullOrBlank() || _state.value.activeSession?.id == delId) {
                cancelFallbackJob()
                _state.update {
                    it.copy(
                        activeSession = null,
                        phase = if (it.phase == RoomGamePhase.WAITING_RESULTS) RoomGamePhase.IDLE else it.phase
                    )
                }
            }
            return
        }

        if (parsed != null) {
            applySessionSnapshot(ctx, parsed)
        } else if (!currentRoomId.isNullOrBlank()) {
            scope.launch {
                val sid = event.sessionId
                if (!sid.isNullOrBlank()) {
                    fetchSessionByIdAndApply(ctx, sid, currentRoomId)
                } else {
                    refreshOpenSessionForRoom(ctx, currentRoomId)
                }
            }
        }
    }

    fun onRealtimeReconnected(context: Context) {
        val ctx = context.applicationContext
        val cur = _state.value
        val roomId = cur.activeRoomId ?: return
        scope.launch {
            val trackedId = cur.activeSession?.id ?: cur.submittedSessionId
            if (!trackedId.isNullOrBlank()) {
                fetchSessionByIdAndApply(ctx, trackedId, roomId)
            }
            refreshOpenSessionForRoom(ctx, roomId)
        }
        NumberGuessManager.onRealtimeReconnected(ctx)
    }

    fun onRoomExited(context: Context, roomId: String?, reason: String) {
        val currentRoomId = _state.value.activeRoomId
        if (!roomId.isNullOrBlank() && !currentRoomId.isNullOrBlank() && roomId != currentRoomId) {
            return
        }
        Log.d(TAG, "onRoomExited: roomId=$roomId reason=$reason")
        cancelFallbackJob()
        _state.update {
            RoomGameUiState(soundEnabled = it.soundEnabled)
        }
        NumberGuessManager.onRoomExited(roomId)
    }

    fun stopForAppExit(reason: String) {
        Log.d(TAG, "stopForAppExit: reason=$reason")
        cancelFallbackJob()
        _state.update {
            RoomGameUiState(soundEnabled = it.soundEnabled)
        }
        NumberGuessManager.stopForAppExit()
    }

    private suspend fun loadAvailableGamesInternal(context: Context, showLoading: Boolean = true) {
        if (showLoading) {
            _state.update { it.copy(isLoadingGames = true, gamesLoadError = null) }
        }
        try {
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: SupabaseSessionManager.getBearerToken(context)
            var resp = SupabaseClient.api.getRoomGameTypes(auth = token)
            if (resp.code() == 401 && !SupabaseSessionManager.forceRefreshSession(context).isNullOrBlank()) {
                val retryToken = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                if (retryToken != null) {
                    resp = SupabaseClient.api.getRoomGameTypes(auth = retryToken)
                }
            }

            if (!resp.isSuccessful) {
                val errRaw = resp.errorBody()?.string()
                val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("get_room_game_types", resp.code(), errRaw)
                CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = resp.code() >= 500,
                    category = "ROOM_GAME",
                    source = "RoomGamesManager.loadTypes",
                    message = crumb,
                    detail = "http=${resp.code()} showLoading=$showLoading"
                )
                _state.update {
                    it.copy(
                        isLoadingGames = false,
                        gamesLoadError = if (showLoading) "Couldn't load games right now" else it.gamesLoadError
                    )
                }
                return
            }

            val raw = resp.body()?.string().orEmpty()
            val allGames = parseRoomGameTypesJson(raw)
            val supported = allGames.filter {
                RoomGameRegistry.isSupported(it.key) && !RoomGameRegistry.isHubBoardGame(it.key)
            }
            lastLoadedTypesAtMs = System.currentTimeMillis()
            _state.update {
                it.copy(
                    availableGames = supported,
                    isLoadingGames = false,
                    gamesLoadError = null
                )
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("get_room_game_types", throwable = e)
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = !ErrorMapper.isNetworkException(e),
                category = "ROOM_GAME",
                source = "RoomGamesManager.loadTypes",
                message = crumb,
                throwable = e
            )
            _state.update {
                it.copy(
                    isLoadingGames = false,
                    gamesLoadError = "Check connection and try again"
                )
            }
        }
    }

    private suspend fun refreshOpenSessionForRoom(context: Context, roomId: String) {
        if (roomId.isBlank()) return
        try {
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: SupabaseSessionManager.getBearerToken(context)
            val resp = SupabaseClient.api.getOpenRoomGameSessions(
                auth = token,
                roomIdEq = "eq.$roomId"
            )
            updateClockOffsetFromResponse(resp.headers()["Date"])
            if (!resp.isSuccessful) {
                val errRaw = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
                CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = resp.code() >= 500,
                    category = "ROOM_GAME",
                    source = "RoomGamesManager.refreshOpenSession",
                    message = "Failed to refresh open room game session (HTTP ${resp.code()})",
                    detail = "roomId=$roomId err=${errRaw.take(200)}"
                )
                return
            }
            val raw = resp.body()?.string().orEmpty()
            val sessions = parseRoomGameSessionsArray(raw) { key -> resolveTitle(key) }
            val open = sessions.firstOrNull { it.status == "open" && RoomGameRegistry.isSupported(it.gameType) }
            if (_state.value.activeRoomId != roomId) return

            if (open != null) {
                applySessionSnapshot(context, open)
            } else {
                // If we previously tracked an active session that is no longer open, fetch it by ID
                // so we can still deliver its finished result sheet if Realtime was missed.
                val prevId = _state.value.activeSession?.id
                if (!prevId.isNullOrBlank()) {
                    fetchSessionByIdAndApply(context, prevId, roomId)
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "ROOM_GAME",
                source = "RoomGamesManager.refreshOpenSession",
                message = "refreshOpenSessionForRoom failed (${e.javaClass.simpleName})",
                detail = "roomId=$roomId",
                throwable = e
            )
        }
    }

    private suspend fun fetchSessionByIdAndApply(context: Context, sessionId: String, expectedRoomId: String) {
        if (sessionId.isBlank() || _state.value.activeRoomId != expectedRoomId) return
        try {
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: SupabaseSessionManager.getBearerToken(context)
            val resp = SupabaseClient.api.getRoomGameSessionById(
                auth = token,
                idEq = "eq.$sessionId"
            )
            updateClockOffsetFromResponse(resp.headers()["Date"])
            if (!resp.isSuccessful) {
                CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = false,
                    category = "ROOM_GAME",
                    source = "RoomGamesManager.fetchSession",
                    message = "getRoomGameSessionById non-ok HTTP ${resp.code()}",
                    detail = "roomId=$expectedRoomId sessionId=$sessionId"
                )
                return
            }
            val raw = resp.body()?.string().orEmpty()
            val session = parseRoomGameSessionsArray(raw) { key -> resolveTitle(key) }.firstOrNull()
            if (session != null && _state.value.activeRoomId == expectedRoomId) {
                applySessionSnapshot(context, session)
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "ROOM_GAME",
                source = "RoomGamesManager.fetchSession",
                message = "fetchSessionByIdAndApply failed (${e.javaClass.simpleName})",
                detail = "roomId=$expectedRoomId sessionId=$sessionId",
                throwable = e
            )
        }
    }

    private fun applySessionSnapshot(context: Context, session: RoomGameSession) {
        val current = _state.value
        if (current.activeRoomId != session.roomId) return
        if (!RoomGameRegistry.isSupported(session.gameType)) return

        when (session.status) {
            "open" -> {
                _state.update {
                    it.copy(activeSession = session)
                }
                scheduleFinalizeFallback(context, session)
            }
            "finished" -> {
                cancelFallbackJob()
                // If player hasn't played and was still in IDLE or WAITING_RESULTS, show result sheet.
                // If player was somehow mid-run (overdue finalize), let active run end or reset cleanly.
                _state.update {
                    it.copy(
                        activeSession = null,
                        phase = if (it.phase == RoomGamePhase.WAITING_RESULTS) RoomGamePhase.IDLE else it.phase,
                        resultSheetSession = session
                    )
                }
            }
            "cancelled" -> {
                cancelFallbackJob()
                _state.update {
                    val wasWaiting = it.phase == RoomGamePhase.WAITING_RESULTS
                    it.copy(
                        activeSession = null,
                        phase = if (wasWaiting) RoomGamePhase.IDLE else it.phase
                    )
                }
            }
        }
    }

    /**
     * Exact fallback schedule from spec:
     * Around `join_until + duration_seconds + 10s`, call `finalize_room_game` once.
     * If still `open`, check again every `5s` for at most `20s` (4 checks), then stop.
     */
    private fun scheduleFinalizeFallback(context: Context, session: RoomGameSession) {
        val joinUntilMs = parseIsoTimestampMs(session.joinUntil) ?: return
        val targetMs = joinUntilMs + (session.durationSeconds * 1000L) + FINALIZE_BUFFER_AFTER_END_MS
        val existing = fallbackJob
        if (existing != null && existing.isActive && _state.value.activeSession?.id == session.id) {
            return
        }
        cancelFallbackJob()

        fallbackJob = scope.launch {
            val serverNowApprox = System.currentTimeMillis() + _state.value.serverClockOffsetMs
            val waitMs = max(1_500L, targetMs - serverNowApprox)
            delay(waitMs)

            if (!isActive || _state.value.activeRoomId != session.roomId) return@launch
            if (_state.value.activeSession?.id != session.id) return@launch

            val finishedAfterCall = callFinalizeAndApply(context, session)
            if (finishedAfterCall) return@launch

            // Poll every 5s for at most 20s (4 checks)
            for (attempt in 1..FINALIZE_MAX_POLL_ATTEMPTS) {
                delay(FINALIZE_POLL_INTERVAL_MS)
                if (!isActive || _state.value.activeRoomId != session.roomId) return@launch
                if (_state.value.activeSession?.id != session.id) return@launch

                fetchSessionByIdAndApply(context, session.id, session.roomId)
                if (_state.value.activeSession?.id != session.id) return@launch

                if (callFinalizeAndApply(context, session)) return@launch
            }
        }
    }

    private suspend fun callFinalizeAndApply(context: Context, session: RoomGameSession): Boolean {
        return try {
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: return false
            val resp = SupabaseClient.api.finalizeRoomGameRpc(
                auth = token,
                body = FinalizeRoomGameRequest(p_session_id = session.id)
            )
            if (!resp.isSuccessful) {
                val errRaw = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
                CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = resp.code() >= 500,
                    category = "ROOM_GAME",
                    source = "RoomGamesManager.finalize",
                    message = "finalize_room_game failed (HTTP ${resp.code()})",
                    detail = "roomId=${session.roomId} sessionId=${session.id} err=${errRaw.take(200)}"
                )
                return false
            }
            val raw = resp.body()?.string().orEmpty()
            val payload = parseFinalizeRoomGamePayload(raw) ?: return false
            if (payload.status == "finished" || payload.status == "cancelled") {
                val updated = session.copy(
                    status = payload.status,
                    winnerId = payload.winnerId,
                    winnerScore = payload.winnerScore,
                    playerCount = if (payload.results.isNotEmpty()) payload.results.size else session.playerCount,
                    results = payload.results
                )
                applySessionSnapshot(context, updated)
                true
            } else {
                false
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "ROOM_GAME",
                source = "RoomGamesManager.finalize",
                message = "finalize_room_game exception (${e.javaClass.simpleName})",
                detail = "roomId=${session.roomId} sessionId=${session.id}",
                throwable = e
            )
            false
        }
    }

    private fun cancelFallbackJob() {
        fallbackJob?.cancel()
        fallbackJob = null
    }

    private suspend fun handleErrorResponse(
        context: Context,
        roomId: String,
        httpCode: Int,
        errRaw: String?,
        sessionId: String? = null
    ) {
        val code = extractRoomGameErrorCode(errRaw)
        val outcome = mapGameErrorCodeToOutcome(code, httpCode)
        CrashAndErrorReporter.recordRoomOrGameVerbose(
            isError = httpCode >= 500 || outcome.requiresReauth || outcome.hideFeature,
            category = "ROOM_GAME",
            source = "RoomGamesManager.rpcError",
            message = "Room game RPC response code=${code ?: "unknown"} http=$httpCode",
            detail = "roomId=$roomId sessionId=${sessionId.orEmpty()} userMsg=${outcome.userMessage.orEmpty()} raw=${errRaw?.take(220).orEmpty()}"
        )
        if (outcome.hideFeature) {
            AppFlagsRepository.refreshAsync(context)
        }
        if (outcome.clearActiveSession) {
            cancelFallbackJob()
            _state.update { it.copy(activeSession = null, showGamesPickerSheet = false) }
        }
        if (outcome.markAlreadyPlayed && !sessionId.isNullOrBlank()) {
            _state.update { it.copy(submittedSessionId = sessionId) }
        }
        if (outcome.refreshSession) {
            refreshOpenSessionForRoom(context, roomId)
        }
        if (outcome.requiresReauth) {
            outcome.userMessage?.let { _notices.tryEmit(RoomGameNotice.ReauthRequired(it)) }
        } else {
            outcome.userMessage?.let { _notices.tryEmit(RoomGameNotice.ToastMessage(it)) }
        }
    }

    private fun updateClockOffsetFromResponse(dateHeader: String?) {
        if (dateHeader.isNullOrBlank()) return
        try {
            val formatter = java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
            val serverMs = java.time.ZonedDateTime.parse(dateHeader.trim(), formatter).toInstant().toEpochMilli()
            val offset = serverMs - System.currentTimeMillis()
            _state.update { it.copy(serverClockOffsetMs = offset) }
        } catch (_: Exception) {}
    }

    private fun resolveTitle(gameType: String): String {
        return _state.value.availableGames.firstOrNull { it.key == gameType }?.title
            ?: RoomGameRegistry.titleFor(gameType)
    }
}
