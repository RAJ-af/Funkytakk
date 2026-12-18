package com.example.ui.screens.voiceroom

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

@Immutable
data class YeetalkReactionDef(
    val slug: String,
    val label: String,
    val emojiUrl: String,
    val unicode: String
)

private val yeetalkReactionCatalog = listOf(
    YeetalkReactionDef(
        "sleep",
        "Sleep",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Sleeping%20face/3D/sleeping_face_3d.png",
        "😴"
    ),
    YeetalkReactionDef(
        "sad",
        "Sad",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Crying%20face/3D/crying_face_3d.png",
        "😢"
    ),
    YeetalkReactionDef(
        "worship",
        "Worship",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Folded%20hands/3D/folded_hands_default_3d.png",
        "🙏"
    ),
    YeetalkReactionDef(
        "love_you",
        "Love You",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Smiling%20face%20with%20hearts/3D/smiling_face_with_hearts_3d.png",
        "🥰"
    ),
    YeetalkReactionDef(
        "bored",
        "Bored",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Unamused%20face/3D/unamused_face_3d.png",
        "😒"
    ),
    YeetalkReactionDef(
        "rainbow_vomit",
        "Rainbow\nVomit",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Face%20vomiting/3D/face_vomiting_3d.png",
        "🤮"
    ),
    YeetalkReactionDef(
        "cool",
        "Cool",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Smiling%20face%20with%20sunglasses/3D/smiling_face_with_sunglasses_3d.png",
        "😎"
    ),
    YeetalkReactionDef(
        "cheer",
        "Cheer",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Partying%20face/3D/partying_face_3d.png",
        "🥳"
    ),
    YeetalkReactionDef(
        "angry",
        "Angry",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Pouting%20face/3D/pouting_face_3d.png",
        "😡"
    ),
    YeetalkReactionDef(
        "applause",
        "Applause",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Clapping%20hands/3D/clapping_hands_default_3d.png",
        "👏"
    ),
    YeetalkReactionDef(
        "laugh",
        "Laugh",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Face%20with%20tears%20of%20joy/3D/face_with_tears_of_joy_3d.png",
        "😂"
    ),
    YeetalkReactionDef(
        "thanks",
        "Thanks",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Hugging%20face/3D/hugging_face_3d.png",
        "🤗"
    ),
    YeetalkReactionDef(
        "follow_me",
        "Follow me",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Star-struck/3D/star-struck_3d.png",
        "🤩"
    ),
    YeetalkReactionDef(
        "crazy",
        "Crazy",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Zany%20face/3D/zany_face_3d.png",
        "🤪"
    ),
    YeetalkReactionDef(
        "crush",
        "Crush",
        "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Smiling%20face%20with%20heart-eyes/3D/smiling_face_with_heart-eyes_3d.png",
        "😍"
    )
)

/**
 * Exact 5x3 Yeetalk dark-navy Emoji Reaction Sheet (zero Material Icons, zero artificial locks):
 * Displays all 15 iconic Yeetalk expressions with crisp vector stickers and optional 3D Fluent fallback.
 */
