package com.dnc.ailang.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dnc.ailang.domain.model.User
import com.dnc.ailang.domain.model.UserRole
import com.dnc.ailang.domain.repository.AuthRepository
import com.dnc.ailang.worker.AilangFirebaseMessagingService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    val isAuthenticated: Boolean = false,
    val userId: String? = null,
    val fullName: String? = null,
    val role: UserRole = UserRole.LEARNER,
    val user: User? = null,
    val serverUrl: String = "",
    val serverMessage: String? = null,
    val errorMessage: String? = null,
)

class AuthViewModel(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AuthUiState(
            isAuthenticated = !authRepository.getCachedToken().isNullOrBlank(),
            userId = authRepository.getCachedUserId(),
            fullName = authRepository.getCachedFullName(),
            role = authRepository.getCachedRole()
                ?.let { runCatching { UserRole.valueOf(it) }.getOrNull() }
                ?: UserRole.LEARNER,
            serverUrl = authRepository.getServerUrl(),
        )
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, serverMessage = null) }
    }

    fun updateServerUrl(input: String) {
        val res = authRepository.updateServerUrl(input)
        res.onSuccess { normalized ->
            _uiState.update {
                it.copy(
                    serverUrl = normalized,
                    serverMessage = "Đã lưu Server: $normalized",
                    errorMessage = null,
                )
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(serverMessage = null, errorMessage = err.message)
            }
        }
    }

    fun login(email: String, password: String) {
        val trimmedEmail = email.trim()
        if (trimmedEmail.isEmpty() || !trimmedEmail.contains("@") || !trimmedEmail.contains(".")) {
            _uiState.update { it.copy(errorMessage = "Vui lòng nhập email hợp lệ.", serverMessage = null) }
            return
        }
        if (password.length < 6) {
            _uiState.update { it.copy(errorMessage = "Mật khẩu phải có ít nhất 6 ký tự.", serverMessage = null) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, serverMessage = null) }
            val res = authRepository.login(trimmedEmail, password)
            res.onSuccess { user ->
                AilangFirebaseMessagingService.syncCurrentTokenBestEffort(authRepository)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isAuthenticated = true,
                        userId = user.userId,
                        fullName = user.fullName,
                        role = user.role,
                        user = user,
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun register(email: String, password: String, fullName: String) {
        val trimmedName = fullName.trim()
        val trimmedEmail = email.trim()
        if (trimmedName.length < 2) {
            _uiState.update { it.copy(errorMessage = "Vui lòng nhập họ và tên (tối thiểu 2 ký tự).", serverMessage = null) }
            return
        }
        if (trimmedEmail.isEmpty() || !trimmedEmail.contains("@") || !trimmedEmail.contains(".")) {
            _uiState.update { it.copy(errorMessage = "Vui lòng nhập email hợp lệ.", serverMessage = null) }
            return
        }
        if (password.length < 6) {
            _uiState.update { it.copy(errorMessage = "Mật khẩu phải có ít nhất 6 ký tự.", serverMessage = null) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, serverMessage = null) }
            val res = authRepository.register(trimmedEmail, password, trimmedName, "A1")
            res.onSuccess {
                login(trimmedEmail, password)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            authRepository.logout()
            _uiState.value = AuthUiState(
                isAuthenticated = false,
                serverUrl = authRepository.getServerUrl(),
            )
        }
    }
}
