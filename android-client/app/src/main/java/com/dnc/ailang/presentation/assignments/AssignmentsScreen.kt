package com.dnc.ailang.presentation.assignments

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dnc.ailang.data.audio.UiHapticStyle
import com.dnc.ailang.data.audio.UiSoundCue
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.DifficultyTier
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.presentation.components.AnimatedScoreRing
import com.dnc.ailang.presentation.components.BouncyPrimaryButton
import com.dnc.ailang.presentation.components.FluidWaveform
import com.dnc.ailang.presentation.components.InteractivePhonemeRow
import com.dnc.ailang.presentation.components.PulsingMicButton
import com.dnc.ailang.presentation.components.SectionHeader
import com.dnc.ailang.presentation.components.SoftCard
import com.dnc.ailang.presentation.components.SoftPill
import com.dnc.ailang.presentation.theme.AilangPalette
import com.dnc.ailang.presentation.theme.LocalUiSoundManager

@Composable
fun AssignmentsScreen(
    viewModel: AssignmentsViewModel,
    onRequestAudioPermission: () -> Unit,
    hasAudioPermission: () -> Boolean,
    recommendedAssignmentIds: Set<String> = emptySet(),
    learnerLevel: String? = null,
) {
    val uiState by viewModel.uiState.collectAsState()
    val soundManager = LocalUiSoundManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.stopActiveAudioForBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopActiveAudioForBackground()
        }
    }
    LaunchedEffect(uiState.speakingResult) {
        val result = uiState.speakingResult ?: return@LaunchedEffect
        when {
            result.scores.overall >= 70.0 -> {
                soundManager?.play(UiSoundCue.SUCCESS)
                soundManager?.vibrate(UiHapticStyle.SUCCESS)
            }
            result.scores.overall <= 20.0 -> {
                soundManager?.play(UiSoundCue.ERROR)
                soundManager?.vibrate(UiHapticStyle.ERROR)
            }
        }
    }
    AssignmentsContent(
        uiState = uiState,
        onRefreshAll = viewModel::refreshAll,
        onSelectSkill = viewModel::selectSkill,
        onSelectTier = viewModel::selectTier,
        onSelectAssignment = viewModel::selectAssignment,
        onPlayPromptAudio = { assignment, slow ->
            if (uiState.isPlayingAudio) viewModel.stopAudio() else viewModel.playPromptAudio(assignment, slow)
        },
        onTogglePlayRecording = viewModel::togglePlayRecording,
        onStartOrStopSpeaking = {
            if (uiState.isRecordingSpeaking) {
                viewModel.stopSpeakingAssignment()
            } else if (hasAudioPermission()) {
                viewModel.startSpeakingAssignment()
            } else {
                onRequestAudioPermission()
            }
        },
        onSubmitAnswer = viewModel::submitAnswer,
        recommendedAssignmentIds = recommendedAssignmentIds,
        learnerLevel = learnerLevel,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssignmentsContent(
    uiState: AssignmentsUiState,
    onRefreshAll: () -> Unit,
    onSelectSkill: (SkillType?) -> Unit,
    onSelectTier: (DifficultyTier?) -> Unit,
    onSelectAssignment: (Assignment?) -> Unit,
    onPlayPromptAudio: (Assignment, Boolean) -> Unit,
    onTogglePlayRecording: () -> Unit,
    onStartOrStopSpeaking: () -> Unit,
    onSubmitAnswer: (assignmentId: String, answer: String) -> Unit,
    recommendedAssignmentIds: Set<String> = emptySet(),
    learnerLevel: String? = null,
) {
    var modeTab by remember { mutableIntStateOf(0) } // 0 = Bài tập, 1 = Đã nộp
    var onlyRecommended by remember { mutableStateOf(false) }
    val assignmentsListState = rememberLazyListState()
    val submissionsListState = rememberLazyListState()
    val assignmentTitles = remember(uiState.assignments) {
        uiState.assignments.associate { it.assignmentId to it.title }
    }
    val orderedSkills = remember {
        listOf(SkillType.LISTENING, SkillType.READING, SkillType.WRITING, SkillType.SPEAKING)
    }
    val visibleAssignments = remember(uiState.assignments, onlyRecommended, recommendedAssignmentIds) {
        if (onlyRecommended && recommendedAssignmentIds.isNotEmpty()) {
            uiState.assignments.filter { it.assignmentId in recommendedAssignmentIds }
        } else {
            uiState.assignments
        }
    }

    BackHandler(enabled = uiState.selectedAssignment != null) {
        onSelectAssignment(null)
    }

    AnimatedContent(
        targetState = uiState.selectedAssignment,
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
        transitionSpec = {
            val enteringDetail = targetState != null
            ((fadeIn(tween(170, delayMillis = 70)) +
                slideInHorizontally(tween(200, delayMillis = 60, easing = FastOutSlowInEasing)) { w ->
                    if (enteringDetail) w / 10 else -w / 10
                }) togetherWith fadeOut(tween(70))) using SizeTransform(clip = true)
        },
        label = "assignment_workspace_transition",
    ) { selected ->
        if (selected != null) {
            AssignmentWorkspace(
                assignment = selected,
                uiState = uiState,
                onBack = { onSelectAssignment(null) },
                onPlayPromptAudio = onPlayPromptAudio,
                onTogglePlayRecording = onTogglePlayRecording,
                onStartOrStopSpeaking = onStartOrStopSpeaking,
                onSubmitAnswer = onSubmitAnswer,
            )
            return@AnimatedContent
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AilangPalette.PearlCanvas)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AilangPalette.SoftMist)
                        .padding(4.dp),
                ) {
                    SegmentPill(
                        label = "Bài tập (${uiState.assignments.size})",
                        selected = modeTab == 0,
                        onClick = { modeTab = 0 },
                        modifier = Modifier.weight(1f),
                    )
                    SegmentPill(
                        label = "Đã nộp (${uiState.submissions.size})",
                        selected = modeTab == 1,
                        onClick = { modeTab = 1 },
                        modifier = Modifier.weight(1f),
                    )
                }

                IconButton(
                    onClick = onRefreshAll,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(AilangPalette.PureWhite),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Làm mới",
                        tint = AilangPalette.MutedSlate,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            if (uiState.isRefreshing) {
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = AilangPalette.Cobalt,
                    trackColor = AilangPalette.SoftMist,
                )
            }

            AnimatedVisibility(visible = !uiState.statusMessage.isNullOrBlank()) {
                uiState.statusMessage?.let { msg ->
                    Column {
                        Spacer(modifier = Modifier.height(8.dp))
                        SoftPill(
                            text = msg,
                            backgroundColor = AilangPalette.MintBg,
                            textColor = AilangPalette.MintInk,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            AnimatedContent(
                targetState = modeTab,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
                transitionSpec = {
                    val forward = targetState > initialState
                    ((fadeIn(tween(160, delayMillis = 80)) +
                        slideInHorizontally(tween(180, delayMillis = 60, easing = FastOutSlowInEasing)) { w ->
                            if (forward) w / 12 else -w / 12
                        }) togetherWith fadeOut(tween(80))) using SizeTransform(clip = true)
                },
                label = "assignments_mode_slide",
            ) { currentTab ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AilangPalette.PearlCanvas),
                ) {
                    if (currentTab == 0) {
                        Column(modifier = Modifier.fillMaxSize()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = uiState.selectedSkill == null && !onlyRecommended,
                                    onClick = {
                                        onlyRecommended = false
                                        onSelectSkill(null)
                                    },
                                    label = { Text("Tất cả") },
                                    shape = RoundedCornerShape(999.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AilangPalette.Cobalt,
                                        selectedLabelColor = Color.White,
                                        containerColor = AilangPalette.PureWhite,
                                    ),
                                    border = null,
                                )
                            }
                            if (recommendedAssignmentIds.isNotEmpty()) {
                                item {
                                    FilterChip(
                                        selected = onlyRecommended,
                                        onClick = { onlyRecommended = !onlyRecommended },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Bookmark,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        },
                                        label = {
                                            Text(
                                                if (!learnerLevel.isNullOrBlank()) "Gợi ý ($learnerLevel)" else "Gợi ý"
                                            )
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = AilangPalette.Mint,
                                            selectedLabelColor = Color.White,
                                            selectedLeadingIconColor = Color.White,
                                            containerColor = AilangPalette.MintBg,
                                            labelColor = AilangPalette.MintInk,
                                        ),
                                        border = null,
                                    )
                                }
                            }
                            items(orderedSkills) { skill ->
                                FilterChip(
                                    selected = uiState.selectedSkill == skill,
                                    onClick = {
                                        onlyRecommended = false
                                        onSelectSkill(skill)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = skillIcon(skill),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                    label = { Text(skillLabel(skill)) },
                                    shape = RoundedCornerShape(999.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AilangPalette.Cobalt,
                                        selectedLabelColor = Color.White,
                                        selectedLeadingIconColor = Color.White,
                                        containerColor = AilangPalette.PureWhite,
                                    ),
                                    border = null,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = uiState.selectedTier == null,
                                    onClick = { onSelectTier(null) },
                                    label = { Text("Tất cả độ khó") },
                                    shape = RoundedCornerShape(999.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AilangPalette.SkyBlue,
                                        selectedLabelColor = Color.White,
                                        containerColor = AilangPalette.PureWhite,
                                    ),
                                    border = null,
                                )
                            }
                            items(DifficultyTier.entries) { tier ->
                                FilterChip(
                                    selected = uiState.selectedTier == tier,
                                    onClick = { onSelectTier(tier) },
                                    label = { Text("${tier.label} (${tier.rangeLabel})") },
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

                        Spacer(modifier = Modifier.height(10.dp))

                        if (visibleAssignments.isEmpty() && !uiState.isRefreshing) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Không có bài tập nào phù hợp", color = AilangPalette.MutedSlate)
                            }
                        } else {
                            LazyColumn(
                                state = assignmentsListState,
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (uiState.selectedSkill == null && !onlyRecommended) {
                                    orderedSkills.forEach { skillSection ->
                                        val groupItems = visibleAssignments.filter { it.skillType == skillSection }
                                        if (groupItems.isNotEmpty()) {
                                            item(key = "header_${skillSection.name}") {
                                                val (secBg, secFg) = skillColors(skillSection)
                                                SectionHeader(
                                                    title = skillLabel(skillSection),
                                                    subtitle = "${groupItems.size} bài tập",
                                                    icon = skillIcon(skillSection),
                                                    accentColor = secFg,
                                                    accentBg = secBg,
                                                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                                                )
                                            }
                                            items(groupItems, key = { it.assignmentId }) { assignment ->
                                                AssignmentItemCard(
                                                    assignment = assignment,
                                                    isRecommended = assignment.assignmentId in recommendedAssignmentIds,
                                                    onClick = { onSelectAssignment(assignment) },
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    items(visibleAssignments, key = { it.assignmentId }) { assignment ->
                                        AssignmentItemCard(
                                            assignment = assignment,
                                            isRecommended = assignment.assignmentId in recommendedAssignmentIds,
                                            onClick = { onSelectAssignment(assignment) },
                                        )
                                    }
                                }
                                item { Spacer(modifier = Modifier.height(12.dp)) }
                            }
                        }
                    }
                    } else {
                        LazyColumn(
                            state = submissionsListState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (uiState.submissions.isEmpty()) {
                                item {
                                    SoftCard {
                                        Text(
                                            text = "Chưa có bài nộp nào",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = AilangPalette.SlateInk,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Hãy chọn một bài tập để AI chấm tự động.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AilangPalette.MutedSlate,
                                        )
                                    }
                                }
                            } else {
                                items(uiState.submissions, key = { it.submissionId }) { sub ->
                                    SubmissionResultCard(
                                        submission = sub,
                                        assignmentTitle = assignmentTitles[sub.assignmentId],
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssignmentWorkspace(
    assignment: Assignment,
    uiState: AssignmentsUiState,
    onBack: () -> Unit,
    onPlayPromptAudio: (Assignment, Boolean) -> Unit,
    onTogglePlayRecording: () -> Unit,
    onStartOrStopSpeaking: () -> Unit,
    onSubmitAnswer: (assignmentId: String, answer: String) -> Unit,
) {
    var answerText by rememberSaveable(assignment.assignmentId) { mutableStateOf("") }
    var useTextFallbackForSpeaking by remember(assignment.assignmentId) { mutableStateOf(false) }
    val (skillBg, skillFg) = skillColors(assignment.skillType)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AilangPalette.PearlCanvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(AilangPalette.PureWhite),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Quay lại",
                    tint = AilangPalette.SlateInk,
                    modifier = Modifier.size(20.dp),
                )
            }
            SoftPill(text = skillLabel(assignment.skillType), backgroundColor = skillBg, textColor = skillFg)
            val (tBg, tFg) = tierColors(assignment.difficultyTier)
            SoftPill(
                text = "${assignment.difficultyTier.label} • ${assignment.difficultyLevel}",
                backgroundColor = tBg,
                textColor = tFg,
            )
            Spacer(modifier = Modifier.weight(1f))
            if (assignment.skillType == SkillType.SPEAKING) {
                IconButton(
                    onClick = { onPlayPromptAudio(assignment, false) },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(AilangPalette.SoftCobaltBg),
                ) {
                    Icon(
                        imageVector = if (uiState.isPlayingAudio) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = "Nghe mẫu",
                        tint = AilangPalette.Cobalt,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = { onPlayPromptAudio(assignment, true) },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(AilangPalette.SoftMist),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SlowMotionVideo,
                        contentDescription = "Nghe chậm 0.75x",
                        tint = AilangPalette.MutedSlate,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        SoftCard {
            SectionHeader(
                title = "Đề bài",
                icon = Icons.Rounded.Description,
                accentColor = skillFg,
                accentBg = skillBg,
            )
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = AilangPalette.DividerLine)
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = assignment.title,
                style = MaterialTheme.typography.titleMedium,
                color = AilangPalette.SlateInk,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = assignment.contentPrompt,
                style = MaterialTheme.typography.bodyMedium,
                color = AilangPalette.MutedSlate,
            )
        }

        if (assignment.skillType == SkillType.LISTENING) {
            Spacer(modifier = Modifier.height(14.dp))
            SoftCard {
                SectionHeader(
                    title = "Khu vực luyện nghe",
                    icon = Icons.Rounded.Headphones,
                    accentColor = AilangPalette.TealInk,
                    accentBg = AilangPalette.TealBg,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .clickable { onPlayPromptAudio(assignment, false) },
                            shape = CircleShape,
                            color = Color.Transparent,
                            shadowElevation = 5.dp,
                        ) {
                            Box(
                                modifier = Modifier.background(
                                    Brush.linearGradient(listOf(AilangPalette.Cobalt, AilangPalette.SkyBlue))
                                ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (uiState.isPlayingAudio) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = "Nghe bài",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onPlayPromptAudio(assignment, true) },
                            shape = RoundedCornerShape(999.dp),
                            color = AilangPalette.SoftMist,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SlowMotionVideo,
                                    contentDescription = "Nghe chậm",
                                    tint = AilangPalette.SlateInk,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "0.75x",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AilangPalette.SlateInk,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    FluidWaveform(
                        amplitude = if (uiState.isPlayingAudio) 0.72f else 0f,
                        isActive = uiState.isPlayingAudio,
                        barColor = AilangPalette.Teal,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (uiState.isPlayingAudio) "Đang phát giọng Mỹ..." else "Chạm để nghe câu mẫu",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (uiState.isPlayingAudio) AilangPalette.TealInk else AilangPalette.MutedSlate,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (assignment.skillType == SkillType.SPEAKING && !useTextFallbackForSpeaking) {
            SoftCard {
                SectionHeader(
                    title = "Khu vực ghi âm & chấm phát âm",
                    icon = Icons.Rounded.Mic,
                    accentColor = AilangPalette.Cobalt,
                    accentBg = AilangPalette.SoftCobaltBg,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PulsingMicButton(
                        isRecording = uiState.isRecordingSpeaking,
                        isWaiting = uiState.isWaitingSpeakingResult,
                        amplitude = uiState.speakingAmplitude,
                        onClick = onStartOrStopSpeaking,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FluidWaveform(
                        amplitude = uiState.speakingAmplitude,
                        isActive = uiState.isRecordingSpeaking,
                        barColor = if (uiState.isRecordingSpeaking) AilangPalette.Coral else AilangPalette.Cobalt,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = when {
                            uiState.isRecordingSpeaking -> "Đang ghi âm (tự dừng sau 1.5s im lặng / 3s nếu không nói)..."
                            uiState.isWaitingSpeakingResult -> "Đang chấm phát âm..."
                            else -> "Chạm để ghi âm & nộp bài"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (uiState.isRecordingSpeaking) AilangPalette.CoralInk else AilangPalette.MutedSlate,
                    )

                    AnimatedVisibility(visible = uiState.hasRecordedAudio && !uiState.isRecordingSpeaking) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onTogglePlayRecording,
                                shape = RoundedCornerShape(999.dp),
                            ) {
                                Icon(
                                    imageVector = if (uiState.isPlayingRecording) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = "Nghe lại giọng nói",
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (uiState.isPlayingRecording) "Dừng phát" else "Nghe lại giọng của bạn",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = uiState.speakingPartial.isNotBlank()) {
                        Text(
                            text = "\"${uiState.speakingPartial}\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = AilangPalette.SkyInk,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }

                AnimatedVisibility(
                    visible = uiState.speakingResult != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    uiState.speakingResult?.let { res ->
                        Column {
                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = AilangPalette.DividerLine)
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                AnimatedScoreRing(score = res.scores.overall)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "Accuracy ${"%.0f".format(res.scores.accuracy)} • Fluency ${"%.0f".format(res.scores.fluency)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = AilangPalette.SlateInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Completeness ${"%.0f".format(res.scores.completeness)} • Prosody ${"%.0f".format(res.scores.prosody)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = AilangPalette.MutedSlate,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    SoftPill(
                                        text = if (res.scores.overall <= 15.0) "Cần thử lại" else "Đã gửi Giảng viên duyệt",
                                        backgroundColor = if (res.scores.overall <= 15.0) AilangPalette.CoralBg else AilangPalette.SoftSkyBg,
                                        textColor = if (res.scores.overall <= 15.0) AilangPalette.CoralInk else AilangPalette.SkyInk,
                                    )
                                }
                            }
                            if (res.transcript.isNotBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "AI nghe được: \"${res.transcript}\"",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AilangPalette.SkyInk,
                                )
                            }
                            res.feedbackNote?.takeIf { it.isNotBlank() }?.let { note ->
                                Spacer(modifier = Modifier.height(6.dp))
                                SoftPill(
                                    text = note,
                                    backgroundColor = if (res.scores.overall <= 15.0) AilangPalette.AmberBg else AilangPalette.SoftMist,
                                    textColor = if (res.scores.overall <= 15.0) AilangPalette.AmberInk else AilangPalette.SlateInk,
                                )
                            }
                            if (res.phonemes.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                InteractivePhonemeRow(phonemes = res.phonemes)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                    onClick = { useTextFallbackForSpeaking = true },
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("Nhập chữ (ngoại tuyến)", style = MaterialTheme.typography.labelSmall, color = AilangPalette.MutedSlate)
                }
            }
        } else {
            SoftCard {
                val writingWordCount = remember(answerText, assignment.skillType) {
                    if (assignment.skillType == SkillType.WRITING) {
                        Regex("[A-Za-z']+").findAll(answerText).count()
                    } else {
                        0
                    }
                }
                val wordCountPill: (@Composable () -> Unit)? =
                    if (assignment.skillType == SkillType.WRITING) {
                        {
                            SoftPill(
                                text = "$writingWordCount từ",
                                backgroundColor = AilangPalette.SoftMist,
                                textColor = AilangPalette.MutedSlate,
                            )
                        }
                    } else {
                        null
                    }

                SectionHeader(
                    title = "Bài làm của bạn",
                    icon = Icons.Rounded.EditNote,
                    accentColor = skillFg,
                    accentBg = skillBg,
                    trailing = wordCountPill,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = answerText,
                    onValueChange = { answerText = it },
                    label = { Text("Câu trả lời") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = if (assignment.skillType == SkillType.WRITING) 5 else 2,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AilangPalette.Cobalt,
                        unfocusedBorderColor = AilangPalette.SoftBorder,
                    ),
                )
                Spacer(modifier = Modifier.height(14.dp))
                BouncyPrimaryButton(
                    text = "Nộp bài",
                    enabled = answerText.isNotBlank() && !uiState.isSubmitting,
                    isLoading = uiState.isSubmitting,
                    onClick = {
                        onSubmitAnswer(assignment.assignmentId, answerText)
                        answerText = ""
                    },
                )
            }
        }
    }
}

@Composable
private fun SegmentPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "segment_pill_scale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) AilangPalette.PureWhite else Color.Transparent,
        animationSpec = tween(200),
        label = "segment_pill_bg",
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) AilangPalette.Cobalt else AilangPalette.MutedSlate,
        animationSpec = tween(200),
        label = "segment_pill_fg",
    )

    Surface(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(11.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = RoundedCornerShape(11.dp),
        color = bgColor,
        shadowElevation = if (selected) 2.dp else 0.dp,
    ) {
        Box(
            modifier = Modifier.padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fgColor,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssignmentItemCard(
    assignment: Assignment,
    isRecommended: Boolean,
    onClick: () -> Unit,
) {
    val (bg, fg) = skillColors(assignment.skillType)
    val (tierBg, tierFg) = tierColors(assignment.difficultyTier)
    SoftCard(
        padding = 14.dp,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(bg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = skillIcon(assignment.skillType),
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(21.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (isRecommended) {
                        SoftPill(
                            text = "Gợi ý",
                            backgroundColor = AilangPalette.MintBg,
                            textColor = AilangPalette.MintInk,
                        )
                    }
                    SoftPill(
                        text = "${assignment.difficultyTier.label} • ${assignment.difficultyLevel}",
                        backgroundColor = tierBg,
                        textColor = tierFg,
                    )
                    SoftPill(
                        text = assignment.exerciseType,
                        backgroundColor = AilangPalette.SoftMist,
                        textColor = AilangPalette.MutedSlate,
                    )
                    assignment.tags.take(3).forEach { tag ->
                        SoftPill(
                            text = "#$tag",
                            backgroundColor = bg.copy(alpha = 0.75f),
                            textColor = fg,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = assignment.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = AilangPalette.SlateInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = assignment.contentPrompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = AilangPalette.MutedSlate,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Mở bài tập",
                tint = AilangPalette.MutedSlate,
            )
        }
    }
}

private fun skillLabel(skill: SkillType): String = when (skill) {
    SkillType.SPEAKING -> "Speaking"
    SkillType.LISTENING -> "Listening"
    SkillType.READING -> "Reading"
    SkillType.WRITING -> "Writing"
}

private fun skillIcon(skill: SkillType): ImageVector = when (skill) {
    SkillType.SPEAKING -> Icons.Rounded.Mic
    SkillType.LISTENING -> Icons.Rounded.Headphones
    SkillType.READING -> Icons.AutoMirrored.Rounded.MenuBook
    SkillType.WRITING -> Icons.Rounded.EditNote
}

@Composable
private fun skillColors(skill: SkillType): Pair<Color, Color> = when (skill) {
    SkillType.SPEAKING -> AilangPalette.SoftCobaltBg to AilangPalette.Cobalt
    SkillType.LISTENING -> AilangPalette.TealBg to AilangPalette.TealInk
    SkillType.READING -> AilangPalette.IndigoBg to AilangPalette.IndigoInk
    SkillType.WRITING -> AilangPalette.AmberBg to AilangPalette.AmberInk
}

@Composable
private fun tierColors(tier: DifficultyTier): Pair<Color, Color> = when (tier) {
    DifficultyTier.EASY -> AilangPalette.MintBg to AilangPalette.MintInk
    DifficultyTier.NORMAL -> AilangPalette.SoftCobaltBg to AilangPalette.Cobalt
    DifficultyTier.HARD -> AilangPalette.CoralBg to AilangPalette.CoralInk
}
