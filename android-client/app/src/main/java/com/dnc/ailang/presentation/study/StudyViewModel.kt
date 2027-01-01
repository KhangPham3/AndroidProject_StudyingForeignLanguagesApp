package com.dnc.ailang.presentation.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dnc.ailang.data.audio.AmericanTtsManager
import com.dnc.ailang.data.audio.AudioRecorderManager
import com.dnc.ailang.data.audio.PcmAudioPlayer
import com.dnc.ailang.data.remote.SpeechWebSocketClient
import com.dnc.ailang.domain.model.DailyPlanItem
import com.dnc.ailang.domain.model.DifficultyTier
import com.dnc.ailang.domain.model.ReviewRating
import com.dnc.ailang.domain.model.SpeechAssessmentResult
import com.dnc.ailang.domain.repository.AuthRepository
import com.dnc.ailang.domain.usecase.GetDailyPlanUseCase
import com.dnc.ailang.domain.usecase.RecordReviewUseCase
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StudyUiState(
    val allCards: List<DailyPlanItem> = emptyList(),
    val cards: List<DailyPlanItem> = emptyList(),
    val selectedTier: DifficultyTier? = null,
    val currentIndex: Int = 0,
    val pendingSyncCount: Int = 0,
    val isRefreshing: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val errorMessage: String? = null,
    val isRating: Boolean = false,
    val isRecordingSpeech: Boolean = false,
    val isWaitingResult: Boolean = false,
    val recordingAmplitude: Float = 0f,
    val isPlayingTts: Boolean = false,
    val isTtsReady: Boolean = false,
    val hasRecordedAudio: Boolean = false,
    val isPlayingRecording: Boolean = false,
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
    private val pcmAudioPlayer: PcmAudioPlayer,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StudyUiState())
    val uiState: StateFlow<StudyUiState> = _uiState.asStateFlow()

    private var recordingJob: Job? = null
    private var resultTimeoutJob: Job? = null

    init {
        viewModelScope.launch {
            getDailyPlanUseCase().collect { items ->
                _uiState.update { state ->
                    val filtered = filterByTier(items, state.selectedTier)
                    state.copy(
                        allCards = items,
                        cards = filtered,
                        currentIndex = state.currentIndex.coerceAtMost(maxOf(0, filtered.size - 1)),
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
        viewModelScope.launch {
            pcmAudioPlayer.isPlaying.collect { playing ->
                _uiState.update { it.copy(isPlayingRecording = playing) }
            }
        }
        refresh()
    }

    private fun filterByTier(items: List<DailyPlanItem>, tier: DifficultyTier?): List<DailyPlanItem> {
        return if (tier == null) items else items.filter { DifficultyTier.fromCefr(it.item.difficultyLevel) == tier }
    }

    fun selectTier(tier: DifficultyTier?) {
        stopActiveAudioForBackground()
        audioRecorderManager.clearRecordedPcm()
        _uiState.update { state ->
            val filtered = filterByTier(state.allCards, tier)
            state.copy(
                selectedTier = tier,
                cards = filtered,
                currentIndex = 0,
                speechResult = null,
                partialTranscript = "",
                hasRecordedAudio = false,
                recordingAmplitude = 0f,
                statusMessage = null,
            )
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, statusMessage = null, errorMessage = null) }
            val res = getDailyPlanUseCase.refresh()
            _uiState.update { state ->
                state.copy(
                    isRefreshing = false,
                    hasLoadedOnce = true,
                    errorMessage = res.exceptionOrNull()?.message,
                    statusMessage = res.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun playSampleAudio(slow: Boolean = false) {
        val current = _uiState.value.cards.getOrNull(_uiState.value.currentIndex) ?: return
        pcmAudioPlayer.stop()
        if (!ttsManager.isReady.value) {
            _uiState.update { it.copy(statusMessage = "Thiết bị chưa cài đặt bộ đọc tiếng Anh Mỹ (TTS)") }
            return
        }
        ttsManager.speak(current.item.contentText, slow = slow)
    }

    fun stopSampleAudio() {
        ttsManager.stop()
    }

    fun togglePlayRecording() {
        if (_uiState.value.isPlayingRecording) {
            pcmAudioPlayer.stop()
            return
        }
        val pcm = audioRecorderManager.getLastRecordedPcm()
        if (pcm.size < 320) return
        ttsManager.stop()
        pcmAudioPlayer.play(pcm)
    }

    fun rateCurrentCard(rating: ReviewRating) {
        if (_uiState.value.isRating) return
        val current = _uiState.value.cards.getOrNull(_uiState.value.currentIndex) ?: return
        stopActiveAudioForBackground()
        audioRecorderManager.clearRecordedPcm()
        viewModelScope.launch {
            _uiState.update { it.copy(isRating = true) }
            try {
                recordReviewUseCase(current.item.itemId, rating)
                _uiState.update { state ->
                    val nextIdx = if (state.currentIndex + 1 < state.cards.size) state.currentIndex + 1 else 0
                    state.copy(
                        currentIndex = nextIdx,
                        isRating = false,
                        speechResult = null,
                        partialTranscript = "",
                        hasRecordedAudio = false,
                        recordingAmplitude = 0f,
                        statusMessage = "Đã lưu đánh giá ${rating.label} (Offline-First)",
                    )
                }
            } finally {
                _uiState.update { it.copy(isRating = false) }
            }
        }
    }

    fun startSpeechPractice() {
        if (_uiState.value.isRecordingSpeech || _uiState.value.isWaitingResult) return
        val current = _uiState.value.cards.getOrNull(_uiState.value.currentIndex) ?: return
        val token = authRepository.getCachedToken()
        if (token.isNullOrBlank()) {
            _uiState.update { it.copy(statusMessage = "Cần đăng nhập để chấm phát âm thời gian thực") }
            return
        }

        ttsManager.stop()
        pcmAudioPlayer.stop()
        audioRecorderManager.clearRecordedPcm()
        _uiState.update {
            it.copy(
                isRecordingSpeech = true,
                isWaitingResult = false,
                recordingAmplitude = 0f,
                hasRecordedAudio = false,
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
                    resultTimeoutJob?.cancel()
                    resultTimeoutJob = null
                    val hasPcm = audioRecorderManager.getLastRecordedPcm().size >= 320
                    val statusMsg = if (result.scores.overall <= 15.0 && !result.feedbackNote.isNullOrBlank()) {
                        "${result.feedbackNote} (%.1f/100)".format(result.scores.overall)
                    } else {
                        "Điểm tổng: %.1f/100 | Lịch FSRS đã cập nhật".format(result.scores.overall)
                    }
                    _uiState.update {
                        it.copy(
                            isRecordingSpeech = false,
                            isWaitingResult = false,
                            recordingAmplitude = 0f,
                            hasRecordedAudio = hasPcm,
                            speechResult = result,
                            statusMessage = statusMsg,
                        )
                    }
                    // Keep the practiced card pinned so user can inspect IPA & replay audio without jumping
                }

                override fun onError(message: String) {
                    resultTimeoutJob?.cancel()
                    resultTimeoutJob = null
                    speechWebSocketClient.close()
                    val hasPcm = audioRecorderManager.getLastRecordedPcm().size >= 320
                    _uiState.update {
                        it.copy(
                            isRecordingSpeech = false,
                            isWaitingResult = false,
                            recordingAmplitude = 0f,
                            hasRecordedAudio = hasPcm,
                            statusMessage = message,
                        )
                    }
                }
            },
        )

        recordingJob = viewModelScope.launch {
            audioRecorderManager.startStreaming(
                autoStopOnSilence = true,
                onError = { err ->
                    _uiState.update {
                        it.copy(isRecordingSpeech = false, recordingAmplitude = 0f, statusMessage = err)
                    }
                },
                onAmplitude = { amp ->
                    _uiState.update { it.copy(recordingAmplitude = amp) }
                },
                onAutoStop = {
                    viewModelScope.launch { stopSpeechPractice() }
                },
                onChunk = { pcmChunk ->
                    speechWebSocketClient.sendPcmChunk(pcmChunk)
                },
            )
        }
    }

    fun stopSpeechPractice() {
        if (!_uiState.value.isRecordingSpeech) return
        audioRecorderManager.stopStreaming()
        recordingJob?.cancel()
        recordingJob = null
        speechWebSocketClient.sendEndOfStream()
        resultTimeoutJob?.cancel()
        resultTimeoutJob = viewModelScope.launch {
            delay(18_000L)
            if (_uiState.value.isWaitingResult) {
                speechWebSocketClient.close()
                _uiState.update {
                    it.copy(
                        isWaitingResult = false,
                        statusMessage = "Hết thời gian chờ phản hồi AI (18s). Kiểm tra kết nối và thử lại.",
                    )
                }
            }
        }
        val hasPcm = audioRecorderManager.getLastRecordedPcm().size >= 320
        _uiState.update {
            it.copy(
                isRecordingSpeech = false,
                isWaitingResult = true,
                hasRecordedAudio = hasPcm,
                recordingAmplitude = 0f,
            )
        }
    }

    fun stopActiveAudioForBackground() {
        resultTimeoutJob?.cancel()
        resultTimeoutJob = null
        audioRecorderManager.stopStreaming()
        recordingJob?.cancel()
        recordingJob = null
        pcmAudioPlayer.stop()
        ttsManager.stop()
        if (_uiState.value.isRecordingSpeech || _uiState.value.isWaitingResult) {
            speechWebSocketClient.close()
            _uiState.update {
                it.copy(
                    isRecordingSpeech = false,
                    isWaitingResult = false,
                    recordingAmplitude = 0f,
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopActiveAudioForBackground()
    }
}
