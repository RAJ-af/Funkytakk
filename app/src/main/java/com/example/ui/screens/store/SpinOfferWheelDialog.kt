package com.example.ui.screens.store

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.gifting.GiftManager
import com.example.store.CosmeticsManager
import com.example.store.SpinWheelConfig
import com.example.store.SpinWheelRepository
import com.example.store.SpinWheelResult
import com.example.store.SpinWinItem
import com.example.ui.components.SoftCloseIcon
import com.example.ui.components.SoftFlameIcon
import com.example.ui.components.SoftLockIcon
import com.example.ui.components.SoftWheelBoltArtwork
import com.example.ui.components.SoftWheelCoinArtwork
import com.example.ui.components.SoftWheelCrownArtwork
import com.example.ui.components.SoftWheelGiftArtwork
import com.example.ui.components.SoftWheelHeartArtwork
import com.example.ui.components.SoftWheelSparkleArtwork
import com.example.ui.components.SoftWheelStarArtwork
import com.example.ui.theme.LocalAppDarkTheme
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class RenderedWheelSlice(
    val id: Long,
    val label: String,
    val iconKey: String,
    val accentColor: Color,
    val hasCustomColor: Boolean
)

private data class ActiveSpinPresentation(
    val result: SpinWheelResult.Success,
    val targetDeg: Float
)

