package com.example.ui.screens.voiceroom

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.voiceroom.RoomThemeEffect
import com.example.voiceroom.ServerRoomTheme
import com.example.voiceroom.ServerRoomThemeConfig
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val MAX_PARTICLES = 40

private data class ThemeParticle(
    val seedX: Float,
    val seedY: Float,
    val sizeDp: Float,
    val speed: Float,
    val drift: Float,
    val phase: Float,
    val alpha: Float
)

/**
 * Renders the server-driven room theme background with a ~400ms crossfade
 * and a lightweight Compose Canvas particle layer behind the seats.
 * Automatically pauses in background and disables effects when battery saver
 * or system reduce-motion is enabled.
 */
@Composable
fun ServerRoomThemeBackdrop(
    theme: ServerRoomTheme,
    modifier: Modifier = Modifier
) {
    Crossfade(
        targetState = theme,
        animationSpec = tween(durationMillis = 400),
        label = "room_theme_crossfade",
        modifier = modifier
            .fillMaxSize()
            .testTag("server_room_theme_backdrop")
    ) { activeTheme ->
        Box(modifier = Modifier.fillMaxSize()) {
            RoomThemeGradientLayer(
                config = activeTheme.config,
                modifier = Modifier.fillMaxSize()
            )
            RoomThemeParticleLayer(
                effect = activeTheme.config.effect,
                intensity = activeTheme.config.effectIntensity,
                accentColor = activeTheme.config.accentColor,
                modifier = Modifier.fillMaxSize()
            )
            // Subtle legibility scrim matching light/dark text mode
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (activeTheme.config.isLightText) {
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.22f),
                                0.45f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.36f)
                            )
                        } else {
                            Brush.verticalGradient(
                                0.0f to Color.White.copy(alpha = 0.16f),
                                0.5f to Color.Transparent,
                                1.0f to Color.White.copy(alpha = 0.28f)
                            )
                        }
                    )
            )
        }
    }
}

@Composable
fun RoomThemeGradientLayer(
    config: ServerRoomThemeConfig,
    modifier: Modifier = Modifier
) {
    val safeColors = remember(config.colors) {
        when {
            config.colors.size >= 2 -> config.colors
            config.colors.size == 1 -> listOf(config.colors.first(), config.colors.first())
            else -> listOf(Color(0xFF0B1120), Color(0xFF172038))
        }
    }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val rad = Math.toRadians(config.gradientAngleDegrees.toDouble())
        val dx = sin(rad).toFloat()
        val dy = -cos(rad).toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val halfLen = (kotlin.math.abs(dx) * w + kotlin.math.abs(dy) * h) / 2f
        val start = Offset(cx - dx * halfLen, cy - dy * halfLen)
        val end = Offset(cx + dx * halfLen, cy + dy * halfLen)
        drawRect(
            brush = Brush.linearGradient(
                colors = safeColors,
                start = start,
                end = end
            )
        )
    }
}

@Composable
private fun RoomThemeParticleLayer(
    effect: RoomThemeEffect,
    intensity: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    if (effect == RoomThemeEffect.NONE || intensity <= 0.01f) return

    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = when (event) {
                Lifecycle.Event.ON_RESUME -> true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> false
                else -> lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val motionDisabled = remember(context, isResumed) {
        if (isInspection) true else isReducedMotionOrPowerSave(context)
    }
    if (motionDisabled) return

    val particleCount = remember(intensity) {
        (MAX_PARTICLES * intensity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, MAX_PARTICLES)
    }
    if (particleCount <= 0) return

    val particles = remember(effect, particleCount) {
        val rng = Random(effect.ordinal * 7919 + particleCount)
        List(particleCount) {
            ThemeParticle(
                seedX = rng.nextFloat(),
                seedY = rng.nextFloat(),
                sizeDp = 1.8f + rng.nextFloat() * 4.5f,
                speed = 0.04f + rng.nextFloat() * 0.14f,
                drift = 0.015f + rng.nextFloat() * 0.035f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                alpha = 0.25f + rng.nextFloat() * 0.55f
            )
        }
    }

    var timeSeconds by remember { mutableLongStateOf(0L) }
    val speedScale = 0.55f + intensity.coerceIn(0f, 1f) * 0.85f

    LaunchedEffect(effect, isResumed, intensity) {
        if (!isResumed) return@LaunchedEffect
        val startNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            timeSeconds = (now - startNanos) / 1_000_000L
        }
    }

    val t = (timeSeconds / 1000f) * speedScale

    Canvas(modifier = modifier.testTag("room_theme_particle_canvas")) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        when (effect) {
            RoomThemeEffect.NONE -> Unit
            RoomThemeEffect.STARS -> drawStars(particles, t, w, h)
            RoomThemeEffect.AURORA -> drawAurora(t, accentColor, intensity, w, h)
            RoomThemeEffect.BUBBLES -> drawBubbles(particles, t, w, h)
            RoomThemeEffect.SNOW -> drawSnow(particles, t, w, h)
            RoomThemeEffect.FIREFLIES -> drawFireflies(particles, t, accentColor, w, h)
            RoomThemeEffect.EMBERS -> drawEmbers(particles, t, w, h)
            RoomThemeEffect.HEARTS -> drawHearts(particles, t, w, h)
        }
    }
}

private fun isReducedMotionOrPowerSave(context: Context): Boolean {
    return try {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isPowerSaveMode == true) return true
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale == 0f
    } catch (_: Exception) {
        false
    }
}

