package com.dnc.ailang.domain.repository

import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.DailyPlanItem
import com.dnc.ailang.domain.model.ReviewRating
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.model.User
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    suspend fun login(email: String, password: String): Result<User>
    suspend fun register(email: String, password: String, fullName: String, level: String): Result<User>
    suspend fun updateFcmToken(fcmToken: String): Result<Unit>
    fun getCachedToken(): String?
    fun getCachedUserId(): String?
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
