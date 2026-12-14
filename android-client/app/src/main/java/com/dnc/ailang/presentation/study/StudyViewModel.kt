package com.dnc.ailang.presentation.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dnc.ailang.data.audio.AudioRecorderManager
import com.dnc.ailang.data.remote.SpeechWebSocketClient
import com.dnc.ailang.domain.model.DailyPlanItem
import com.dnc.ailang.domain.model.ReviewRating
import com.dnc.ailang.domain.model.SpeechAssessmentResult
import com.dnc.ailang.domain.repository.AuthRepository
import com.dnc.ailang.domain.usecase.GetDailyPlanUseCase
import com.dnc.ailang.domain.usecase.RecordReviewUseCase
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StudyUiState(
    val cards: List<DailyPlanItem> = emptyList(),
    val currentIndex: Int = 0,
    val isRefreshing: Boolean = false,
    val isRecordingSpeech: Boolean = false,
    val partialTranscript: String = "",
    val speechResult: SpeechAssessmentResult? = null,
    val statusMessage: String? = null,
)

class StudyViewModel(
    private val getDailyPlanUseCase: GetDailyPlanUseCase,
    private val recordReviewUseCase: RecordReviewUseCase,
    private val authRepository: AuthRepository,
    private val audioRecorderManager: AudioRecorderManager,
    private val speechWebSocketClient: SpeechWebSocketClient,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StudyUiState())
    val uiState: StateFlow<StudyUiState> = _uiState.asStateFlow()

    private var recordingJob: Job? = null

    init {
        viewModelScope.launch {
            getDailyPlanUseCase().collect { items ->
                _uiState.update { state ->
                    state.copy(
                        cards = items,
                        currentIndex = state.currentIndex.coerceAtMost(maxOf(0, items.size - 1)),
                    )
                }
            }
        }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, statusMessage = null) }
            val res = getDailyPlanUseCase.refresh()
            _uiState.update { state ->
                state.copy(
                    isRefreshing = false,
                    statusMessage = res.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun rateCurrentCard(rating: ReviewRating) {
        val current = _uiState.value.cards.getOrNull(_uiState.value.currentIndex) ?: return
        viewModelScope.launch {
            recordReviewUseCase(current.item.itemId, rating)
            _uiState.update { state ->
                val nextIdx = if (state.currentIndex + 1 < state.cards.size) state.currentIndex + 1 else 0
                state.copy(
                    currentIndex = nextIdx,
                    speechResult = null,
                    partialTranscript = "",
                    statusMessage = "Đã lưu đánh giá ${rating.label} (Offline-First)",
                )
            }
        }
    }

    fun startSpeechPractice() {
        val current = _uiState.value.cards.getOrNull(_uiState.value.currentIndex) ?: return
        val token = authRepository.getCachedToken()
        if (token.isNullOrBlank()) {
            _uiState.update { it.copy(statusMessage = "Cần đăng nhập để chấm phát âm thời gian thực") }
            return
        }

        _uiState.update {
            it.copy(
                isRecordingSpeech = true,
                partialTranscript = "",
                speechResult = null,
                statusMessage = null,
            )
        }

        speechWebSocketClient.connect(
            itemId = current.item.itemId,
            jwtToken = token,
            listener = object : SpeechWebSocketClient.Listener {
                override fun onPartialTranscript(text: String) {
                    _uiState.update { it.copy(partialTranscript = text) }
                }

                override fun onFinalAssessment(result: SpeechAssessmentResult) {
                    _uiState.update {
                        it.copy(
                            isRecordingSpeech = false,
                            speechResult = result,
                            statusMessage = "Điểm tổng: ${result.scores.overall}",
                        )
                    }
                }

                override fun onError(message: String) {
                    _uiState.update {
                        it.copy(isRecordingSpeech = false, statusMessage = message)
                    }
                }
            },
        )

        recordingJob = viewModelScope.launch {
            audioRecorderManager.startStreaming { pcmChunk ->
                speechWebSocketClient.sendPcmChunk(pcmChunk)
            }
        }
    }

    fun stopSpeechPractice() {
        audioRecorderManager.stopStreaming()
        recordingJob?.cancel()
        recordingJob = null
        speechWebSocketClient.sendEndOfStream()
        _uiState.update { it.copy(isRecordingSpeech = false) }
    }

    override fun onCleared() {
        super.onCleared()
        audioRecorderManager.stopStreaming()
        speechWebSocketClient.close()
    }
}
