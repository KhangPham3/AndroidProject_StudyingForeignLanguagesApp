package com.dnc.ailang.presentation.study

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dnc.ailang.data.audio.UiHapticStyle
import com.dnc.ailang.data.audio.UiSoundCue
import com.dnc.ailang.domain.model.DifficultyTier
import com.dnc.ailang.domain.model.ReviewRating
import com.dnc.ailang.presentation.components.AnimatedScoreRing
import com.dnc.ailang.presentation.components.BouncyPillButton
import com.dnc.ailang.presentation.components.FluidWaveform
import com.dnc.ailang.presentation.components.InteractivePhonemeRow
import com.dnc.ailang.presentation.components.PulsingMicButton
import com.dnc.ailang.presentation.components.SoftCard
import com.dnc.ailang.presentation.components.SoftPill
import com.dnc.ailang.presentation.theme.AilangPalette
import com.dnc.ailang.presentation.theme.EditorialSerif
import com.dnc.ailang.presentation.theme.IpaFontFamily
import com.dnc.ailang.presentation.theme.LocalUiSoundManager

@Composable
fun DailyStudyScreen(
    viewModel: StudyViewModel,
    onRequestAudioPermission: () -> Unit,
    hasAudioPermission: () -> Boolean,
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
    LaunchedEffect(uiState.speechResult) {
        val result = uiState.speechResult ?: return@LaunchedEffect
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
    DailyStudyContent(
        uiState = uiState,
        onRefresh = viewModel::refresh,
        onSelectTier = viewModel::selectTier,
        onPlaySample = { slow ->
            if (uiState.isPlayingTts) viewModel.stopSampleAudio() else viewModel.playSampleAudio(slow)
        },
        onTogglePlayRecording = viewModel::togglePlayRecording,
        onStartOrStopSpeech = {
            if (uiState.isRecordingSpeech) {
                viewModel.stopSpeechPractice()
            } else if (hasAudioPermission()) {
                viewModel.startSpeechPractice()
            } else {
                onRequestAudioPermission()
            }
        },
        onRateCard = viewModel::rateCurrentCard,
    )
}

@Composable
fun DailyStudyContent(
    uiState: StudyUiState,
    onRefresh: () -> Unit,
    onSelectTier: (DifficultyTier?) -> Unit,
    onPlaySample: (slow: Boolean) -> Unit,
    onTogglePlayRecording: () -> Unit,
    onStartOrStopSpeech: () -> Unit,
    onRateCard: (ReviewRating) -> Unit,
) {
    val currentCard = uiState.cards.getOrNull(uiState.currentIndex)
    val totalCards = uiState.cards.size
    val reviewedStates = uiState.allCards.mapNotNull { it.memoryState }
    val reviewedCount = reviewedStates.size
    val avgStability = if (reviewedStates.isNotEmpty()) reviewedStates.map { it.stability }.average() else 0.0
    val cardProgress by animateFloatAsState(
        targetValue = if (totalCards > 0) (uiState.currentIndex + 1).toFloat() / totalCards else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "study_progress",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AilangPalette.PearlCanvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        // Quiet editorial progress strip directly on the warm paper canvas
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (totalCards > 0) "${uiState.currentIndex + 1}/$totalCards" else "0/0",
                style = MaterialTheme.typography.titleSmall,
                color = AilangPalette.SlateInk,
                fontWeight = FontWeight.Bold,
            )
            LinearProgressIndicator(
                progress = { cardProgress },
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = AilangPalette.Cobalt,
                trackColor = AilangPalette.SoftMist,
            )
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(AilangPalette.PureWhite)
                    .border(1.dp, AilangPalette.SoftBorder, CircleShape),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = "Đồng bộ",
                    tint = AilangPalette.SlateInk,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        if (uiState.allCards.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Đã ôn $reviewedCount/${uiState.allCards.size} thẻ  ·  Ổn định TB ${"%.1f".format(avgStability)} ngày",
                style = MaterialTheme.typography.labelSmall,
                color = AilangPalette.MutedSlate,
            )
        }

        if (uiState.isRefreshing) {
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = AilangPalette.Cobalt,
                trackColor = AilangPalette.SoftMist,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                val sel = uiState.selectedTier == null
                FilterChip(
                    selected = sel,
                    onClick = { onSelectTier(null) },
                    label = { Text("Tất cả") },
                    shape = RoundedCornerShape(10.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AilangPalette.Cobalt,
                        selectedLabelColor = Color.White,
                        containerColor = AilangPalette.PureWhite,
                        labelColor = AilangPalette.SlateInk,
                    ),
                    border = if (sel) null else BorderStroke(1.dp, AilangPalette.SoftBorder),
                )
            }
            items(DifficultyTier.entries) { tier ->
                val sel = uiState.selectedTier == tier
                FilterChip(
                    selected = sel,
                    onClick = { onSelectTier(tier) },
                    label = { Text("${tier.label} (${tier.rangeLabel})") },
                    shape = RoundedCornerShape(10.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AilangPalette.Cobalt,
                        selectedLabelColor = Color.White,
                        containerColor = AilangPalette.PureWhite,
                        labelColor = AilangPalette.SlateInk,
                    ),
                    border = if (sel) null else BorderStroke(1.dp, AilangPalette.SoftBorder),
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (currentCard == null) {
            SoftCard {
                when {
                    uiState.isRefreshing && !uiState.hasLoadedOnce -> {
                        Text(
                            text = "Đang tải thẻ học hôm nay...",
                            style = MaterialTheme.typography.headlineSmall,
                            color = AilangPalette.SlateInk,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Vui lòng đợi trong giây lát.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AilangPalette.MutedSlate,
                        )
                    }
                    !uiState.errorMessage.isNullOrBlank() -> {
                        Text(
                            text = "Không thể tải danh sách thẻ",
                            style = MaterialTheme.typography.headlineSmall,
                            color = AilangPalette.CoralInk,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = uiState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = AilangPalette.MutedSlate,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Thử lại")
                        }
                    }
                    else -> {
                        Text(
                            text = "Đã hoàn thành buổi hôm nay",
                            style = MaterialTheme.typography.headlineSmall,
                            color = AilangPalette.SlateInk,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Chạm nút đồng bộ phía trên khi bạn muốn tải thêm thẻ mới.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AilangPalette.MutedSlate,
                        )
                    }
                }
            }
            return@Column
        }

        // Tactile stacked-paper study flashcard
        AnimatedContent(
            targetState = currentCard.item.itemId,
            transitionSpec = {
                (slideInHorizontally(tween(240)) { it / 6 } + fadeIn(tween(240)))
                    .togetherWith(slideOutHorizontally(tween(200)) { -it / 6 } + fadeOut(tween(180)))
            },
            label = "flashcard_transition",
        ) { _ ->
            Box(modifier = Modifier.fillMaxWidth()) {
                // Subtle stacked card edge beneath
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(start = 8.dp, end = 8.dp, top = 8.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(AilangPalette.SoftMist)
                        .border(1.dp, AilangPalette.SoftBorder, RoundedCornerShape(18.dp)),
                )
                SoftCard(
                    modifier = Modifier.padding(bottom = 5.dp),
                    padding = 20.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val tier = DifficultyTier.fromCefr(currentCard.item.difficultyLevel)
                            val (tierBg, tierFg) = when (tier) {
                                DifficultyTier.EASY -> AilangPalette.MintBg to AilangPalette.MintInk
                                DifficultyTier.NORMAL -> AilangPalette.SoftCobaltBg to AilangPalette.Cobalt
                                DifficultyTier.HARD -> AilangPalette.CoralBg to AilangPalette.CoralInk
                            }
                            SoftPill(
                                text = "${tier.label} · ${currentCard.item.difficultyLevel}",
                                backgroundColor = tierBg,
                                textColor = tierFg,
                            )
                            SoftPill(
                                text = currentCard.item.topicTag,
                                backgroundColor = AilangPalette.SoftMist,
                                textColor = AilangPalette.MutedSlate,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(AilangPalette.SoftCobaltBg)
                                    .clickable { onPlaySample(false) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (uiState.isPlayingTts) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = "Nghe mẫu",
                                    tint = AilangPalette.Cobalt,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(AilangPalette.PearlCanvas)
                                    .border(1.dp, AilangPalette.SoftBorder, CircleShape)
                                    .clickable { onPlaySample(true) },
                                contentAlignment = Alignment.Center,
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

                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = currentCard.item.contentText,
                        fontFamily = EditorialSerif,
                        fontSize = 25.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AilangPalette.SlateInk,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = currentCard.item.ipaTranscription,
                        style = MaterialTheme.typography.bodyLarge,
                        fontFamily = IpaFontFamily,
                        color = AilangPalette.SkyInk,
                    )

                    currentCard.memoryState?.let { ms ->
                        Spacer(modifier = Modifier.height(18.dp))
                        HorizontalDivider(color = AilangPalette.DividerLine)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Ổn định %.1f ngày  ·  Độ khó %.1f  ·  Nhớ %.0f%%".format(
                                ms.stability,
                                ms.difficulty,
                                ms.retrievability * 100.0,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = AilangPalette.MutedSlate,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Open Voice Practice Studio directly on the warm paper canvas
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PulsingMicButton(
                isRecording = uiState.isRecordingSpeech,
                isWaiting = uiState.isWaitingResult,
                amplitude = uiState.recordingAmplitude,
                onClick = onStartOrStopSpeech,
            )
            Spacer(modifier = Modifier.height(8.dp))
            FluidWaveform(
                amplitude = uiState.recordingAmplitude,
                isActive = uiState.isRecordingSpeech,
                barColor = if (uiState.isRecordingSpeech) AilangPalette.Coral else AilangPalette.Cobalt,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = when {
                    uiState.isRecordingSpeech -> "Đang nghe — tự dừng sau 1.5s im lặng"
                    uiState.isWaitingResult -> "Đang đối chiếu từng âm vị..."
                    else -> "Chạm để đọc câu mẫu"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (uiState.isRecordingSpeech) AilangPalette.CoralInk else AilangPalette.MutedSlate,
            )

            AnimatedVisibility(visible = uiState.hasRecordedAudio && !uiState.isRecordingSpeech) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onTogglePlayRecording,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AilangPalette.SoftBorder),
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

            AnimatedVisibility(visible = uiState.partialTranscript.isNotBlank()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "\"${uiState.partialTranscript}\"",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = EditorialSerif,
                        color = AilangPalette.SkyInk,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = uiState.speechResult != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            uiState.speechResult?.let { result ->
                Column {
                    Spacer(modifier = Modifier.height(16.dp))
                    SoftCard(padding = 16.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            AnimatedScoreRing(score = result.scores.overall)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MetricChip("Chính xác", result.scores.accuracy, Modifier.weight(1f))
                                    MetricChip("Trôi chảy", result.scores.fluency, Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MetricChip("Đầy đủ", result.scores.completeness, Modifier.weight(1f))
                                    MetricChip("Ngữ điệu", result.scores.prosody, Modifier.weight(1f))
                                }
                            }
                        }

                        if (result.transcript.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Bạn đã đọc: \"${result.transcript}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = AilangPalette.SkyInk,
                            )
                        }
                        result.feedbackNote?.takeIf { it.isNotBlank() }?.let { note ->
                            Spacer(modifier = Modifier.height(6.dp))
                            SoftPill(
                                text = note,
                                backgroundColor = if (result.scores.overall <= 15.0) AilangPalette.CoralBg else AilangPalette.SoftMist,
                                textColor = if (result.scores.overall <= 15.0) AilangPalette.CoralInk else AilangPalette.SlateInk,
                            )
                        }

                        if (result.phonemes.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Chạm vào từng từ để xem âm cần sửa",
                                style = MaterialTheme.typography.labelSmall,
                                color = AilangPalette.MutedSlate,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            InteractivePhonemeRow(phonemes = result.phonemes)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(26.dp))

        // Open FSRS memory rating strip directly on canvas
        Text(
            text = "MỨC ĐỘ GHI NHỚ",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp),
            color = AilangPalette.MutedSlate,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BouncyPillButton(
                label = "Again",
                backgroundColor = AilangPalette.CoralBg,
                textColor = AilangPalette.CoralInk,
                enabled = !uiState.isRating,
                onClick = { onRateCard(ReviewRating.AGAIN) },
                modifier = Modifier.weight(1f),
            )
            BouncyPillButton(
                label = "Hard",
                backgroundColor = AilangPalette.AmberBg,
                textColor = AilangPalette.AmberInk,
                enabled = !uiState.isRating,
                onClick = { onRateCard(ReviewRating.HARD) },
                modifier = Modifier.weight(1f),
            )
            BouncyPillButton(
                label = "Good",
                backgroundColor = AilangPalette.SoftCobaltBg,
                textColor = AilangPalette.Cobalt,
                enabled = !uiState.isRating,
                onClick = { onRateCard(ReviewRating.GOOD) },
                modifier = Modifier.weight(1f),
            )
            BouncyPillButton(
                label = "Easy",
                backgroundColor = AilangPalette.MintBg,
                textColor = AilangPalette.MintInk,
                enabled = !uiState.isRating,
                onClick = { onRateCard(ReviewRating.EASY) },
                modifier = Modifier.weight(1f),
            )
        }

        AnimatedVisibility(visible = !uiState.statusMessage.isNullOrBlank()) {
            uiState.statusMessage?.let { msg ->
                Column {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = AilangPalette.MintInk,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun MetricChip(label: String, value: Double, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(AilangPalette.PearlCanvas)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = AilangPalette.MutedSlate)
        Text(
            text = "%.0f".format(value),
            style = MaterialTheme.typography.titleSmall,
            color = AilangPalette.SlateInk,
            fontWeight = FontWeight.Bold,
        )
    }
}
