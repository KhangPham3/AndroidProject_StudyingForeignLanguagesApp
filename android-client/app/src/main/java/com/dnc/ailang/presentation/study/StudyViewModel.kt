package com.dnc.ailang.presentation.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dnc.ailang.data.audio.AmericanTtsManager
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
    val pendingSyncCount: Int = 0,
    val isRefreshing: Boolean = false,
    val isRecordingSpeech: Boolean = false,
    val isWaitingResult: Boolean = false,
    val recordingAmplitude: Float = 0f,
    val isPlayingTts: Boolean = false,
    val isTtsReady: Boolean = false,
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
    private val ttsManager: AmericanTtsManager,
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
        viewModelScope.launch {
            getDailyPlanUseCase.observePendingCount().collect { count ->
                _uiState.update { it.copy(pendingSyncCount = count) }
            }
        }
        viewModelScope.launch {
            ttsManager.isSpeaking.collect { speaking ->
                _uiState.update { it.copy(isPlayingTts = speaking) }
            }
        }
        viewModelScope.launch {
            ttsManager.isReady.collect { ready ->
                _uiState.update { it.copy(isTtsReady = ready) }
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

    fun playSampleAudio(slow: Boolean = false) {
        val current = _uiState.value.cards.getOrNull(_uiState.value.currentIndex) ?: return
        if (!ttsManager.isReady.value) {
            _uiState.update { it.copy(statusMessage = "Thiết bị chưa cài đặt bộ đọc tiếng Anh Mỹ (TTS)") }
            return
        }
        ttsManager.speak(current.item.contentText, slow = slow)
    }

    fun stopSampleAudio() {
        ttsManager.stop()
    }

    fun rateCurrentCard(rating: ReviewRating) {
        val current = _uiState.value.cards.getOrNull(_uiState.value.currentIndex) ?: return
        ttsManager.stop()
        viewModelScope.launch {
            recordReviewUseCase(current.item.itemId, rating)
            _uiState.update { state ->
                val nextIdx = if (state.currentIndex + 1 < state.cards.size) state.currentIndex + 1 else 0
                state.copy(
                    currentIndex = nextIdx,
                    speechResult = null,
                    partialTranscript = "",
                    recordingAmplitude = 0f,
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

        ttsManager.stop()
        _uiState.update {
            it.copy(
                isRecordingSpeech = true,
                isWaitingResult = false,
                recordingAmplitude = 0f,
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
                            isWaitingResult = false,
                            recordingAmplitude = 0f,
                            speechResult = result,
                            statusMessage = "Điểm tổng: %.1f/100 | Cập nhật lịch FSRS".format(result.scores.overall),
                        )
                    }
                    refresh()
                }

                override fun onError(message: String) {
                    _uiState.update {
                        it.copy(
                            isRecordingSpeech = false,
                            isWaitingResult = false,
                            recordingAmplitude = 0f,
                            statusMessage = message,
                        )
                    }
                }
            },
        )

        recordingJob = viewModelScope.launch {
            audioRecorderManager.startStreaming(
                onError = { err ->
                    _uiState.update {
                        it.copy(isRecordingSpeech = false, recordingAmplitude = 0f, statusMessage = err)
                    }
                },
                onAmplitude = { amp ->
                    _uiState.update { it.copy(recordingAmplitude = amp) }
                },
                onChunk = { pcmChunk ->
                    speechWebSocketClient.sendPcmChunk(pcmChunk)
                },
            )
        }
    }

    fun stopSpeechPractice() {
        audioRecorderManager.stopStreaming()
        recordingJob?.cancel()
        recordingJob = null
        speechWebSocketClient.sendEndOfStream()
        _uiState.update { it.copy(isRecordingSpeech = false, isWaitingResult = true, recordingAmplitude = 0f) }
    }

    override fun onCleared() {
        super.onCleared()
        audioRecorderManager.stopStreaming()
        speechWebSocketClient.close()
        ttsManager.stop()
    }
}
