package com.dnc.ailang.presentation.assignments

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.model.SubmissionStatus
import com.dnc.ailang.presentation.components.SoftCard
import com.dnc.ailang.presentation.components.SoftPill
import com.dnc.ailang.presentation.theme.AilangPalette
import com.google.gson.JsonParser

@Composable
fun SubmissionResultCard(
    submission: Submission,
    assignmentTitle: String?,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(submission.submissionId) { mutableStateOf(false) }
    val parsedFeedback = remember(submission.aiFeedbackJson) {
        parseFeedbackSummary(submission.aiFeedbackJson)
    }

    val (statusLabel, bg, fg) = when (submission.status) {
        SubmissionStatus.SUBMITTED -> Triple("Chờ AI", AilangPalette.AmberBg, AilangPalette.AmberInk)
        SubmissionStatus.AI_PROCESSED -> Triple("AI đã chấm", AilangPalette.SoftSkyBg, AilangPalette.SkyInk)
        SubmissionStatus.ADMIN_APPROVED -> Triple("Đã duyệt", AilangPalette.MintBg, AilangPalette.MintInk)
    }

    val displayScore = submission.finalScore ?: submission.aiScore

    SoftCard(
        modifier = modifier,
        padding = 14.dp,
        onClick = { expanded = !expanded },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
            ) {
                Text(
                    text = assignmentTitle ?: "Bài nộp #${submission.submissionId.take(6)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = AilangPalette.SlateInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                SoftPill(text = statusLabel, backgroundColor = bg, textColor = fg)
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = displayScore?.let { "%.1f".format(it) } ?: "—",
                    style = MaterialTheme.typography.titleLarge,
                    color = if (submission.finalScore != null) AilangPalette.MintInk else AilangPalette.Cobalt,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (expanded) "Thu gọn" else "Chi tiết",
                    style = MaterialTheme.typography.labelSmall,
                    color = AilangPalette.MutedSlate,
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = AilangPalette.SoftBorder)
                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = submission.studentAnswer,
                    style = MaterialTheme.typography.bodySmall,
                    color = AilangPalette.MutedSlate,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ScoreColumn("Điểm AI", submission.aiScore?.let { "%.1f".format(it) } ?: "—")
                    ScoreColumn("Điểm GV", submission.lecturerScore?.let { "%.1f".format(it) } ?: "Chờ")
                    ScoreColumn("Điểm cuối", submission.finalScore?.let { "%.1f".format(it) } ?: "—")
                    ScoreColumn("Độ lệch", submission.interRaterAgreement?.let { "%.1f".format(it) } ?: "—")
                }

                if (parsedFeedback.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    parsedFeedback.forEach { line ->
                        Text(
                            text = "• $line",
                            style = MaterialTheme.typography.bodySmall,
                            color = AilangPalette.MutedSlate,
                        )
                    }
                }

                submission.lecturerFeedback?.takeIf { it.isNotBlank() }?.let { fb ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AilangPalette.SoftCobaltBg)
                            .padding(10.dp),
                    ) {
                        Text(
                            text = "Giảng viên: $fb",
                            style = MaterialTheme.typography.bodySmall,
                            color = AilangPalette.Cobalt,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreColumn(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = AilangPalette.MutedSlate)
        Text(text = value, style = MaterialTheme.typography.titleSmall, color = AilangPalette.SlateInk)
    }
}

private fun parseFeedbackSummary(rawJson: String): List<String> {
    if (rawJson.isBlank() || rawJson == "{}") return emptyList()
    return runCatching {
        val obj = JsonParser.parseString(rawJson).asJsonObject
        val lines = mutableListOf<String>()
        if (obj.get("method")?.asString == "speech_gop") {
            obj.getAsJsonObject("scores")?.let { sc ->
                lines.add(
                    "Acc %.0f • Flu %.0f • Com %.0f • Pro %.0f".format(
                        sc.get("accuracy").asDouble,
                        sc.get("fluency").asDouble,
                        sc.get("completeness").asDouble,
                        sc.get("prosody").asDouble,
                    )
                )
            }
            return@runCatching lines
        }
        obj.get("similarity_percent")?.takeIf { !it.isJsonNull }?.asDouble?.let { sim ->
            lines.add("Khớp đáp án: %.1f%%".format(sim))
        }
        obj.get("semantic_similarity")?.takeIf { !it.isJsonNull }?.asDouble?.let { sem ->
            lines.add("Ngữ nghĩa: %.2f".format(sem))
        }
        obj.getAsJsonArray("grammar_issues")?.let { issues ->
            if (issues.size() > 0) lines.add("${issues.size()} góp ý ngữ pháp")
        }
        lines
    }.getOrDefault(emptyList())
}
