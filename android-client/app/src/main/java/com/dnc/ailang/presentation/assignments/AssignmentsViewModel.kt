package com.dnc.ailang.presentation.assignments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dnc.ailang.data.audio.AmericanTtsManager
import com.dnc.ailang.data.audio.AudioRecorderManager
import com.dnc.ailang.data.remote.SpeechWebSocketClient
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.SpeechAssessmentResult
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.repository.AuthRepository
import com.dnc.ailang.domain.usecase.SubmitAssignmentUseCase
import com.google.gson.JsonParser
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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
    val pendingSyncCount: Int = 0,
    val isRefreshing: Boolean = false,
    val isPlayingAudio: Boolean = false,
    val isRecordingSpeaking: Boolean = false,
    val isWaitingSpeakingResult: Boolean = false,
    val speakingAmplitude: Float = 0f,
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
) : ViewModel() {

    private val selectedSkillFlow = MutableStateFlow<SkillType?>(null)
    private val _uiState = MutableStateFlow(AssignmentsUiState())
    val uiState: StateFlow<AssignmentsUiState> = _uiState.asStateFlow()

    private var recordingJob: Job? = null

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
        refreshAll()
    }

    fun selectSkill(skill: SkillType?) {
        selectedSkillFlow.value = skill
        _uiState.update { it.copy(selectedSkill = skill) }
    }

    fun selectAssignment(assignment: Assignment?) {
        ttsManager.stop()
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

    fun startSpeakingAssignment() {
        val assignment = _uiState.value.selectedAssignment ?: return
        val token = authRepository.getCachedToken()
        if (token.isNullOrBlank()) {
            _uiState.update { it.copy(statusMessage = "Cần đăng nhập để chấm bài Nói trực tuyến") }
            return
        }

        ttsManager.stop()
        _uiState.update {
            it.copy(
                isRecordingSpeaking = true,
                isWaitingSpeakingResult = false,
                speakingAmplitude = 0f,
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
                    _uiState.update {
                        it.copy(
                            isRecordingSpeaking = false,
                            isWaitingSpeakingResult = false,
                            speakingAmplitude = 0f,
                            speakingResult = result,
                            statusMessage = "Đã nộp bài Nói & AI chấm: %.1f/100 (Chờ Giảng viên Co-Grading)".format(
                                result.scores.overall
                            ),
                        )
                    }
                    viewModelScope.launch {
                        submitAssignmentUseCase.refreshSubmissions()
                    }
                }

                override fun onError(message: String) {
                    _uiState.update {
                        it.copy(
                            isRecordingSpeaking = false,
                            isWaitingSpeakingResult = false,
                            speakingAmplitude = 0f,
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
                        it.copy(isRecordingSpeaking = false, speakingAmplitude = 0f, statusMessage = err)
                    }
                },
                onAmplitude = { amp ->
                    _uiState.update { it.copy(speakingAmplitude = amp) }
                },
                onChunk = { chunk ->
                    speechWebSocketClient.sendPcmChunk(chunk)
                },
            )
        }
    }

    fun stopSpeakingAssignment() {
        audioRecorderManager.stopStreaming()
        recordingJob?.cancel()
        recordingJob = null
        speechWebSocketClient.sendEndOfStream()
        _uiState.update {
            it.copy(isRecordingSpeaking = false, isWaitingSpeakingResult = true, speakingAmplitude = 0f)
        }
    }

    fun submitAnswer(assignmentId: String, answer: String) {
        if (answer.isBlank()) return
        ttsManager.stop()
        viewModelScope.launch {
            val res = submitAssignmentUseCase(assignmentId, answer.trim())
            res.onSuccess {
                val offline = _uiState.value.pendingSyncCount > 0
                _uiState.update {
                    it.copy(
                        selectedAssignment = null,
                        statusMessage = if (offline) {
                            "Đã lưu nháp ngoại tuyến, sẽ tự đồng bộ khi có mạng."
                        } else {
                            "Đã nộp bài! AI đang chấm điểm bất đồng bộ (202 Accepted)."
                        },
                    )
                }
                submitAssignmentUseCase.refreshSubmissions()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message) }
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

    override fun onCleared() {
        super.onCleared()
        audioRecorderManager.stopStreaming()
        speechWebSocketClient.close()
        ttsManager.stop()
    }
}
