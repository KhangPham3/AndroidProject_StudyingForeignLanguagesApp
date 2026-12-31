package com.dnc.ailang.data.repository

import com.dnc.ailang.data.remote.ApiService
import com.dnc.ailang.data.remote.ApproveSubmissionRequestDto
import com.dnc.ailang.data.remote.AssignmentCreateDto
import com.dnc.ailang.data.remote.AssignmentDto
import com.dnc.ailang.data.remote.AssignmentUpdateDto
import com.dnc.ailang.data.remote.LearningItemCreateDto
import com.dnc.ailang.data.remote.LearningItemUpdateDto
import com.dnc.ailang.data.remote.PlacementAdjustRequestDto
import com.dnc.ailang.data.remote.ServerAutoDiscoverer
import com.dnc.ailang.data.remote.SubmissionDto
import com.dnc.ailang.data.remote.UserAdminCreateDto
import com.dnc.ailang.data.remote.UserAdminUpdateDto
import com.dnc.ailang.data.remote.UserDto
import com.google.gson.JsonParser
import com.dnc.ailang.domain.model.AgreementAnalytics
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.LearningItem
import com.dnc.ailang.domain.model.PlacementAdminRecord
import com.dnc.ailang.domain.model.PlacementQuestionResult
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.model.SubmissionStatus
import com.dnc.ailang.domain.model.User
import com.dnc.ailang.domain.model.UserRole
import com.dnc.ailang.domain.repository.AdminRepository
import com.dnc.ailang.presentation.components.capitalizeEachWord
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

    private fun buildAssignmentRefMap(
        skillType: SkillType,
        contentPrompt: String,
        difficultyLevel: String,
        referenceText: String,
        exerciseType: String,
        tags: List<String>,
    ): Map<String, Any> {
        val base = when (skillType) {
            SkillType.SPEAKING -> mutableMapOf<String, Any>(
                "expected_text" to referenceText.ifBlank { contentPrompt },
                "difficulty_level" to difficultyLevel,
            )
            SkillType.LISTENING, SkillType.READING -> mutableMapOf<String, Any>(
                "accepted_answers" to listOf(referenceText.ifBlank { contentPrompt }),
                "difficulty_level" to difficultyLevel,
            )
            SkillType.WRITING -> mutableMapOf<String, Any>(
                "topic" to referenceText.ifBlank { contentPrompt },
                "min_words" to 60,
                "max_words" to 200,
                "difficulty_level" to difficultyLevel,
            )
        }
        if (exerciseType.isNotBlank()) {
            base["exercise_type"] = exerciseType.trim()
        }
        val cleanedTags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanedTags.isNotEmpty()) {
            base["tags"] = cleanedTags
        }
        return base
    }

    override suspend fun createAssignment(
        skillType: SkillType,
        title: String,
        contentPrompt: String,
        difficultyLevel: String,
        referenceText: String,
        exerciseType: String,
        tags: List<String>,
    ): Result<Assignment> = withContext(Dispatchers.IO) {
        runCatching {
            val refMap = buildAssignmentRefMap(
                skillType = skillType,
                contentPrompt = contentPrompt,
                difficultyLevel = difficultyLevel,
                referenceText = referenceText,
                exerciseType = exerciseType,
                tags = tags,
            )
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

    override suspend fun updateAssignment(
        assignmentId: String,
        skillType: SkillType,
        title: String,
        contentPrompt: String,
        difficultyLevel: String,
        referenceText: String,
        exerciseType: String,
        tags: List<String>,
    ): Result<Assignment> = withContext(Dispatchers.IO) {
        runCatching {
            val refMap = buildAssignmentRefMap(
                skillType = skillType,
                contentPrompt = contentPrompt,
                difficultyLevel = difficultyLevel,
                referenceText = referenceText,
                exerciseType = exerciseType,
                tags = tags,
            ).toMutableMap()
            // Preserve existing server keys if referenceText was left blank during metadata-only edits
            if (referenceText.isBlank()) {
                val existing = runCatching { apiService.getAssignments(null).body() }
                    .getOrNull()
                    ?.firstOrNull { it.assignmentId == assignmentId }
                existing?.referenceAnswers?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet()?.forEach { (k, v) ->
                    if (k !in listOf("difficulty_level", "exercise_type", "tags") && !v.isJsonNull) {
                        refMap[k] = when {
                            v.isJsonPrimitive && v.asJsonPrimitive.isBoolean -> v.asBoolean
                            v.isJsonPrimitive && v.asJsonPrimitive.isNumber -> v.asNumber
                            v.isJsonPrimitive -> v.asString
                            v.isJsonArray -> v.asJsonArray.mapNotNull { el ->
                                if (el.isJsonPrimitive) el.asString else null
                            }
                            else -> v.toString()
                        }
                    }
                }
            }
            val resp = callWithAutoDiscovery {
                apiService.updateAdminAssignment(
                    assignmentId = assignmentId,
                    body = AssignmentUpdateDto(
                        skillType = skillType.name,
                        title = title,
                        contentPrompt = contentPrompt,
                        referenceAnswers = refMap,
                    ),
                )
            }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể cập nhật bài tập (${resp.code()})")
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

    override suspend fun updateLearningItem(
        itemId: String,
        contentText: String,
        ipaTranscription: String,
        difficultyLevel: String,
        topicTag: String,
    ): Result<LearningItem> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery {
                apiService.updateAdminLearningItem(
                    itemId = itemId,
                    body = LearningItemUpdateDto(
                        contentText = contentText,
                        ipaTranscription = ipaTranscription,
                        difficultyLevel = difficultyLevel,
                        topicTag = topicTag,
                    ),
                )
            }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể cập nhật thẻ học (${resp.code()})")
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

    override suspend fun createUser(
        username: String,
        email: String,
        password: String,
        fullName: String,
        role: UserRole,
        currentLevel: String,
        birthDate: String?,
        gender: String?,
        isActive: Boolean,
    ): Result<User> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery {
                apiService.createAdminUser(
                    UserAdminCreateDto(
                        username = username.trim().lowercase(),
                        email = email.trim().lowercase(),
                        password = password,
                        fullName = capitalizeEachWord(fullName),
                        role = role.name,
                        currentLevel = currentLevel.uppercase(),
                        birthDate = birthDate?.trim()?.takeIf { it.isNotEmpty() },
                        gender = gender?.trim()?.takeIf { it.isNotEmpty() },
                        isActive = isActive,
                    ),
                )
            }
            if (!resp.isSuccessful || resp.body() == null) {
                val detail = extractErrorDetail(resp.errorBody()?.string())
                error(detail.ifBlank { "Không thể tạo tài khoản (${resp.code()})" })
            }
            resp.body()!!.toDomain()
        }
    }

    override suspend fun updateUser(
        userId: String,
        role: UserRole?,
        isActive: Boolean?,
        currentLevel: String?,
        fullName: String?,
        username: String?,
        email: String?,
        password: String?,
        birthDate: String?,
        gender: String?,
    ): Result<User> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedName = fullName?.trim()?.takeIf { it.isNotEmpty() }?.let { capitalizeEachWord(it) }
            val resp = callWithAutoDiscovery {
                apiService.updateAdminUser(
                    userId = userId,
                    body = UserAdminUpdateDto(
                        username = username?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
                        email = email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
                        password = password?.takeIf { it.isNotEmpty() },
                        fullName = normalizedName,
                        role = role?.name,
                        isActive = isActive,
                        currentLevel = currentLevel,
                        birthDate = birthDate?.trim()?.takeIf { it.isNotEmpty() },
                        gender = gender?.trim()?.takeIf { it.isNotEmpty() },
                    ),
                )
            }
            if (!resp.isSuccessful || resp.body() == null) {
                val detail = extractErrorDetail(resp.errorBody()?.string())
                error(detail.ifBlank { "Không thể cập nhật tài khoản (${resp.code()})" })
            }
            resp.body()!!.toDomain()
        }
    }

    private fun extractErrorDetail(rawBody: String?): String {
        if (rawBody.isNullOrBlank()) return ""
        return runCatching {
            val obj = JsonParser.parseString(rawBody).asJsonObject
            val detail = obj.get("detail") ?: return@runCatching ""
            when {
                detail.isJsonPrimitive -> detail.asString
                detail.isJsonArray && detail.asJsonArray.size() > 0 ->
                    detail.asJsonArray[0].asJsonObject?.get("msg")?.asString.orEmpty()
                else -> ""
            }
        }.getOrDefault("")
    }

    override suspend fun getPlacementResults(): Result<List<PlacementAdminRecord>> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery { apiService.getAdminPlacementResults() }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể tải kết quả bài test (${resp.code()})")
            }
            resp.body()!!.map { dto ->
                PlacementAdminRecord(
                    submissionId = dto.submissionId,
                    userId = dto.userId,
                    fullName = dto.fullName,
                    email = dto.email,
                    currentLevel = dto.currentLevel,
                    scorePercent = dto.scorePercent,
                    correctCount = dto.correctCount,
                    totalQuestions = dto.totalQuestions,
                    aiRecommendedLevel = dto.aiRecommendedLevel,
                    lecturerAdjustedLevel = dto.lecturerAdjustedLevel,
                    lecturerNote = dto.lecturerNote,
                    skillScores = dto.skillScores,
                    recommendedAssignmentIds = dto.recommendedAssignmentIds,
                    questionResults = dto.questionResults.map { q ->
                        PlacementQuestionResult(
                            questionId = q.questionId,
                            skillType = runCatching { SkillType.valueOf(q.skillType) }.getOrDefault(SkillType.READING),
                            cefrLevel = q.cefrLevel,
                            prompt = q.prompt,
                            options = q.options,
                            selectedIndex = q.selectedIndex,
                            correctIndex = q.correctIndex,
                            isCorrect = q.isCorrect,
                            explanation = q.explanation,
                        )
                    },
                    submittedAt = dto.submittedAt,
                    approvedAt = dto.approvedAt,
                )
            }
        }
    }

    override suspend fun adjustPlacementResult(
        submissionId: String,
        adjustedLevel: String,
        lecturerNote: String,
        recommendedAssignmentIds: List<String>?,
    ): Result<PlacementAdminRecord> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery {
                apiService.adjustPlacementResult(
                    submissionId = submissionId,
                    body = PlacementAdjustRequestDto(
                        adjustedLevel = adjustedLevel,
                        lecturerNote = lecturerNote,
                        recommendedAssignmentIds = recommendedAssignmentIds,
                    ),
                )
            }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể điều chỉnh trình độ (${resp.code()})")
            }
            val dto = resp.body()!!
            PlacementAdminRecord(
                submissionId = dto.submissionId,
                userId = dto.userId,
                fullName = dto.fullName,
                email = dto.email,
                currentLevel = dto.currentLevel,
                scorePercent = dto.scorePercent,
                correctCount = dto.correctCount,
                totalQuestions = dto.totalQuestions,
                aiRecommendedLevel = dto.aiRecommendedLevel,
                lecturerAdjustedLevel = dto.lecturerAdjustedLevel,
                lecturerNote = dto.lecturerNote,
                skillScores = dto.skillScores,
                recommendedAssignmentIds = dto.recommendedAssignmentIds,
                questionResults = dto.questionResults.map { q ->
                    PlacementQuestionResult(
                        questionId = q.questionId,
                        skillType = runCatching { SkillType.valueOf(q.skillType) }.getOrDefault(SkillType.READING),
                        cefrLevel = q.cefrLevel,
                        prompt = q.prompt,
                        options = q.options,
                        selectedIndex = q.selectedIndex,
                        correctIndex = q.correctIndex,
                        isCorrect = q.isCorrect,
                        explanation = q.explanation,
                    )
                },
                submittedAt = dto.submittedAt,
                approvedAt = dto.approvedAt,
            )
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
        status = runCatching { SubmissionStatus.valueOf(status) }.getOrDefault(SubmissionStatus.SUBMITTED),
        interRaterAgreement = interRaterAgreement,
        submittedAt = submittedAt,
        approvedAt = approvedAt,
        isSynced = true,
    )

    private fun AssignmentDto.toDomain() = Assignment(
        assignmentId = assignmentId,
        createdBy = createdBy,
        skillType = runCatching { SkillType.valueOf(skillType) }.getOrDefault(SkillType.READING),
        title = title,
        contentPrompt = contentPrompt,
        mediaUrl = mediaUrl,
        referenceAnswersJson = referenceAnswers?.toString() ?: "{}",
    )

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
}
