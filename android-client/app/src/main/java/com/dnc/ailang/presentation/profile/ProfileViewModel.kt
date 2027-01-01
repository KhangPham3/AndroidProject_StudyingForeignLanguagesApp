package com.dnc.ailang.presentation.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dnc.ailang.domain.model.User
import com.dnc.ailang.domain.model.UserRecommendations
import com.dnc.ailang.domain.model.UserRole
import com.dnc.ailang.domain.repository.AuthRepository
import com.dnc.ailang.presentation.components.capitalizeEachWord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Period

data class ProfileUiState(
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isCheckingConnection: Boolean = false,
    val user: User? = null,
    val recommendations: UserRecommendations? = null,
    val serverUrl: String = "",
    val connectionModeLabel: String = "Tự động",
    val connectionStatusMessage: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

class ProfileViewModel(
    private val authRepository: AuthRepository,
    private val onUserUpdated: (User) -> Unit = {},
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ProfileUiState(
            serverUrl = authRepository.getServerUrl(),
            connectionModeLabel = detectModeLabel(authRepository.getServerUrl()),
        )
    )
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val profileRes = authRepository.fetchProfile()
            val effectiveRole = profileRes.getOrNull()?.role
                ?: authRepository.getCachedRole()?.let { runCatching { UserRole.valueOf(it) }.getOrNull() }
            val isStaff = effectiveRole == UserRole.ADMIN || effectiveRole == UserRole.LECTURER
            val recRes = if (!isStaff) authRepository.fetchRecommendations() else null
            val url = authRepository.getServerUrl()
            profileRes.onSuccess { onUserUpdated(it) }
            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    user = profileRes.getOrNull() ?: state.user,
                    recommendations = if (isStaff) null else (recRes?.getOrNull() ?: state.recommendations),
                    serverUrl = url,
                    connectionModeLabel = detectModeLabel(url),
                    errorMessage = profileRes.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun saveProfile(
        fullName: String? = null,
        birthDateIso: String?,
        gender: String?,
        occupation: String?,
        targetLevels: List<String>,
        learningGoals: List<String>,
    ) {
        val currentUser = _uiState.value.user
        val isAdmin = currentUser?.role == UserRole.ADMIN
        val isStaff = currentUser?.role == UserRole.ADMIN || currentUser?.role == UserRole.LECTURER
        val normalizedName = if (isAdmin) {
            val candidate = capitalizeEachWord(fullName.orEmpty())
            if (candidate.length < 2) {
                _uiState.update { it.copy(errorMessage = "Họ và tên phải có ít nhất 2 ký tự.", statusMessage = null) }
                return
            }
            candidate
        } else {
            null
        }
        if (!isStaff && targetLevels.isEmpty()) {
            _uiState.update {
                it.copy(errorMessage = "Vui lòng chọn ít nhất 1 trình độ mục tiêu.", statusMessage = null)
            }
            return
        }
        if (!birthDateIso.isNullOrBlank()) {
            val age = runCatching {
                Period.between(LocalDate.parse(birthDateIso), LocalDate.now()).years
            }.getOrNull()
            if (age == null || age !in 6..120) {
                _uiState.update {
                    it.copy(errorMessage = "Ngày sinh không hợp lệ (tuổi phải từ 6 đến 120).", statusMessage = null)
                }
                return
            }
        }

        val effectiveOccupation = if (isStaff) currentUser?.occupation else occupation
        val effectiveTargets = if (isStaff) {
            currentUser?.targetLevels?.ifEmpty { listOf(currentUser.currentLevel.ifBlank { "C2" }) } ?: listOf("C2")
        } else {
            targetLevels
        }
        val effectiveGoals = if (isStaff) currentUser?.learningGoals.orEmpty() else learningGoals

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null, statusMessage = null) }
            val res = authRepository.updateProfile(
                fullName = normalizedName,
                birthDate = birthDateIso,
                gender = gender,
                occupation = effectiveOccupation,
                targetLevels = effectiveTargets,
                learningGoals = effectiveGoals,
            )
            res.onSuccess { updated ->
                onUserUpdated(updated)
                val recRes = if (!isStaff) authRepository.fetchRecommendations() else null
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        user = updated,
                        recommendations = recRes?.getOrNull() ?: it.recommendations,
                        statusMessage = if (isStaff) {
                            "Đã lưu thông tin hồ sơ!"
                        } else {
                            "Đã lưu hồ sơ & cập nhật lộ trình AI gợi ý!"
                        },
                        errorMessage = null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isSaving = false, errorMessage = err.message, statusMessage = null)
                }
            }
        }
    }

    fun checkConnection() {
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingConnection = true, connectionStatusMessage = null) }
            val res = authRepository.testAndDiscoverServer()
            res.onSuccess { url ->
                _uiState.update {
                    it.copy(
                        isCheckingConnection = false,
                        serverUrl = url,
                        connectionModeLabel = detectModeLabel(url),
                        connectionStatusMessage = "Kết nối ổn định (${detectModeLabel(url)})",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCheckingConnection = false,
                        connectionStatusMessage = err.message ?: "Không thể kết nối máy chủ.",
                    )
                }
            }
        }
    }

    private fun detectModeLabel(url: String): String = when {
        url.startsWith("https://") -> "Public HTTPS (4G/Wi-Fi)"
        url.contains("10.0.2.2") -> "Emulator Local"
        url.contains("127.0.0.1") || url.contains("localhost") -> "Localhost"
        else -> "LAN Wi-Fi"
    }
}
