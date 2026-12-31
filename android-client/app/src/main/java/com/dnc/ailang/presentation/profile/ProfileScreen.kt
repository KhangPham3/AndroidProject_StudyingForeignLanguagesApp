package com.dnc.ailang.presentation.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.dnc.ailang.AilangApplication
import com.dnc.ailang.data.audio.UiHapticStyle
import com.dnc.ailang.data.audio.UiSoundCue
import com.dnc.ailang.data.local.AccentPreset
import com.dnc.ailang.data.local.ThemeMode
import com.dnc.ailang.domain.model.UserRole
import com.dnc.ailang.presentation.components.BouncyPrimaryButton
import com.dnc.ailang.presentation.components.SectionHeader
import com.dnc.ailang.presentation.components.SoftCard
import com.dnc.ailang.presentation.components.SoftPill
import com.dnc.ailang.presentation.components.capitalizeEachWord
import com.dnc.ailang.presentation.components.capitalizeWordStartsWhileTyping
import com.dnc.ailang.presentation.theme.AilangPalette
import com.dnc.ailang.presentation.theme.EditorialSerif
import com.dnc.ailang.presentation.theme.LocalUiPreferences
import com.dnc.ailang.presentation.theme.LocalUiPreferencesStore
import com.dnc.ailang.presentation.theme.LocalUiSoundManager
import kotlin.math.abs
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val VI_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

private fun computeAgeFromIso(iso: String?): Int? {
    if (iso.isNullOrBlank()) return null
    return runCatching {
        Period.between(LocalDate.parse(iso), LocalDate.now()).years
    }.getOrNull()
}

