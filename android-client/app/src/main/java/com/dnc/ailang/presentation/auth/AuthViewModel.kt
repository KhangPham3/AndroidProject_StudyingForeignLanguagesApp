package com.dnc.ailang.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dnc.ailang.domain.model.User
import com.dnc.ailang.domain.model.UserRole
import com.dnc.ailang.domain.repository.AuthRepository
import com.dnc.ailang.worker.AilangFirebaseMessagingService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    val showForgotFlow: Boolean = false,
    val forgotStep: Int = 1,
    val forgotEmail: String = "",
    val forgotOtp: String = "",
    val forgotLoading: Boolean = false,
    val forgotError: String? = null,
    val forgotMessage: String? = null,
    val forgotCooldownSec: Int = 0,
)

class AuthViewModel(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    @Volatile
    private var manualLogoutInProgress: Boolean = false
    private var logoutJob: Job? = null
    private var cooldownJob: Job? = null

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

    fun openForgotPasswordDialog(initialEmail: String = "") {
        val prefill = initialEmail.trim().takeIf { it.contains("@") } ?: ""
        _uiState.update {
            it.copy(
                showForgotFlow = true,
                forgotStep = 1,
                forgotEmail = prefill,
                forgotOtp = "",
                forgotLoading = false,
                forgotError = null,
                forgotMessage = null,
            )
        }
    }

    fun dismissForgotPasswordDialog() {
        cooldownJob?.cancel()
        _uiState.update {
            it.copy(
                showForgotFlow = false,
                forgotStep = 1,
                forgotOtp = "",
                forgotLoading = false,
                forgotError = null,
                forgotMessage = null,
                forgotCooldownSec = 0,
            )
        }
    }

    fun goBackForgotStep() {
        if (_uiState.value.forgotLoading) return
        val step = _uiState.value.forgotStep
        when {
            step >= 3 -> _uiState.update {
                it.copy(forgotStep = 2, forgotError = null, forgotMessage = null)
            }
            step == 2 -> backToForgotEmailStep()
            else -> dismissForgotPasswordDialog()
        }
    }

    fun backToForgotEmailStep() {
        cooldownJob?.cancel()
        _uiState.update {
            it.copy(
                forgotStep = 1,
                forgotOtp = "",
                forgotError = null,
                forgotMessage = null,
                forgotCooldownSec = 0,
            )
        }
    }

    fun requestPasswordResetOtp(email: String, isResend: Boolean = false) {
        if (_uiState.value.forgotLoading) return
        val trimmed = email.trim()
        if (trimmed.isEmpty() || !trimmed.contains("@") || !trimmed.contains(".")) {
            _uiState.update {
                it.copy(forgotError = "Vui lòng nhập địa chỉ email hợp lệ.", forgotMessage = null)
            }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    forgotLoading = true,
                    forgotEmail = trimmed,
                    forgotOtp = "",
                    forgotError = null,
                    forgotMessage = null,
                )
            }
            val res = authRepository.forgotPassword(trimmed)
            res.onSuccess {
                startForgotCooldown(30)
                _uiState.update {
                    it.copy(
                        forgotLoading = false,
                        forgotStep = 2,
                        forgotMessage = if (isResend) "Đã gửi lại mã OTP mới tới Gmail của bạn." else null,
                        forgotError = null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        forgotLoading = false,
                        forgotError = err.message ?: "Không thể kết nối máy chủ. Vui lòng thử lại.",
                    )
                }
            }
        }
    }

    fun resendPasswordResetOtp() {
        if (_uiState.value.forgotLoading || _uiState.value.forgotCooldownSec > 0) return
        requestPasswordResetOtp(_uiState.value.forgotEmail, isResend = true)
    }

    fun verifyPasswordResetOtp(otp: String) {
        if (_uiState.value.forgotLoading) return
        val email = _uiState.value.forgotEmail.trim()
        val cleanedOtp = otp.trim()
        if (!OTP_REGEX.matches(cleanedOtp)) {
            _uiState.update {
                it.copy(forgotError = "Mã OTP phải gồm đúng 6 chữ số.", forgotMessage = null)
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(forgotLoading = true, forgotError = null, forgotMessage = null) }
            val res = authRepository.verifyResetOtp(email, cleanedOtp)
            res.onSuccess { msg ->
                _uiState.update {
                    it.copy(
                        forgotLoading = false,
                        forgotOtp = cleanedOtp,
                        forgotStep = 3,
                        forgotMessage = msg,
                        forgotError = null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        forgotLoading = false,
                        forgotError = err.message ?: "Mã OTP không chính xác hoặc đã hết hạn.",
                    )
                }
            }
        }
    }

    fun submitResetPassword(newPassword: String, confirmPassword: String) {
        if (_uiState.value.forgotLoading) return
        val email = _uiState.value.forgotEmail.trim()
        val cleanedOtp = _uiState.value.forgotOtp.trim()
        if (!OTP_REGEX.matches(cleanedOtp)) {
            _uiState.update {
                it.copy(
                    forgotStep = 2,
                    forgotError = "Vui lòng xác thực mã OTP 6 chữ số trước.",
                    forgotMessage = null,
                )
            }
            return
        }
        if (newPassword.length < 6) {
            _uiState.update {
                it.copy(forgotError = "Mật khẩu mới phải có ít nhất 6 ký tự.", forgotMessage = null)
            }
            return
        }
        if (newPassword != confirmPassword) {
            _uiState.update {
                it.copy(forgotError = "Mật khẩu xác nhận không khớp.", forgotMessage = null)
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(forgotLoading = true, forgotError = null, forgotMessage = null) }
            val res = authRepository.resetPassword(email, cleanedOtp, newPassword)
            res.onSuccess { msg ->
                cooldownJob?.cancel()
                val saved = authRepository.loadRememberedCredentials()
                val resetRemembered = if (saved.rememberMe) {
                    authRepository.clearRememberedCredentials()
                    true
                } else {
                    false
                }
                _uiState.update {
                    it.copy(
                        forgotLoading = false,
                        showForgotFlow = false,
                        forgotStep = 1,
                        forgotOtp = "",
                        forgotCooldownSec = 0,
                        forgotError = null,
                        forgotMessage = null,
                        savedPassword = if (resetRemembered) "" else it.savedPassword,
                        savedRememberMe = if (resetRemembered) false else it.savedRememberMe,
                        errorMessage = null,
                        serverMessage = msg,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        forgotLoading = false,
                        forgotError = err.message ?: "Không thể đặt lại mật khẩu. Vui lòng thử lại.",
                    )
                }
            }
        }
    }

    private fun startForgotCooldown(seconds: Int) {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            for (remaining in seconds downTo 0) {
                _uiState.update { it.copy(forgotCooldownSec = remaining) }
                if (remaining > 0) delay(1000L)
            }
        }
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
            logoutJob?.join()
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
        cooldownJob?.cancel()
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
        logoutJob = viewModelScope.launch {
            authRepository.logout()
            _uiState.update { it.copy(errorMessage = null, serverMessage = null) }
        }
    }

    companion object {
        private val USERNAME_REGEX = Regex("^[A-Za-z0-9_.-]{3,32}$")
        private val OTP_REGEX = Regex("^\\d{6}$")
    }
}
