package com.dnc.ailang.presentation.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.dnc.ailang.domain.model.PhonemeColor
import com.dnc.ailang.domain.model.ReviewRating

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DailyStudyScreen(
    viewModel: StudyViewModel,
    onRequestAudioPermission: () -> Unit,
    hasAudioPermission: () -> Boolean,
) {
    val uiState by viewModel.uiState.collectAsState()
    val currentCard = uiState.cards.getOrNull(uiState.currentIndex)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Ôn tập FSRS v6 (${uiState.cards.size} thẻ)", style = MaterialTheme.typography.titleLarge)
            OutlinedButton(onClick = { viewModel.refresh() }) {
                Text("Đồng bộ")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (currentCard == null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Bạn đã hoàn thành các thẻ đến hạn hôm nay!", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Nhấn Đồng bộ khi có mạng để tải thẻ mới từ máy chủ.")
                }
            }
        } else {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "${currentCard.item.difficultyLevel} • ${currentCard.item.topicTag}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(currentCard.item.contentText, style = MaterialTheme.typography.headlineSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(currentCard.item.ipaTranscription, style = MaterialTheme.typography.bodyLarge)

                    currentCard.memoryState?.let { ms ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Stability: %.2f ngày | Difficulty: %.2f".format(ms.stability, ms.difficulty),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Real-time Speaking Assessment Section
            Button(
                onClick = {
                    if (uiState.isRecordingSpeech) {
                        viewModel.stopSpeechPractice()
                    } else if (hasAudioPermission()) {
                        viewModel.startSpeechPractice()
                    } else {
                        onRequestAudioPermission()
                    }
                },
                colors = if (uiState.isRecordingSpeech) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (uiState.isRecordingSpeech) "⏹ Dừng & Chấm điểm IPA" else "🎙 Luyện phát âm thời gian thực")
            }

            if (uiState.partialTranscript.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("Đang nhận diện: ${uiState.partialTranscript}")
            }

            uiState.speechResult?.let { result ->
                Spacer(modifier = Modifier.height(12.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Tổng điểm: ${result.scores.overall} (Acc ${result.scores.accuracy} | Flu ${result.scores.fluency})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            result.phonemes.forEach { ph ->
                                val chipColor = when (ph.color) {
                                    PhonemeColor.GREEN -> Color(0xFFDCFCE7)
                                    PhonemeColor.YELLOW -> Color(0xFFFEF3C7)
                                    PhonemeColor.RED -> Color(0xFFFEE2E2)
                                }
                                AssistChip(
                                    onClick = {},
                                    label = { Text("${ph.word} /${ph.expected}/ → /${ph.actual}/") },
                                    colors = AssistChipDefaults.assistChipColors(containerColor = chipColor),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text("Đánh giá ghi nhớ (FSRS v6):", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReviewRating.entries.forEach { rating ->
                    OutlinedButton(
                        onClick = { viewModel.rateCurrentCard(rating) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(rating.label)
                    }
                }
            }
        }

        uiState.statusMessage?.let { msg ->
            Spacer(modifier = Modifier.height(12.dp))
            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        }
    }
}
