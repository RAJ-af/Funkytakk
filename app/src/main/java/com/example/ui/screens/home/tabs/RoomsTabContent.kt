package com.example.ui.screens.home.tabs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.FunkyMicIcon
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.minimalAmbientBackground

@Composable
fun RoomsTabContent(
    onCreateRoom: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (funkyColors.isMinimalGradient) Modifier.minimalAmbientBackground(funkyColors)
                else Modifier.background(funkyColors.bg)
            )
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .shadow(8.dp, RoundedCornerShape(28.dp))
                .clip(RoundedCornerShape(28.dp))
                .background(funkyColors.surface)
                .border(1.dp, funkyColors.line, RoundedCornerShape(28.dp))
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                funkyColors.mango.copy(alpha = 0.26f),
                                funkyColors.soft
                            )
                        )
                    )
                    .border(1.5.dp, funkyColors.mango.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                FunkyMicIcon(
                    color = funkyColors.mango,
                    modifier = Modifier.size(44.dp)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Host Your Voice Lounge",
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = funkyColors.ink,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Start an instant audio circle with language partners, stream your screen, or play room games together.",
                textAlign = TextAlign.Center,
                color = funkyColors.mute,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LoungeFeatureChip(label = "Instant Audio")
                LoungeFeatureChip(label = "Screen Share")
                LoungeFeatureChip(label = "Party Games")
            }

            Spacer(modifier = Modifier.height(26.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .shadow(6.dp, RoundedCornerShape(26.dp))
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color(0xFFFFD54F), funkyColors.mango)
                        )
                    )
                    .clickable { onCreateRoom() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Start Voice Lounge",
                    color = funkyColors.onMango,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun LoungeFeatureChip(
    label: String
) {
    val funkyColors = LocalFunkyColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(100.dp))
            .background(funkyColors.soft)
            .border(0.8.dp, funkyColors.line, RoundedCornerShape(100.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = funkyColors.ink
        )
    }
}
