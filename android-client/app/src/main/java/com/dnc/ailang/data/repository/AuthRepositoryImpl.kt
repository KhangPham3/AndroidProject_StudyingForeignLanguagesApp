package com.dnc.ailang.data.repository

import com.dnc.ailang.data.local.AilangDatabase
import com.dnc.ailang.data.local.TokenStore
import com.dnc.ailang.data.remote.ApiService
import com.dnc.ailang.data.remote.FcmTokenRequestDto
import com.dnc.ailang.data.remote.LoginRequestDto
import com.dnc.ailang.data.remote.RegisterRequestDto
import com.dnc.ailang.data.remote.ServerAutoDiscoverer
import com.dnc.ailang.domain.model.User
import com.dnc.ailang.domain.model.UserRole
import com.dnc.ailang.domain.repository.AuthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class AuthRepositoryImpl(
    private val apiService: ApiService,
    private val tokenStore: TokenStore,
    private val database: AilangDatabase,
    private val serverAutoDiscoverer: ServerAutoDiscoverer,
) : AuthRepository {

    override suspend fun login(email: String, password: String): Result<User> = withContext(Dispatchers.IO) {
        runCatching {
            val previousUserId = tokenStore.getUserId()
            val resp = executeWithAutoDiscovery {
                apiService.login(LoginRequestDto(email, password))
            }
            if (!resp.isSuccessful || resp.body() == null) {
                val msg = when (resp.code()) {
                    400, 401, 403 -> "Email hoặc mật khẩu không đúng."
                    422 -> "Thông tin chưa hợp lệ. Kiểm tra lại email và mật khẩu (tối thiểu 6 ký tự)."
                    else -> "Lỗi máy chủ (${resp.code()}). Vui lòng thử lại sau."
                }
                error(msg)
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
            val resp = executeWithAutoDiscovery {
                apiService.register(RegisterRequestDto(email, password, fullName, level))
            }
            if (!resp.isSuccessful || resp.body() == null) {
                val msg = when (resp.code()) {
                    400, 409 -> "Email này đã được đăng ký. Vui lòng đăng nhập hoặc dùng email khác."
                    422 -> "Thông tin chưa hợp lệ. Kiểm tra lại email và mật khẩu (tối thiểu 6 ký tự)."
                    else -> "Lỗi máy chủ (${resp.code()}). Vui lòng thử lại sau."
                }
                error(msg)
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
    override fun getCachedRole(): String? = tokenStore.getRole()
    override fun getCachedFullName(): String? = tokenStore.getFullName()
    override fun getServerUrl(): String = tokenStore.getServerBaseUrl()
    override fun updateServerUrl(rawInput: String): Result<String> = tokenStore.saveServerBaseUrl(rawInput)

    override suspend fun logout() = withContext(Dispatchers.IO) {
        tokenStore.clear()
        clearUserScopedRoomData()
    }

    private suspend fun <T> executeWithAutoDiscovery(block: suspend () -> T): T {
        return try {
            block()
        } catch (ioe: IOException) {
            val discovered = serverAutoDiscoverer.discoverAndSave()
            if (discovered != null) {
                try {
                    return block()
                } catch (_: IOException) {
                    // Fall through to unified friendly network message below
                }
            }
            throw IllegalStateException(
                "Không thể kết nối máy chủ. Hãy đảm bảo điện thoại và máy chủ đang dùng chung Wi-Fi.",
                ioe,
            )
        }
    }

    private suspend fun clearUserScopedRoomData() {
        database.learningDao().clearMemoryStates()
        database.learningDao().clearReviewLogs()
        database.assignmentDao().clearSubmissions()
    }
}
