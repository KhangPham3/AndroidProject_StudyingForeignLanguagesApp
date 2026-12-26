package com.dnc.ailang.presentation.assignments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dnc.ailang.data.audio.AmericanTtsManager
import com.dnc.ailang.data.audio.AudioRecorderManager
import com.dnc.ailang.data.audio.PcmAudioPlayer
import com.dnc.ailang.data.remote.SpeechWebSocketClient
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.DifficultyTier
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.SpeechAssessmentResult
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.repository.AuthRepository
import com.dnc.ailang.domain.usecase.SubmitAssignmentUseCase
import com.google.gson.JsonParser
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AssignmentsUiState(
    val selectedSkill: SkillType? = null,
    val selectedTier: DifficultyTier? = null,
    val allAssignments: List<Assignment> = emptyList(),
    val assignments: List<Assignment> = emptyList(),
    val submissions: List<Submission> = emptyList(),
    val selectedAssignment: Assignment? = null,
    val pendingSyncCount: Int = 0,
    val isRefreshing: Boolean = false,
    val isSubmitting: Boolean = false,
    val isPlayingAudio: Boolean = false,
    val isRecordingSpeaking: Boolean = false,
    val isWaitingSpeakingResult: Boolean = false,
    val speakingAmplitude: Float = 0f,
    val hasRecordedAudio: Boolean = false,
    val isPlayingRecording: Boolean = false,
    val speakingPartial: String = "",
    val speakingResult: SpeechAssessmentResult? = null,
    val statusMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class AssignmentsViewModel(
    private val submitAssignmentUseCase: SubmitAssignmentUseCase,
    private val authRepository: AuthRepository,
    private val ttsManager: AmericanTtsManager,
    private val audioRecorderManager: AudioRecorderManager,
    private val speechWebSocketClient: SpeechWebSocketClient,
    private val pcmAudioPlayer: PcmAudioPlayer,
) : ViewModel() {

    private val selectedSkillFlow = MutableStateFlow<SkillType?>(null)
    private val _uiState = MutableStateFlow(AssignmentsUiState())
    val uiState: StateFlow<AssignmentsUiState> = _uiState.asStateFlow()

    private var recordingJob: Job? = null
    private var resultTimeoutJob: Job? = null

    init {
        viewModelScope.launch {
            selectedSkillFlow
                .flatMapLatest { skill -> submitAssignmentUseCase.observeAssignments(skill) }
                .collect { list ->
                    _uiState.update { state ->
                        state.copy(
                            allAssignments = list,
                            assignments = filterByTier(list, state.selectedTier),
                        )
                    }
                }
        }
        viewModelScope.launch {
            submitAssignmentUseCase.observeSubmissions().collect { subs ->
                _uiState.update { it.copy(submissions = subs) }
            }
        }
        viewModelScope.launch {
            submitAssignmentUseCase.observePendingCount().collect { pending ->
                _uiState.update { it.copy(pendingSyncCount = pending) }
            }
        }
        viewModelScope.launch {
            ttsManager.isSpeaking.collect { speaking ->
                _uiState.update { it.copy(isPlayingAudio = speaking) }
            }
        }
        viewModelScope.launch {
            pcmAudioPlayer.isPlaying.collect { playing ->
                _uiState.update { it.copy(isPlayingRecording = playing) }
            }
        }
        refreshAll()
    }

    private fun filterByTier(items: List<Assignment>, tier: DifficultyTier?): List<Assignment> {
        return if (tier == null) items else items.filter { it.difficultyTier == tier }
    }

    fun selectSkill(skill: SkillType?) {
        selectedSkillFlow.value = skill
        _uiState.update { it.copy(selectedSkill = skill) }
    }

    fun selectTier(tier: DifficultyTier?) {
        _uiState.update { state ->
            state.copy(
                selectedTier = tier,
                assignments = filterByTier(state.allAssignments, tier),
            )
        }
    }

    fun selectAssignment(assignment: Assignment?) {
        ttsManager.stop()
        pcmAudioPlayer.stop()
        audioRecorderManager.clearRecordedPcm()
        if (_uiState.value.isRecordingSpeaking) {
            audioRecorderManager.stopStreaming()
            recordingJob?.cancel()
            speechWebSocketClient.close()
        }
        _uiState.update {
            it.copy(
                selectedAssignment = assignment,
                isRecordingSpeaking = false,
                isWaitingSpeakingResult = false,
                speakingAmplitude = 0f,
                hasRecordedAudio = false,
                speakingPartial = "",
                speakingResult = null,
            )
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            val aRes = submitAssignmentUseCase.refresh(selectedSkillFlow.value)
            val sRes = submitAssignmentUseCase.refreshSubmissions()
            _uiState.update {
                it.copy(
                    isRefreshing = false,
                    statusMessage = aRes.exceptionOrNull()?.message ?: sRes.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun playPromptAudio(assignment: Assignment, slow: Boolean = false) {
        pcmAudioPlayer.stop()
        if (!ttsManager.isReady.value) {
            _uiState.update { it.copy(statusMessage = "Thiết bị chưa sẵn sàng bộ đọc tiếng Anh Mỹ (TTS)") }
            return
        }
        val spokenText = extractSpokenText(assignment)
        ttsManager.speak(spokenText, slow = slow)
    }

    fun stopAudio() {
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

    fun startSpeakingAssignment() {
        val assignment = _uiState.value.selectedAssignment ?: return
        val token = authRepository.getCachedToken()
        if (token.isNullOrBlank()) {
            _uiState.update { it.copy(statusMessage = "Cần đăng nhập để chấm bài Nói trực tuyến") }
            return
        }

        ttsManager.stop()
        pcmAudioPlayer.stop()
        audioRecorderManager.clearRecordedPcm()
        _uiState.update {
            it.copy(
                isRecordingSpeaking = true,
                isWaitingSpeakingResult = false,
                speakingAmplitude = 0f,
                hasRecordedAudio = false,
                speakingPartial = "",
                speakingResult = null,
                statusMessage = null,
            )
        }

        speechWebSocketClient.connectAssignment(
            assignmentId = assignment.assignmentId,
            jwtToken = token,
            listener = object : SpeechWebSocketClient.Listener {
                override fun onPartialTranscript(text: String) {
                    _uiState.update { it.copy(speakingPartial = text) }
                }

                override fun onFinalAssessment(result: SpeechAssessmentResult) {
                    resultTimeoutJob?.cancel()
                    resultTimeoutJob = null
                    val hasPcm = audioRecorderManager.getLastRecordedPcm().size >= 320
                    val statusMsg = if (result.scores.overall <= 15.0 && !result.feedbackNote.isNullOrBlank()) {
                        "${result.feedbackNote} (%.1f/100)".format(result.scores.overall)
                    } else {
                        "Đã nộp bài Nói & AI chấm: %.1f/100 (Chờ Giảng viên Co-Grading)".format(
                            result.scores.overall
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isRecordingSpeaking = false,
                            isWaitingSpeakingResult = false,
                            speakingAmplitude = 0f,
                            hasRecordedAudio = hasPcm,
                            speakingResult = result,
                            statusMessage = statusMsg,
                        )
                    }
                    viewModelScope.launch {
                        submitAssignmentUseCase.refreshSubmissions()
                    }
                }

                override fun onError(message: String) {
                    resultTimeoutJob?.cancel()
                    resultTimeoutJob = null
                    val hasPcm = audioRecorderManager.getLastRecordedPcm().size >= 320
                    _uiState.update {
                        it.copy(
                            isRecordingSpeaking = false,
                            isWaitingSpeakingResult = false,
                            speakingAmplitude = 0f,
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
                        it.copy(isRecordingSpeaking = false, speakingAmplitude = 0f, statusMessage = err)
                    }
                },
                onAmplitude = { amp ->
                    _uiState.update { it.copy(speakingAmplitude = amp) }
                },
                onAutoStop = {
                    viewModelScope.launch { stopSpeakingAssignment() }
                },
                onChunk = { chunk ->
                    speechWebSocketClient.sendPcmChunk(chunk)
                },
            )
        }
    }

    fun stopSpeakingAssignment() {
        if (!_uiState.value.isRecordingSpeaking) return
        audioRecorderManager.stopStreaming()
        recordingJob?.cancel()
        recordingJob = null
        speechWebSocketClient.sendEndOfStream()
        resultTimeoutJob?.cancel()
        resultTimeoutJob = viewModelScope.launch {
            delay(18_000L)
            if (_uiState.value.isWaitingSpeakingResult) {
                speechWebSocketClient.close()
                _uiState.update {
                    it.copy(
                        isWaitingSpeakingResult = false,
                        statusMessage = "Hết thời gian chờ phản hồi AI (18s). Kiểm tra kết nối và thử lại.",
                    )
                }
            }
        }
        val hasPcm = audioRecorderManager.getLastRecordedPcm().size >= 320
        _uiState.update {
            it.copy(
                isRecordingSpeaking = false,
                isWaitingSpeakingResult = true,
                hasRecordedAudio = hasPcm,
                speakingAmplitude = 0f,
            )
        }
    }

    fun submitAnswer(assignmentId: String, answer: String) {
        if (answer.isBlank() || _uiState.value.isSubmitting) return
        ttsManager.stop()
        pcmAudioPlayer.stop()
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, statusMessage = null) }
            try {
                val res = submitAssignmentUseCase(assignmentId, answer.trim())
                res.onSuccess { submitted ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            selectedAssignment = null,
                            statusMessage = if (!submitted.isSynced) {
                                "Đã lưu nháp ngoại tuyến, sẽ tự đồng bộ khi có mạng."
                            } else {
                                "Đã nộp bài! AI đang chấm điểm bất đồng bộ (202 Accepted)."
                            },
                        )
                    }
                    val refreshRes = submitAssignmentUseCase.refreshSubmissions()
                    refreshRes.exceptionOrNull()?.message?.let { errMsg ->
                        _uiState.update { it.copy(statusMessage = errMsg) }
                    }
                }.onFailure { err ->
                    _uiState.update { it.copy(isSubmitting = false, statusMessage = err.message) }
                }
            } finally {
                _uiState.update { it.copy(isSubmitting = false) }
            }
        }
    }

    private fun extractSpokenText(assignment: Assignment): String {
        runCatching {
            val obj = JsonParser.parseString(assignment.referenceAnswersJson).asJsonObject
            obj.getAsJsonArray("accepted_answers")?.firstOrNull()?.asString?.takeIf { it.isNotBlank() }?.let {
                return it
            }
            obj.get("expected_text")?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }?.let {
                return it
            }
        }
        val quoted = Regex("\"([^\"]+)\"").find(assignment.contentPrompt)?.groupValues?.getOrNull(1)
        return quoted?.takeIf { it.isNotBlank() } ?: assignment.contentPrompt
    }

    fun stopActiveAudioForBackground() {
        resultTimeoutJob?.cancel()
        resultTimeoutJob = null
        audioRecorderManager.stopStreaming()
        recordingJob?.cancel()
        recordingJob = null
        pcmAudioPlayer.stop()
        ttsManager.stop()
        if (_uiState.value.isRecordingSpeaking || _uiState.value.isWaitingSpeakingResult) {
            speechWebSocketClient.close()
            _uiState.update {
                it.copy(
                    isRecordingSpeaking = false,
                    isWaitingSpeakingResult = false,
                    speakingAmplitude = 0f,
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopActiveAudioForBackground()
    }
}