private fun formatDateVi(iso: String?): String {
    if (iso.isNullOrBlank()) return "Chọn ngày sinh"
    return runCatching { LocalDate.parse(iso).format(VI_DATE_FMT) }.getOrDefault(iso)
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    onOpenReminderSettings: (() -> Unit)? = null,
    onOpenRecommendedAssignments: (() -> Unit)? = null,
    onLogout: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    val user = uiState.user

    var fullName by remember(user?.userId, user?.fullName) { mutableStateOf(user?.fullName.orEmpty()) }
    var birthDateIso by remember(user?.userId, user?.birthDate) { mutableStateOf(user?.birthDate) }
    var showDatePicker by remember { mutableStateOf(false) }
    var gender by remember(user?.userId, user?.gender) { mutableStateOf(user?.gender ?: "MALE") }
    var occupation by remember(user?.userId, user?.occupation) { mutableStateOf(user?.occupation ?: "STUDENT") }
    var selectedTargetLevels by remember(user?.userId, user?.targetLevels) {
        mutableStateOf(user?.targetLevels?.toSet()?.ifEmpty { setOf("B2") } ?: setOf("B2"))
    }
    var selectedGoals by remember(user?.userId, user?.learningGoals) {
        mutableStateOf(user?.learningGoals?.toSet() ?: setOf("COMMUNICATION"))
    }

    val autoAge = remember(birthDateIso, user?.age) {
        computeAgeFromIso(birthDateIso) ?: user?.age
    }
    val isStaff = user?.role == UserRole.ADMIN || user?.role == UserRole.LECTURER
    val uiSoundManager = LocalUiSoundManager.current

    val genderOptions = remember { listOf("MALE" to "Nam", "FEMALE" to "Nữ", "OTHER" to "Khác") }
    val occupationOptions = remember {
        listOf(
            "STUDENT" to "HSSV",
            "WORKING_PROFESSIONAL" to "Người đi làm",
            "FREELANCER" to "Tự do",
            "OTHER" to "Khác",
        )
    }
    val goalOptions = remember {
        listOf(
            "COMMUNICATION" to "Giao tiếp",
            "IELTS_TOEIC" to "IELTS / TOEIC",
            "CAREER" to "Công việc",
            "ACADEMIC" to "Học thuật",
            "TRAVEL" to "Du lịch",
        )
    }
    val targetLevelsOrder = remember { listOf("A2", "B1", "B2", "C1", "C2") }

    if (showDatePicker) {
        val initialMillis = remember(birthDateIso) {
            runCatching {
                val d = if (!birthDateIso.isNullOrBlank()) LocalDate.parse(birthDateIso) else LocalDate.of(2005, 1, 1)
                d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }.getOrNull()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val millis = datePickerState.selectedDateMillis
                    if (millis != null) {
                        val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        birthDateIso = picked.toString()
                    }
                    showDatePicker = false
                }) {
                    Text("Chọn")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Hủy", color = AilangPalette.MutedSlate)
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AilangPalette.PearlCanvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = AilangPalette.Cobalt,
                trackColor = AilangPalette.SoftMist,
            )
        }

        // Warm Editorial Profile Header Card
        SoftCard(padding = 18.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val initials = remember(user?.fullName) {
                    val parts = user?.fullName?.trim()?.split(" ")?.filter { it.isNotBlank() }.orEmpty()
                    when {
                        parts.size >= 2 -> "${parts.first().first()}${parts.last().first()}".uppercase()
                        parts.size == 1 -> parts.first().take(2).uppercase()
                        else -> "EF"
                    }
                }
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .border(2.dp, AilangPalette.SoftBorder, CircleShape)
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(AilangPalette.Cobalt),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = EditorialSerif),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            user != null -> user.fullName.ifBlank { "Học viên" }
                            uiState.isLoading -> "Đang tải hồ sơ..."
                            else -> "Chưa tải được hồ sơ"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = AilangPalette.SlateInk,
                    )
                    if (user != null) {
                        val userLine = buildString {
                            if (user.username.isNotBlank()) append("@${user.username} · ")
                            append(user.email)
                        }
                        Text(
                            text = userLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = AilangPalette.MutedSlate,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SoftPill(
                                text = user.role.name,
                                backgroundColor = AilangPalette.SoftMist,
                                textColor = AilangPalette.SlateInk,
                            )
                            SoftPill(
                                text = if (isStaff) {
                                    "Trình độ cao nhất: ${user.currentLevel}"
                                } else {
                                    "${user.currentLevel} → ${user.targetLevels.joinToString(", ")}"
                                },
                                backgroundColor = AilangPalette.SoftCobaltBg,
                                textColor = AilangPalette.Cobalt,
                            )
                        }
                    } else if (!uiState.isLoading && !uiState.errorMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = uiState.errorMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = AilangPalette.CoralInk,
                        )
                    }
                }

                IconButton(onClick = viewModel::refreshAll) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Làm mới",
                        tint = AilangPalette.MutedSlate,
                    )
                }
            }
        }

        // Personalized learning roadmap (for learners)
        if (uiState.recommendations != null && (user == null || user.role == UserRole.LEARNER)) {
            val rec = uiState.recommendations!!
            SoftCard(padding = 16.dp) {
                SectionHeader(
                    title = "Lộ trình học tập của bạn",
                    subtitle = "Hiện tại ${rec.currentLevel} → Mục tiêu ${rec.targetLevels.joinToString(", ")}",
                    icon = Icons.Rounded.Route,
                    accentColor = AilangPalette.MintInk,
                    accentBg = AilangPalette.MintBg,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = rec.aiRoadmapSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = AilangPalette.SlateInk,
                )
                if (rec.focusTopics.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rec.focusTopics.forEach { topic ->
                            SoftPill(
                                text = "#$topic",
                                backgroundColor = AilangPalette.SoftMist,
                                textColor = AilangPalette.MutedSlate,
                            )
                        }
                    }
                }
                if (onOpenRecommendedAssignments != null && rec.recommendedAssignmentIds.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onOpenRecommendedAssignments,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AilangPalette.SoftBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Route, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Xem ${rec.recommendedAssignmentIds.size} bài tập phù hợp")
                    }
                }
            }
        }

        // Editable Profile form
        SoftCard(padding = 16.dp) {
            SectionHeader(
                title = "Thông tin cá nhân",
                subtitle = if (isStaff) {
                    "Thông tin hồ sơ cá nhân & trình độ chuyên môn"
                } else {
                    "Giúp AI cá nhân hóa từ vựng & bài tập sát mục tiêu"
                },
                icon = Icons.Rounded.Person,
            )
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = AilangPalette.DividerLine)
            Spacer(modifier = Modifier.height(12.dp))

            val isAdmin = uiState.user?.role == UserRole.ADMIN
            OutlinedTextField(
                value = fullName,
                onValueChange = { if (isAdmin) fullName = capitalizeWordStartsWhileTyping(it) },
                label = { Text("Họ và tên") },
                readOnly = !isAdmin,
                enabled = isAdmin,
                trailingIcon = if (!isAdmin) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Chỉ Admin mới có thể đổi họ và tên",
                            tint = AilangPalette.MutedSlate,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    null
                },
                supportingText = if (!isAdmin) {
                    {
                        Text(
                            text = "Chỉ quản trị viên (Admin) mới có thể thay đổi họ và tên",
                            style = MaterialTheme.typography.labelSmall,
                            color = AilangPalette.MutedSlate,
                        )
                    }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1.45f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            uiSoundManager?.play(UiSoundCue.TAP)
                            uiSoundManager?.vibrate(UiHapticStyle.TAP)
                            showDatePicker = true
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = AilangPalette.PearlCanvas,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = "Chọn ngày sinh",
                            tint = AilangPalette.Cobalt,
                            modifier = Modifier.size(20.dp),
                        )
                        Column {
                            Text(
                                text = "Ngày tháng năm sinh",
                                style = MaterialTheme.typography.labelSmall,
                                color = AilangPalette.MutedSlate,
                            )
                            Text(
                                text = formatDateVi(birthDateIso),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (birthDateIso.isNullOrBlank()) AilangPalette.MutedSlate else AilangPalette.SlateInk,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier.weight(0.85f),
                    shape = RoundedCornerShape(14.dp),
                    color = AilangPalette.SoftCobaltBg,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "Tuổi",
                            style = MaterialTheme.typography.labelSmall,
                            color = AilangPalette.Cobalt,
                        )
                        Text(
                            text = if (autoAge != null) "$autoAge tuổi" else "—",
                            style = MaterialTheme.typography.titleSmall,
                            color = AilangPalette.Cobalt,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("Giới tính", style = MaterialTheme.typography.labelMedium, color = AilangPalette.MutedSlate)
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                genderOptions.forEach { (code, label) ->
                    FilterChip(
                        selected = gender == code,
                        onClick = {
                            gender = code
                            uiSoundManager?.play(UiSoundCue.TAP)
                            uiSoundManager?.vibrate(UiHapticStyle.TAP)
                        },
                        label = { Text(label) },
                        shape = RoundedCornerShape(999.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AilangPalette.Cobalt,
                            selectedLabelColor = Color.White,
                        ),
                    )
                }
            }

            if (isStaff) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = AilangPalette.SoftCobaltBg,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WorkspacePremium,
                            contentDescription = "Trình độ cao nhất",
                            tint = AilangPalette.Cobalt,
                            modifier = Modifier.size(22.dp),
                        )
                        Column {
                            Text(
                                text = "Trình độ cao nhất (CEFR)",
                                style = MaterialTheme.typography.labelSmall,
                                color = AilangPalette.Cobalt,
                            )
                            val levelCode = user?.currentLevel?.ifBlank { "C2" } ?: "C2"
                            val levelLabel = when (levelCode.uppercase()) {
                                "C2" -> "Thành thạo"
                                "C1" -> "Cao cấp"
                                "B2" -> "Trung cao cấp"
                                "B1" -> "Trung cấp"
                                "A2" -> "Sơ trung cấp"
                                "A1" -> "Sơ cấp"
                                else -> "Chuyên môn"
                            }
                            Text(
                                text = "$levelCode · $levelLabel",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = AilangPalette.SlateInk,
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(8.dp))
                Text("Nghề nghiệp", style = MaterialTheme.typography.labelMedium, color = AilangPalette.MutedSlate)
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    occupationOptions.forEach { (code, label) ->
                        FilterChip(
                            selected = occupation == code,
                            onClick = {
                                occupation = code
                                uiSoundManager?.play(UiSoundCue.TAP)
                                uiSoundManager?.vibrate(UiHapticStyle.TAP)
                            },
                            label = { Text(label) },
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AilangPalette.Cobalt,
                                selectedLabelColor = Color.White,
                            ),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Mục tiêu học tập (chọn 1 hoặc nhiều)",
                    style = MaterialTheme.typography.labelMedium,
                    color = AilangPalette.MutedSlate,
                )
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    goalOptions.forEach { (code, label) ->
                        val isSelected = code in selectedGoals
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedGoals = if (isSelected) selectedGoals - code else selectedGoals + code
                                uiSoundManager?.play(UiSoundCue.TAP)
                                uiSoundManager?.vibrate(UiHapticStyle.TAP)
                            },
                            leadingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            label = { Text(label) },
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AilangPalette.SkyBlue,
                                selectedLabelColor = Color.White,
                                selectedLeadingIconColor = Color.White,
                            ),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Trình độ mục tiêu — CEFR (chọn 1 hoặc nhiều)",
                    style = MaterialTheme.typography.labelMedium,
                    color = AilangPalette.MutedSlate,
                )
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    targetLevelsOrder.forEach { lv ->
                        val isSelected = lv in selectedTargetLevels
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedTargetLevels = if (isSelected && selectedTargetLevels.size > 1) {
                                    selectedTargetLevels - lv
                                } else {
                                    selectedTargetLevels + lv
                                }
                                uiSoundManager?.play(UiSoundCue.TAP)
                                uiSoundManager?.vibrate(UiHapticStyle.TAP)
                            },
                            leadingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            label = { Text(lv) },
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AilangPalette.Mint,
                                selectedLabelColor = Color.White,
                                selectedLeadingIconColor = Color.White,
                            ),
                        )
                    }
                }
            }

            AnimatedVisibility(visible = !uiState.errorMessage.isNullOrBlank()) {
                uiState.errorMessage?.let { err ->
                    Column {
                        Spacer(modifier = Modifier.height(8.dp))
                        SoftPill(text = err, backgroundColor = AilangPalette.CoralBg, textColor = AilangPalette.CoralInk)
                    }
                }
            }
            AnimatedVisibility(visible = !uiState.statusMessage.isNullOrBlank()) {
                uiState.statusMessage?.let { msg ->
                    Column {
                        Spacer(modifier = Modifier.height(8.dp))
                        SoftPill(text = msg, backgroundColor = AilangPalette.MintBg, textColor = AilangPalette.MintInk)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            BouncyPrimaryButton(
                text = "Lưu hồ sơ",
                isLoading = uiState.isSaving,
                onClick = {
                    val isAdmin = uiState.user?.role == UserRole.ADMIN
                    val orderedTargets = targetLevelsOrder.filter { it in selectedTargetLevels }
                    val orderedGoals = goalOptions.map { it.first }.filter { it in selectedGoals }
                    val submittedName = if (isAdmin) {
                        capitalizeEachWord(fullName).also { fullName = it }
                    } else {
                        null
                    }
                    viewModel.saveProfile(
                        fullName = submittedName,
                        birthDateIso = birthDateIso,
                        gender = gender,
                        occupation = occupation,
                        targetLevels = orderedTargets,
                        learningGoals = orderedGoals,
                    )
                },
            )
        }

        // Appearance, Dark Mode, Accent Color & Sound Settings
        val uiPrefs = LocalUiPreferences.current
        val uiPrefsStore = LocalUiPreferencesStore.current
        val soundManager = LocalUiSoundManager.current
        val app = LocalContext.current.applicationContext as? AilangApplication
        val isDarkNow = AilangPalette.isDark
        val ttsRates = remember {
            listOf(
                0.75f to "0.75x Chậm",
                1.0f to "1.0x Chuẩn",
                1.15f to "1.15x Nhanh",
            )
        }

        SoftCard(padding = 16.dp) {
            SectionHeader(
                title = "Giao diện & Âm thanh",
                subtitle = "Chế độ tối, tông màu, âm hiệu & tốc độ giọng Mỹ",
                icon = Icons.Rounded.Palette,
                accentColor = AilangPalette.IndigoInk,
                accentBg = AilangPalette.IndigoBg,
            )
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = AilangPalette.DividerLine)
            Spacer(modifier = Modifier.height(12.dp))

            // 1. Theme Mode
            Text(
                text = "Chế độ hiển thị",
                style = MaterialTheme.typography.labelMedium,
                color = AilangPalette.MutedSlate,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    Triple(ThemeMode.SYSTEM, "Hệ thống", Icons.Rounded.BrightnessAuto),
                    Triple(ThemeMode.LIGHT, "Sáng", Icons.Rounded.LightMode),
                    Triple(ThemeMode.DARK, "Tối", Icons.Rounded.DarkMode),
                ).forEach { (mode, label, icon) ->
                    val selected = uiPrefs.themeMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = {
                            uiPrefsStore?.setThemeMode(mode)
                            soundManager?.play(UiSoundCue.TOGGLE)
                            soundManager?.vibrate(UiHapticStyle.TOGGLE)
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(label, maxLines = 1) },
                        shape = RoundedCornerShape(999.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AilangPalette.Cobalt,
                            selectedLabelColor = Color.White,
                            selectedLeadingIconColor = Color.White,
                            containerColor = AilangPalette.SoftMist,
                            labelColor = AilangPalette.SlateInk,
                            iconColor = AilangPalette.MutedSlate,
                        ),
                        border = null,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 2. Accent Preset Swatches
            Text(
                text = "Tông màu chủ đạo",
                style = MaterialTheme.typography.labelMedium,
                color = AilangPalette.MutedSlate,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                AccentPreset.entries.forEach { preset ->
                    val active = uiPrefs.accentPreset == preset
                    val swatchPrimary = Color(if (isDarkNow) preset.darkPrimary else preset.lightPrimary)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                uiPrefsStore?.setAccentPreset(preset)
                                soundManager?.play(UiSoundCue.TAP)
                                soundManager?.vibrate(UiHapticStyle.TAP)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .border(
                                    width = if (active) 2.dp else 1.dp,
                                    color = if (active) AilangPalette.SlateInk else AilangPalette.SoftBorder,
                                    shape = CircleShape,
                                )
                                .padding(3.dp)
                                .clip(CircleShape)
                                .background(swatchPrimary),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (active) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Đang chọn",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = preset.shortLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) AilangPalette.SlateInk else AilangPalette.MutedSlate,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = AilangPalette.DividerLine)
            Spacer(modifier = Modifier.height(8.dp))

            // 3. Sound Effects & Haptics
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hiệu ứng âm thanh",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = AilangPalette.SlateInk,
                    )
                    Text(
                        text = "Âm bấm nút, chuyển tab, ghi âm & đạt điểm cao",
                        style = MaterialTheme.typography.bodySmall,
                        color = AilangPalette.MutedSlate,
                    )
                }
                TextButton(
                    enabled = uiPrefs.soundEffectsEnabled,
                    onClick = { soundManager?.play(UiSoundCue.SUCCESS) },
                ) {
                    Text(
                        text = "Nghe thử",
                        color = if (uiPrefs.soundEffectsEnabled) AilangPalette.Cobalt else AilangPalette.MutedSlate,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Switch(
                    checked = uiPrefs.soundEffectsEnabled,
                    onCheckedChange = { enabled ->
                        uiPrefsStore?.setSoundEffectsEnabled(enabled)
                        if (enabled) soundManager?.play(UiSoundCue.TOGGLE, forcePlay = true)
                    },
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Rung phản hồi (Haptic)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = AilangPalette.SlateInk,
                    )
                    Text(
                        text = "Rung nhẹ tinh tế khi chạm nút & ghi âm",
                        style = MaterialTheme.typography.bodySmall,
                        color = AilangPalette.MutedSlate,
                    )
                }
                TextButton(
                    enabled = uiPrefs.hapticsEnabled,
                    onClick = { soundManager?.vibrate(UiHapticStyle.SUCCESS) },
                ) {
                    Text(
                        text = "Rung thử",
                        color = if (uiPrefs.hapticsEnabled) AilangPalette.Cobalt else AilangPalette.MutedSlate,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Switch(
                    checked = uiPrefs.hapticsEnabled,
                    onCheckedChange = { enabled ->
                        uiPrefsStore?.setHapticsEnabled(enabled)
                        if (enabled) soundManager?.vibrate(UiHapticStyle.HEAVY, force = true)
                    },
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = AilangPalette.DividerLine)
            Spacer(modifier = Modifier.height(10.dp))

            // 4. TTS Speed Control
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Tốc độ giọng đọc Mỹ (TTS)",
                    style = MaterialTheme.typography.labelMedium,
                    color = AilangPalette.MutedSlate,
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = AilangPalette.SoftCobaltBg,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            soundManager?.play(UiSoundCue.TAP)
                            soundManager?.vibrate(UiHapticStyle.TAP)
                            app?.ttsManager?.speak("Welcome to English For Everyone!")
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Đọc thử",
                            tint = AilangPalette.Cobalt,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Đọc thử",
                            style = MaterialTheme.typography.labelSmall,
                            color = AilangPalette.Cobalt,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ttsRates.forEach { (rate, label) ->
                    val selected = abs(uiPrefs.ttsSpeechRate - rate) < 0.05f
                    FilterChip(
                        selected = selected,
                        onClick = {
                            uiPrefsStore?.setTtsSpeechRate(rate)
                            soundManager?.play(UiSoundCue.TAP)
                            soundManager?.vibrate(UiHapticStyle.TAP)
                        },
                        label = { Text(label) },
                        shape = RoundedCornerShape(999.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AilangPalette.Cobalt,
                            selectedLabelColor = Color.White,
                            containerColor = AilangPalette.SoftMist,
                            labelColor = AilangPalette.SlateInk,
                        ),
                        border = null,
                    )
                }
            }
        }

        // Account & utility actions (API server details intentionally hidden from learner UI)
        SoftCard(padding = 16.dp) {
            SectionHeader(
                title = "Tài khoản & Tiện ích",
                subtitle = "Nhắc nhở lịch học và quản lý phiên đăng nhập",
                icon = Icons.Rounded.NotificationsActive,
                accentColor = AilangPalette.TealInk,
                accentBg = AilangPalette.TealBg,
            )
            Spacer(modifier = Modifier.height(12.dp))
            if (onOpenReminderSettings != null) {
                OutlinedButton(
                    onClick = onOpenReminderSettings,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Nhắc học")
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            OutlinedButton(
                onClick = onLogout,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AilangPalette.CoralInk),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Đăng xuất")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}
