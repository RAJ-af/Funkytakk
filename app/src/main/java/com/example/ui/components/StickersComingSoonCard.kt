package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalFunkyColors

/**
 * Gen-Z FunkyTalk-themed Coming Soon placeholder card for Stickers
 * when FeatureFlags.STICKERS_ENABLED is false.
 */
@Composable
fun StickersComingSoonCard(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    title: String = "Stickers coming soon",
    subtitle: String = "Fresh animated packs are cooking right now — stay tuned!"
) {
    val funkyColors = LocalFunkyColors.current
    val badgeBg = funkyColors.mango.copy(alpha = if (funkyColors.isDark) 0.18f else 0.16f)
    val badgeInk = if (funkyColors.isDark) funkyColors.mango else Color(0xFF9A5B00)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("stickers_coming_soon_card"),
        shape = RoundedCornerShape(if (compact) 18.dp else 22.dp),
        color = funkyColors.soft,
        border = BorderStroke(1.2.dp, funkyColors.mango.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = if (compact) 16.dp else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (compact) 34.dp else 44.dp)
                        .clip(CircleShape)
                        .background(badgeBg),
                    contentAlignment = Alignment.Center
                ) {
                    SoftSparkleIcon(
                        size = if (compact) 18.dp else 22.dp,
                        color = funkyColors.mango
                    )
                }

                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = funkyColors.mango
                ) {
                    Text(
                        text = "COMING SOON",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.6.sp,
                        color = funkyColors.onMango,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (compact) 10.dp else 14.dp))

            Text(
                text = title,
                fontSize = if (compact) 15.sp else 17.sp,
                fontWeight = FontWeight.ExtraBold,
                color = funkyColors.ink,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = subtitle,
                fontSize = if (compact) 12.sp else 13.sp,
                color = if (funkyColors.isDark) funkyColors.mute else badgeInk.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )
        }
    }
}
