package com.dnc.ailang.presentation.assignments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dnc.ailang.domain.model.SkillType

@Composable
fun AssignmentsScreen(viewModel: AssignmentsViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    var answerText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Bài tập 4 Kỹ năng", style = MaterialTheme.typography.titleLarge)
            OutlinedButton(onClick = { viewModel.refreshAll() }) {
                Text("Làm mới")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = uiState.selectedSkill == null,
                    onClick = { viewModel.selectSkill(null) },
                    label = { Text("Tất cả") },
                )
            }
            items(SkillType.entries) { skill ->
                FilterChip(
                    selected = uiState.selectedSkill == skill,
                    onClick = { viewModel.selectSkill(skill) },
                    label = { Text(skill.name) },
                )
            }
        }

        uiState.statusMessage?.let { msg ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(msg, color = MaterialTheme.colorScheme.secondary)
        }

        uiState.selectedAssignment?.let { selected ->
            Spacer(modifier = Modifier.height(12.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("[${selected.skillType}] ${selected.title}", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(selected.contentPrompt)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = answerText,
                        onValueChange = { answerText = it },
                        label = { Text("Câu trả lời của bạn") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            viewModel.submitAnswer(selected.assignmentId, answerText)
                            answerText = ""
                        }) {
                            Text("Nộp bài")
                        }
                        OutlinedButton(onClick = { viewModel.selectAssignment(null) }) {
                            Text("Hủy")
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(uiState.assignments, key = { it.assignmentId }) { assignment ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            "[${assignment.skillType}] ${assignment.title}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(assignment.contentPrompt, style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(onClick = { viewModel.selectAssignment(assignment) }) {
                            Text("Làm bài")
                        }
                    }
                }
            }

            if (uiState.submissions.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Lịch sử nộp bài & Co-Grading", style = MaterialTheme.typography.titleMedium)
                }
                items(uiState.submissions, key = { it.submissionId }) { sub ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Trạng thái: ${sub.status}", style = MaterialTheme.typography.labelMedium)
                            Text("AI Score: ${sub.aiScore ?: "Đang chấm"} | Final: ${sub.finalScore ?: "Chờ GV"}")
                            sub.lecturerFeedback?.let { fb ->
                                Text("Nhận xét GV: $fb", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
