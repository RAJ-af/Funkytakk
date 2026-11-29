package com.example.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Global Loading State Manager
 * Allows any screen, ViewModel, or network operation to show/hide a smooth loading HUD.
 */
object AppLoadingManager {
    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _loadingMessage = MutableStateFlow("Loading...")
    val loadingMessage = _loadingMessage.asStateFlow()

    private val _progressPercent = MutableStateFlow<Int?>(null)
    val progressPercent = _progressPercent.asStateFlow()

    private val _cancelAction = MutableStateFlow<(() -> Unit)?>(null)
    val cancelAction = _cancelAction.asStateFlow()

    private val _isSuccess = MutableStateFlow(false)
    val isSuccess = _isSuccess.asStateFlow()

    fun show(
        message: String = "Please wait...",
        progressPercent: Int? = null,
        onCancel: (() -> Unit)? = null
    ) {
        _isSuccess.value = false
        _loadingMessage.value = message
        _progressPercent.value = progressPercent
        _cancelAction.value = onCancel
        _isLoading.value = true
    }

    fun showSuccess(message: String = "Done") {
        _isSuccess.value = true
        _loadingMessage.value = message
        _progressPercent.value = null
        _cancelAction.value = null
        _isLoading.value = true
    }

    fun updateMessage(message: String) {
        _loadingMessage.value = message
    }

    fun updateProgress(percent: Int?, message: String? = null) {
        _progressPercent.value = percent?.coerceIn(0, 100)
        if (message != null) {
            _loadingMessage.value = message
        }
    }

    fun hide() {
        _isLoading.value = false
        _isSuccess.value = false
        _progressPercent.value = null
        _cancelAction.value = null
    }
}

/**
 * Global Network State & Connectivity Monitor
 */
object AppNetworkManager : DefaultLifecycleObserver {
    private val _isOnline = MutableStateFlow(true)
    val isOnline = _isOnline.asStateFlow()

    private val _bannerState = MutableStateFlow(ConnectivityBannerState.Hidden)
    val bannerState = _bannerState.asStateFlow()

    private val _showNoInternetDialog = MutableStateFlow(false)
    val showNoInternetDialog = _showNoInternetDialog.asStateFlow()

    private val _networkRestoredEvents = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val networkRestoredEvents: kotlinx.coroutines.flow.SharedFlow<Unit> = _networkRestoredEvents

    private val _resumeRefreshEvents = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val resumeRefreshEvents: kotlinx.coroutines.flow.SharedFlow<Unit> = _resumeRefreshEvents

