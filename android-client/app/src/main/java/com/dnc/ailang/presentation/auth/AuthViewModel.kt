package com.dnc.ailang.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dnc.ailang.domain.model.User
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
            serverUrl = authRepository.getServerUrl(),
        )
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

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
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, serverMessage = null) }
            val res = authRepository.login(email.trim(), password)
            res.onSuccess { user ->
                AilangFirebaseMessagingService.syncCurrentTokenBestEffort(authRepository)
                _uiState.update { it.copy(isLoading = false, isAuthenticated = true, user = user) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun register(email: String, password: String, fullName: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, serverMessage = null) }
            val res = authRepository.register(email.trim(), password, fullName.trim(), "A1")
            res.onSuccess {
                login(email, password)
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
