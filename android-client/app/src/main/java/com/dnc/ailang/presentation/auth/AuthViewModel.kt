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
    val username: String? = null,
    val fullName: String? = null,
    val currentLevel: String? = null,
    val role: UserRole = UserRole.LEARNER,
    val user: User? = null,
    val savedRememberMe: Boolean = false,
    val savedUsername: String = "",
    val savedPassword: String = "",
    val serverUrl: String = "",
    val serverMessage: String? = null,
    val errorMessage: String? = null,
)

class AuthViewModel(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    @Volatile
    private var manualLogoutInProgress: Boolean = false

    init {
        val cachedToken = authRepository.getCachedToken()
        val hasValid = authRepository.hasValidSession()
        if (!cachedToken.isNullOrBlank() && !hasValid) {
            val saved = authRepository.loadRememberedCredentials()
            if (saved.rememberMe && saved.username.isNotBlank() && saved.password.isNotBlank()) {
                login(saved.username, saved.password, rememberMe = true)
            } else {
                viewModelScope.launch {
                    authRepository.logout()
                    _uiState.update {
                        it.copy(
                            isAuthenticated = false,
                            errorMessage = "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            authRepository.sessionExpiredEvents.collect { reason ->
                if (manualLogoutInProgress || !_uiState.value.isAuthenticated) {
                    return@collect
                }
                val saved = authRepository.loadRememberedCredentials()
                _uiState.value = AuthUiState(
                    isAuthenticated = false,
                    savedRememberMe = saved.rememberMe,
                    savedUsername = saved.username,
                    savedPassword = saved.password,
                    serverUrl = authRepository.getServerUrl(),
                    errorMessage = reason,
                )
            }
        }
    }

    private fun buildInitialState(): AuthUiState {
        val saved = authRepository.loadRememberedCredentials()
        return AuthUiState(
            isAuthenticated = authRepository.hasValidSession(),
            userId = authRepository.getCachedUserId(),
            username = authRepository.getCachedUsername(),
            fullName = authRepository.getCachedFullName(),
            currentLevel = authRepository.getCachedCurrentLevel(),
            role = authRepository.getCachedRole()
                ?.let { runCatching { UserRole.valueOf(it) }.getOrNull() }
                ?: UserRole.LEARNER,
            savedRememberMe = saved.rememberMe,
            savedUsername = saved.username,
            savedPassword = saved.password,
            serverUrl = authRepository.getServerUrl(),
        )
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, serverMessage = null) }
    }

    fun syncProfileSnapshot(user: User) {
        _uiState.update {
            it.copy(
                fullName = user.fullName,
                username = user.username,
                currentLevel = user.currentLevel,
                user = user,
            )
        }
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

    fun login(username: String, password: String, rememberMe: Boolean) {
        manualLogoutInProgress = false
        val trimmedId = username.trim()
        if (trimmedId.length < 3) {
            _uiState.update {
                it.copy(errorMessage = "Vui lòng nhập tên đăng nhập hoặc email hợp lệ.", serverMessage = null)
            }
            return
        }
        if (password.length < 6) {
            _uiState.update { it.copy(errorMessage = "Mật khẩu phải có ít nhất 6 ký tự.", serverMessage = null) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, serverMessage = null) }
            val res = authRepository.login(trimmedId, password)
            res.onSuccess { user ->
                if (rememberMe) {
                    authRepository.saveRememberedCredentials(trimmedId, password)
                } else {
                    authRepository.clearRememberedCredentials()
                }
                AilangFirebaseMessagingService.syncCurrentTokenBestEffort(authRepository)
                val saved = authRepository.loadRememberedCredentials()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isAuthenticated = true,
                        userId = user.userId,
                        username = user.username,
                        fullName = user.fullName,
                        currentLevel = user.currentLevel,
                        role = user.role,
                        user = user,
                        savedRememberMe = saved.rememberMe,
                        savedUsername = saved.username,
                        savedPassword = saved.password,
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun register(username: String, email: String, password: String, fullName: String) {
        manualLogoutInProgress = false
        val trimmedName = fullName.trim()
        val trimmedUsername = username.trim()
        val trimmedEmail = email.trim()
        if (trimmedName.length < 2) {
            _uiState.update {
                it.copy(errorMessage = "Vui lòng nhập họ và tên (tối thiểu 2 ký tự).", serverMessage = null)
            }
            return
        }
        if (!USERNAME_REGEX.matches(trimmedUsername)) {
            _uiState.update {
                it.copy(
                    errorMessage = "Tên đăng nhập gồm 3–32 ký tự không dấu (chữ, số, _, ., -).",
                    serverMessage = null,
                )
            }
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
            val res = authRepository.register(trimmedUsername, trimmedEmail, password, trimmedName, "A1")
            res.onSuccess {
                login(trimmedUsername, password, rememberMe = _uiState.value.savedRememberMe)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun logout() {
        manualLogoutInProgress = true
        val saved = authRepository.loadRememberedCredentials()
        val serverUrl = authRepository.getServerUrl()
        _uiState.value = AuthUiState(
            isAuthenticated = false,
            savedRememberMe = saved.rememberMe,
            savedUsername = saved.username,
            savedPassword = saved.password,
            serverUrl = serverUrl,
            errorMessage = null,
            serverMessage = null,
        )
        viewModelScope.launch {
            authRepository.logout()
            _uiState.update { it.copy(errorMessage = null, serverMessage = null) }
        }
    }

    companion object {
        private val USERNAME_REGEX = Regex("^[A-Za-z0-9_.-]{3,32}$")
    }
}