/**
 * Special Offers Spin Wheel overlay backed by Supabase RPCs (`get_spin_wheel` and `spin_wheel`).
 * Preserves the dimensional Mango + Espresso/Cream wheel layout, radial wedge lighting,
 * pearlescent hub, downward pointer, and "Skip animation" toggle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpinOfferWheelDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    val scope = rememberCoroutineScope()

    var skipAnimation by remember { mutableStateOf(false) }
    var isLoadingConfig by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var wheelConfig by remember { mutableStateOf<SpinWheelConfig?>(null) }

    var isSpinning by remember { mutableStateOf(false) }
    var activeSpin by remember { mutableStateOf<ActiveSpinPresentation?>(null) }
    var rewardResult by remember { mutableStateOf<SpinWinItem?>(null) }
    var spinErrorBanner by remember { mutableStateOf<String?>(null) }

    val wheelRotation = remember { Animatable(0f) }

    suspend fun loadWheelConfig() {
        isLoadingConfig = true
        loadError = null
        SpinWheelRepository.fetchSpinWheel(context = context)
            .onSuccess { cfg ->
                wheelConfig = cfg
                isLoadingConfig = false
                loadError = null
            }
            .onFailure { err ->
                isLoadingConfig = false
                loadError = err.message ?: SpinWheelRepository.GENERIC_SPIN_ERROR
            }
    }

    LaunchedEffect(Unit) {
        loadWheelConfig()
    }

    // Handles wheel spin animation and allows "Skip animation" toggled mid-spin to jump cleanly to result.
    LaunchedEffect(activeSpin, skipAnimation) {
        val pending = activeSpin ?: return@LaunchedEffect
        if (skipAnimation) {
            wheelRotation.snapTo(pending.targetDeg)
        } else {
            wheelRotation.animateTo(
                targetValue = pending.targetDeg,
                animationSpec = tween(
                    durationMillis = 3600,
                    easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                )
            )
        }
        val win = pending.result.item
        wheelConfig = wheelConfig?.copy(spinsLeft = pending.result.spinsLeft)
        isSpinning = false
        activeSpin = null
        rewardResult = win
        if (win.rewardType == "coins") {
            scope.launch {
                runCatching { GiftManager.refreshWallet(context) }
                runCatching { CosmeticsManager.getOrCreateWallet(context) }
            }
        }
    }

    val defaultPalette = remember(funkyColors) {
        listOf(
            funkyColors.mango,
            Color(0xFF22C55E),
            Color(0xFFFBBF24),
            Color(0xFFFB7185),
            funkyColors.mango,
            Color(0xFF38BDF8),
            Color(0xFFF97316),
            Color(0xFFA78BFA)
        )
    }

    val slices = remember(wheelConfig, defaultPalette) {
        val items = wheelConfig?.items.orEmpty()
        items.mapIndexed { idx, item ->
            val parsedArgb = SpinWheelRepository.parseHexColorArgbOrNull(item.colorHex)
            val accent = if (parsedArgb != null) {
                Color(parsedArgb)
            } else {
                defaultPalette[idx % defaultPalette.size]
            }
            RenderedWheelSlice(
                id = item.id,
                label = item.label,
                iconKey = item.icon,
                accentColor = accent,
                hasCustomColor = parsedArgb != null
            )
        }
    }

    BackHandler(enabled = !isSpinning, onBack = onDismiss)

    val backdropBrush = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF14100B),
                Color(0xFF19130C),
                Color(0xFF120E09)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFFFFBF0),
                Color(0xFFFFF4D9),
                Color(0xFFFFF9EA)
            )
        )
    }

    val sliceAltA = if (isDark) Color(0xFF1D1712) else Color(0xFF251B12)
    val sliceAltB = if (isDark) Color(0xFF261E17) else Color(0xFF302317)
    val subtitleColor = if (isDark) funkyColors.mango else Color(0xFFD97706)

    val isOpen = wheelConfig?.isOpen == true
    val spinsLeft = wheelConfig?.spinsLeft ?: 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(120f)
            .background(backdropBrush)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { /* Consume backdrop taps */ }
    ) {
        // Soft ambient top/center spotlight aura
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        funkyColors.mango.copy(alpha = if (isDark) 0.14f else 0.18f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.46f),
                    radius = size.minDimension * 0.65f
                ),
                radius = size.minDimension * 0.65f,
                center = Offset(size.width * 0.5f, size.height * 0.46f)
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val availableHeight = maxHeight
            val availableWidth = maxWidth
            val wheelSize = minOf(
                availableWidth * 0.84f,
                (availableHeight - 365.dp).coerceAtLeast(210.dp),
                326.dp
            )
            val isCompactHeight = availableHeight < 680.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = if (isCompactHeight) 8.dp else 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Header Bar: Minimal Soft Close Button + Subtitle
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        onClick = { if (!isSpinning) onDismiss() },
                        shape = CircleShape,
                        color = if (isDark) Color.White.copy(alpha = 0.08f) else funkyColors.surface.copy(alpha = 0.92f),
                        border = BorderStroke(
                            1.dp,
                            if (isDark) Color.White.copy(alpha = 0.14f) else funkyColors.line
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .align(Alignment.CenterStart)
                            .testTag("spin_close_button")
                            .semantics { contentDescription = "Close Special Offers Spin" }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            SoftCloseIcon(
                                size = 18.dp,
                                color = funkyColors.ink
                            )
                        }
                    }

                    Text(
                        text = "Special Offers · Coin Discounts",
                        color = subtitleColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 52.dp),
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 8.dp else 12.dp))

                val headingText = when {
                    isLoadingConfig && wheelConfig == null -> "Special Offers Spin"
                    loadError != null && wheelConfig == null -> "Special Offers Spin"
                    !isOpen -> wheelConfig?.closedTitle?.ifBlank { SpinWheelRepository.DEFAULT_CLOSED_TITLE }
                        ?: SpinWheelRepository.DEFAULT_CLOSED_TITLE
                    else -> wheelConfig?.title?.ifBlank { "Special Offers Spin" } ?: "Special Offers Spin"
                }

                Text(
                    text = headingText,
                    color = funkyColors.ink,
                    fontSize = if (isCompactHeight) 22.sp else 25.sp,
                    lineHeight = if (isCompactHeight) 27.sp else 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Status Chip
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = if (isDark) funkyColors.mango.copy(alpha = 0.14f) else funkyColors.soft,
                    border = BorderStroke(1.dp, funkyColors.mango.copy(alpha = 0.50f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when {
                            isLoadingConfig && wheelConfig == null -> {
                                SoftWheelSparkleArtwork(size = 15.dp, accentColor = funkyColors.mango)
                                Text(
                                    text = "LOADING OFFERS...",
                                    color = funkyColors.ink,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.6.sp
                                )
                            }
                            !isOpen -> {
                                SoftLockIcon(
                                    size = 15.dp,
                                    gradientColors = listOf(Color(0xFFFFD166), funkyColors.mango),
                                    shackleColor = funkyColors.ink.copy(alpha = 0.8f)
                                )
                                Text(
                                    text = "CLOSED · OPENING SOON",
                                    color = funkyColors.ink,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.6.sp
                                )
                            }
                            spinsLeft > 0 -> {
                                SoftWheelSparkleArtwork(size = 15.dp, accentColor = funkyColors.mango)
                                Text(
                                    text = if (spinsLeft == 1) "OPEN · 1 SPIN LEFT" else "OPEN · $spinsLeft SPINS LEFT",
                                    color = funkyColors.ink,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.6.sp
                                )
                            }
                            else -> {
                                SoftWheelCoinArtwork(
                                    size = 15.dp,
                                    goldColor = funkyColors.mango,
                                    highlightColor = Color(0xFFFFF3B0)
                                )
                                Text(
                                    text = "DAILY LIMIT REACHED",
                                    color = funkyColors.ink,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.6.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 14.dp))

                // Glowing Downward Neon-Mango Pointer + Dynamic Radial Wheel (2..12 slices)
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 20.dp)
                            .size(wheelSize),
                        contentAlignment = Alignment.Center
                    ) {
                        val currentRot = wheelRotation.value
                        val sliceCount = slices.size
                        val iconSize = when {
                            sliceCount >= 10 -> (wheelSize.value * 0.088f).coerceIn(20f, 28f).dp
                            else -> (wheelSize.value * 0.105f).coerceIn(24f, 34f).dp
                        }
                        val pillFontSize = if (sliceCount >= 10) 7.5.sp else 9.sp
                        val pillHorizPad = if (sliceCount >= 10) 4.dp else 6.dp

                        // Outer static bezel glow + rotating disc/slices/icons/pills inside
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = size.minDimension / 2f
                            val center = Offset(size.width / 2f, size.height / 2f)

                            // Outer glowing bezel aura
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        funkyColors.mango.copy(alpha = if (isDark) 0.30f else 0.34f),
                                        funkyColors.mango.copy(alpha = 0.08f),
                                        Color.Transparent
                                    ),
                                    center = center,
                                    radius = r * 1.12f
                                ),
                                radius = r * 1.12f,
                                center = center
                            )
                        }

                        // Rotating layer containing wedges, slice icons, and upright-normalized pills
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .rotate(currentRot),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val r = size.minDimension / 2f
                                val center = Offset(size.width / 2f, size.height / 2f)

                                // Dark wheel base disc so gaps between wedges are crisp deep espresso/obsidian
                                drawCircle(
                                    color = Color(0xFF120D08),
                                    radius = r,
                                    center = center
                                )

                                if (slices.isNotEmpty()) {
                                    val sweep = 360f / slices.size
                                    val sliceGapDeg = if (slices.size >= 10) 2.2f else 3.0f

                                    slices.forEachIndexed { idx, slice ->
                                        val startDeg = -90f - sweep / 2f + idx * sweep + sliceGapDeg / 2f
                                        val arcSweep = (sweep - sliceGapDeg).coerceAtLeast(1f)
                                        val baseBg = if (idx % 2 == 0) sliceAltA else sliceAltB

                                        drawArc(
                                            color = baseBg,
                                            startAngle = startDeg,
                                            sweepAngle = arcSweep,
                                            useCenter = true,
                                            topLeft = Offset(center.x - r, center.y - r),
                                            size = Size(r * 2f, r * 2f)
                                        )

                                        // Luminous radial glow beam emanating outward from center hub
                                        drawArc(
                                            brush = Brush.radialGradient(
                                                0.0f to slice.accentColor.copy(alpha = 0.56f),
                                                0.52f to slice.accentColor.copy(alpha = 0.30f),
                                                0.85f to slice.accentColor.copy(alpha = 0.07f),
                                                1.0f to Color.Transparent,
                                                center = center,
                                                radius = r
                                            ),
                                            startAngle = startDeg,
                                            sweepAngle = arcSweep,
                                            useCenter = true,
                                            topLeft = Offset(center.x - r, center.y - r),
                                            size = Size(r * 2f, r * 2f)
                                        )

                                        // Crisp inner rim highlight per slice
                                        drawArc(
                                            color = slice.accentColor.copy(alpha = 0.28f),
                                            startAngle = startDeg + 1f,
                                            sweepAngle = (arcSweep - 2f).coerceAtLeast(0.5f),
                                            useCenter = false,
                                            topLeft = Offset(center.x - r + 2.dp.toPx(), center.y - r + 2.dp.toPx()),
                                            size = Size((r - 2.dp.toPx()) * 2f, (r - 2.dp.toPx()) * 2f),
                                            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                                        )
                                    }
                                }

                                // Outer golden-espresso wheel bezel ring
                                drawCircle(
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            funkyColors.mango.copy(alpha = 0.72f),
                                            Color(0xFF4A3622),
                                            funkyColors.mango.copy(alpha = 0.65f)
                                        )
                                    ),
                                    radius = r - 1.dp.toPx(),
                                    center = center,
                                    style = Stroke(width = 2.4.dp.toPx())
                                )
                            }

                            if (slices.isNotEmpty()) {
                                val sweep = 360f / slices.size
                                slices.forEachIndexed { idx, slice ->
                                    val centerAngleDeg = -90f + idx * sweep
                                    val rad = centerAngleDeg * PI / 180.0
                                    val iconR = wheelSize * 0.365f
                                    val pillR = wheelSize * 0.242f

                                    val iconOffX = cos(rad) * iconR.value
                                    val iconOffY = sin(rad) * iconR.value
                                    val pillOffX = cos(rad) * pillR.value
                                    val pillOffY = sin(rad) * pillR.value

                                    val rawRot = ((centerAngleDeg + 90f) % 360f + 360f) % 360f
                                    val screenRot = ((rawRot + currentRot) % 360f + 360f) % 360f
                                    val readablePillRotation = if (screenRot in 95f..265f) rawRot - 180f else rawRot

                                    Box(
                                        modifier = Modifier
                                            .offset(x = iconOffX.dp, y = iconOffY.dp)
                                            .size(iconSize),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        SpinSliceIconArtwork(
                                            iconKey = slice.iconKey,
                                            size = iconSize,
                                            accentColor = slice.accentColor,
                                            defaultCoinGold = funkyColors.mango,
                                            useAccentForCoin = slice.hasCustomColor
                                        )
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(99.dp),
                                        color = Color(0xFFFFFBF2),
                                        shadowElevation = 3.dp,
                                        modifier = Modifier
                                            .offset(x = pillOffX.dp, y = pillOffY.dp)
                                            .rotate(readablePillRotation)
                                    ) {
                                        Text(
                                            text = slice.label,
                                            color = Color(0xFF1F160C),
                                            fontSize = pillFontSize,
                                            fontWeight = FontWeight.Black,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .widthIn(max = wheelSize * 0.28f)
                                                .padding(horizontal = pillHorizPad, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Stationary Luminous 3D Pearlescent Central Hub Disc
                        val hubSize = wheelSize * 0.355f
                        Box(
                            modifier = Modifier
                                .size(hubSize)
                                .shadow(
                                    elevation = 14.dp,
                                    shape = CircleShape,
                                    spotColor = funkyColors.mango.copy(alpha = 0.55f)
                                )
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            Color(0xFFFFFFFF),
                                            Color(0xFFFFF6E3),
                                            Color(0xFFF3DEC0)
                                        ),
                                        center = Offset(0.45f, 0.35f)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawCircle(
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.95f),
                                            funkyColors.mango.copy(alpha = 0.85f)
                                        )
                                    ),
                                    style = Stroke(width = 3.dp.toPx())
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                when {
                                    isLoadingConfig && wheelConfig == null -> {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(26.dp),
                                            color = funkyColors.mango,
                                            strokeWidth = 2.5.dp
                                        )
                                    }
                                    !isOpen -> {
                                        SoftLockIcon(
                                            size = 20.dp,
                                            gradientColors = listOf(Color(0xFFFFC94D), Color(0xFFEA580C)),
                                            shackleColor = Color(0xFF6B4F2A)
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "CLOSED",
                                            color = Color(0xFF1F160C),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Black,
                                            letterSpacing = 0.6.sp
                                        )
                                        Text(
                                            text = "Soon",
                                            color = Color(0xFF6B5A45),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    else -> {
                                        SoftWheelCoinArtwork(
                                            size = 22.dp,
                                            goldColor = funkyColors.mango,
                                            highlightColor = Color(0xFFFFFAE0)
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = if (isSpinning) "LUCKY..." else if (spinsLeft > 0) "SPIN" else "DONE",
                                            color = Color(0xFF1F160C),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Black,
                                            letterSpacing = 0.6.sp
                                        )
                                        Text(
                                            text = if (spinsLeft == 1) "1 left" else "$spinsLeft left",
                                            color = Color(0xFF6B5A45),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Stationary Glowing Neon-Mango Downward Triangle Pointer overlapping top bezel
                    Canvas(
                        modifier = Modifier
                            .size(width = 40.dp, height = 32.dp)
                            .align(Alignment.TopCenter)
                    ) {
                        val path = Path().apply {
                            moveTo(size.width * 0.14f, size.height * 0.12f)
                            lineTo(size.width * 0.86f, size.height * 0.12f)
                            lineTo(size.width * 0.50f, size.height * 0.90f)
                            close()
                        }
                        drawPath(
                            path = path,
                            color = funkyColors.mango.copy(alpha = 0.35f),
                            style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            path = path,
                            color = Color(0xFF1A120B)
                        )
                        drawPath(
                            path = path,
                            brush = Brush.verticalGradient(
                                colors = listOf(Color(0xFFFFE598), funkyColors.mango)
                            ),
                            style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 16.dp))

                // "Skip animation" toggle row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Skip animation",
                        color = funkyColors.ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = skipAnimation,
                        onCheckedChange = { skipAnimation = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = funkyColors.onMango,
                            checkedTrackColor = funkyColors.mango,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = if (isDark) Color(0xFF3A2F24) else Color(0xFFE5DAC4),
                            uncheckedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier.testTag("spin_skip_animation_switch")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                val footerMessage = when {
                    loadError != null && wheelConfig == null -> loadError.orEmpty()
                    isLoadingConfig && wheelConfig == null -> "Loading special offers wheel..."
                    !isOpen -> wheelConfig?.closedMessage?.ifBlank { SpinWheelRepository.DEFAULT_CLOSED_MESSAGE }
                        ?: SpinWheelRepository.DEFAULT_CLOSED_MESSAGE
                    spinsLeft > 0 -> "Tap Spin to claim today's special offer reward.\n" +
                        "$spinsLeft of ${wheelConfig?.spinsPerDay ?: spinsLeft} spins left today."
                    else -> "You have used all your spins for today. Come back tomorrow!"
                }

                Text(
                    text = footerMessage,
                    color = if (loadError != null && wheelConfig == null) Color(0xFFEF4444) else funkyColors.mute,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center
                )

                if (spinErrorBanner != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = spinErrorBanner.orEmpty(),
                        color = Color(0xFFEF4444),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.weight(1f, fill = false))
                Spacer(modifier = Modifier.height(14.dp))

                // Bottom Pill CTA Button
                if (loadError != null && wheelConfig == null) {
                    Button(
                        onClick = { scope.launch { loadWheelConfig() } },
                        shape = RoundedCornerShape(99.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = funkyColors.onMango
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .shadow(10.dp, RoundedCornerShape(99.dp), spotColor = funkyColors.mango.copy(alpha = 0.45f))
                            .clip(RoundedCornerShape(99.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color(0xFFFFCE56), Color(0xFFFF9F1C))
                                )
                            )
                            .testTag("spin_retry_button")
                    ) {
                        Text(
                            text = "Retry",
                            color = funkyColors.onMango,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                } else {
                    val canSpin = isOpen && spinsLeft > 0 && !isSpinning && !isLoadingConfig && slices.size >= 2
                    val buttonEnabled = canSpin
                    val ctaLabel = when {
                        isLoadingConfig && wheelConfig == null -> "Loading..."
                        !isOpen -> "Special Offers Closed"
                        spinsLeft <= 0 -> "Come back tomorrow"
                        isSpinning -> "Spinning..."
                        else -> "Spin"
                    }

                    val ctaGradient = if (canSpin || isSpinning) {
                        Brush.horizontalGradient(colors = listOf(Color(0xFFFFCE56), Color(0xFFFF9F1C)))
                    } else {
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFFFFCE56).copy(alpha = 0.72f),
                                Color(0xFFFF9F1C).copy(alpha = 0.72f)
                            )
                        )
                    }

                    Button(
                        onClick = {
                            if (!canSpin) return@Button
                            spinErrorBanner = null
                            isSpinning = true
                            scope.launch {
                                when (val result = SpinWheelRepository.spinWheel(context)) {
                                    is SpinWheelResult.Success -> {
                                        val count = slices.size.coerceAtLeast(1)
                                        val safeIdx = result.index.coerceIn(0, count - 1)
                                        val targetDeg = SpinWheelRepository.computeTargetRotation(
                                            currentRotationDeg = wheelRotation.value,
                                            targetIndex = safeIdx,
                                            sliceCount = count,
                                            extraTurns = if (skipAnimation) 0 else 6
                                        )
                                        activeSpin = ActiveSpinPresentation(result = result, targetDeg = targetDeg)
                                    }
                                    is SpinWheelResult.WheelClosed -> {
                                        isSpinning = false
                                        wheelConfig = wheelConfig?.copy(isOpen = false)
                                    }
                                    is SpinWheelResult.DailyLimit -> {
                                        isSpinning = false
                                        wheelConfig = wheelConfig?.copy(spinsLeft = 0)
                                    }
                                    is SpinWheelResult.WheelNotReady -> {
                                        isSpinning = false
                                        spinErrorBanner = SpinWheelRepository.GENERIC_SPIN_ERROR
                                        Toast.makeText(
                                            context,
                                            SpinWheelRepository.GENERIC_SPIN_ERROR,
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    is SpinWheelResult.Error -> {
                                        isSpinning = false
                                        spinErrorBanner = result.message
                                        Toast.makeText(
                                            context,
                                            result.message,
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                        },
                        enabled = buttonEnabled,
                        shape = RoundedCornerShape(99.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = funkyColors.onMango,
                            disabledContainerColor = Color.Transparent,
                            disabledContentColor = funkyColors.onMango
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .shadow(10.dp, RoundedCornerShape(99.dp), spotColor = funkyColors.mango.copy(alpha = 0.45f))
                            .clip(RoundedCornerShape(99.dp))
                            .background(ctaGradient)
                            .testTag(if (isOpen) "spin_cta_button" else "spin_closed_cta_button")
                    ) {
                        if (!isOpen) {
                            SoftLockIcon(
                                size = 18.dp,
                                gradientColors = listOf(Color(0xFF452E12), Color(0xFF2B1C09)),
                                shackleColor = Color(0xFF452E12)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = ctaLabel,
                            color = funkyColors.onMango,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        SoftWheelCoinArtwork(
                            size = 20.dp,
                            goldColor = Color(0xFFFFD166),
                            highlightColor = Color(0xFFFFFAE0)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    val won = rewardResult
    if (won != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val parsedColor = SpinWheelRepository.parseHexColorArgbOrNull(won.colorHex)
        val accentColor = if (parsedColor != null) Color(parsedColor) else funkyColors.mango
        val rewardMessage = SpinWheelRepository.formatSpinRewardMessage(
            rewardType = won.rewardType,
            rewardValue = won.rewardValue
        )

        ModalBottomSheet(
            onDismissRequest = { rewardResult = null },
            sheetState = sheetState,
            containerColor = if (isDark) Color(0xFF1F1812) else Color(0xFFFFFBF2),
            contentColor = funkyColors.ink
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    SpinSliceIconArtwork(
                        iconKey = won.icon,
                        size = 42.dp,
                        accentColor = accentColor,
                        defaultCoinGold = funkyColors.mango,
                        useAccentForCoin = parsedColor != null
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = if (won.rewardType == "nothing") "Spin Complete" else won.label.ifBlank { "Special Offer Unlocked!" },
                    color = funkyColors.ink,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = rewardMessage,
                    color = funkyColors.mute,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = { rewardResult = null },
                    shape = RoundedCornerShape(99.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = funkyColors.mango,
                        contentColor = funkyColors.onMango
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("spin_reward_done_button")
                ) {
                    Text(
                        text = "Awesome",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun SpinSliceIconArtwork(
    iconKey: String,
    size: Dp,
    accentColor: Color,
    defaultCoinGold: Color,
    useAccentForCoin: Boolean = false
) {
    when (iconKey.lowercase()) {
        "gift" -> SoftWheelGiftArtwork(
            size = size,
            accentColor = accentColor
        )
        "star" -> SoftWheelStarArtwork(
            size = size,
            accentColor = accentColor
        )
        "fire" -> SoftFlameIcon(
            size = size,
            color = accentColor
        )
        "sparkle" -> SoftWheelSparkleArtwork(
            size = size,
            accentColor = accentColor
        )
        "crown" -> SoftWheelCrownArtwork(
            size = size,
            accentColor = accentColor
        )
        "heart" -> SoftWheelHeartArtwork(
            size = size,
            accentColor = accentColor
        )
        "bolt" -> SoftWheelBoltArtwork(
            size = size,
            accentColor = accentColor
        )
        else -> SoftWheelCoinArtwork(
            size = size,
            goldColor = if (useAccentForCoin) accentColor else defaultCoinGold,
            highlightColor = Color(0xFFFFF3B0)
        )
    }
}
