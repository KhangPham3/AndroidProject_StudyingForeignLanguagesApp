package com.dnc.ailang.data.repository

import com.dnc.ailang.data.local.AilangDatabase
import com.dnc.ailang.data.local.TokenStore
import com.dnc.ailang.data.remote.ApiService
import com.dnc.ailang.data.remote.FcmTokenRequestDto
import com.dnc.ailang.data.remote.LoginRequestDto
import com.dnc.ailang.data.remote.RegisterRequestDto
import com.dnc.ailang.domain.model.User
import com.dnc.ailang.domain.model.UserRole
import com.dnc.ailang.domain.repository.AuthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AuthRepositoryImpl(
    private val apiService: ApiService,
    private val tokenStore: TokenStore,
    private val database: AilangDatabase,
) : AuthRepository {

    override suspend fun login(email: String, password: String): Result<User> = withContext(Dispatchers.IO) {
        runCatching {
            val previousUserId = tokenStore.getUserId()
            val resp = apiService.login(LoginRequestDto(email, password))
            if (!resp.isSuccessful || resp.body() == null) {
                error("Login failed (${resp.code()}): ${resp.errorBody()?.string().orEmpty()}")
            }
            val body = resp.body()!!
            if (previousUserId != null && previousUserId != body.user.userId) {
                clearUserScopedRoomData()
            }
            tokenStore.saveAuth(
                token = body.accessToken,
                userId = body.user.userId,
                fullName = body.user.fullName,
                role = body.user.role,
            )
            User(
                userId = body.user.userId,
                email = body.user.email,
                fullName = body.user.fullName,
                role = UserRole.valueOf(body.user.role),
                currentLevel = body.user.currentLevel,
                fcmToken = body.user.fcmToken,
                isActive = body.user.isActive,
            )
        }
    }

    override suspend fun register(
        email: String,
        password: String,
        fullName: String,
        level: String,
    ): Result<User> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = apiService.register(RegisterRequestDto(email, password, fullName, level))
            if (!resp.isSuccessful || resp.body() == null) {
                error("Register failed (${resp.code()}): ${resp.errorBody()?.string().orEmpty()}")
            }
            val dto = resp.body()!!
            User(
                userId = dto.userId,
                email = dto.email,
                fullName = dto.fullName,
                role = UserRole.valueOf(dto.role),
                currentLevel = dto.currentLevel,
                fcmToken = dto.fcmToken,
                isActive = dto.isActive,
            )
        }
    }

    override suspend fun updateFcmToken(fcmToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = apiService.updateFcmToken(FcmTokenRequestDto(fcmToken))
            if (!resp.isSuccessful) {
                error("FCM token update failed (${resp.code()})")
            }
        }
    }

    override fun getCachedToken(): String? = tokenStore.getToken()
    override fun getCachedUserId(): String? = tokenStore.getUserId()
    override fun getServerUrl(): String = tokenStore.getServerBaseUrl()
    override fun updateServerUrl(rawInput: String): Result<String> = tokenStore.saveServerBaseUrl(rawInput)

    override suspend fun logout() = withContext(Dispatchers.IO) {
        tokenStore.clear()
        clearUserScopedRoomData()
    }

    private suspend fun clearUserScopedRoomData() {
        database.learningDao().clearMemoryStates()
        database.learningDao().clearReviewLogs()
        database.assignmentDao().clearSubmissions()
    }
}
