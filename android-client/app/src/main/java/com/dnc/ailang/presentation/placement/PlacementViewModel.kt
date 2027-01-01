package com.dnc.ailang.presentation.placement

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dnc.ailang.domain.model.PlacementQuestion
import com.dnc.ailang.domain.model.PlacementResult
import com.dnc.ailang.domain.repository.PlacementRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlacementUiState(
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val isTakingTest: Boolean = false,
    val questions: List<PlacementQuestion> = emptyList(),
    val currentQuestionIndex: Int = 0,
    val selectedAnswers: Map<String, Int> = emptyMap(),
    val latestResult: PlacementResult? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

class PlacementViewModel(
    private val placementRepository: PlacementRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlacementUiState())
    val uiState: StateFlow<PlacementUiState> = _uiState.asStateFlow()

    init {
        loadLatestResult()
    }

    fun loadLatestResult() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val res = placementRepository.getMyLatestPlacement()
            res.onSuccess { result ->
                _uiState.update { it.copy(isLoading = false, latestResult = result) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun startTest() {
        if (_uiState.value.isLoading || _uiState.value.isSubmitting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            val res = placementRepository.getPlacementTest()
            res.onSuccess { list ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isTakingTest = true,
                        questions = list,
                        currentQuestionIndex = 0,
                        selectedAnswers = emptyMap(),
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun cancelTest() {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(isTakingTest = false, currentQuestionIndex = 0) }
    }

    fun selectAnswer(questionId: String, optionIndex: Int) {
        _uiState.update { state ->
            state.copy(selectedAnswers = state.selectedAnswers + (questionId to optionIndex))
        }
    }

    fun goToQuestion(index: Int) {
        _uiState.update { state ->
            val maxIdx = (state.questions.size - 1).coerceAtLeast(0)
            state.copy(currentQuestionIndex = index.coerceIn(0, maxIdx))
        }
    }

    fun submitTest() {
        val state = _uiState.value
        if (state.isSubmitting || state.questions.isEmpty()) return
        if (state.selectedAnswers.size < state.questions.size) {
            _uiState.update {
                it.copy(errorMessage = "Vui lòng trả lời đủ ${state.questions.size} câu trước khi nộp bài.")
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
            val res = placementRepository.submitPlacementTest(state.selectedAnswers)
            res.onSuccess { result ->
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        isTakingTest = false,
                        latestResult = result,
                        statusMessage = "AI đã phân loại trình độ ${result.effectiveLevel} (${result.effectiveTier})!",
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isSubmitting = false, errorMessage = err.message) }
            }
        }
    }
}
