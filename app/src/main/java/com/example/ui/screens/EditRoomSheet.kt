package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.FunkyChevronRightIcon
import com.example.ui.components.FunkyLockIcon
import com.example.ui.components.LanguageIcon
import com.example.ui.components.RoomLanguageSelectionSheet
import com.example.ui.components.SoftCheckIcon
import com.example.ui.components.SoftCloseIcon
import com.example.ui.components.SoftPlusIcon

@Composable
fun EditRoomBottomSheetContent(
    roomTitle: String,
    onTitleChange: (String) -> Unit,
    roomTags: String,
    onTagsChange: (String) -> Unit,
    roomDescription: String,
    onDescriptionChange: (String) -> Unit,
    roomLanguage: String,
    onLanguageChange: (String) -> Unit,
    roomCountryCode: String = "",
    onCountryCodeChange: (String) -> Unit = {},
    selectedThemeIndex: Int,
    onThemeChange: (Int) -> Unit,
    isPrivate: Boolean,
    onPrivateChange: (Boolean) -> Unit,
    joinCode: String,
    onJoinCodeChange: (String) -> Unit,
    isHost: Boolean,
    onApplyChanges: () -> Unit,
    onDismiss: () -> Unit
) {
    val scrollState = rememberScrollState()
    val context = LocalContext.current

    var showLanguagePicker by remember { mutableStateOf(false) }
    var showThemePicker by remember { mutableStateOf(false) }
    var showTagPicker by remember { mutableStateOf(false) }

    val currentTheme = roomThemes[selectedThemeIndex]
    val isDark = currentTheme.isDark

    val cardBg = if (isDark) Color(0xFF0F172A).copy(alpha = 0.56f) else Color.White.copy(alpha = 0.9f)
    val cardBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE2E8F0)
    val titleColor = if (isDark) Color.White else Color(0xFF0F172A)
    val mutedColor = if (isDark) Color.White.copy(alpha = 0.62f) else Color(0xFF64748B)
    val accentColor = if (isDark) currentTheme.themeColor else Color(0xFFF59E0B)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        // Frosted Header Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(4.dp, RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = if (isDark) {
                                    listOf(currentTheme.themeColor.copy(alpha = 0.3f), ChillPurpleAccent.copy(alpha = 0.3f))
                                } else {
                                    listOf(Color(0xFFFEF3C7), Color(0xFFFDE68A))
                                }
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    CustomPencilIcon(
                        tint = if (isDark) Color.White else Color(0xFFD97706),
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Edit Room",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = titleColor
                    )
                    Text(
                        text = "Customize title, theme & access",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = mutedColor
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFF1F5F9))
            ) {
                SoftCloseIcon(
                    size = 15.dp,
                    color = titleColor
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // 1. Room Name Field
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Room Name",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = titleColor
            )
            Text(
                text = "${roomTitle.length}/60",
                fontSize = 11.sp,
                color = if (roomTitle.length > 50) Color(0xFFEF4444) else mutedColor,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = roomTitle,
            onValueChange = { if (it.length <= 60) onTitleChange(it) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            singleLine = true,
            readOnly = !isHost,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = titleColor,
                unfocusedTextColor = titleColor,
                focusedBorderColor = accentColor,
                unfocusedBorderColor = cardBorder,
                focusedContainerColor = cardBg,
                unfocusedContainerColor = cardBg,
                cursorColor = accentColor
            )
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 2. Description Field
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Description",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = titleColor
            )
            Text(
                text = "${roomDescription.length}/120",
                fontSize = 11.sp,
                color = if (roomDescription.length > 100) Color(0xFFEF4444) else mutedColor,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = roomDescription,
            onValueChange = { if (it.length <= 120) onDescriptionChange(it) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            minLines = 2,
            maxLines = 3,
            readOnly = !isHost,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = titleColor,
                unfocusedTextColor = titleColor,
                focusedBorderColor = accentColor,
                unfocusedBorderColor = cardBorder,
                focusedContainerColor = cardBg,
                unfocusedContainerColor = cardBg,
                cursorColor = accentColor
            )
        )

        Spacer(modifier = Modifier.height(18.dp))

        // 3. Language Selection Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                .clickable(enabled = isHost) { showLanguagePicker = true }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color.White.copy(alpha = 0.1f) else Color(0xFFFEF3C7)),
                    contentAlignment = Alignment.Center
                ) {
                    val activeFlag = roomCountryCode.ifBlank { LanguageData.getFlagCodeForLanguage(roomLanguage) }
                    LanguageIcon(
                        language = activeFlag.ifBlank { roomLanguage },
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Language",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor
                    )
                    Text(
                        text = roomLanguage,
                        fontSize = 12.sp,
                        color = mutedColor,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            FunkyChevronRightIcon(
                color = mutedColor,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 4. Theme Selection Card
        val selectedTheme = roomThemes[selectedThemeIndex]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                .clickable(enabled = isHost) { showThemePicker = true }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color.White.copy(alpha = 0.1f) else Color(0xFFFEF3C7)),
                    contentAlignment = Alignment.Center
                ) {
                    CustomPaletteIcon(
                        tint = if (isDark) Color.White else Color(0xFFD97706),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Theme",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor
                    )
                    Text(
                        text = "${selectedTheme.name} (${if (selectedTheme.isDark) "Immersive Dark" else "Vibrant Light"})",
                        fontSize = 12.sp,
                        color = mutedColor,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .shadow(2.dp, CircleShape)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(selectedTheme.startColor, selectedTheme.endColor)
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                )
                Spacer(modifier = Modifier.width(8.dp))
                FunkyChevronRightIcon(
                    color = mutedColor,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 5. Tags Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color.White.copy(alpha = 0.1f) else Color(0xFFFEF3C7)),
                    contentAlignment = Alignment.Center
                ) {
                    CustomTagsIcon(
                        tint = if (isDark) Color.White else Color(0xFFD97706),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Tags",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor
                    )
                    Text(
                        text = "Highlight the vibe of your room",
                        fontSize = 11.sp,
                        color = mutedColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (roomTags.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .background(
                                if (isDark) currentTheme.themeColor.copy(alpha = 0.22f) else Color(0xFFFEF3C7),
                                RoundedCornerShape(50.dp)
                            )
                            .border(1.dp, if (isDark) currentTheme.themeColor else Color(0xFFFBBF24), RoundedCornerShape(50.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = roomTags,
                                fontSize = 12.sp,
                                color = if (isDark) Color.White else Color(0xFFD97706),
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clickable(enabled = isHost) { onTagsChange("") }
                                    .padding(2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                SoftCloseIcon(
                                    size = 14.dp,
                                    color = if (isDark) Color.White else Color(0xFFD97706)
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .drawBehind {
                            val stroke = Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                            )
                            drawRoundRect(
                                color = if (isDark) Color.White.copy(alpha = 0.4f) else Color(0xFFF59E0B),
                                style = stroke,
                                cornerRadius = CornerRadius(50.dp.toPx(), 50.dp.toPx())
                            )
                        }
                        .clip(RoundedCornerShape(50.dp))
                        .clickable(enabled = isHost) { showTagPicker = true }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SoftPlusIcon(
                            size = 14.dp,
                            color = if (isDark) Color.White else Color(0xFFF59E0B)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Add Tag",
                            fontSize = 12.sp,
                            color = if (isDark) Color.White else Color(0xFFF59E0B),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        if (isHost) {
            Spacer(modifier = Modifier.height(16.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (isDark) Color.White.copy(alpha = 0.1f) else Color(0xFFFEF3C7)),
                        contentAlignment = Alignment.Center
                    ) {
                        FunkyLockIcon(
                            color = if (isDark) Color.White else Color(0xFFD97706),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Private Room Settings",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = titleColor
                        )
                        Text(
                            text = "Require a 6-digit code to join",
                            fontSize = 11.sp,
                            color = mutedColor
                        )
                    }
                    Switch(
                        checked = isPrivate,
                        onCheckedChange = { checked ->
                            onPrivateChange(checked)
                            if (checked && joinCode.isBlank()) {
                                onJoinCodeChange((100000..999999).random().toString())
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = accentColor
                        )
                    )
                }

                if (isPrivate) {
                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = cardBorder, thickness = 0.8.dp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = joinCode,
                            onValueChange = { val clean = it.filter { c -> c.isDigit() }; if (clean.length <= 6) onJoinCodeChange(clean) },
                            placeholder = { Text("Passcode (6 digits)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            readOnly = !isHost,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = titleColor,
                                unfocusedTextColor = titleColor,
                                focusedBorderColor = accentColor,
                                unfocusedBorderColor = cardBorder
                            )
                        )
                        Button(
                            onClick = { onJoinCodeChange((100000..999999).random().toString()) },
                            enabled = isHost,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFF1F5F9)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(50.dp)
                        ) {
                            Text("Regen", color = titleColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Primary Gradient CTA
        if (isHost) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .shadow(6.dp, RoundedCornerShape(26.dp))
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = if (isDark) {
                                listOf(currentTheme.themeColor, ChillPurpleAccent)
                            } else {
                                listOf(Color(0xFFFFD000), Color(0xFFF59E0B))
                            }
                        )
                    )
                    .clickable {
                        if (isPrivate && joinCode.length != 6) {
                            Toast.makeText(context, "Passcode must be exactly 6 digits!", Toast.LENGTH_SHORT).show()
                        } else {
                            onApplyChanges()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Apply Changes",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color.White else Color(0xFF1E1B18)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(25.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(25.dp))
                    .clickable { onDismiss() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Close Details",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = titleColor
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }

    // Modal Popup 1: Language Picker Selector
    if (showLanguagePicker) {
        RoomLanguageSelectionSheet(
            selectedLanguageName = roomLanguage,
            isDark = isDark,
            onLanguageSelected = { selectedLang ->
                onLanguageChange(selectedLang.name)
                onCountryCodeChange(selectedLang.flagCode)
                showLanguagePicker = false
            },
            onDismiss = { showLanguagePicker = false }
        )
    }

    // Modal Popup 2: Choose Theme Dialog
    if (showThemePicker) {
        val dialogBg = if (isDark) Color(0xFF141824) else Color.White
        val dialogTitleColor = if (isDark) Color.White else Color(0xFF0F172A)
        val dialogSubtitleColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
        val closeBtnBg = if (isDark) Color.White.copy(alpha = 0.1f) else Color(0xFFF1F5F9)

        AlertDialog(
            onDismissRequest = { showThemePicker = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(text = "Choose Theme", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = dialogTitleColor)
                        Text(text = "Pick a theme for your room", fontSize = 11.sp, color = dialogSubtitleColor)
                    }
                    IconButton(
                        onClick = { showThemePicker = false },
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(closeBtnBg)
                    ) {
                        SoftCloseIcon(size = 15.dp, color = dialogTitleColor)
                    }
                }
            },
            text = {
                Box(modifier = Modifier.height(350.dp)) {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(roomThemes.size) { index ->
                            val current = roomThemes[index]
                            val isSelected = selectedThemeIndex == index
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (isSelected) (if (isDark) Color(0xFF78350F).copy(alpha = 0.45f) else Color(0xFFFFFAEB))
                                        else (if (isDark) Color(0xFF0F172A).copy(alpha = 0.6f) else Color(0xFFF8FAFC))
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) Color(0xFFFBBF24) else (if (isDark) Color.White.copy(alpha = 0.1f) else Color(0xFFE2E8F0)),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable {
                                        onThemeChange(index)
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .shadow(2.dp, CircleShape)
                                        .clip(CircleShape)
                                        .background(Brush.verticalGradient(colors = listOf(current.startColor, current.endColor)))
                                        .border(2.dp, if (isSelected) Color(0xFFD97706) else Color.Transparent, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = current.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) Color(0xFFFBBF24) else dialogTitleColor
                                    )
                                    Text(
                                        text = current.description,
                                        fontSize = 10.sp,
                                        color = dialogSubtitleColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) Color(0xFFFBBF24)
                                            else (if (isDark) Color.White.copy(alpha = 0.15f) else Color(0xFFE5E7EB))
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        SoftCheckIcon(
                                            size = 12.dp,
                                            color = if (isDark) Color(0xFF451A03) else Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showThemePicker = false }
                ) {
                    Text("Apply Theme", fontWeight = FontWeight.Bold, color = Color(0xFFFBBF24))
                }
            },
            containerColor = dialogBg,
            shape = RoundedCornerShape(24.dp)
        )
    }

    // Modal Popup 3: Add Tags Dialog
    if (showTagPicker) {
        val dialogBg = if (isDark) Color(0xFF141824) else Color.White
        val dialogTitleColor = if (isDark) Color.White else Color(0xFF0F172A)
        val dialogSubtitleColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
        val closeBtnBg = if (isDark) Color.White.copy(alpha = 0.1f) else Color(0xFFF1F5F9)

        AlertDialog(
            onDismissRequest = { showTagPicker = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(text = "Add Tags", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = dialogTitleColor)
                        Text(text = "Popular Tags", fontSize = 11.sp, color = dialogSubtitleColor)
                    }
                    IconButton(
                        onClick = { showTagPicker = false },
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(closeBtnBg)
                    ) {
                        SoftCloseIcon(size = 15.dp, color = dialogTitleColor)
                    }
                }
            },
            text = {
                val popularTagsList = listOf(
                    "Chill", "Coding", "Gaming", "Tech",
                    "Study", "Python", "Music", "Debate",
                    "Travel", "Poetry", "Anime", "Sports"
                )
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val rows = popularTagsList.chunked(3)
                    rows.forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            row.forEach { tag ->
                                val isSelected = roomTags == tag
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(50.dp))
                                        .background(
                                            if (isSelected) (if (isDark) Color(0xFF78350F).copy(alpha = 0.5f) else Color(0xFFFFFAEB))
                                            else (if (isDark) Color(0xFF0F172A) else Color(0xFFF3F4F6))
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (isSelected) Color(0xFFFBBF24) else (if (isDark) Color.White.copy(alpha = 0.1f) else Color.Transparent),
                                            shape = RoundedCornerShape(50.dp)
                                        )
                                        .clickable {
                                            onTagsChange(tag)
                                            showTagPicker = false
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tag,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) (if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706))
                                        else (if (isDark) Color(0xFFE2E8F0) else Color.DarkGray)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            containerColor = dialogBg,
            shape = RoundedCornerShape(24.dp)
        )
    }
}
