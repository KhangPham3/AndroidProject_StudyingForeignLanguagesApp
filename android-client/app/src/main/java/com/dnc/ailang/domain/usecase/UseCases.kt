package com.dnc.ailang.domain.usecase

import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.DailyPlanItem
import com.dnc.ailang.domain.model.ReviewRating
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.repository.AssignmentRepository
import com.dnc.ailang.domain.repository.StudyRepository
import kotlinx.coroutines.flow.Flow

class GetDailyPlanUseCase(private val studyRepository: StudyRepository) {
    operator fun invoke(): Flow<List<DailyPlanItem>> = studyRepository.observeDailyPlan()
    fun observePendingCount(): Flow<Int> = studyRepository.observePendingReviewCount()
    suspend fun refresh(): Result<Unit> = studyRepository.refreshDailyPlan()
}

class RecordReviewUseCase(private val studyRepository: StudyRepository) {
    suspend operator fun invoke(itemId: String, rating: ReviewRating): Result<Unit> =
        studyRepository.recordReviewOfflineFirst(itemId, rating)
}

class SubmitAssignmentUseCase(private val assignmentRepository: AssignmentRepository) {
    fun observeAssignments(skillType: SkillType?): Flow<List<Assignment>> =
        assignmentRepository.observeAssignments(skillType)

    fun observeSubmissions(): Flow<List<Submission>> =
        assignmentRepository.observeMySubmissions()

    fun observePendingCount(): Flow<Int> =
        assignmentRepository.observePendingSubmissionCount()

    suspend fun refresh(skillType: SkillType?): Result<Unit> =
        assignmentRepository.refreshAssignments(skillType)

    suspend fun refreshSubmissions(): Result<Unit> =
        assignmentRepository.refreshMySubmissions()

    suspend operator fun invoke(assignmentId: String, studentAnswer: String): Result<Submission> =
        assignmentRepository.submitAssignmentOfflineFirst(assignmentId, studentAnswer)
}
