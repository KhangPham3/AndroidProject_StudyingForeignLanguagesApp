package com.dnc.ailang.presentation.admin

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dnc.ailang.data.audio.UiHapticStyle
import com.dnc.ailang.data.audio.UiSoundCue
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.DifficultyTier
import com.dnc.ailang.domain.model.PhonemeColor
import com.dnc.ailang.domain.model.PhonemeDiagnostic
import com.dnc.ailang.domain.model.PlacementAdminRecord
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.model.SubmissionStatus
import com.dnc.ailang.domain.model.User
import com.dnc.ailang.domain.model.UserRole
import com.dnc.ailang.presentation.components.AppBrandBadge
import com.dnc.ailang.presentation.components.InteractivePhonemeRow
import com.dnc.ailang.presentation.components.SoftCard
import com.dnc.ailang.presentation.components.SoftPill
import com.dnc.ailang.presentation.components.ThemeQuickToggleButton
import com.dnc.ailang.presentation.components.capitalizeEachWord
import com.dnc.ailang.presentation.theme.AilangPalette
import com.dnc.ailang.presentation.theme.IpaFontFamily
import com.dnc.ailang.presentation.theme.LocalUiSoundManager
import com.google.gson.JsonParser
import java.time.LocalDate
import java.time.Period

private val ADMIN_USERNAME_REGEX = Regex("^[A-Za-z0-9_.-]{3,32}$")

