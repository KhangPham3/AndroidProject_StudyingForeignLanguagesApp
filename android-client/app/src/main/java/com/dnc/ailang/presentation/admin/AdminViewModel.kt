package com.dnc.ailang.presentation.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dnc.ailang.domain.model.AgreementAnalytics
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.LearningItem
import com.dnc.ailang.domain.model.PlacementAdminRecord
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.model.User
import com.dnc.ailang.domain.model.UserRole
import com.dnc.ailang.domain.repository.AdminRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Period

data class AdminUiState(
    val isAdmin: Boolean = false,
    val isLoading: Boolean = false,
    val analytics: AgreementAnalytics? = null,
    val queueStatus: String = "AI_PROCESSED",
    val submissions: List<Submission> = emptyList(),
    val assignments: List<Assignment> = emptyList(),
    val learningItems: List<LearningItem> = emptyList(),
    val placementResults: List<PlacementAdminRecord> = emptyList(),
    val users: List<User> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

class AdminViewModel(
    private val adminRepository: AdminRepository,
    isAdmin: Boolean,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AdminUiState(isAdmin = isAdmin))
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    init {
        refreshAll()
    }

    fun clearNotices() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun refreshAll() {
        val isAdmin = _uiState.value.isAdmin
        val queueStatus = _uiState.value.queueStatus
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val aDef = async { adminRepository.getAgreementAnalytics() }
            val sDef = async { adminRepository.getSubmissionsQueue(queueStatus) }
            val asgDef = async { adminRepository.getAssignments(null) }
            val liDef = async { adminRepository.getLearningItems() }
            val plDef = async { adminRepository.getPlacementResults() }
            val uDef = if (isAdmin) async { adminRepository.getUsers() } else null

            val aRes = aDef.await()
            val sRes = sDef.await()
            val asgRes = asgDef.await()
            val liRes = liDef.await()
            val plRes = plDef.await()
            val uRes = uDef?.await()

            val firstErr = aRes.exceptionOrNull()?.message
                ?: sRes.exceptionOrNull()?.message
                ?: asgRes.exceptionOrNull()?.message
                ?: liRes.exceptionOrNull()?.message
                ?: plRes.exceptionOrNull()?.message
                ?: uRes?.exceptionOrNull()?.message

            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    analytics = aRes.getOrNull() ?: state.analytics,
                    submissions = sRes.getOrNull() ?: state.submissions,
                    assignments = asgRes.getOrNull() ?: state.assignments,
                    learningItems = liRes.getOrNull() ?: state.learningItems,
                    placementResults = plRes.getOrNull() ?: state.placementResults,
                    users = uRes?.getOrNull() ?: state.users,
                    errorMessage = firstErr,
                )
            }
        }
    }

    fun setQueueStatus(status: String) {
        _uiState.update { it.copy(queueStatus = status, statusMessage = null, errorMessage = null) }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val res = adminRepository.getSubmissionsQueue(status)
            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    submissions = res.getOrNull() ?: state.submissions,
                    errorMessage = res.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun approveSubmission(submissionId: String, score: Double, feedback: String) {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null, errorMessage = null) }
            val res = adminRepository.approveSubmission(
                submissionId = submissionId,
                lecturerScore = score.coerceIn(0.0, 100.0),
                lecturerFeedback = feedback.trim(),
            )
            res.onSuccess {
                _uiState.update { it.copy(statusMessage = "Đã duyệt điểm (${"%.1f".format(score)} đ) & cập nhật đồng thuận.") }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    private fun parseTagsCsv(raw: String): List<String> =
        raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun createAssignment(
        skillType: SkillType,
        title: String,
        contentPrompt: String,
        difficultyLevel: String,
        referenceText: String,
        exerciseType: String = "",
        tagsCsv: String = "",
    ) {
        if (_uiState.value.isLoading) return
        if (title.isBlank() || contentPrompt.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Vui lòng nhập tiêu đề và đề bài.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null, errorMessage = null) }
            val res = adminRepository.createAssignment(
                skillType = skillType,
                title = title.trim(),
                contentPrompt = contentPrompt.trim(),
                difficultyLevel = difficultyLevel,
                referenceText = referenceText.trim(),
                exerciseType = exerciseType.trim(),
                tags = parseTagsCsv(tagsCsv),
            )
            res.onSuccess {
                _uiState.update { it.copy(statusMessage = "Đã tạo bài tập mới.") }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun updateAssignment(
        assignmentId: String,
        skillType: SkillType,
        title: String,
        contentPrompt: String,
        difficultyLevel: String,
        referenceText: String,
        exerciseType: String,
        tagsCsv: String,
    ) {
        if (_uiState.value.isLoading) return
        if (title.isBlank() || contentPrompt.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Vui lòng nhập tiêu đề và đề bài.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null, errorMessage = null) }
            val res = adminRepository.updateAssignment(
                assignmentId = assignmentId,
                skillType = skillType,
                title = title.trim(),
                contentPrompt = contentPrompt.trim(),
                difficultyLevel = difficultyLevel,
                referenceText = referenceText.trim(),
                exerciseType = exerciseType.trim(),
                tags = parseTagsCsv(tagsCsv),
            )
            res.onSuccess {
                _uiState.update { it.copy(statusMessage = "Đã cập nhật bài tập và thẻ tag.") }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun deleteAssignment(assignmentId: String) {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null, errorMessage = null) }
            val res = adminRepository.deleteAssignment(assignmentId)
            res.onSuccess {
                _uiState.update { it.copy(statusMessage = "Đã xóa bài tập.") }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun createLearningItem(
        contentText: String,
        ipaTranscription: String,
        difficultyLevel: String,
        topicTag: String,
    ) {
        if (_uiState.value.isLoading) return
        if (contentText.isBlank() || ipaTranscription.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Vui lòng nhập câu tiếng Anh và phiên âm IPA.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null, errorMessage = null) }
            val res = adminRepository.createLearningItem(
                contentText = contentText.trim(),
                ipaTranscription = ipaTranscription.trim(),
                difficultyLevel = difficultyLevel,
                topicTag = topicTag.ifBlank { "general" }.trim(),
            )
            res.onSuccess {
                _uiState.update { it.copy(statusMessage = "Đã thêm thẻ học IPA mới.") }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun updateLearningItem(
        itemId: String,
        contentText: String,
        ipaTranscription: String,
        difficultyLevel: String,
        topicTag: String,
    ) {
        if (_uiState.value.isLoading) return
        if (contentText.isBlank() || ipaTranscription.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Vui lòng nhập câu tiếng Anh và phiên âm IPA.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null, errorMessage = null) }
            val res = adminRepository.updateLearningItem(
                itemId = itemId,
                contentText = contentText.trim(),
                ipaTranscription = ipaTranscription.trim(),
                difficultyLevel = difficultyLevel,
                topicTag = topicTag.ifBlank { "general" }.trim(),
            )
            res.onSuccess {
                _uiState.update { it.copy(statusMessage = "Đã cập nhật thẻ học IPA.") }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun deleteLearningItem(itemId: String) {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null, errorMessage = null) }
            val res = adminRepository.deleteLearningItem(itemId)
            res.onSuccess {
                _uiState.update { it.copy(statusMessage = "Đã xóa thẻ học liệu.") }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun createUser(
        username: String,
        email: String,
        password: String,
        fullName: String,
        role: UserRole,
        currentLevel: String,
        birthDate: String? = null,
        gender: String? = null,
        isActive: Boolean = true,
    ) {
        if (_uiState.value.isLoading) return
        val trimmedName = fullName.trim()
        val trimmedUser = username.trim().lowercase()
        val trimmedEmail = email.trim().lowercase()
        if (trimmedName.length < 2) {
            _uiState.update { it.copy(errorMessage = "Họ và tên phải có ít nhất 2 ký tự.") }
            return
        }
        if (!Regex("^[A-Za-z0-9_.-]{3,32}$").matches(trimmedUser)) {
            _uiState.update { it.copy(errorMessage = "Tên đăng nhập gồm 3–32 ký tự không dấu (chữ, số, _, ., -).") }
            return
        }
        if (!trimmedEmail.contains("@") || !trimmedEmail.contains(".")) {
            _uiState.update { it.copy(errorMessage = "Vui lòng nhập email hợp lệ.") }
            return
        }
        if (password.length < 6) {
            _uiState.update { it.copy(errorMessage = "Mật khẩu phải có ít nhất 6 ký tự.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null, errorMessage = null) }
            val res = adminRepository.createUser(
                username = trimmedUser,
                email = trimmedEmail,
                password = password,
                fullName = trimmedName,
                role = role,
                currentLevel = currentLevel,
                birthDate = birthDate?.trim()?.takeIf { it.isNotEmpty() },
                gender = gender?.trim()?.takeIf { it.isNotEmpty() },
                isActive = isActive,
            )
            res.onSuccess { created ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        users = listOf(created) + state.users,
                        statusMessage = "Đã tạo tài khoản @${created.username} (${created.role.name}).",
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun updateUser(
        userId: String,
        role: UserRole? = null,
        isActive: Boolean? = null,
        currentLevel: String? = null,
        fullName: String? = null,
        username: String? = null,
        email: String? = null,
        password: String? = null,
        birthDate: String? = null,
        gender: String? = null,
    ) {
        if (_uiState.value.isLoading) return
        val cleanUsername = username?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (cleanUsername != null && !Regex("^[A-Za-z0-9_.-]{3,32}$").matches(cleanUsername)) {
            _uiState.update { it.copy(errorMessage = "Tên đăng nhập gồm 3–32 ký tự không dấu (chữ, số, _, ., -).") }
            return
        }
        val cleanEmail = email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (cleanEmail != null && (!cleanEmail.contains("@") || !cleanEmail.contains("."))) {
            _uiState.update { it.copy(errorMessage = "Vui lòng nhập email hợp lệ.") }
            return
        }
        val cleanPassword = password?.takeIf { it.isNotEmpty() }
        if (cleanPassword != null && cleanPassword.length < 6) {
            _uiState.update { it.copy(errorMessage = "Mật khẩu mới phải có ít nhất 6 ký tự.") }
            return
        }
        val cleanBirthDate = birthDate?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanBirthDate != null) {
            val age = runCatching { Period.between(LocalDate.parse(cleanBirthDate), LocalDate.now()).years }.getOrNull()
            if (age == null || age !in 6..120) {
                _uiState.update { it.copy(errorMessage = "Ngày sinh không hợp lệ (YYYY-MM-DD, tuổi 6–120).") }
                return
            }
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null, errorMessage = null) }
            val res = adminRepository.updateUser(
                userId = userId,
                role = role,
                isActive = isActive,
                currentLevel = currentLevel,
                fullName = fullName,
                username = cleanUsername,
                email = cleanEmail,
                password = cleanPassword,
                birthDate = cleanBirthDate,
                gender = gender?.trim()?.takeIf { it.isNotEmpty() },
            )
            res.onSuccess { updated ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        users = state.users.map { if (it.userId == updated.userId) updated else it },
                        statusMessage = "Đã cập nhật tài khoản ${updated.email}.",
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun adjustPlacementResult(
        submissionId: String,
        adjustedLevel: String,
        lecturerNote: String,
        recommendedAssignmentIds: List<String>?,
    ) {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null, errorMessage = null) }
            val res = adminRepository.adjustPlacementResult(
                submissionId = submissionId,
                adjustedLevel = adjustedLevel,
                lecturerNote = lecturerNote,
                recommendedAssignmentIds = recommendedAssignmentIds,
            )
            res.onSuccess { updated ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        placementResults = state.placementResults.map {
                            if (it.submissionId == updated.submissionId) updated else it
                        },
                        statusMessage = "Đã điều chỉnh trình độ ${updated.fullName} thành ${updated.currentLevel}.",
                    )
                }
                refreshAll()
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }
}
