package com.dnc.ailang.presentation.assignments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.usecase.SubmitAssignmentUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AssignmentsUiState(
    val selectedSkill: SkillType? = null,
    val assignments: List<Assignment> = emptyList(),
    val submissions: List<Submission> = emptyList(),
    val selectedAssignment: Assignment? = null,
    val statusMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class AssignmentsViewModel(
    private val submitAssignmentUseCase: SubmitAssignmentUseCase,
) : ViewModel() {

    private val selectedSkillFlow = MutableStateFlow<SkillType?>(null)
    private val _uiState = MutableStateFlow(AssignmentsUiState())
    val uiState: StateFlow<AssignmentsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            selectedSkillFlow
                .flatMapLatest { skill -> submitAssignmentUseCase.observeAssignments(skill) }
                .collect { list ->
                    _uiState.update { it.copy(assignments = list) }
                }
        }
        viewModelScope.launch {
            submitAssignmentUseCase.observeSubmissions().collect { subs ->
                _uiState.update { it.copy(submissions = subs) }
            }
        }
        refreshAll()
    }

    fun selectSkill(skill: SkillType?) {
        selectedSkillFlow.value = skill
        _uiState.update { it.copy(selectedSkill = skill) }
    }

    fun selectAssignment(assignment: Assignment?) {
        _uiState.update { it.copy(selectedAssignment = assignment) }
    }

    fun refreshAll() {
        viewModelScope.launch {
            submitAssignmentUseCase.refresh(selectedSkillFlow.value)
            submitAssignmentUseCase.refreshSubmissions()
        }
    }

    fun submitAnswer(assignmentId: String, answer: String) {
        if (answer.isBlank()) return
        viewModelScope.launch {
            val res = submitAssignmentUseCase(assignmentId, answer.trim())
            res.onSuccess {
                _uiState.update {
                    it.copy(
                        selectedAssignment = null,
                        statusMessage = "Đã nộp bài! AI đang chấm điểm bất đồng bộ.",
                    )
                }
                submitAssignmentUseCase.refreshSubmissions()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message) }
            }
        }
    }
}
