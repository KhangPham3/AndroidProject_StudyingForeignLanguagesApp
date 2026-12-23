package com.dnc.ailang.data.repository

import com.dnc.ailang.data.remote.ApiService
import com.dnc.ailang.data.remote.AssignmentDto
import com.dnc.ailang.data.remote.PlacementQuestionResultDto
import com.dnc.ailang.data.remote.PlacementResultDto
import com.dnc.ailang.data.remote.PlacementSubmitRequestDto
import com.dnc.ailang.data.remote.ServerAutoDiscoverer
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.PlacementQuestion
import com.dnc.ailang.domain.model.PlacementQuestionResult
import com.dnc.ailang.domain.model.PlacementResult
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.repository.PlacementRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class PlacementRepositoryImpl(
    private val apiService: ApiService,
    private val serverAutoDiscoverer: ServerAutoDiscoverer,
) : PlacementRepository {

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

    override suspend fun getPlacementTest(): Result<List<PlacementQuestion>> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery { apiService.getPlacementTest() }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Không thể tải bài kiểm tra trình độ (${resp.code()})")
            }
            resp.body()!!.map { dto ->
                PlacementQuestion(
                    questionId = dto.questionId,
                    skillType = runCatching { SkillType.valueOf(dto.skillType) }.getOrDefault(SkillType.READING),
                    cefrLevel = dto.cefrLevel,
                    prompt = dto.prompt,
                    options = dto.options,
                )
            }
        }
    }

    override suspend fun submitPlacementTest(answers: Map<String, Int>): Result<PlacementResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resp = callWithAutoDiscovery {
                    apiService.submitPlacementTest(PlacementSubmitRequestDto(answers))
                }
                if (!resp.isSuccessful || resp.body() == null) {
                    error("Không thể nộp bài kiểm tra (${resp.code()})")
                }
                resp.body()!!.toDomain()
            }
        }

    override suspend fun getMyLatestPlacement(): Result<PlacementResult?> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = callWithAutoDiscovery { apiService.getMyPlacementResult() }
            if (resp.code() == 404) {
                return@runCatching null
            }
            if (!resp.isSuccessful || resp.body() == null) {
                val msg = if (resp.code() == 401) {
                    "Phiên đăng nhập đã hết hạn. Đang chuyển về màn hình đăng nhập..."
                } else {
                    "Không thể tải kết quả kiểm tra (${resp.code()})"
                }
                error(msg)
            }
            resp.body()!!.toDomain()
        }
    }

    private fun PlacementResultDto.toDomain() = PlacementResult(
        submissionId = submissionId,
        userId = userId,
        scorePercent = scorePercent,
        correctCount = correctCount,
        totalQuestions = totalQuestions,
        aiRecommendedLevel = aiRecommendedLevel,
        effectiveLevel = effectiveLevel,
        effectiveTier = effectiveTier,
        lecturerAdjustedLevel = lecturerAdjustedLevel,
        lecturerNote = lecturerNote,
        skillScores = skillScores,
        questionResults = questionResults.map { it.toDomain() },
        recommendedAssignments = recommendedAssignments.map { it.toDomain() },
        submittedAt = submittedAt,
        approvedAt = approvedAt,
    )

    private fun PlacementQuestionResultDto.toDomain() = PlacementQuestionResult(
        questionId = questionId,
        skillType = runCatching { SkillType.valueOf(skillType) }.getOrDefault(SkillType.READING),
        cefrLevel = cefrLevel,
        prompt = prompt,
        options = options,
        selectedIndex = selectedIndex,
        correctIndex = correctIndex,
        isCorrect = isCorrect,
        explanation = explanation,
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
}
