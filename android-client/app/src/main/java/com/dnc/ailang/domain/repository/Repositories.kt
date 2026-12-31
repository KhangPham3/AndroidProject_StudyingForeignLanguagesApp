package com.dnc.ailang.domain.repository

import com.dnc.ailang.data.local.SavedCredentials
import com.dnc.ailang.domain.model.AgreementAnalytics
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.DailyPlanItem
import com.dnc.ailang.domain.model.LearningItem
import com.dnc.ailang.domain.model.PlacementAdminRecord
import com.dnc.ailang.domain.model.PlacementQuestion
import com.dnc.ailang.domain.model.PlacementResult
import com.dnc.ailang.domain.model.ReviewRating
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.model.User
import com.dnc.ailang.domain.model.UserRecommendations
import com.dnc.ailang.domain.model.UserRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow

interface AuthRepository {
    val sessionExpiredEvents: SharedFlow<String>
    fun hasValidSession(): Boolean
    suspend fun login(username: String, password: String): Result<User>
    suspend fun register(
        username: String,
        email: String,
        password: String,
        fullName: String,
        level: String,
    ): Result<User>
    suspend fun forgotPassword(email: String): Result<String>
    suspend fun verifyResetOtp(email: String, otp: String): Result<String>
    suspend fun resetPassword(email: String, otp: String, newPassword: String): Result<String>
    suspend fun fetchProfile(): Result<User>
    suspend fun updateProfile(
        fullName: String? = null,
        birthDate: String?,
        gender: String?,
        occupation: String?,
        targetLevels: List<String>,
        learningGoals: List<String>,
    ): Result<User>
    suspend fun fetchRecommendations(): Result<UserRecommendations>
    suspend fun testAndDiscoverServer(): Result<String>
    suspend fun updateFcmToken(fcmToken: String): Result<Unit>
    fun getCachedToken(): String?
    fun getCachedUserId(): String?
    fun getCachedUsername(): String?
    fun getCachedRole(): String?
    fun getCachedFullName(): String?
    fun getCachedCurrentLevel(): String?
    fun getCachedTargetLevel(): String?
    fun loadRememberedCredentials(): SavedCredentials
    fun saveRememberedCredentials(username: String, password: String)
    fun clearRememberedCredentials()
    fun getServerUrl(): String
    fun updateServerUrl(rawInput: String): Result<String>
    suspend fun logout()
}

interface StudyRepository {
    fun observeDailyPlan(): Flow<List<DailyPlanItem>>
    fun observePendingReviewCount(): Flow<Int>
    suspend fun refreshDailyPlan(): Result<Unit>
    suspend fun recordReviewOfflineFirst(itemId: String, rating: ReviewRating): Result<Unit>
}

interface AssignmentRepository {
    fun observeAssignments(skillType: SkillType?): Flow<List<Assignment>>
    fun observeMySubmissions(): Flow<List<Submission>>
    fun observePendingSubmissionCount(): Flow<Int>
    suspend fun refreshAssignments(skillType: SkillType?): Result<Unit>
    suspend fun submitAssignmentOfflineFirst(assignmentId: String, studentAnswer: String): Result<Submission>
    suspend fun refreshMySubmissions(): Result<Unit>
}

interface AdminRepository {
    suspend fun getAgreementAnalytics(): Result<AgreementAnalytics>
    suspend fun getSubmissionsQueue(status: String): Result<List<Submission>>
    suspend fun approveSubmission(
        submissionId: String,
        lecturerScore: Double,
        lecturerFeedback: String,
    ): Result<Submission>
    suspend fun getAssignments(skillType: SkillType? = null): Result<List<Assignment>>
    suspend fun createAssignment(
        skillType: SkillType,
        title: String,
        contentPrompt: String,
        difficultyLevel: String,
        referenceText: String,
        exerciseType: String = "",
        tags: List<String> = emptyList(),
    ): Result<Assignment>
    suspend fun updateAssignment(
        assignmentId: String,
        skillType: SkillType,
        title: String,
        contentPrompt: String,
        difficultyLevel: String,
        referenceText: String,
        exerciseType: String = "",
        tags: List<String> = emptyList(),
    ): Result<Assignment>
    suspend fun deleteAssignment(assignmentId: String): Result<Unit>
    suspend fun getLearningItems(): Result<List<LearningItem>>
    suspend fun createLearningItem(
        contentText: String,
        ipaTranscription: String,
        difficultyLevel: String,
        topicTag: String,
    ): Result<LearningItem>
    suspend fun updateLearningItem(
        itemId: String,
        contentText: String,
        ipaTranscription: String,
        difficultyLevel: String,
        topicTag: String,
    ): Result<LearningItem>
    suspend fun deleteLearningItem(itemId: String): Result<Unit>
    suspend fun getUsers(): Result<List<User>>
    suspend fun createUser(
        username: String,
        email: String,
        password: String,
        fullName: String,
        role: UserRole,
        currentLevel: String,
        birthDate: String? = null,
        gender: String? = null,
        isActive: Boolean = true,
    ): Result<User>
    suspend fun updateUser(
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
    ): Result<User>
    suspend fun getPlacementResults(): Result<List<PlacementAdminRecord>>
    suspend fun adjustPlacementResult(
        submissionId: String,
        adjustedLevel: String,
        lecturerNote: String,
        recommendedAssignmentIds: List<String>? = null,
    ): Result<PlacementAdminRecord>
}

interface PlacementRepository {
    suspend fun getPlacementTest(): Result<List<PlacementQuestion>>
    suspend fun submitPlacementTest(answers: Map<String, Int>): Result<PlacementResult>
    suspend fun getMyLatestPlacement(): Result<PlacementResult?>
}
