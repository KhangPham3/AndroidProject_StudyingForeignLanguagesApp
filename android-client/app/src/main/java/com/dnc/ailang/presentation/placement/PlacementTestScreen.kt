package com.dnc.ailang.presentation.placement

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dnc.ailang.data.audio.UiHapticStyle
import com.dnc.ailang.data.audio.UiSoundCue
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.PlacementQuestion
import com.dnc.ailang.domain.model.PlacementResult
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.presentation.components.AnimatedScoreRing
import com.dnc.ailang.presentation.components.BouncyPrimaryButton
import com.dnc.ailang.presentation.components.SectionHeader
import com.dnc.ailang.presentation.components.SoftCard
import com.dnc.ailang.presentation.components.SoftPill
import com.dnc.ailang.presentation.theme.AilangPalette
import com.dnc.ailang.presentation.theme.LocalUiSoundManager

@Composable
fun PlacementTestScreen(
    viewModel: PlacementViewModel,
    onOpenAssignment: (Assignment) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    val soundManager = LocalUiSoundManager.current
    var wasSubmitting by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.isSubmitting, uiState.latestResult?.submissionId) {
        if (wasSubmitting && !uiState.isSubmitting && uiState.latestResult != null && uiState.errorMessage.isNullOrBlank()) {
            soundManager?.play(UiSoundCue.SUCCESS)
            soundManager?.vibrate(UiHapticStyle.SUCCESS)
        }
        wasSubmitting = uiState.isSubmitting
    }

    BackHandler(enabled = uiState.isTakingTest && !uiState.isSubmitting) {
        viewModel.cancelTest()
    }

    AnimatedContent(
        targetState = uiState.isTakingTest,
        transitionSpec = {
            (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { if (targetState) it / 4 else -it / 4 } +
                fadeIn(tween(220)))
                .togetherWith(
                    slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { if (targetState) -it / 5 else it / 5 } +
                        fadeOut(tween(180))
                )
        },
        label = "placement_mode_transition",
    ) { takingTest ->
        if (takingTest) {
            PlacementRunner(
                uiState = uiState,
                onSelectAnswer = viewModel::selectAnswer,
                onGoToQuestion = viewModel::goToQuestion,
                onSubmit = viewModel::submitTest,
                onCancel = viewModel::cancelTest,
            )
        } else {
            PlacementOverview(
                uiState = uiState,
                onRefresh = viewModel::loadLatestResult,
                onStartTest = viewModel::startTest,
                onOpenAssignment = onOpenAssignment,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlacementOverview(
    uiState: PlacementUiState,
    onRefresh: () -> Unit,
    onStartTest: () -> Unit,
    onOpenAssignment: (Assignment) -> Unit,
) {
    var showAnswerReview by remember(uiState.latestResult?.submissionId) { mutableStateOf(false) }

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

        AnimatedVisibility(visible = !uiState.statusMessage.isNullOrBlank()) {
            uiState.statusMessage?.let { msg ->
                SoftPill(
                    text = msg,
                    backgroundColor = AilangPalette.MintBg,
                    textColor = AilangPalette.MintInk,
                )
            }
        }

        AnimatedVisibility(visible = !uiState.errorMessage.isNullOrBlank()) {
            uiState.errorMessage?.let { err ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AilangPalette.CoralBg)
                        .padding(10.dp),
                ) {
                    Text(text = err, color = AilangPalette.CoralInk, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        val result = uiState.latestResult
        if (result == null) {
            SoftCard {
                SectionHeader(
                    title = "Bài kiểm tra phân loại trình độ",
                    subtitle = "12 câu hỏi trắc nghiệm 4 kỹ năng (A1 → C2)",
                    icon = Icons.Rounded.Quiz,
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = AilangPalette.DividerLine)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Hệ thống AI sẽ chấm điểm theo trọng số CEFR, phân tích câu đúng/sai, định vị trình độ của bạn và gợi ý lộ trình bài tập phù hợp (Giảng viên có thể tinh chỉnh thêm).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AilangPalette.MutedSlate,
                )
                Spacer(modifier = Modifier.height(16.dp))
                BouncyPrimaryButton(
                    text = "Bắt đầu làm bài test",
                    enabled = !uiState.isLoading && !uiState.isSubmitting,
                    isLoading = uiState.isLoading,
                    onClick = onStartTest,
                )
            }
            return@Column
        }

        // Result Hero Card
        ResultSummaryCard(
            result = result,
            isBusy = uiState.isLoading || uiState.isSubmitting,
            onRefresh = onRefresh,
            onRetake = onStartTest,
        )

        // Skill Breakdown Card
        SoftCard {
            SectionHeader(
                title = "Phân tích theo 4 kỹ năng",
                icon = Icons.Rounded.School,
                accentColor = AilangPalette.SkyBlue,
                accentBg = AilangPalette.SoftSkyBg,
            )
            Spacer(modifier = Modifier.height(12.dp))
            listOf(
                SkillType.LISTENING to "Listening",
                SkillType.READING to "Reading",
                SkillType.WRITING to "Writing",
                SkillType.SPEAKING to "Speaking",
            ).forEach { (skill, label) ->
                val score = result.skillScores[skill.name] ?: 0.0
                val barColor = when {
                    score >= 80.0 -> AilangPalette.Mint
                    score >= 50.0 -> AilangPalette.Cobalt
                    else -> AilangPalette.Amber
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = AilangPalette.SlateInk,
                        modifier = Modifier.width(74.dp),
                    )
                    LinearProgressIndicator(
                        progress = { (score / 100.0).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier
                            .weight(1f)
                            .height(7.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = barColor,
                        trackColor = AilangPalette.SoftMist,
                    )
                    Text(
                        text = "${"%.0f".format(score)}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = AilangPalette.SlateInk,
                        modifier = Modifier.width(42.dp),
                    )
                }
            }
        }

        // Recommended Assignments Card
        SoftCard {
            SectionHeader(
                title = "Bài tập gợi ý (${result.effectiveLevel} • ${result.effectiveTier})",
                subtitle = if (!result.lecturerAdjustedLevel.isNullOrBlank()) {
                    "Đã được Giảng viên rà soát & điều chỉnh"
                } else {
                    "AI tự động đề xuất dựa trên kết quả test"
                },
                icon = Icons.Rounded.School,
                accentColor = AilangPalette.MintInk,
                accentBg = AilangPalette.MintBg,
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (result.recommendedAssignments.isEmpty()) {
                Text(
                    text = "Chưa có bài tập gợi ý. Chạm tab Bài tập để xem toàn bộ danh sách.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AilangPalette.MutedSlate,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    result.recommendedAssignments.forEach { assignment ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(AilangPalette.PearlCanvas)
                                .clickable { onOpenAssignment(assignment) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    SoftPill(
                                        text = assignment.skillType.name,
                                        backgroundColor = AilangPalette.SoftCobaltBg,
                                        textColor = AilangPalette.Cobalt,
                                    )
                                    SoftPill(
                                        text = "${assignment.difficultyTier.label} • ${assignment.difficultyLevel}",
                                        backgroundColor = AilangPalette.MintBg,
                                        textColor = AilangPalette.MintInk,
                                    )
                                    SoftPill(
                                        text = assignment.exerciseType,
                                        backgroundColor = AilangPalette.SoftMist,
                                        textColor = AilangPalette.MutedSlate,
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = assignment.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = AilangPalette.SlateInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Làm bài",
                                tint = AilangPalette.Cobalt,
                            )
                        }
                    }
                }
            }
        }

        // Expandable Question-by-Question Review
        SoftCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAnswerReview = !showAnswerReview },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SectionHeader(
                    title = "Chi tiết câu đúng / sai (${result.correctCount}/${result.totalQuestions})",
                    icon = Icons.Rounded.CheckCircle,
                    accentColor = AilangPalette.Cobalt,
                    accentBg = AilangPalette.SoftCobaltBg,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (showAnswerReview) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Xem chi tiết",
                    tint = AilangPalette.MutedSlate,
                )
            }

            AnimatedVisibility(
                visible = showAnswerReview,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(color = AilangPalette.DividerLine)
                    result.questionResults.forEachIndexed { idx, qr ->
                        val bg = if (qr.isCorrect) AilangPalette.MintBg else AilangPalette.CoralBg
                        val fg = if (qr.isCorrect) AilangPalette.MintInk else AilangPalette.CoralInk
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bg.copy(alpha = 0.65f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = if (qr.isCorrect) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                                    contentDescription = null,
                                    tint = fg,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = "Câu ${idx + 1} • ${qr.skillType.name} (${qr.cefrLevel})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = fg,
                                )
                            }
                            Text(
                                text = qr.prompt,
                                style = MaterialTheme.typography.bodySmall,
                                color = AilangPalette.SlateInk,
                            )
                            val chosenText = qr.selectedIndex?.let { qr.options.getOrNull(it) } ?: "Chưa chọn"
                            val correctText = qr.options.getOrNull(qr.correctIndex) ?: ""
                            if (!qr.isCorrect) {
                                Text(
                                    text = "Bạn chọn: $chosenText",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AilangPalette.CoralInk,
                                )
                            }
                            Text(
                                text = "Đáp án đúng: $correctText",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = AilangPalette.MintInk,
                            )
                            Text(
                                text = "Giải thích: ${qr.explanation}",
                                style = MaterialTheme.typography.bodySmall,
                                color = AilangPalette.MutedSlate,
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultSummaryCard(
    result: PlacementResult,
    isBusy: Boolean,
    onRefresh: () -> Unit,
    onRetake: () -> Unit,
) {
    SoftCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SectionHeader(
                title = "Kết quả phân loại trình độ",
                icon = Icons.Rounded.Quiz,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(AilangPalette.SoftMist),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Cập nhật",
                    tint = AilangPalette.Cobalt,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AnimatedScoreRing(score = result.scorePercent, size = 94.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SoftPill(
                        text = "Level ${result.effectiveLevel} • ${result.effectiveTier}",
                        backgroundColor = AilangPalette.SoftCobaltBg,
                        textColor = AilangPalette.Cobalt,
                    )
                    if (!result.lecturerAdjustedLevel.isNullOrBlank()) {
                        SoftPill(
                            text = "GV điều chỉnh",
                            backgroundColor = AilangPalette.AmberBg,
                            textColor = AilangPalette.AmberInk,
                        )
                    } else {
                        SoftPill(
                            text = "AI phân loại",
                            backgroundColor = AilangPalette.MintBg,
                            textColor = AilangPalette.MintInk,
                        )
                    }
                }
                Text(
                    text = "Đúng ${result.correctCount}/${result.totalQuestions} câu • AI gợi ý: ${result.aiRecommendedLevel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AilangPalette.SlateInk,
                )
                if (!result.lecturerNote.isNullOrBlank()) {
                    Text(
                        text = "Nhận xét GV: ${result.lecturerNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = AilangPalette.AmberInk,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        OutlinedButton(
            onClick = onRetake,
            enabled = !isBusy,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Làm lại bài kiểm tra trình độ", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PlacementRunner(
    uiState: PlacementUiState,
    onSelectAnswer: (questionId: String, optionIndex: Int) -> Unit,
    onGoToQuestion: (Int) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    val questions = uiState.questions
    val currentIdx = uiState.currentQuestionIndex.coerceIn(0, (questions.size - 1).coerceAtLeast(0))
    val question: PlacementQuestion? = questions.getOrNull(currentIdx)
    val answeredCount = uiState.selectedAnswers.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AilangPalette.PearlCanvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SoftCard(padding = 14.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Câu ${currentIdx + 1} / ${questions.size} (Đã chọn $answeredCount)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = AilangPalette.Cobalt,
                )
                TextButton(onClick = onCancel, enabled = !uiState.isSubmitting) {
                    Text("Thoát", color = AilangPalette.MutedSlate)
                }
            }
            LinearProgressIndicator(
                progress = { if (questions.isNotEmpty()) (currentIdx + 1f) / questions.size else 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = AilangPalette.Cobalt,
                trackColor = AilangPalette.SoftMist,
            )
        }

        AnimatedVisibility(visible = !uiState.errorMessage.isNullOrBlank()) {
            uiState.errorMessage?.let { err ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AilangPalette.CoralBg)
                        .padding(10.dp),
                ) {
                    Text(text = err, color = AilangPalette.CoralInk, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (question != null) {
            val selectedOpt = uiState.selectedAnswers[question.questionId]
            SoftCard {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SoftPill(
                        text = question.skillType.name,
                        backgroundColor = AilangPalette.SoftCobaltBg,
                        textColor = AilangPalette.Cobalt,
                    )
                    SoftPill(
                        text = "CEFR ${question.cefrLevel}",
                        backgroundColor = AilangPalette.SoftSkyBg,
                        textColor = AilangPalette.SkyInk,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = question.prompt,
                    style = MaterialTheme.typography.titleMedium,
                    color = AilangPalette.SlateInk,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    question.options.forEachIndexed { optIdx, optText ->
                        val isChosen = selectedOpt == optIdx
                        val bg by animateColorAsState(
                            targetValue = if (isChosen) AilangPalette.SoftCobaltBg else AilangPalette.PearlCanvas,
                            animationSpec = tween(180),
                            label = "opt_bg",
                        )
                        val borderColor by animateColorAsState(
                            targetValue = if (isChosen) AilangPalette.Cobalt else AilangPalette.SoftBorder,
                            animationSpec = tween(180),
                            label = "opt_border",
                        )
                        val letter = ('A' + optIdx).toString()
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectAnswer(question.questionId, optIdx) },
                            shape = RoundedCornerShape(14.dp),
                            color = bg,
                            border = BorderStroke(if (isChosen) 1.5.dp else 1.dp, borderColor),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(if (isChosen) AilangPalette.Cobalt else AilangPalette.PureWhite),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = letter,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isChosen) Color.White else AilangPalette.MutedSlate,
                                    )
                                }
                                Text(
                                    text = optText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AilangPalette.SlateInk,
                                    fontWeight = if (isChosen) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (currentIdx > 0) {
                    OutlinedButton(
                        onClick = { onGoToQuestion(currentIdx - 1) },
                        enabled = !uiState.isSubmitting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Câu trước")
                    }
                }
                if (currentIdx < questions.size - 1) {
                    BouncyPrimaryButton(
                        text = "Câu tiếp theo",
                        enabled = !uiState.isSubmitting,
                        onClick = { onGoToQuestion(currentIdx + 1) },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    BouncyPrimaryButton(
                        text = "Nộp bài & Chấm AI",
                        enabled = !uiState.isSubmitting,
                        isLoading = uiState.isSubmitting,
                        onClick = onSubmit,
                        gradientColors = listOf(AilangPalette.Mint, AilangPalette.Teal),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
