package com.dnc.ailang.data.repository

import com.dnc.ailang.data.remote.ApiService
import com.dnc.ailang.data.remote.ApproveSubmissionRequestDto
import com.dnc.ailang.data.remote.AssignmentCreateDto
import com.dnc.ailang.data.remote.AssignmentDto
import com.dnc.ailang.data.remote.LearningItemCreateDto
import com.dnc.ailang.data.remote.ServerAutoDiscoverer
import com.dnc.ailang.data.remote.SubmissionDto
import com.dnc.ailang.data.remote.UserAdminUpdateDto
import com.dnc.ailang.data.remote.UserDto
import com.dnc.ailang.domain.model.AgreementAnalytics
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.LearningItem
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.model.SubmissionStatus
import com.dnc.ailang.domain.model.User
import com.dnc.ailang.domain.model.UserRole
import com.dnc.ailang.domain.repository.AdminRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class AdminRepositoryImpl(
    private val apiService: ApiService,
    private val serverAutoDiscoverer: ServerAutoDiscoverer,
) : AdminRepository {

    private suspend fun <T> callWithAutoDiscovery(block: suspend () -> T): T {
        return try {
            block()
        } catch (ioe: IOException) {
            if (serverAutoDiscoverer.discoverAndSave() != null) {
                block()
            } else {
                throw ioe
            }
        }
    }

    override suspend fun getAgreementAnalytics(): Result<AgreementAnalytics> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery { apiService.getAgreementAnalytics() }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể tải thống kê (${resp.code()})")
            }
            val dto = resp.body()!!
            AgreementAnalytics(
                totalApproved = dto.totalApproved,
                meanAbsoluteError = dto.meanAbsoluteError,
                meanSignedBias = dto.meanSignedBias,
                agreementRatePercent = dto.agreementRatePercent,
                thresholdPoints = dto.thresholdPoints,
            )
        }
    }

    override suspend fun getSubmissionsQueue(status: String): Result<List<Submission>> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery { apiService.getAdminSubmissions(status) }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể tải hàng đợi chấm điểm (${resp.code()})")
            }
            resp.body()!!.map { it.toDomain() }
        }
    }

    override suspend fun approveSubmission(
        submissionId: String,
        lecturerScore: Double,
        lecturerFeedback: String,
    ): Result<Submission> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery {
                apiService.approveSubmission(
                    submissionId,
                    ApproveSubmissionRequestDto(lecturerScore, lecturerFeedback),
                )
            }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể duyệt điểm (${resp.code()})")
            }
            resp.body()!!.toDomain()
        }
    }

    override suspend fun getAssignments(skillType: SkillType?): Result<List<Assignment>> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery { apiService.getAssignments(skillType?.name) }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể tải bài tập (${resp.code()})")
            }
            resp.body()!!.map { it.toDomain() }
        }
    }

    override suspend fun createAssignment(
        skillType: SkillType,
        title: String,
        contentPrompt: String,
        difficultyLevel: String,
        referenceText: String,
    ): Result<Assignment> = withContext(Dispatchers.IO) {
        runCatching {
            val refMap: Map<String, Any> = when (skillType) {
                SkillType.SPEAKING -> mapOf(
                    "expected_text" to referenceText.ifBlank { contentPrompt },
                    "difficulty_level" to difficultyLevel,
                )
                SkillType.LISTENING, SkillType.READING -> mapOf(
                    "accepted_answers" to listOf(referenceText.ifBlank { contentPrompt }),
                    "difficulty_level" to difficultyLevel,
                )
                SkillType.WRITING -> mapOf(
                    "topic" to referenceText.ifBlank { contentPrompt },
                    "min_words" to 60,
                    "max_words" to 200,
                    "difficulty_level" to difficultyLevel,
                )
            }
            val resp = callWithAutoDiscovery {
                apiService.createAdminAssignment(
                    AssignmentCreateDto(
                        skillType = skillType.name,
                        title = title,
                        contentPrompt = contentPrompt,
                        referenceAnswers = refMap,
                    )
                )
            }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể tạo bài tập (${resp.code()})")
            }
            resp.body()!!.toDomain()
        }
    }

    override suspend fun deleteAssignment(assignmentId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery { apiService.deleteAdminAssignment(assignmentId) }
            if (!resp.isSuccessful) {
                error("Không thể xóa bài tập (${resp.code()})")
            }
        }
    }

    override suspend fun getLearningItems(): Result<List<LearningItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery { apiService.getLearningItems() }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể tải học liệu (${resp.code()})")
            }
            resp.body()!!.map {
                LearningItem(
                    itemId = it.itemId,
                    contentText = it.contentText,
                    ipaTranscription = it.ipaTranscription,
                    sampleAudioUrl = it.sampleAudioUrl,
                    difficultyLevel = it.difficultyLevel,
                    topicTag = it.topicTag,
                )
            }
        }
    }

    override suspend fun createLearningItem(
        contentText: String,
        ipaTranscription: String,
        difficultyLevel: String,
        topicTag: String,
    ): Result<LearningItem> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery {
                apiService.createAdminLearningItem(
                    LearningItemCreateDto(
                        contentText = contentText,
                        ipaTranscription = ipaTranscription,
                        difficultyLevel = difficultyLevel,
                        topicTag = topicTag,
                    )
                )
            }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể tạo thẻ học (${resp.code()})")
            }
            val dto = resp.body()!!
            LearningItem(
                itemId = dto.itemId,
                contentText = dto.contentText,
                ipaTranscription = dto.ipaTranscription,
                sampleAudioUrl = dto.sampleAudioUrl,
                difficultyLevel = dto.difficultyLevel,
                topicTag = dto.topicTag,
            )
        }
    }

    override suspend fun deleteLearningItem(itemId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery { apiService.deleteAdminLearningItem(itemId) }
            if (!resp.isSuccessful) {
                error("Không thể xóa thẻ học (${resp.code()})")
            }
        }
    }

    override suspend fun getUsers(): Result<List<User>> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery { apiService.getAdminUsers() }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể tải danh sách tài khoản (${resp.code()})")
            }
            resp.body()!!.map { it.toDomain() }
        }
    }

    override suspend fun updateUser(
        userId: String,
        role: UserRole?,
        isActive: Boolean?,
        currentLevel: String?,
    ): Result<User> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery {
                apiService.updateAdminUser(
                    userId = userId,
                    body = UserAdminUpdateDto(
                        role = role?.name,
                        isActive = isActive,
                        currentLevel = currentLevel,
                    ),
                )
            }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể cập nhật tài khoản (${resp.code()})")
            }
            resp.body()!!.toDomain()
        }
    }

    private fun SubmissionDto.toDomain() = Submission(
        submissionId = submissionId,
        userId = userId,
        assignmentId = assignmentId,
        studentAnswer = studentAnswer,
        aiScore = aiScore,
        aiFeedbackJson = aiFeedback?.toString() ?: "{}",
        lecturerScore = lecturerScore,
        lecturerFeedback = lecturerFeedback,
        reviewedBy = reviewedBy,
        finalScore = finalScore,
        status = SubmissionStatus.valueOf(status),
        interRaterAgreement = interRaterAgreement,
        submittedAt = submittedAt,
        approvedAt = approvedAt,
        isSynced = true,
    )

    private fun AssignmentDto.toDomain() = Assignment(
        assignmentId = assignmentId,
        createdBy = createdBy,
        skillType = SkillType.valueOf(skillType),
        title = title,
        contentPrompt = contentPrompt,
        mediaUrl = mediaUrl,
        referenceAnswersJson = referenceAnswers?.toString() ?: "{}",
    )

    private fun UserDto.toDomain() = User(
        userId = userId,
        email = email,
        fullName = fullName,
        role = UserRole.valueOf(role),
        currentLevel = currentLevel,
        fcmToken = fcmToken,
        isActive = isActive,
    )
}