    private val activeNetworks = java.util.concurrent.ConcurrentHashMap.newKeySet<Network>()
    private val networkExceptionHandler = com.example.util.networkOnlyExceptionHandler("AppNetworkManager")
    private val managerScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default + networkExceptionHandler
    )

    @Volatile
    private var backOnlineHideJob: kotlinx.coroutines.Job? = null

    @Volatile
    private var debounceJob: kotlinx.coroutines.Job? = null

    @Volatile
    private var isMonitoringStarted = false

    @Volatile
    private var isLifecycleRegistered = false

    @Volatile
    private var hasEnteredForegroundOnce = false

    @Volatile
    private var wasInBackground = false

    @Volatile
    private var lastResumeEmitMs = 0L

    internal fun isCapabilitiesOnline(hasInternet: Boolean, hasValidated: Boolean): Boolean =
        hasInternet && hasValidated

    override fun onStart(owner: LifecycleOwner) {
        super.onStart(owner)
        val returningFromBackground = hasEnteredForegroundOnce && wasInBackground
        hasEnteredForegroundOnce = true
        wasInBackground = false
        if (returningFromBackground) {
            requestResumeRefresh(evictPools = true)
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        super.onStop(owner)
        wasInBackground = true
    }

    fun requestResumeRefresh(evictPools: Boolean = true) {
        if (!_isOnline.value) return
        if (evictPools) {
            evictAllHttpPools()
        }
        try {
            com.example.realtime.VoiceRoomRealtimeManager.reconnectNowIfNeeded(forceVerify = true)
        } catch (_: Throwable) {}
        val now = System.currentTimeMillis()
        if (now - lastResumeEmitMs >= 1_000L) {
            lastResumeEmitMs = now
            _resumeRefreshEvents.tryEmit(Unit)
        }
    }

    private fun evictAllHttpPools() {
        try {
            com.example.SupabaseClient.evictConnections()
        } catch (_: Throwable) {}
        try {
            LottieJsonSanitizer.evictConnections()
        } catch (_: Throwable) {}
    }

    private fun registerProcessLifecycleObserver() {
        if (isLifecycleRegistered) return
        val attach = Runnable {
            if (!isLifecycleRegistered) {
                try {
                    ProcessLifecycleOwner.get().lifecycle.addObserver(this)
                    isLifecycleRegistered = true
                } catch (_: Throwable) {}
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            attach.run()
        } else {
            Handler(Looper.getMainLooper()).post(attach)
        }
    }

    private fun scheduleConnectivityUpdate(online: Boolean, fromNetworkTransition: Boolean = false) {
        debounceJob?.cancel()
        debounceJob = managerScope.launch {
            kotlinx.coroutines.delay(950L)
            updateConnectivityState(online, fromNetworkTransition = fromNetworkTransition)
        }
    }

    private fun updateConnectivityState(online: Boolean, fromNetworkTransition: Boolean = false) {
        val previouslyOnline = _isOnline.value
        _isOnline.value = online
        if (previouslyOnline != online) {
            com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                "NET",
                if (online) "online" else "offline"
            )
        }
        if (!online) {
            backOnlineHideJob?.cancel()
            _bannerState.value = ConnectivityBannerState.Offline
        } else {
            _showNoInternetDialog.value = false
            if (!previouslyOnline) {
                evictAllHttpPools()
                try {
                    com.example.realtime.VoiceRoomRealtimeManager.evictConnectionsAndReconnect(forceReconnect = true)
                } catch (_: Throwable) {}
                _networkRestoredEvents.tryEmit(Unit)
                _resumeRefreshEvents.tryEmit(Unit)
                backOnlineHideJob?.cancel()
                _bannerState.value = ConnectivityBannerState.BackOnline
                backOnlineHideJob = managerScope.launch {
                    kotlinx.coroutines.delay(2_000L)
                    if (_isOnline.value && _bannerState.value == ConnectivityBannerState.BackOnline) {
                        _bannerState.value = ConnectivityBannerState.Hidden
                    }
                }
            } else {
                if (fromNetworkTransition) {
                    evictAllHttpPools()
                    _networkRestoredEvents.tryEmit(Unit)
                }
                if (_bannerState.value == ConnectivityBannerState.Offline) {
                    _bannerState.value = ConnectivityBannerState.Hidden
                }
            }
        }
    }

    fun startMonitoring(context: Context) {
        registerProcessLifecycleObserver()
        if (isMonitoringStarted) return
        isMonitoringStarted = true

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            val isCurrentlyOnline = querySystemOnline(cm)
            _isOnline.value = isCurrentlyOnline
            _bannerState.value = if (isCurrentlyOnline) ConnectivityBannerState.Hidden else ConnectivityBannerState.Offline
            com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                "NET",
                if (isCurrentlyOnline) "online (boot)" else "offline (boot)"
            )

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                    val isOnlineNow = hasValidatedInternet(caps)
                    if (isOnlineNow) {
                        val isNewNetwork = activeNetworks.add(network)
                        scheduleConnectivityUpdate(true, fromNetworkTransition = isNewNetwork)
                    }
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    val hasValidInternet = hasValidatedInternet(networkCapabilities)
                    if (hasValidInternet) {
                        val isNew = activeNetworks.add(network)
                        scheduleConnectivityUpdate(true, fromNetworkTransition = isNew)
                    } else {
                        activeNetworks.remove(network)
                        val stillOnline = querySystemOnline(cm)
                        scheduleConnectivityUpdate(stillOnline)
                    }
                }

                override fun onLost(network: Network) {
                    activeNetworks.remove(network)
                    evictAllHttpPools()
                    val stillOnline = querySystemOnline(cm)
                    scheduleConnectivityUpdate(stillOnline)
                }

                override fun onUnavailable() {
                    activeNetworks.clear()
                    val stillOnline = querySystemOnline(cm)
                    scheduleConnectivityUpdate(stillOnline)
                }
            }

            try {
                cm.registerDefaultNetworkCallback(callback)
            } catch (_: Exception) {
                try {
                    val request = NetworkRequest.Builder()
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .build()
                    cm.registerNetworkCallback(request, callback)
                } catch (_: Exception) {
                    // Fallback gracefully if callback setup encounters restriction
                }
            }
        }
    }

    private fun hasValidatedInternet(capabilities: NetworkCapabilities?): Boolean {
        if (capabilities == null) return false
        return isCapabilitiesOnline(
            hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            hasValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        )
    }

    private fun querySystemOnline(cm: ConnectivityManager): Boolean {
        val activeNetwork = cm.activeNetwork
        if (activeNetwork != null) {
            val capabilities = cm.getNetworkCapabilities(activeNetwork)
            if (hasValidatedInternet(capabilities)) {
                return true
            }
        }
        return false
    }

    fun checkConnection(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val online = querySystemOnline(cm)
        debounceJob?.cancel()
        updateConnectivityState(online)
        return online
    }

    fun triggerNoInternetDialog() {
        _showNoInternetDialog.value = true
    }

    fun dismissNoInternetDialog() {
        _showNoInternetDialog.value = false
    }
}