private fun DrawScope.drawStars(particles: List<ThemeParticle>, t: Float, w: Float, h: Float) {
    particles.forEach { p ->
        val twinkle = (0.35f + 0.65f * ((sin(t * (1.2f + p.speed * 10f) + p.phase) + 1f) * 0.5f))
        val cx = p.seedX * w
        val cy = p.seedY * h * 0.85f
        val r = (p.sizeDp * 0.45f).dp.toPx()
        drawCircle(
            color = Color.White.copy(alpha = (p.alpha * twinkle).coerceIn(0.08f, 0.92f)),
            radius = r,
            center = Offset(cx, cy)
        )
    }
}

private fun DrawScope.drawAurora(t: Float, accent: Color, intensity: Float, w: Float, h: Float) {
    val alpha = (0.14f + intensity * 0.16f).coerceIn(0.08f, 0.32f)
    val bandColors = listOf(
        accent.copy(alpha = alpha),
        Color(0xFF34D399).copy(alpha = alpha * 0.85f),
        Color(0xFF38BDF8).copy(alpha = alpha * 0.72f)
    )
    bandColors.forEachIndexed { idx, color ->
        val waveX = w * (0.28f + 0.24f * idx + 0.12f * sin(t * (0.28f + idx * 0.08f) + idx))
        val waveY = h * (0.20f + 0.12f * idx + 0.04f * cos(t * 0.22f + idx))
        val radius = maxOf(w, h) * (0.48f - idx * 0.04f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color, Color.Transparent),
                center = Offset(waveX, waveY),
                radius = radius
            ),
            radius = radius,
            center = Offset(waveX, waveY)
        )
    }
}

private fun DrawScope.drawBubbles(particles: List<ThemeParticle>, t: Float, w: Float, h: Float) {
    particles.forEach { p ->
        val yNorm = (1f - ((p.seedY + t * p.speed * 0.8f) % 1f))
        val xNorm = (p.seedX + sin(t * 0.9f + p.phase) * p.drift).coerceIn(0.02f, 0.98f)
        val radius = (p.sizeDp * 1.45f).dp.toPx()
        val center = Offset(xNorm * w, yNorm * h)
        drawCircle(
            color = Color.White.copy(alpha = p.alpha * 0.20f),
            radius = radius,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = p.alpha * 0.45f),
            radius = radius,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

private fun DrawScope.drawSnow(particles: List<ThemeParticle>, t: Float, w: Float, h: Float) {
    particles.forEach { p ->
        val yNorm = ((p.seedY + t * p.speed) % 1f)
        val xNorm = (p.seedX + sin(t * 0.8f + p.phase) * p.drift).coerceIn(0.0f, 1.0f)
        drawCircle(
            color = Color.White.copy(alpha = p.alpha * 0.82f),
            radius = (p.sizeDp * 0.58f).dp.toPx(),
            center = Offset(xNorm * w, yNorm * h)
        )
    }
}

private fun DrawScope.drawFireflies(
    particles: List<ThemeParticle>,
    t: Float,
    accent: Color,
    w: Float,
    h: Float
) {
    particles.forEach { p ->
        val xNorm = (p.seedX + sin(t * 0.5f + p.phase) * (p.drift * 1.6f)).coerceIn(0.04f, 0.96f)
        val yNorm = (p.seedY + cos(t * 0.42f + p.phase * 1.3f) * (p.drift * 1.4f)).coerceIn(0.08f, 0.92f)
        val pulse = 0.25f + 0.75f * ((sin(t * 1.8f + p.phase) + 1f) * 0.5f)
        val center = Offset(xNorm * w, yNorm * h)
        val glowR = (p.sizeDp * 2.2f).dp.toPx()
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFDE047).copy(alpha = p.alpha * pulse * 0.65f),
                    accent.copy(alpha = p.alpha * pulse * 0.18f),
                    Color.Transparent
                ),
                center = center,
                radius = glowR
            ),
            radius = glowR,
            center = center
        )
        drawCircle(
            color = Color(0xFFFEF9C3).copy(alpha = p.alpha * pulse),
            radius = (p.sizeDp * 0.45f).dp.toPx(),
            center = center
        )
    }
}

private fun DrawScope.drawEmbers(particles: List<ThemeParticle>, t: Float, w: Float, h: Float) {
    particles.forEach { p ->
        val yNorm = (1f - ((p.seedY + t * p.speed * 1.15f) % 1f))
        val xNorm = (p.seedX + sin(t * 1.4f + p.phase) * p.drift).coerceIn(0.0f, 1.0f)
        val emberColor = if (p.phase > PI.toFloat()) Color(0xFFFB923C) else Color(0xFFFBBF24)
        val fade = (1f - (1f - yNorm) * 0.65f).coerceIn(0.15f, 1f)
        drawCircle(
            color = emberColor.copy(alpha = p.alpha * fade),
            radius = (p.sizeDp * 0.6f).dp.toPx(),
            center = Offset(xNorm * w, yNorm * h)
        )
    }
}

private fun DrawScope.drawHearts(particles: List<ThemeParticle>, t: Float, w: Float, h: Float) {
    particles.forEach { p ->
        val yNorm = (1f - ((p.seedY + t * p.speed * 0.72f) % 1f))
        val xNorm = (p.seedX + sin(t * 0.85f + p.phase) * p.drift).coerceIn(0.04f, 0.96f)
        val s = (p.sizeDp * 2.1f).dp.toPx()
        val cx = xNorm * w
        val cy = yNorm * h
        val path = Path().apply {
            moveTo(cx, cy + s * 0.35f)
            cubicTo(cx - s * 0.65f, cy - s * 0.1f, cx - s * 0.45f, cy - s * 0.65f, cx, cy - s * 0.25f)
            cubicTo(cx + s * 0.45f, cy - s * 0.65f, cx + s * 0.65f, cy - s * 0.1f, cx, cy + s * 0.35f)
            close()
        }
        drawPath(
            path = path,
            color = Color(0xFFF472B6).copy(alpha = p.alpha * 0.55f)
        )
    }
}
