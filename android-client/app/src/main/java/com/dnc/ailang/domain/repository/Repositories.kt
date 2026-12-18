package com.dnc.ailang.domain.repository

import com.dnc.ailang.domain.model.AgreementAnalytics
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.DailyPlanItem
import com.dnc.ailang.domain.model.LearningItem
import com.dnc.ailang.domain.model.ReviewRating
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.model.User
import com.dnc.ailang.domain.model.UserRole
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    suspend fun login(email: String, password: String): Result<User>
    suspend fun register(email: String, password: String, fullName: String, level: String): Result<User>
    suspend fun updateFcmToken(fcmToken: String): Result<Unit>
    fun getCachedToken(): String?
    fun getCachedUserId(): String?
    fun getCachedRole(): String?
    fun getCachedFullName(): String?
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
    ): Result<Assignment>
    suspend fun deleteAssignment(assignmentId: String): Result<Unit>
    suspend fun getLearningItems(): Result<List<LearningItem>>
    suspend fun createLearningItem(
        contentText: String,
        ipaTranscription: String,
        difficultyLevel: String,
        topicTag: String,
    ): Result<LearningItem>
    suspend fun deleteLearningItem(itemId: String): Result<Unit>
    suspend fun getUsers(): Result<List<User>>
    suspend fun updateUser(
        userId: String,
        role: UserRole? = null,
        isActive: Boolean? = null,
        currentLevel: String? = null,
    ): Result<User>
}
