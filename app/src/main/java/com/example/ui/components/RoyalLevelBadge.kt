package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

private data class RoyalTierSpec(
    @DrawableRes val drawableRes: Int,
    val aspectRatio: Float,
    val plaqueCy: Float,
    val title: String
)

private val ROYAL_TIER_SPECS = listOf(
    RoyalTierSpec(R.drawable.badge_royal_tier_1, 2.407f, 0.505f, "Bronze Vanguard"),
    RoyalTierSpec(R.drawable.badge_royal_tier_2, 1.646f, 0.585f, "Silver Knight"),
    RoyalTierSpec(R.drawable.badge_royal_tier_3, 1.566f, 0.590f, "Golden Champion"),
    RoyalTierSpec(R.drawable.badge_royal_tier_4, 1.576f, 0.615f, "Emerald Warlord"),
    RoyalTierSpec(R.drawable.badge_royal_tier_5, 1.595f, 0.617f, "Sapphire Overlord"),
    RoyalTierSpec(R.drawable.badge_royal_tier_6, 1.494f, 0.658f, "Ruby Conqueror"),
    RoyalTierSpec(R.drawable.badge_royal_tier_7, 1.398f, 0.597f, "Amethyst Emperor"),
    RoyalTierSpec(R.drawable.badge_royal_tier_8, 1.383f, 0.585f, "Celestial Divine"),
    RoyalTierSpec(R.drawable.badge_royal_tier_9, 1.287f, 0.554f, "Phoenix God"),
    RoyalTierSpec(R.drawable.badge_royal_tier_10, 1.287f, 0.609f, "Mythic Cosmic Emperor")
)

fun royalTierIndexForLevel(level: Int): Int {
    val clamped = level.coerceIn(1, 100)
    return ((clamped - 1) / 10).coerceIn(0, ROYAL_TIER_SPECS.lastIndex)
}

/**
 * Displays the cropped, alpha-transparent Royal Level PNG crest inline next to a username,
 * rendering crisp "Lv.X" typography centered inside the metallic right-hand plaque.
 */
@Composable
fun RoyalLevelBadge(
    level: Int,
    modifier: Modifier = Modifier,
    badgeWidth: Dp = 54.dp
) {
    val clampedLevel = level.coerceIn(1, 100)
    val spec = remember(clampedLevel) {
        ROYAL_TIER_SPECS[royalTierIndexForLevel(clampedLevel)]
    }
    val totalHeight = remember(badgeWidth, spec.aspectRatio) {
        badgeWidth / spec.aspectRatio
    }

    BoxWithConstraints(
        modifier = modifier
            .size(width = badgeWidth, height = totalHeight)
            .semantics { contentDescription = "Level $clampedLevel" }
            .testTag("royal_level_badge_$clampedLevel")
    ) {
        Image(
            painter = painterResource(id = spec.drawableRes),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        val plaqueWidth = maxWidth * 0.44f
        val plaqueStartX = maxWidth * 0.435f
        val textFontSp = remember(badgeWidth, clampedLevel) {
            val base = (badgeWidth.value * 0.165f)
            val scaled = if (clampedLevel >= 100) base * 0.86f else if (clampedLevel >= 10) base * 0.94f else base
            scaled.coerceIn(6.8f, 16f).sp
        }
        val plaqueCenterYOffset = (maxHeight * spec.plaqueCy) - (maxHeight * 0.5f)

        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = plaqueStartX, y = plaqueCenterYOffset)
                .width(plaqueWidth),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Lv.$clampedLevel",
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    fontSize = textFontSp,
                    lineHeight = textFontSp,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    letterSpacing = (-0.25).sp,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.85f),
                        offset = Offset(0f, 1f),
                        blurRadius = 2.5f
                    )
                )
            )
        }
    }
}
