package com.dnc.ailang.data.repository

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.dnc.ailang.worker.SyncWorker
import com.dnc.ailang.data.local.AilangDatabase
import com.dnc.ailang.data.local.SavedCredentials
import com.dnc.ailang.data.local.TokenStore
import com.dnc.ailang.data.remote.ApiService
import com.dnc.ailang.data.remote.AssignmentDto
import com.dnc.ailang.data.remote.FcmTokenRequestDto
import com.dnc.ailang.data.remote.ForgotPasswordRequestDto
import com.dnc.ailang.data.remote.LoginRequestDto
import com.dnc.ailang.data.remote.RegisterRequestDto
import com.dnc.ailang.data.remote.ResetPasswordRequestDto
import com.dnc.ailang.data.remote.VerifyOtpRequestDto
import com.dnc.ailang.data.remote.ServerAutoDiscoverer
import com.dnc.ailang.data.remote.UserDto
import com.dnc.ailang.data.remote.UserProfileUpdateDto
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.User
import com.dnc.ailang.domain.model.UserRecommendations
import com.dnc.ailang.domain.model.UserRole
import com.dnc.ailang.domain.repository.AuthRepository
import com.dnc.ailang.presentation.components.capitalizeEachWord
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext
import java.io.IOException

class AuthRepositoryImpl(
    private val context: Context,
    private val apiService: ApiService,
    private val tokenStore: TokenStore,
    private val database: AilangDatabase,
    private val serverAutoDiscoverer: ServerAutoDiscoverer,
) : AuthRepository {

    override val sessionExpiredEvents: SharedFlow<String> = tokenStore.sessionExpiredEvents

    override fun hasValidSession(): Boolean = tokenStore.isTokenValid()

    private val gson = Gson()

    override suspend fun login(username: String, password: String): Result<User> = withContext(Dispatchers.IO) {
        runCatching {
            val previousUserId = tokenStore.getUserId()
            val resp = executeWithAutoDiscovery {
                apiService.login(LoginRequestDto(username = username.trim(), password = password))
            }
            if (!resp.isSuccessful || resp.body() == null) {
                val msg = when (resp.code()) {
                    400, 401, 403 -> "Tên đăng nhập/email hoặc mật khẩu không đúng."
                    422 -> "Thông tin chưa hợp lệ. Kiểm tra lại tên đăng nhập và mật khẩu (tối thiểu 6 ký tự)."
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
                username = body.user.username,
                currentLevel = body.user.currentLevel,
                targetLevel = body.user.targetLevel,
            )
            // Resume any preserved offline queue for the authenticated user
            val syncRequest = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "ailang_offline_sync",
                ExistingWorkPolicy.KEEP,
                syncRequest,
            )
            body.user.toDomain()
        }
    }

    override suspend fun register(
        username: String,
        email: String,
        password: String,
        fullName: String,
        level: String,
    ): Result<User> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = executeWithAutoDiscovery {
                apiService.register(
                    RegisterRequestDto(
                        username = username.trim(),
                        email = email.trim(),
                        password = password,
                        fullName = capitalizeEachWord(fullName),
                        currentLevel = level,
                    )
                )
            }
            if (!resp.isSuccessful || resp.body() == null) {
                val errBody = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
                val msg = when {
                    resp.code() == 409 && errBody.contains("đăng nhập", ignoreCase = true) ->
                        "Tên đăng nhập này đã tồn tại. Vui lòng chọn tên khác."
                    resp.code() == 409 && errBody.contains("email", ignoreCase = true) ->
                        "Email này đã được đăng ký. Vui lòng đăng nhập hoặc dùng email khác."
                    resp.code() == 400 || resp.code() == 409 ->
                        "Tên đăng nhập hoặc email đã được sử dụng."
                    resp.code() == 422 ->
                        "Thông tin chưa hợp lệ. Tên đăng nhập 3–32 ký tự không dấu, email hợp lệ và mật khẩu ≥ 6 ký tự."
                    else -> "Lỗi máy chủ (${resp.code()}). Vui lòng thử lại sau."
                }
                error(msg)
            }
            resp.body()!!.toDomain()
        }
    }

    override suspend fun forgotPassword(email: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = executeWithAutoDiscovery {
                apiService.forgotPassword(ForgotPasswordRequestDto(email = email.trim()))
            }
            if (!resp.isSuccessful) {
                val detail = extractErrorDetail(resp.errorBody()?.string())
                val msg = when {
                    detail.isNotBlank() -> detail
                    resp.code() == 404 -> "Email này chưa được đăng ký trong hệ thống."
                    resp.code() == 403 -> "Tài khoản gắn với email này đã bị vô hiệu hóa."
                    resp.code() == 429 -> "Bạn vừa yêu cầu mã OTP. Vui lòng đợi 30 giây trước khi gửi lại."
                    resp.code() == 422 -> "Địa chỉ email không hợp lệ."
                    else -> "Không thể gửi mã OTP (${resp.code()})."
                }
                error(msg)
            }
            resp.body()?.message?.takeIf { it.isNotBlank() }
                ?: "Mã OTP 6 chữ số đã được gửi tới email của bạn (hiệu lực 5 phút)."
        }
    }

    override suspend fun verifyResetOtp(email: String, otp: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = executeWithAutoDiscovery {
                apiService.verifyResetOtp(
                    VerifyOtpRequestDto(
                        email = email.trim(),
                        otp = otp.trim(),
                    )
                )
            }
            if (!resp.isSuccessful) {
                val detail = extractErrorDetail(resp.errorBody()?.string())
                val msg = when {
                    detail.isNotBlank() -> detail
                    resp.code() == 400 -> "Mã OTP không chính xác hoặc đã hết hạn."
                    resp.code() == 422 -> "Mã OTP phải gồm đúng 6 chữ số."
                    else -> "Không thể xác thực mã OTP (${resp.code()})."
                }
                error(msg)
            }
            resp.body()?.message?.takeIf { it.isNotBlank() }
                ?: "Xác thực mã OTP thành công. Vui lòng nhập mật khẩu mới."
        }
    }

    override suspend fun resetPassword(
        email: String,
        otp: String,
        newPassword: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = executeWithAutoDiscovery {
                apiService.resetPassword(
                    ResetPasswordRequestDto(
                        email = email.trim(),
                        otp = otp.trim(),
                        newPassword = newPassword,
                    )
                )
            }
            if (!resp.isSuccessful) {
                val detail = extractErrorDetail(resp.errorBody()?.string())
                val msg = when {
                    detail.isNotBlank() -> detail
                    resp.code() == 400 -> "Mã OTP không chính xác hoặc đã hết hạn."
                    resp.code() == 422 -> "Mã OTP phải gồm 6 chữ số và mật khẩu tối thiểu 6 ký tự."
                    else -> "Không thể đặt lại mật khẩu (${resp.code()})."
                }
                error(msg)
            }
            resp.body()?.message?.takeIf { it.isNotBlank() }
                ?: "Đặt lại mật khẩu thành công. Bạn có thể đăng nhập bằng mật khẩu mới."
        }
    }

    private fun extractErrorDetail(rawBody: String?): String {
        if (rawBody.isNullOrBlank()) return ""
        return runCatching {
            val root = gson.fromJson(rawBody, com.google.gson.JsonObject::class.java)
            val detail = root?.get("detail") ?: return@runCatching ""
            when {
                detail.isJsonPrimitive -> detail.asString
                detail.isJsonArray && detail.asJsonArray.size() > 0 ->
                    detail.asJsonArray[0].asJsonObject?.get("msg")?.asString.orEmpty()
                else -> ""
            }
        }.getOrDefault("")
    }

    override suspend fun updateProfile(
        fullName: String?,
        birthDate: String?,
        gender: String?,
        occupation: String?,
        targetLevels: List<String>,
        learningGoals: List<String>,
    ): Result<User> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanedTargets = targetLevels.map { it.trim().uppercase() }.filter { it.isNotBlank() }.distinct()
                .ifEmpty { listOf("B2") }
            val cleanedGoals = learningGoals.map { it.trim().uppercase() }.filter { it.isNotBlank() }.distinct()
            val normalizedName = fullName?.trim()?.takeIf { it.isNotEmpty() }?.let { capitalizeEachWord(it) }
            val resp = executeWithAutoDiscovery {
                apiService.updateProfile(
                    UserProfileUpdateDto(
                        fullName = normalizedName,
                        birthDate = birthDate?.takeIf { it.isNotBlank() },
                        gender = gender,
                        occupation = occupation,
                        targetLevel = cleanedTargets.joinToString(","),
                        targetLevels = cleanedTargets,
                        learningGoal = cleanedGoals.joinToString(",").ifBlank { null },
                        learningGoals = cleanedGoals,
                    )
                )
            }
            if (!resp.isSuccessful || resp.body() == null) {
                val msg = when (resp.code()) {
                    401 -> "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                    403 -> "Chỉ quản trị viên (Admin) mới có thể thay đổi họ và tên."
                    else -> "Không thể cập nhật hồ sơ (${resp.code()})."
                }
                error(msg)
            }
            val user = resp.body()!!.toDomain()
            tokenStore.updateCachedProfile(user.fullName, user.currentLevel, user.targetLevel)
            user
        }
    }

    override suspend fun fetchProfile(): Result<User> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = executeWithAutoDiscovery { apiService.getMe() }
            if (!resp.isSuccessful || resp.body() == null) {
                val msg = if (resp.code() == 401) {
                    "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                } else {
                    "Không thể tải hồ sơ (${resp.code()})."
                }
                error(msg)
            }
            val user = resp.body()!!.toDomain()
            tokenStore.updateCachedProfile(user.fullName, user.currentLevel, user.targetLevel)
            user
        }
    }

    override suspend fun fetchRecommendations(): Result<UserRecommendations> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = executeWithAutoDiscovery { apiService.getUserRecommendations() }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể tải gợi ý lộ trình AI (${resp.code()}).")
            }
            val dto = resp.body()!!
            UserRecommendations(
                currentLevel = dto.currentLevel,
                targetLevel = dto.targetLevel,
                targetLevels = dto.targetLevels.ifEmpty {
                    dto.targetLevel.split(",").map { it.trim().uppercase() }.filter { it.isNotBlank() }.ifEmpty { listOf("B2") }
                },
                occupation = dto.occupation,
                learningGoal = dto.learningGoal,
                learningGoals = dto.learningGoals.ifEmpty {
                    dto.learningGoal.orEmpty().split(",").map { it.trim().uppercase() }.filter { it.isNotBlank() }
                },
                targetGapSteps = dto.targetGapSteps,
                focusTopics = dto.focusTopics,
                aiRoadmapSummary = dto.aiRoadmapSummary,
                recommendedAssignmentIds = dto.recommendedAssignmentIds,
                recommendedAssignments = dto.recommendedAssignments.map { it.toDomain() },
            )
        }
    }

    override suspend fun testAndDiscoverServer(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val found = serverAutoDiscoverer.discoverAndSave(forceRefresh = true)
            found ?: error("Không tìm thấy máy chủ đang hoạt động. Hãy kiểm tra mạng và Docker.")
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
    override fun getCachedUsername(): String? = tokenStore.getUsername()
    override fun getCachedRole(): String? = tokenStore.getRole()
    override fun getCachedFullName(): String? = tokenStore.getFullName()
    override fun getCachedCurrentLevel(): String? = tokenStore.getCurrentLevel()
    override fun getCachedTargetLevel(): String? = tokenStore.getTargetLevel()
    override fun loadRememberedCredentials(): SavedCredentials = tokenStore.loadRememberedCredentials()
    override fun saveRememberedCredentials(username: String, password: String) =
        tokenStore.saveRememberedCredentials(username, password)
    override fun clearRememberedCredentials() = tokenStore.clearRememberedCredentials()
    override fun getServerUrl(): String = tokenStore.getServerBaseUrl()
    override fun updateServerUrl(rawInput: String): Result<String> = tokenStore.saveServerBaseUrl(rawInput)

    override suspend fun logout() = withContext(Dispatchers.IO) {
        WorkManager.getInstance(context).cancelUniqueWork("ailang_offline_sync")
        tokenStore.clear()
        clearUserScopedRoomData()
    }

    private fun UserDto.toDomain(): User {
        val parsedTargets = targetLevels.ifEmpty {
            targetLevel.split(",").map { it.trim().uppercase() }.filter { it.isNotBlank() }
        }.ifEmpty { listOf("B2") }
        val parsedGoals = learningGoals.ifEmpty {
            learningGoal.orEmpty().split(",").map { it.trim().uppercase() }.filter { it.isNotBlank() }
        }
        return User(
            userId = userId,
            username = username,
            email = email,
            fullName = fullName,
            birthDate = birthDate,
            age = age,
            gender = gender,
            occupation = occupation,
            targetLevel = parsedTargets.joinToString(","),
            targetLevels = parsedTargets,
            learningGoal = parsedGoals.joinToString(",").ifBlank { null },
            learningGoals = parsedGoals,
            role = runCatching { UserRole.valueOf(role) }.getOrDefault(UserRole.LEARNER),
            currentLevel = currentLevel,
            fcmToken = fcmToken,
            isActive = isActive,
        )
    }

    private fun AssignmentDto.toDomain(): Assignment = Assignment(
        assignmentId = assignmentId,
        createdBy = createdBy,
        skillType = runCatching { SkillType.valueOf(skillType) }.getOrDefault(SkillType.READING),
        title = title,
        contentPrompt = contentPrompt,
        mediaUrl = mediaUrl,
        referenceAnswersJson = referenceAnswers?.let { gson.toJson(it) } ?: "{}",
    )

    private suspend fun <T> executeWithAutoDiscovery(block: suspend () -> T): T {
        return try {
            block()
        } catch (ioe: IOException) {
            val discovered = serverAutoDiscoverer.discoverAndSave(forceRefresh = true)
            if (discovered != null) {
                try {
                    return block()
                } catch (_: IOException) {
                    // Fall through to unified friendly network message below
                }
            }
            throw IllegalStateException(
                "Không thể kết nối máy chủ. Kiểm tra kết nối Internet (Wi-Fi/4G) và đảm bảo máy chủ Docker đang chạy.",
                ioe,
            )
        }
    }

    private suspend fun clearUserScopedRoomData() {
        // Preserve unsynced offline records (isSynced = 0) across logout/session expiry
        database.learningDao().clearMemoryStates()
        database.learningDao().clearSyncedReviewLogs()
        database.assignmentDao().clearSyncedSubmissions()
    }
}