@Composable
fun YeetalkEmojiDrawerContent(
    onReactionSelect: (url: String, unicode: String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .padding(bottom = 10.dp)
            .testTag("yeetalk_emoji_drawer"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        yeetalkReactionCatalog.chunked(5).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                rowItems.forEach { item ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onReactionSelect(item.emojiUrl, item.unicode) }
                            .padding(vertical = 6.dp, horizontal = 2.dp)
                            .testTag("yeetalk_emoji_item_${item.slug}")
                    ) {
                        Box(
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            YeetalkReactionArtwork(
                                def = item,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = item.label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.72f),
                            textAlign = TextAlign.Center,
                            lineHeight = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun YeetalkReactionArtwork(
    def: YeetalkReactionDef,
    modifier: Modifier = Modifier
) {
    when (def.slug) {
        "angry" -> Canvas(modifier = modifier) {
            drawCircle(
                brush = Brush.verticalGradient(listOf(Color(0xFFFF4D2D), Color(0xFFB91C1C))),
                radius = size.minDimension * 0.44f
            )
            val stroke = Stroke(width = size.width * 0.08f, cap = StrokeCap.Round)
            drawLine(Color(0xFF3F0D09), Offset(size.width * 0.28f, size.height * 0.34f), Offset(size.width * 0.44f, size.height * 0.43f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(Color(0xFF3F0D09), Offset(size.width * 0.72f, size.height * 0.34f), Offset(size.width * 0.56f, size.height * 0.43f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawCircle(Color(0xFF1F0907), radius = size.width * 0.06f, center = Offset(size.width * 0.36f, size.height * 0.50f))
            drawCircle(Color(0xFF1F0907), radius = size.width * 0.06f, center = Offset(size.width * 0.64f, size.height * 0.50f))
            drawArc(Color(0xFF3F0D09), 200f, 140f, false, Offset(size.width * 0.34f, size.height * 0.64f), Size(size.width * 0.32f, size.height * 0.16f), style = stroke)
        }
        "cool" -> Canvas(modifier = modifier) {
            drawYellowSmileyBase()
            drawRoundRect(Color(0xFF0F172A), Offset(size.width * 0.16f, size.height * 0.36f), Size(size.width * 0.30f, size.height * 0.18f), CornerRadius(6f, 6f))
            drawRoundRect(Color(0xFF0F172A), Offset(size.width * 0.54f, size.height * 0.36f), Size(size.width * 0.30f, size.height * 0.18f), CornerRadius(6f, 6f))
            drawLine(Color(0xFF0F172A), Offset(size.width * 0.46f, size.height * 0.42f), Offset(size.width * 0.54f, size.height * 0.42f), strokeWidth = size.width * 0.06f)
            drawArc(Color(0xFF451A03), 15f, 150f, false, Offset(size.width * 0.32f, size.height * 0.56f), Size(size.width * 0.36f, size.height * 0.22f), style = Stroke(size.width * 0.07f, cap = StrokeCap.Round))
        }
        "laugh" -> Canvas(modifier = modifier) {
            drawYellowSmileyBase()
            val stroke = Stroke(size.width * 0.07f, cap = StrokeCap.Round)
            drawLine(Color(0xFF451A03), Offset(size.width * 0.26f, size.height * 0.38f), Offset(size.width * 0.40f, size.height * 0.44f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(Color(0xFF451A03), Offset(size.width * 0.26f, size.height * 0.50f), Offset(size.width * 0.40f, size.height * 0.44f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(Color(0xFF451A03), Offset(size.width * 0.74f, size.height * 0.38f), Offset(size.width * 0.60f, size.height * 0.44f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(Color(0xFF451A03), Offset(size.width * 0.74f, size.height * 0.50f), Offset(size.width * 0.60f, size.height * 0.44f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawArc(Color(0xFF7F1D1D), 0f, 180f, true, Offset(size.width * 0.26f, size.height * 0.50f), Size(size.width * 0.48f, size.height * 0.32f))
        }
        "crush" -> Canvas(modifier = modifier) {
            drawYellowSmileyBase()
            drawMiniHeart(Offset(size.width * 0.34f, size.height * 0.42f), size.width * 0.14f, Color(0xFFEF4444))
            drawMiniHeart(Offset(size.width * 0.66f, size.height * 0.42f), size.width * 0.14f, Color(0xFFEF4444))
            drawArc(Color(0xFF451A03), 10f, 160f, false, Offset(size.width * 0.30f, size.height * 0.54f), Size(size.width * 0.40f, size.height * 0.26f), style = Stroke(size.width * 0.07f, cap = StrokeCap.Round))
        }
        "follow_me" -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFFFACC15))
                    .padding(horizontal = 4.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "FOLLOW ME",
                    fontSize = 6.5.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFF0F172A),
                    maxLines = 1
                )
            }
        }
        "thanks" -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawYellowSmileyBase()
                drawRoundRect(
                    Color(0xFF451A03),
                    Offset(size.width * 0.18f, size.height * 0.58f),
                    Size(size.width * 0.64f, size.height * 0.24f),
                    CornerRadius(6f, 6f)
                )
            }
            Text(
                text = "THANKS",
                fontSize = 6.5.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xFFFDE047),
                modifier = Modifier.padding(top = 18.dp)
            )
        }
        "crazy" -> Canvas(modifier = modifier) {
            drawCircle(
                brush = Brush.verticalGradient(listOf(Color(0xFFF472B6), Color(0xFF9333EA))),
                radius = size.minDimension * 0.44f
            )
            drawMiniHeart(Offset(size.width * 0.50f, size.height * 0.46f), size.width * 0.20f, Color(0xFFFDF2F8))
            drawRoundRect(Color(0xFF60A5FA).copy(alpha = 0.7f), Offset(size.width * 0.14f, size.height * 0.72f), Size(size.width * 0.72f, size.height * 0.14f), CornerRadius(12f, 12f))
        }
        else -> Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = def.emojiUrl,
                contentDescription = def.label.replace("\n", " "),
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

private fun DrawScope.drawYellowSmileyBase() {
    drawCircle(
        brush = Brush.verticalGradient(listOf(Color(0xFFFDE047), Color(0xFFF59E0B))),
        radius = size.minDimension * 0.44f
    )
}

private fun DrawScope.drawMiniHeart(center: Offset, r: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y + r * 0.85f)
        cubicTo(center.x - r * 1.4f, center.y + r * 0.05f, center.x - r * 0.9f, center.y - r * 0.95f, center.x, center.y - r * 0.25f)
        cubicTo(center.x + r * 0.9f, center.y - r * 0.95f, center.x + r * 1.4f, center.y + r * 0.05f, center.x, center.y + r * 0.85f)
        close()
    }
    drawPath(path, color = color)
}