/**
 * Cute Bouncing Mango Dot Loading Popup HUD matching Loading_popup spec.
 * Rendered centrally over the active screen when AppLoadingManager.isLoading is true.
 */
@Composable
fun AppLoadingHUDOverlay() {
    val isLoading by AppLoadingManager.isLoading.collectAsState()
    val loadingMessage by AppLoadingManager.loadingMessage.collectAsState()
    val progressPercent by AppLoadingManager.progressPercent.collectAsState()
    val cancelAction by AppLoadingManager.cancelAction.collectAsState()
    val isSuccess by AppLoadingManager.isSuccess.collectAsState()

    val funkyColors = com.example.ui.theme.LocalFunkyColors.current
    val isDark = funkyColors.isDark
    val scrimColor = if (isDark) Color(10, 8, 5).copy(alpha = 0.62f) else Color(20, 14, 6).copy(alpha = 0.38f)
    val cardBg = funkyColors.surface
    val inkColor = funkyColors.ink
    val muteColor = funkyColors.mute
    val borderColor = funkyColors.line

    if (isLoading) {
        Dialog(
            onDismissRequest = { /* Modal blocking overlay */ },
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scrimColor)
                    .testTag("app_loading_hud_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .wrapContentSize()
                        .padding(horizontal = 32.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = cardBg,
                    tonalElevation = 8.dp,
                    shadowElevation = 24.dp,
                    border = androidx.compose.foundation.BorderStroke(1.dp, borderColor)
                ) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 28.dp, vertical = 26.dp)
                            .widthIn(min = 150.dp, max = 260.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        if (isSuccess) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF22C55E).copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                androidx.compose.material3.Icon(
                                    painter = androidx.compose.ui.res.painterResource(id = com.example.R.drawable.ic_check),
                                    contentDescription = "Success",
                                    tint = Color(0xFF16A34A),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        } else {
                            BouncingMangoDotHUD(inkColor = inkColor)
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = loadingMessage,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = muteColor,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("loading_message_text")
                        )

                        if (progressPercent != null && !isSuccess) {
                            val pct = progressPercent!!.coerceIn(0, 100)
                            Spacer(modifier = Modifier.height(12.dp))
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { pct / 100f },
                                modifier = Modifier
                                    .width(170.dp)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = Color(0xFFFFB627),
                                trackColor = if (isDark) Color(0xFF3A2D12) else Color(0xFFFFEFC2)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "$pct%",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = inkColor
                            )
                        }

                        if (cancelAction != null && !isSuccess) {
                            Spacer(modifier = Modifier.height(14.dp))
                            androidx.compose.material3.OutlinedButton(
                                onClick = { cancelAction?.invoke() },
                                shape = RoundedCornerShape(18.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("loading_cancel_button")
                            ) {
                                Text(
                                    text = "Cancel",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = inkColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BouncingMangoDotHUD(inkColor: Color) {
    val infiniteTransition = rememberInfiniteTransition(label = "hud_mango_dot")

    val jumpDp by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 720
                0f at 0 using FastOutSlowInEasing
                -30f at 320 using LinearOutSlowInEasing
                0f at 720 using FastOutLinearInEasing
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "hud_jump"
    )

    val scaleX by infiniteTransition.animateFloat(
        initialValue = 1.22f,
        targetValue = 1.22f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 720
                1.22f at 0
                0.92f at 320
                1.22f at 720
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "hud_sx"
    )

    val scaleY by infiniteTransition.animateFloat(
        initialValue = 0.78f,
        targetValue = 0.78f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 720
                0.78f at 0
                1.08f at 320
                0.78f at 720
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "hud_sy"
    )

    val shadowScale by infiniteTransition.animateFloat(
        initialValue = 1.15f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 720
                1.15f at 0
                0.55f at 320
                1.15f at 720
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "hud_shadow_scale"
    )

    val shadowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.20f,
        targetValue = 0.20f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 720
                0.20f at 0
                0.08f at 320
                0.20f at 720
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "hud_shadow_alpha"
    )

    Box(
        modifier = Modifier.size(60.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Ground shadow ellipse
        Box(
            modifier = Modifier
                .padding(bottom = 4.dp)
                .size(width = (18f * shadowScale).dp, height = 5.dp)
                .clip(CircleShape)
                .background(inkColor.copy(alpha = shadowAlpha))
        )

        // Bouncing 16dp mango dot
        Box(
            modifier = Modifier
                .padding(bottom = 6.dp)
                .offset(y = jumpDp.dp)
                .graphicsLayer {
                    this.scaleX = scaleX
                    this.scaleY = scaleY
                    this.transformOrigin = TransformOrigin(0.5f, 1f)
                }
                .size(16.dp)
                .clip(CircleShape)
                .background(Color(0xFFFFB627))
        )
    }
}

/**
 * Soft & Cute "No Internet Connection" Popup Dialog
 */
@Composable
fun AppNoInternetDialog(
    onRetry: () -> Unit = {},
    onDismiss: () -> Unit = {}
) {
    val context = LocalContext.current
    var isCheckingConnection by remember { mutableStateOf(false) }
    var statusHintText by remember { mutableStateOf("Please check your Wi-Fi or mobile data and try again.") }
    val coroutineScope = rememberCoroutineScope()

    val funkyColors = com.example.ui.theme.LocalFunkyColors.current
    val isDark = funkyColors.isDark

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .wrapContentHeight()
                .testTag("no_internet_dialog"),
            shape = RoundedCornerShape(28.dp),
            color = funkyColors.surface,
            tonalElevation = 10.dp,
            shadowElevation = 20.dp,
            border = androidx.compose.foundation.BorderStroke(1.5.dp, funkyColors.line)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header Soft Icon Badge with Cute Canvas Offline Cloud
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(if (isDark) funkyColors.danger.copy(alpha = 0.18f) else Color(0xFFFFE8E5)),
                    contentAlignment = Alignment.Center
                ) {
                    CuteCanvasOfflineCloudIcon(modifier = Modifier.size(36.dp), tint = funkyColors.danger)
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Title
                Text(
                    text = "No Internet Connection",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink,
                    textAlign = TextAlign.Center,
                    letterSpacing = (-0.3).sp,
                    modifier = Modifier.testTag("no_internet_title")
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Description Subtitle
                Text(
                    text = statusHintText,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = funkyColors.mute,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Action Buttons Row
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Retry Button (Mango Yellow Main Action)
                    Button(
                        onClick = {
                            if (!isCheckingConnection) {
                                isCheckingConnection = true
                                coroutineScope.launch {
                                    kotlinx.coroutines.delay(1000)
                                    val online = AppNetworkManager.checkConnection(context)
                                    isCheckingConnection = false
                                    if (online) {
                                        AppNetworkManager.dismissNoInternetDialog()
                                        onRetry()
                                    } else {
                                        statusHintText = "Still offline. Please enable Wi-Fi or Cellular data."
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("no_internet_retry_button"),
                        shape = RoundedCornerShape(25.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = funkyColors.mango,
                            contentColor = funkyColors.onMango
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                    ) {
                        if (isCheckingConnection) {
                            Text(
                                text = "Checking connection...",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = "Try Again",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    // Dismiss Button (Soft Outline)
                    Surface(
                        onClick = {
                            AppNetworkManager.dismissNoInternetDialog()
                            onDismiss()
                        },
                        color = Color.Transparent,
                        shape = RoundedCornerShape(25.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Dismiss",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.mute
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Cute Canvas-drawn Spinning Loader Badge (No raw material defaults, soft animated spark dots)
 */
@Composable
fun CuteSpinningLoaderBadge(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "cute_loader")
    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearOutSlowInEasing)
        ),
        label = "rotation"
    )

    val scalePulse by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Box(
        modifier = modifier
            .scale(scalePulse)
            .rotate(rotationAngle),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val strokeWidth = 4.dp.toPx()

            // Draw outer soft background circle track
            drawCircle(
                color = Color(0xFFFFECB3),
                radius = w * 0.42f,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            // Draw active rotating mango arc
            drawArc(
                color = Color(0xFFFFB627),
                startAngle = -90f,
                sweepAngle = 140f,
                useCenter = false,
                style = Stroke(width = strokeWidth + 1.dp.toPx(), cap = StrokeCap.Round)
            )

            // Draw inner cute spark dots
            val numDots = 6
            val radius = w * 0.24f
            for (i in 0 until numDots) {
                val angle = (i * (360f / numDots)) * (Math.PI / 180.0)
                val dotX = (w / 2f) + (radius * Math.cos(angle)).toFloat()
                val dotY = (h / 2f) + (radius * Math.sin(angle)).toFloat()
                drawCircle(
                    color = if (i % 2 == 0) Color(0xFFFF8A1F) else Color(0xFFFFC21A),
                    radius = 3.dp.toPx(),
                    center = Offset(dotX, dotY)
                )
            }
        }
    }
}

/**
 * Custom Canvas-drawn Offline Cloud Icon (No raw material icons, soft cute aesthetic)
 */
@Composable
fun CuteCanvasOfflineCloudIcon(modifier: Modifier = Modifier, tint: Color = Color(0xFFFF5A4D)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeWidth = 2.5.dp.toPx()

        // Draw cloud outline
        val cloudPath = Path().apply {
            moveTo(w * 0.25f, h * 0.65f)
            cubicTo(w * 0.1f, h * 0.65f, w * 0.1f, h * 0.45f, w * 0.28f, h * 0.42f)
            cubicTo(w * 0.32f, h * 0.22f, w * 0.62f, h * 0.22f, w * 0.68f, h * 0.40f)
            cubicTo(w * 0.85f, h * 0.40f, w * 0.88f, h * 0.65f, w * 0.75f, h * 0.65f)
            close()
        }

        drawPath(
            path = cloudPath,
            color = tint.copy(alpha = 0.2f)
        )
        drawPath(
            path = cloudPath,
            color = tint,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Diagonal soft slash line indicating "No Connection / Offline"
        drawLine(
            color = tint,
            start = Offset(w * 0.2f, h * 0.25f),
            end = Offset(w * 0.8f, h * 0.8f),
            strokeWidth = strokeWidth + 0.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