private fun isValidBirthDateOrBlank(raw: String): Boolean {
    val t = raw.trim()
    if (t.isEmpty()) return true
    return runCatching {
        val dob = LocalDate.parse(t)
        val age = Period.between(dob, LocalDate.now()).years
        age in 6..120
    }.getOrDefault(false)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    viewModel: AdminViewModel,
    fullName: String?,
    onOpenProfile: (() -> Unit)? = null,
    onLogout: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    var selectedTab by remember(uiState.isAdmin) { mutableIntStateOf(0) }
    val isAdmin = uiState.isAdmin
    val soundManager = LocalUiSoundManager.current
    fun selectStaffTab(idx: Int) {
        if (selectedTab != idx) {
            soundManager?.play(UiSoundCue.TAB_SWITCH)
            soundManager?.vibrate(UiHapticStyle.TAP)
            selectedTab = idx
        }
    }

    Scaffold(
        containerColor = AilangPalette.PearlCanvas,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AilangPalette.PearlCanvas,
                    titleContentColor = AilangPalette.SlateInk,
                ),
                title = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AppBrandBadge(size = 34.dp, cornerRadius = 10.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAdmin) "Quản trị Hệ thống" else "Cổng Giảng viên",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SoftPill(
                                    text = if (isAdmin) "ADMIN" else "LECTURER",
                                    backgroundColor = if (isAdmin) AilangPalette.SoftCobaltBg else AilangPalette.SoftSkyBg,
                                    textColor = if (isAdmin) AilangPalette.Cobalt else AilangPalette.SkyInk,
                                    singleLine = true,
                                )
                                if (!fullName.isNullOrBlank()) {
                                    Text(
                                        text = fullName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AilangPalette.MutedSlate,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    ThemeQuickToggleButton(modifier = Modifier.padding(end = 2.dp))
                    IconButton(
                        onClick = viewModel::refreshAll,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Làm mới",
                            tint = AilangPalette.MutedSlate,
                        )
                    }
                    if (onOpenProfile != null) {
                        IconButton(
                            onClick = onOpenProfile,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = "Hồ sơ",
                                tint = AilangPalette.Cobalt,
                            )
                        }
                    }
                    IconButton(
                        onClick = onLogout,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = "Đăng xuất",
                            tint = AilangPalette.MutedSlate,
                        )
                    }
                },
            )
        },
        bottomBar = {
            Column {
                HorizontalDivider(color = AilangPalette.DividerLine, thickness = 1.dp)
                NavigationBar(
                    containerColor = AilangPalette.PureWhite,
                    tonalElevation = 0.dp,
                ) {
                val navColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = AilangPalette.Cobalt,
                    selectedTextColor = AilangPalette.Cobalt,
                    indicatorColor = AilangPalette.SoftCobaltBg,
                    unselectedIconColor = AilangPalette.MutedSlate,
                    unselectedTextColor = AilangPalette.MutedSlate,
                )
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectStaffTab(0) },
                    icon = { Icon(Icons.Rounded.Analytics, contentDescription = "Tổng quan") },
                    label = { Text("Tổng quan") },
                    colors = navColors,
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectStaffTab(1) },
                    icon = { Icon(Icons.Rounded.RateReview, contentDescription = "Duyệt điểm") },
                    label = { Text("Duyệt điểm") },
                    colors = navColors,
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectStaffTab(2) },
                    icon = { Icon(Icons.AutoMirrored.Rounded.Assignment, contentDescription = "Bài tập") },
                    label = { Text("Bài tập") },
                    colors = navColors,
                )
                if (isAdmin) {
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectStaffTab(3) },
                        icon = { Icon(Icons.Rounded.Group, contentDescription = "Tài khoản") },
                        label = { Text("Tài khoản") },
                        colors = navColors,
                    )
                }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (uiState.isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = AilangPalette.Cobalt,
                    trackColor = AilangPalette.SoftMist,
                )
            }
            AnimatedVisibility(visible = !uiState.errorMessage.isNullOrBlank()) {
                uiState.errorMessage?.let { err ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AilangPalette.CoralBg)
                            .padding(10.dp),
                    ) {
                        Text(text = err, color = AilangPalette.CoralInk, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            AnimatedVisibility(visible = !uiState.statusMessage.isNullOrBlank()) {
                uiState.statusMessage?.let { msg ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AilangPalette.MintBg)
                            .padding(10.dp),
                    ) {
                        Text(text = msg, color = AilangPalette.MintInk, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            AnimatedContent(
                targetState = selectedTab,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
                transitionSpec = {
                    val forward = targetState > initialState
                    ((fadeIn(tween(160, delayMillis = 75)) +
                        slideInHorizontally(tween(180, delayMillis = 60, easing = FastOutSlowInEasing)) { w ->
                            if (forward) w / 12 else -w / 12
                        }) togetherWith fadeOut(tween(75))) using SizeTransform(clip = true)
                },
                label = "admin_tab_slide",
            ) { tab ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AilangPalette.PearlCanvas),
                ) {
                    when (tab) {
                    0 -> OverviewTab(
                        uiState = uiState,
                        onGoToCoGrading = { selectedTab = 1 },
                        onGoToUsers = { if (isAdmin) selectedTab = 3 },
                    )
                    1 -> CoGradingTab(
                        uiState = uiState,
                        onChangeQueueStatus = viewModel::setQueueStatus,
                        onApprove = viewModel::approveSubmission,
                        onAdjustPlacement = viewModel::adjustPlacementResult,
                    )
                    2 -> ContentTab(
                        uiState = uiState,
                        onCreateAssignment = viewModel::createAssignment,
                        onUpdateAssignment = viewModel::updateAssignment,
                        onDeleteAssignment = viewModel::deleteAssignment,
                        onCreateLearningItem = viewModel::createLearningItem,
                        onUpdateLearningItem = viewModel::updateLearningItem,
                        onDeleteLearningItem = viewModel::deleteLearningItem,
                    )
                        3 -> if (isAdmin) {
                            UsersTab(
                                users = uiState.users,
                                isMutating = uiState.isLoading,
                                onCreateUser = viewModel::createUser,
                                onUpdateUser = viewModel::updateUser,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewTab(
    uiState: AdminUiState,
    onGoToCoGrading: () -> Unit,
    onGoToUsers: () -> Unit,
) {
    val ag = uiState.analytics
    val pendingCount = if (uiState.queueStatus == "AI_PROCESSED") uiState.submissions.size else 0

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(
                    title = "Đã duyệt",
                    value = "${ag?.totalApproved ?: 0}",
                    subtitle = "Bài Co-Grading",
                    accent = AilangPalette.Cobalt,
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    title = "MAE |AI − GV|",
                    value = ag?.let { "%.2f".format(it.meanAbsoluteError) } ?: "—",
                    subtitle = "Độ lệch TB",
                    accent = AilangPalette.SkyBlue,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val totalApproved = ag?.totalApproved ?: 0
                val rate = ag?.agreementRatePercent ?: 0.0
                KpiCard(
                    title = "Đồng thuận",
                    value = if (totalApproved > 0) "%.1f%%".format(rate) else "—",
                    subtitle = if (totalApproved > 0) "Mục tiêu ≥ 85%" else "Chưa có dữ liệu",
                    accent = when {
                        totalApproved == 0 -> AilangPalette.MutedSlate
                        rate >= 85.0 -> AilangPalette.Mint
                        else -> AilangPalette.Amber
                    },
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    title = "Ngân hàng bài",
                    value = "${uiState.assignments.size} / ${uiState.learningItems.size}",
                    subtitle = "Bài tập / Thẻ IPA",
                    accent = AilangPalette.Amber,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (uiState.isAdmin) {
            item {
                val totalUsers = uiState.users.size
                val activeUsers = uiState.users.count { it.isActive }
                val learners = uiState.users.count { it.role == UserRole.LEARNER }
                val lecturers = uiState.users.count { it.role == UserRole.LECTURER }
                val admins = uiState.users.count { it.role == UserRole.ADMIN }

                SoftCard {
                    Text(
                        text = "Tổng quan Tài khoản Hệ thống",
                        style = MaterialTheme.typography.titleMedium,
                        color = AilangPalette.SlateInk,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftPill("Tổng: $totalUsers", AilangPalette.SoftCobaltBg, AilangPalette.Cobalt)
                        SoftPill("Hoạt động: $activeUsers", AilangPalette.MintBg, AilangPalette.MintInk)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftPill("Admin: $admins", AilangPalette.SoftCobaltBg, AilangPalette.Cobalt)
                        SoftPill("Lecturer: $lecturers", AilangPalette.SoftSkyBg, AilangPalette.SkyInk)
                        SoftPill("Learner: $learners", AilangPalette.SoftMist, AilangPalette.MutedSlate)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onGoToUsers,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AilangPalette.Cobalt),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Quản lý Tài khoản & Phân quyền")
                    }
                }
            }
        }

        item {
            SoftCard {
                Text(
                    text = "Hàng đợi Chấm điểm Song song",
                    style = MaterialTheme.typography.titleMedium,
                    color = AilangPalette.SlateInk,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (pendingCount > 0) {
                        "Hiện có $pendingCount bài đang chờ bạn kiểm tra và duyệt điểm cuối."
                    } else {
                        "Kiểm tra danh sách bài AI đã chấm và thống kê đồng thuận."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = AilangPalette.MutedSlate,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onGoToCoGrading,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AilangPalette.SkyBlue),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Mở Hàng đợi Duyệt điểm")
                }
            }
        }
    }
}

@Composable
private fun KpiCard(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    SoftCard(modifier = modifier, padding = 14.dp) {
        Text(text = title, style = MaterialTheme.typography.labelMedium, color = AilangPalette.MutedSlate)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            color = accent,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = AilangPalette.MutedSlate)
    }
}

@Composable
private fun CoGradingTab(
    uiState: AdminUiState,
    onChangeQueueStatus: (String) -> Unit,
    onApprove: (submissionId: String, score: Double, feedback: String) -> Unit,
    onAdjustPlacement: (submissionId: String, adjustedLevel: String, lecturerNote: String, recommendedIds: List<String>?) -> Unit,
) {
    var subMode by remember { mutableIntStateOf(0) } // 0 = Bài tập, 1 = Kết quả Test & Level
    val assignmentMap = remember(uiState.assignments) {
        uiState.assignments.associateBy { it.assignmentId }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = subMode == 0,
                    onClick = { subMode = 0 },
                    label = { Text("Chấm bài tập (${uiState.submissions.size})") },
                    shape = RoundedCornerShape(999.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AilangPalette.Cobalt,
                        selectedLabelColor = Color.White,
                        containerColor = AilangPalette.PureWhite,
                    ),
                    border = null,
                )
                FilterChip(
                    selected = subMode == 1,
                    onClick = { subMode = 1 },
                    label = { Text("Test & Level (${uiState.placementResults.size})") },
                    shape = RoundedCornerShape(999.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AilangPalette.SkyBlue,
                        selectedLabelColor = Color.White,
                        containerColor = AilangPalette.PureWhite,
                    ),
                    border = null,
                )
            }
        }

        if (subMode == 0) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = uiState.queueStatus == "AI_PROCESSED",
                        onClick = { onChangeQueueStatus("AI_PROCESSED") },
                        label = { Text("Chờ duyệt") },
                        shape = RoundedCornerShape(999.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AilangPalette.Cobalt,
                            selectedLabelColor = Color.White,
                            containerColor = AilangPalette.PureWhite,
                        ),
                        border = null,
                    )
                    FilterChip(
                        selected = uiState.queueStatus == "ADMIN_APPROVED",
                        onClick = { onChangeQueueStatus("ADMIN_APPROVED") },
                        label = { Text("Đã duyệt") },
                        shape = RoundedCornerShape(999.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AilangPalette.Mint,
                            selectedLabelColor = Color.White,
                            containerColor = AilangPalette.PureWhite,
                        ),
                        border = null,
                    )
                }
            }

            if (uiState.submissions.isEmpty()) {
                item {
                    SoftCard {
                        Text(
                            text = "Không có bài nộp nào trong mục này",
                            style = MaterialTheme.typography.titleSmall,
                            color = AilangPalette.SlateInk,
                        )
                    }
                }
            } else {
                items(uiState.submissions, key = { it.submissionId }) { sub ->
                    CoGradingSubmissionCard(
                        submission = sub,
                        assignment = assignmentMap[sub.assignmentId],
                        isMutating = uiState.isLoading,
                        onApprove = onApprove,
                    )
                }
            }
        } else {
            if (uiState.placementResults.isEmpty()) {
                item {
                    SoftCard {
                        Text(
                            text = "Chưa có học viên nào hoàn thành bài kiểm tra trình độ.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AilangPalette.MutedSlate,
                        )
                    }
                }
            } else {
                items(uiState.placementResults, key = { it.submissionId }) { rec ->
                    PlacementAdjustCard(
                        record = rec,
                        allAssignments = uiState.assignments,
                        isMutating = uiState.isLoading,
                        onAdjust = onAdjustPlacement,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlacementAdjustCard(
    record: PlacementAdminRecord,
    allAssignments: List<Assignment>,
    isMutating: Boolean,
    onAdjust: (submissionId: String, adjustedLevel: String, lecturerNote: String, recommendedIds: List<String>?) -> Unit,
) {
    var selectedLevel by remember(record.submissionId, record.currentLevel) {
        mutableStateOf(record.lecturerAdjustedLevel ?: record.currentLevel)
    }
    var noteText by remember(record.submissionId, record.lecturerNote) {
        mutableStateOf(record.lecturerNote ?: "")
    }
    var selectedAssignIds by remember(record.submissionId, record.recommendedAssignmentIds) {
        mutableStateOf(record.recommendedAssignmentIds.toSet())
    }

    SoftCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(record.fullName, style = MaterialTheme.typography.titleSmall, color = AilangPalette.SlateInk)
                Text(record.email, style = MaterialTheme.typography.labelSmall, color = AilangPalette.MutedSlate)
            }
            SoftPill(
                text = "${"%.0f".format(record.scorePercent)}đ (${record.correctCount}/${record.totalQuestions})",
                backgroundColor = AilangPalette.SoftCobaltBg,
                textColor = AilangPalette.Cobalt,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SoftPill(
                text = "AI gợi ý: ${record.aiRecommendedLevel}",
                backgroundColor = AilangPalette.SoftSkyBg,
                textColor = AilangPalette.SkyInk,
            )
            SoftPill(
                text = "Hiện tại: ${record.currentLevel}",
                backgroundColor = AilangPalette.MintBg,
                textColor = AilangPalette.MintInk,
            )
        }
        if (record.skillScores.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = record.skillScores.entries.joinToString(" • ") { "${it.key}: ${"%.0f".format(it.value)}%" },
                style = MaterialTheme.typography.labelSmall,
                color = AilangPalette.MutedSlate,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text("Điều chỉnh trình độ CEFR:", style = MaterialTheme.typography.labelSmall, color = AilangPalette.SlateInk)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("A1", "A2", "B1", "B2", "C1", "C2")) { lv ->
                FilterChip(
                    selected = selectedLevel.equals(lv, ignoreCase = true),
                    onClick = { selectedLevel = lv },
                    label = { Text(lv) },
                    shape = RoundedCornerShape(999.dp),
                    border = null,
                )
            }
        }
        if (allAssignments.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Chọn bài tập gợi ý (${selectedAssignIds.size} đã chọn):",
                style = MaterialTheme.typography.labelSmall,
                color = AilangPalette.SlateInk,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(allAssignments, key = { it.assignmentId }) { asg ->
                    val chosen = asg.assignmentId in selectedAssignIds
                    FilterChip(
                        selected = chosen,
                        onClick = {
                            selectedAssignIds = if (chosen) {
                                selectedAssignIds - asg.assignmentId
                            } else {
                                selectedAssignIds + asg.assignmentId
                            }
                        },
                        label = {
                            Text(
                                "${asg.skillType.name.take(1)} • ${asg.title}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        shape = RoundedCornerShape(999.dp),
                        border = null,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = noteText,
            onValueChange = { noteText = it },
            label = { Text("Nhận xét của Giảng viên / Admin") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = {
                onAdjust(
                    record.submissionId,
                    selectedLevel,
                    noteText,
                    selectedAssignIds.takeIf { it.isNotEmpty() }?.toList(),
                )
            },
            enabled = !isMutating,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AilangPalette.Cobalt),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Lưu điều chỉnh trình độ & gợi ý", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun CoGradingSubmissionCard(
    submission: Submission,
    assignment: Assignment?,
    isMutating: Boolean,
    onApprove: (submissionId: String, score: Double, feedback: String) -> Unit,
) {
    var scoreText by remember(submission.submissionId, submission.aiScore) {
        mutableStateOf((submission.lecturerScore ?: submission.aiScore ?: 75.0).let { "%.1f".format(it) })
    }
    var feedbackText by remember(submission.submissionId, submission.lecturerFeedback) {
        mutableStateOf(submission.lecturerFeedback ?: "")
    }

    val phonemes = remember(submission.aiFeedbackJson) {
        parsePhonemesFromFeedback(submission.aiFeedbackJson)
    }

    SoftCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SoftPill(
                text = assignment?.skillType?.name ?: "SUBMISSION",
                backgroundColor = AilangPalette.SoftCobaltBg,
                textColor = AilangPalette.Cobalt,
            )
            SoftPill(
                text = submission.aiScore?.let { "AI: ${"%.1f".format(it)} đ" } ?: "Chưa chấm",
                backgroundColor = AilangPalette.SoftSkyBg,
                textColor = AilangPalette.SkyInk,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = assignment?.title ?: "Bài tập #${submission.submissionId.take(8)}",
            style = MaterialTheme.typography.titleSmall,
            color = AilangPalette.SlateInk,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(AilangPalette.PearlCanvas)
                .padding(10.dp),
        ) {
            Text(
                text = submission.studentAnswer,
                style = MaterialTheme.typography.bodySmall,
                color = AilangPalette.SlateInk,
            )
        }

        if (phonemes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            InteractivePhonemeRow(phonemes = phonemes)
        }

        Spacer(modifier = Modifier.height(10.dp))
        if (submission.status == SubmissionStatus.ADMIN_APPROVED) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftPill(
                    text = "Điểm cuối: ${submission.finalScore?.let { "%.1f".format(it) } ?: "—"}",
                    backgroundColor = AilangPalette.MintBg,
                    textColor = AilangPalette.MintInk,
                )
                submission.interRaterAgreement?.let { diff ->
                    SoftPill(
                        text = "Lệch: ${"%.1f".format(diff)} đ",
                        backgroundColor = if (diff <= 15.0) AilangPalette.MintBg else AilangPalette.CoralBg,
                        textColor = if (diff <= 15.0) AilangPalette.MintInk else AilangPalette.CoralInk,
                    )
                }
            }
            if (!submission.lecturerFeedback.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Nhận xét: ${submission.lecturerFeedback}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AilangPalette.MutedSlate,
                )
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = scoreText,
                    onValueChange = { scoreText = it },
                    label = { Text("Điểm GV") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.width(110.dp),
                    shape = RoundedCornerShape(12.dp),
                )
                OutlinedTextField(
                    value = feedbackText,
                    onValueChange = { feedbackText = it },
                    label = { Text("Nhận xét") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    val parsed = scoreText.replace(",", ".").toDoubleOrNull()
                    if (parsed != null) {
                        onApprove(submission.submissionId, parsed, feedbackText)
                    }
                },
                enabled = !isMutating,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AilangPalette.Mint),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Duyệt điểm chính thức", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun extractReferencePreview(asg: Assignment): String = runCatching {
    val obj = JsonParser.parseString(asg.referenceAnswersJson).asJsonObject
    when (asg.skillType) {
        SkillType.SPEAKING -> obj.get("expected_text")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        SkillType.LISTENING, SkillType.READING -> obj.getAsJsonArray("accepted_answers")
            ?.firstOrNull()?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        SkillType.WRITING -> obj.get("topic")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
    }
}.getOrDefault("")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContentTab(
    uiState: AdminUiState,
    onCreateAssignment: (SkillType, String, String, String, String, String, String) -> Unit,
    onUpdateAssignment: (String, SkillType, String, String, String, String, String, String) -> Unit,
    onDeleteAssignment: (String) -> Unit,
    onCreateLearningItem: (String, String, String, String) -> Unit,
    onUpdateLearningItem: (String, String, String, String, String) -> Unit,
    onDeleteLearningItem: (String) -> Unit,
) {
    var contentMode by remember { mutableIntStateOf(0) } // 0 = Bài tập, 1 = Thẻ IPA
    var showCreateForm by remember { mutableStateOf(false) }
    var editingAssignmentId by remember { mutableStateOf<String?>(null) }
    var editingLearningItemId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteAssignment by remember { mutableStateOf<Assignment?>(null) }
    var pendingDeleteLearningItem by remember { mutableStateOf<com.dnc.ailang.domain.model.LearningItem?>(null) }

    var skill by remember { mutableStateOf(SkillType.WRITING) }
    var level by remember { mutableStateOf("B1") }
    var title by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var refText by remember { mutableStateOf("") }
    var exerciseType by remember { mutableStateOf("") }
    var tagsCsv by remember { mutableStateOf("") }

    var itemText by remember { mutableStateOf("") }
    var itemIpa by remember { mutableStateOf("") }
    var itemTopic by remember { mutableStateOf("general") }

    fun resetAssignmentForm() {
        editingAssignmentId = null
        editingLearningItemId = null
        skill = SkillType.WRITING
        level = "B1"
        title = ""
        prompt = ""
        refText = ""
        exerciseType = ""
        tagsCsv = ""
        itemText = ""
        itemIpa = ""
        itemTopic = "general"
    }

    pendingDeleteAssignment?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAssignment = null },
            title = { Text("Xác nhận xóa bài tập") },
            text = { Text("Bạn có chắc chắn muốn xóa bài tập \"${target.title}\"? Thao tác này không thể hoàn tác.") },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isLoading,
                    onClick = {
                        onDeleteAssignment(target.assignmentId)
                        pendingDeleteAssignment = null
                    },
                ) {
                    Text("Xóa", color = AilangPalette.CoralInk, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAssignment = null }) { Text("Hủy") }
            },
        )
    }

    pendingDeleteLearningItem?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteLearningItem = null },
            title = { Text("Xác nhận xóa thẻ IPA") },
            text = { Text("Bạn có chắc chắn muốn xóa thẻ \"${target.contentText}\"? Thao tác này không thể hoàn tác.") },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isLoading,
                    onClick = {
                        onDeleteLearningItem(target.itemId)
                        pendingDeleteLearningItem = null
                    },
                ) {
                    Text("Xóa", color = AilangPalette.CoralInk, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteLearningItem = null }) { Text("Hủy") }
            },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = contentMode == 0,
                    onClick = { contentMode = 0; showCreateForm = false; resetAssignmentForm() },
                    label = { Text("Bài tập (${uiState.assignments.size})") },
                    shape = RoundedCornerShape(999.dp),
                    border = null,
                )
                FilterChip(
                    selected = contentMode == 1,
                    onClick = { contentMode = 1; showCreateForm = false; resetAssignmentForm() },
                    label = { Text("Thẻ IPA (${uiState.learningItems.size})") },
                    shape = RoundedCornerShape(999.dp),
                    border = null,
                )
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            if (showCreateForm && editingAssignmentId != null) {
                                resetAssignmentForm()
                            } else {
                                resetAssignmentForm()
                                showCreateForm = !showCreateForm
                            }
                        },
                    color = AilangPalette.Cobalt,
                    shape = CircleShape,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Thêm mới",
                        tint = Color.White,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp),
                    )
                }
            }
        }

        if (showCreateForm) {
            item {
                SoftCard {
                    Text(
                        text = when {
                            contentMode == 1 && editingLearningItemId != null -> "Chỉnh sửa Thẻ IPA"
                            contentMode == 1 -> "Thêm Thẻ IPA mới"
                            editingAssignmentId != null -> "Chỉnh sửa Bài tập & Tag"
                            else -> "Thêm Bài tập mới"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = AilangPalette.SlateInk,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Độ khó (CEFR):", style = MaterialTheme.typography.labelSmall, color = AilangPalette.MutedSlate)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("A1", "A2", "B1", "B2", "C1", "C2")) { lv ->
                            val tier = DifficultyTier.fromCefr(lv)
                            FilterChip(
                                selected = level == lv,
                                onClick = { level = lv },
                                label = { Text("${tier.label} ($lv)") },
                                shape = RoundedCornerShape(999.dp),
                                border = null,
                            )
                        }
                    }

                    if (contentMode == 0) {
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf(SkillType.LISTENING, SkillType.READING, SkillType.WRITING, SkillType.SPEAKING)) { sk ->
                                FilterChip(
                                    selected = skill == sk,
                                    onClick = { skill = sk },
                                    label = { Text(sk.name) },
                                    shape = RoundedCornerShape(999.dp),
                                    border = null,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Tiêu đề bài tập") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = prompt,
                            onValueChange = { prompt = it },
                            label = { Text("Đề bài / Hướng dẫn") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = exerciseType,
                            onValueChange = { exerciseType = it },
                            label = { Text("Loại bài (VD: Dictation, Gap-Fill, Essay, IPA)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = tagsCsv,
                            onValueChange = { tagsCsv = it },
                            label = { Text("Thẻ tag (cách nhau dấu phẩy, VD: ielts, grammar)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = refText,
                            onValueChange = { refText = it },
                            label = { Text("Đáp án chuẩn / Chủ đề (Rubric)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val editId = editingAssignmentId
                                    if (editId == null) {
                                        onCreateAssignment(skill, title, prompt, level, refText, exerciseType, tagsCsv)
                                    } else {
                                        onUpdateAssignment(editId, skill, title, prompt, level, refText, exerciseType, tagsCsv)
                                    }
                                    resetAssignmentForm()
                                    showCreateForm = false
                                },
                                enabled = !uiState.isLoading,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(if (editingAssignmentId == null) "Lưu bài tập" else "Cập nhật bài tập")
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = itemText,
                            onValueChange = { itemText = it },
                            label = { Text("Câu / Từ tiếng Anh") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = itemIpa,
                            onValueChange = { itemIpa = it },
                            label = { Text("Phiên âm IPA") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = itemTopic,
                            onValueChange = { itemTopic = it },
                            label = { Text("Chủ đề") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                val editItemId = editingLearningItemId
                                if (editItemId == null) {
                                    onCreateLearningItem(itemText, itemIpa, level, itemTopic)
                                } else {
                                    onUpdateLearningItem(editItemId, itemText, itemIpa, level, itemTopic)
                                }
                                resetAssignmentForm()
                                showCreateForm = false
                            },
                            enabled = !uiState.isLoading,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (editingLearningItemId == null) "Lưu thẻ IPA" else "Cập nhật thẻ IPA")
                        }
                    }
                }
            }
        }

        if (contentMode == 0) {
            if (uiState.assignments.isEmpty()) {
                item {
                    SoftCard {
                        Text(
                            text = "Chưa có bài tập nào.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AilangPalette.MutedSlate,
                        )
                    }
                }
            }
            items(uiState.assignments, key = { it.assignmentId }) { asg ->
                SoftCard(padding = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                SoftPill(asg.skillType.name, AilangPalette.SoftCobaltBg, AilangPalette.Cobalt)
                                SoftPill("${asg.difficultyTier.label} • ${asg.difficultyLevel}", AilangPalette.SoftSkyBg, AilangPalette.SkyInk)
                                SoftPill(asg.exerciseType, AilangPalette.SoftMist, AilangPalette.MutedSlate)
                                asg.tags.take(3).forEach { tag ->
                                    SoftPill("#$tag", AilangPalette.MintBg, AilangPalette.MintInk)
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(asg.title, style = MaterialTheme.typography.titleSmall, color = AilangPalette.SlateInk)
                            Text(
                                asg.contentPrompt,
                                style = MaterialTheme.typography.bodySmall,
                                color = AilangPalette.MutedSlate,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            enabled = !uiState.isLoading,
                            onClick = {
                                editingAssignmentId = asg.assignmentId
                                skill = asg.skillType
                                level = asg.difficultyLevel
                                title = asg.title
                                prompt = asg.contentPrompt
                                exerciseType = asg.exerciseType
                                tagsCsv = asg.tags.joinToString(", ")
                                refText = extractReferencePreview(asg)
                                showCreateForm = true
                            },
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Chỉnh sửa", tint = AilangPalette.Cobalt)
                        }
                        IconButton(
                            enabled = !uiState.isLoading,
                            onClick = { pendingDeleteAssignment = asg },
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa", tint = AilangPalette.Coral)
                        }
                    }
                }
            }
        } else {
            if (uiState.learningItems.isEmpty()) {
                item {
                    SoftCard {
                        Text(
                            text = "Chưa có thẻ học liệu IPA nào.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AilangPalette.MutedSlate,
                        )
                    }
                }
            }
            items(uiState.learningItems, key = { it.itemId }) { li ->
                val tier = DifficultyTier.fromCefr(li.difficultyLevel)
                SoftCard(padding = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                SoftPill("${tier.label} • ${li.difficultyLevel}", AilangPalette.SoftCobaltBg, AilangPalette.Cobalt)
                                SoftPill(li.topicTag, AilangPalette.SoftMist, AilangPalette.MutedSlate)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(li.contentText, style = MaterialTheme.typography.titleSmall, color = AilangPalette.SlateInk)
                            Text(
                                li.ipaTranscription,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = IpaFontFamily,
                                color = AilangPalette.SkyInk,
                            )
                        }
                        IconButton(
                            enabled = !uiState.isLoading,
                            onClick = {
                                editingLearningItemId = li.itemId
                                itemText = li.contentText
                                itemIpa = li.ipaTranscription
                                level = li.difficultyLevel
                                itemTopic = li.topicTag
                                showCreateForm = true
                            },
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Chỉnh sửa", tint = AilangPalette.Cobalt)
                        }
                        IconButton(
                            enabled = !uiState.isLoading,
                            onClick = { pendingDeleteLearningItem = li },
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa", tint = AilangPalette.Coral)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UsersTab(
    users: List<User>,
    isMutating: Boolean,
    onCreateUser: (
        username: String,
        email: String,
        password: String,
        fullName: String,
        role: UserRole,
        currentLevel: String,
        birthDate: String?,
        gender: String?,
        isActive: Boolean,
    ) -> Unit,
    onUpdateUser: (
        userId: String,
        role: UserRole?,
        isActive: Boolean?,
        currentLevel: String?,
        fullName: String?,
        username: String?,
        email: String?,
        password: String?,
        birthDate: String?,
        gender: String?,
    ) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var roleFilter by remember { mutableStateOf<UserRole?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingUser by remember { mutableStateOf<User?>(null) }

    val filtered = remember(users, query, roleFilter) {
        val q = query.trim().lowercase()
        users.filter { u ->
            (roleFilter == null || u.role == roleFilter) && (
                q.isEmpty() ||
                    u.fullName.lowercase().contains(q) ||
                    u.email.lowercase().contains(q) ||
                    u.username.lowercase().contains(q)
                )
        }
    }

    if (showCreateDialog) {
        CreateUserAdminDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { username, email, password, fullName, role, level, gender, active ->
                onCreateUser(username, email, password, fullName, role, level, null, gender, active)
                showCreateDialog = false
            },
        )
    }

    editingUser?.let { target ->
        EditUserAdminDialog(
            user = target,
            onDismiss = { editingUser = null },
            onSave = { fullName, username, email, newPassword, role, level, birthDate, gender, active ->
                onUpdateUser(
                    target.userId,
                    role,
                    active,
                    level,
                    fullName,
                    username,
                    email,
                    newPassword,
                    birthDate,
                    gender,
                )
                editingUser = null
            },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${filtered.size} / ${users.size} tài khoản",
                        style = MaterialTheme.typography.labelMedium,
                        color = AilangPalette.MutedSlate,
                    )
                    Button(
                        onClick = { showCreateDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = AilangPalette.Cobalt),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Thêm tài khoản", maxLines = 1, softWrap = false)
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    label = { Text("Tìm tên, @username hoặc email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = roleFilter == null,
                            onClick = { roleFilter = null },
                            label = { Text("Tất cả") },
                            shape = RoundedCornerShape(999.dp),
                            border = null,
                        )
                    }
                    items(listOf(UserRole.ADMIN, UserRole.LECTURER, UserRole.LEARNER)) { r ->
                        FilterChip(
                            selected = roleFilter == r,
                            onClick = { roleFilter = if (roleFilter == r) null else r },
                            label = { Text(r.name) },
                            shape = RoundedCornerShape(999.dp),
                            border = null,
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                SoftCard {
                    Text(
                        text = if (users.isEmpty()) "Chưa có tài khoản nào." else "Không tìm thấy tài khoản phù hợp bộ lọc.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AilangPalette.MutedSlate,
                    )
                }
            }
        }

        items(filtered, key = { it.userId }) { user ->
            val isStaff = user.role == UserRole.ADMIN || user.role == UserRole.LECTURER
            SoftCard(padding = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = user.fullName,
                                style = MaterialTheme.typography.titleSmall,
                                color = AilangPalette.SlateInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            IconButton(
                                onClick = { editingUser = user },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Sửa thông tin tài khoản",
                                    tint = AilangPalette.Cobalt,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        val meta = buildString {
                            if (user.username.isNotBlank()) append("@${user.username} • ")
                            append(user.email)
                        }
                        Text(meta, style = MaterialTheme.typography.bodySmall, color = AilangPalette.MutedSlate)
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            SoftPill(
                                text = user.role.name,
                                backgroundColor = when (user.role) {
                                    UserRole.ADMIN -> AilangPalette.SoftCobaltBg
                                    UserRole.LECTURER -> AilangPalette.SoftSkyBg
                                    UserRole.LEARNER -> AilangPalette.SoftMist
                                },
                                textColor = when (user.role) {
                                    UserRole.ADMIN -> AilangPalette.Cobalt
                                    UserRole.LECTURER -> AilangPalette.SkyInk
                                    UserRole.LEARNER -> AilangPalette.SlateInk
                                },
                            )
                            if (isStaff) {
                                SoftPill(
                                    text = "Trình độ cao nhất: ${user.currentLevel}",
                                    backgroundColor = AilangPalette.MintBg,
                                    textColor = AilangPalette.MintInk,
                                )
                            } else {
                                user.occupation?.takeIf { it.isNotBlank() && it != "OTHER" }?.let { occ ->
                                    SoftPill(occ, AilangPalette.SoftMist, AilangPalette.MutedSlate)
                                }
                                SoftPill(
                                    text = "${user.currentLevel} → ${user.targetLevel}",
                                    backgroundColor = AilangPalette.MintBg,
                                    textColor = AilangPalette.MintInk,
                                )
                            }
                        }
                    }
                    Switch(
                        checked = user.isActive,
                        enabled = !isMutating,
                        onCheckedChange = { active ->
                            onUpdateUser(user.userId, null, active, null, null, null, null, null, null, null)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateUserAdminDialog(
    onDismiss: () -> Unit,
    onCreate: (
        username: String,
        email: String,
        password: String,
        fullName: String,
        role: UserRole,
        level: String,
        gender: String?,
        isActive: Boolean,
    ) -> Unit,
) {
    var fullName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var role by remember { mutableStateOf(UserRole.LECTURER) }
    var level by remember { mutableStateOf("C2") }
    var gender by remember { mutableStateOf<String?>("MALE") }
    var isActive by remember { mutableStateOf(true) }

    val trimmedEmail = email.trim().lowercase()
    val canSubmit = fullName.trim().length >= 2 &&
        ADMIN_USERNAME_REGEX.matches(username.trim()) &&
        trimmedEmail.contains("@") && trimmedEmail.contains(".") &&
        password.length >= 6

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thêm tài khoản mới") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Họ và tên *") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Tên đăng nhập *") },
                    placeholder = { Text("VD: lecturer4") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Mật khẩu * (tối thiểu 6 ký tự)") },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = null,
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Vai trò", style = MaterialTheme.typography.labelMedium, color = AilangPalette.MutedSlate)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf(UserRole.ADMIN, UserRole.LECTURER, UserRole.LEARNER)) { r ->
                        FilterChip(
                            selected = role == r,
                            onClick = {
                                role = r
                                level = if (r == UserRole.LEARNER) "A1" else "C2"
                            },
                            label = { Text(r.name) },
                            shape = RoundedCornerShape(999.dp),
                            border = null,
                        )
                    }
                }
                Text("Trình độ cao nhất (CEFR)", style = MaterialTheme.typography.labelMedium, color = AilangPalette.MutedSlate)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("A1", "A2", "B1", "B2", "C1", "C2")) { lv ->
                        FilterChip(
                            selected = level == lv,
                            onClick = { level = lv },
                            label = { Text(lv) },
                            shape = RoundedCornerShape(999.dp),
                            border = null,
                        )
                    }
                }
                Text("Giới tính", style = MaterialTheme.typography.labelMedium, color = AilangPalette.MutedSlate)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("MALE" to "Nam", "FEMALE" to "Nữ", "OTHER" to "Khác").forEach { (code, label) ->
                        FilterChip(
                            selected = gender == code,
                            onClick = { gender = code },
                            label = { Text(label) },
                            shape = RoundedCornerShape(999.dp),
                            border = null,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Kích hoạt ngay", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSubmit,
                onClick = {
                    onCreate(
                        username.trim().lowercase(),
                        email.trim().lowercase(),
                        password,
                        capitalizeEachWord(fullName),
                        role,
                        level,
                        gender,
                        isActive,
                    )
                },
            ) {
                Text("Tạo tài khoản", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy") }
        },
    )
}

@Composable
private fun EditUserAdminDialog(
    user: User,
    onDismiss: () -> Unit,
    onSave: (
        fullName: String,
        username: String,
        email: String,
        newPassword: String?,
        role: UserRole,
        level: String,
        birthDate: String?,
        gender: String?,
        isActive: Boolean,
    ) -> Unit,
) {
    var fullName by remember(user.userId) { mutableStateOf(user.fullName) }
    var username by remember(user.userId) { mutableStateOf(user.username) }
    var email by remember(user.userId) { mutableStateOf(user.email) }
    var newPassword by remember(user.userId) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var role by remember(user.userId) { mutableStateOf(user.role) }
    var level by remember(user.userId) { mutableStateOf(user.currentLevel.uppercase()) }
    var birthDate by remember(user.userId) { mutableStateOf(user.birthDate.orEmpty()) }
    var gender by remember(user.userId) { mutableStateOf(user.gender?.uppercase()) }
    var isActive by remember(user.userId) { mutableStateOf(user.isActive) }

    val trimmedEmail = email.trim().lowercase()
    val birthDateValid = isValidBirthDateOrBlank(birthDate)
    val canSave = fullName.trim().length >= 2 &&
        ADMIN_USERNAME_REGEX.matches(username.trim()) &&
        trimmedEmail.contains("@") && trimmedEmail.contains(".") &&
        birthDateValid &&
        (newPassword.isEmpty() || newPassword.length >= 6)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chỉnh sửa tài khoản") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Họ và tên") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Tên đăng nhập") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text("Mật khẩu mới (bỏ trống nếu giữ nguyên)") },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = null,
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = birthDate,
                    onValueChange = { birthDate = it },
                    label = { Text("Ngày sinh (YYYY-MM-DD, tùy chọn)") },
                    placeholder = { Text("VD: 1995-08-20") },
                    isError = !birthDateValid,
                    supportingText = if (!birthDateValid) {
                        { Text("Nhập đúng định dạng YYYY-MM-DD (tuổi 6–120)") }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Vai trò", style = MaterialTheme.typography.labelMedium, color = AilangPalette.MutedSlate)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(UserRole.entries) { roleOpt ->
                        FilterChip(
                            selected = role == roleOpt,
                            onClick = { role = roleOpt },
                            label = { Text(roleOpt.name) },
                            shape = RoundedCornerShape(999.dp),
                            border = null,
                        )
                    }
                }
                Text("Trình độ cao nhất (CEFR)", style = MaterialTheme.typography.labelMedium, color = AilangPalette.MutedSlate)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("A1", "A2", "B1", "B2", "C1", "C2")) { lvOpt ->
                        FilterChip(
                            selected = level.equals(lvOpt, ignoreCase = true),
                            onClick = { level = lvOpt },
                            label = { Text(lvOpt) },
                            shape = RoundedCornerShape(999.dp),
                            border = null,
                        )
                    }
                }
                Text("Giới tính", style = MaterialTheme.typography.labelMedium, color = AilangPalette.MutedSlate)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("MALE" to "Nam", "FEMALE" to "Nữ", "OTHER" to "Khác").forEach { (code, label) ->
                        FilterChip(
                            selected = gender == code,
                            onClick = { gender = code },
                            label = { Text(label) },
                            shape = RoundedCornerShape(999.dp),
                            border = null,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Trạng thái hoạt động", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    onSave(
                        capitalizeEachWord(fullName),
                        username.trim().lowercase(),
                        email.trim().lowercase(),
                        newPassword.takeIf { it.isNotEmpty() },
                        role,
                        level,
                        birthDate.trim().takeIf { it.isNotEmpty() },
                        gender,
                        isActive,
                    )
                },
            ) {
                Text("Lưu", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy") }
        },
    )
}

private fun parsePhonemesFromFeedback(aiFeedbackJson: String): List<PhonemeDiagnostic> {
    return runCatching {
        val root = JsonParser.parseString(aiFeedbackJson).asJsonObject
        val arr = root.getAsJsonArray("phonemes") ?: return emptyList()
        arr.map { elem ->
            val obj = elem.asJsonObject
            PhonemeDiagnostic(
                word = obj.get("word")?.asString ?: "",
                expected = obj.get("expected")?.asString ?: "",
                actual = obj.get("actual")?.asString ?: "",
                gop = obj.get("gop")?.asDouble ?: 0.0,
                startTs = obj.get("start_ts")?.asDouble ?: 0.0,
                endTs = obj.get("end_ts")?.asDouble ?: 0.0,
                color = runCatching {
                    PhonemeColor.valueOf(obj.get("color")?.asString ?: "YELLOW")
                }.getOrDefault(PhonemeColor.YELLOW),
                isError = obj.get("is_error")?.asBoolean ?: false,
            )
        }
    }.getOrDefault(emptyList())
}
