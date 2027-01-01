package com.dnc.ailang.data.repository

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.dnc.ailang.data.local.AssignmentDao
import com.dnc.ailang.data.local.AssignmentEntity
import com.dnc.ailang.data.local.SubmissionEntity
import com.dnc.ailang.data.local.TokenStore
import com.dnc.ailang.data.remote.ApiService
import com.dnc.ailang.data.remote.ServerAutoDiscoverer
import com.dnc.ailang.data.remote.SubmissionCreateDto
import com.dnc.ailang.domain.model.Assignment
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.Submission
import com.dnc.ailang.domain.model.SubmissionStatus
import com.dnc.ailang.domain.repository.AssignmentRepository
import com.dnc.ailang.worker.SyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.util.UUID

class AssignmentRepositoryImpl(
    private val context: Context,
    private val apiService: ApiService,
    private val assignmentDao: AssignmentDao,
    private val tokenStore: TokenStore,
    private val serverAutoDiscoverer: ServerAutoDiscoverer? = null,
) : AssignmentRepository {

    override fun observeAssignments(skillType: SkillType?): Flow<List<Assignment>> {
        val source = if (skillType == null) {
            assignmentDao.observeAllAssignments()
        } else {
            assignmentDao.observeAssignmentsBySkill(skillType.name)
        }
        return source.map { list ->
            list.map {
                Assignment(
                    assignmentId = it.assignmentId,
                    createdBy = it.createdBy,
                    skillType = runCatching { SkillType.valueOf(it.skillType) }.getOrDefault(SkillType.READING),
                    title = it.title,
                    contentPrompt = it.contentPrompt,
                    mediaUrl = it.mediaUrl,
                    referenceAnswersJson = it.referenceAnswersJson,
                )
            }
        }
    }

    override fun observeMySubmissions(): Flow<List<Submission>> {
        return assignmentDao.observeSubmissions().map { list ->
            val activeUserId = tokenStore.getUserId()
            if (activeUserId.isNullOrBlank()) {
                emptyList()
            } else {
                list.filter { it.userId == activeUserId }.map {
                    Submission(
                        submissionId = it.submissionId,
                        userId = it.userId,
                        assignmentId = it.assignmentId,
                        studentAnswer = it.studentAnswer,
                        aiScore = it.aiScore,
                        aiFeedbackJson = it.aiFeedbackJson,
                        lecturerScore = it.lecturerScore,
                        lecturerFeedback = it.lecturerFeedback,
                        reviewedBy = it.reviewedBy,
                        finalScore = it.finalScore,
                        status = runCatching { SubmissionStatus.valueOf(it.status) }.getOrDefault(SubmissionStatus.SUBMITTED),
                        interRaterAgreement = it.interRaterAgreement,
                        submittedAt = it.submittedAt,
                        approvedAt = it.approvedAt,
                        isSynced = it.isSynced,
                    )
                }
            }
        }
    }

    override fun observePendingSubmissionCount(): Flow<Int> {
        val activeUserId = tokenStore.getUserId()
        return if (activeUserId.isNullOrBlank()) {
            flowOf(0)
        } else {
            assignmentDao.observePendingSubmissionCountForUser(activeUserId)
        }
    }

    override suspend fun refreshAssignments(skillType: SkillType?): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resp = try {
                    apiService.getAssignments(skillType?.name)
                } catch (ioe: IOException) {
                    if (serverAutoDiscoverer?.discoverAndSave() != null) {
                        apiService.getAssignments(skillType?.name)
                    } else {
                        throw ioe
                    }
                }
                if (!resp.isSuccessful || resp.body() == null) {
                    error("Failed to fetch assignments (${resp.code()})")
                }
                val items = resp.body()!!
                if (skillType == null) {
                    val keepIds = items.map { it.assignmentId }
                    if (keepIds.isEmpty()) {
                        assignmentDao.clearAssignments()
                    } else {
                        assignmentDao.deleteAssignmentsNotIn(keepIds)
                    }
                }
                assignmentDao.upsertAssignments(
                    items.map {
                        AssignmentEntity(
                            assignmentId = it.assignmentId,
                            createdBy = it.createdBy,
                            skillType = it.skillType,
                            title = it.title,
                            contentPrompt = it.contentPrompt,
                            mediaUrl = it.mediaUrl,
                            referenceAnswersJson = it.referenceAnswers?.toString() ?: "{}",
                        )
                    }
                )
            }
        }

    override suspend fun refreshMySubmissions(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = apiService.getMySubmissions()
            if (!resp.isSuccessful || resp.body() == null) {
                error("Failed to fetch submissions (${resp.code()})")
            }
            val list = resp.body()!!
            val keepIds = list.map { it.submissionId }
            if (keepIds.isEmpty()) {
                assignmentDao.clearSyncedSubmissions()
            } else {
                assignmentDao.deleteSyncedSubmissionsNotIn(keepIds)
            }
            assignmentDao.upsertSubmissions(
                list.map {
                    SubmissionEntity(
                        submissionId = it.submissionId,
                        userId = it.userId,
                        assignmentId = it.assignmentId,
                        studentAnswer = it.studentAnswer,
                        aiScore = it.aiScore,
                        aiFeedbackJson = it.aiFeedback?.toString() ?: "{}",
                        lecturerScore = it.lecturerScore,
                        lecturerFeedback = it.lecturerFeedback,
                        reviewedBy = it.reviewedBy,
                        finalScore = it.finalScore,
                        status = it.status,
                        interRaterAgreement = it.interRaterAgreement,
                        submittedAt = it.submittedAt,
                        approvedAt = it.approvedAt,
                        isSynced = true,
                    )
                }
            )
        }
    }

    override suspend fun submitAssignmentOfflineFirst(
        assignmentId: String,
        studentAnswer: String,
    ): Result<Submission> = withContext(Dispatchers.IO) {
        runCatching {
            val userId = tokenStore.getUserId() ?: "offline-user"
            val nowIso = Instant.now().toString()
            val localId = UUID.randomUUID().toString()

            var networkFailure = false
            val onlineResponse = try {
                apiService.createSubmission(
                    SubmissionCreateDto(
                        assignmentId = assignmentId,
                        studentAnswer = studentAnswer,
                        submissionId = localId,
                    )
                )
            } catch (_: IOException) {
                networkFailure = true
                null
            }

            if (onlineResponse != null && !onlineResponse.isSuccessful) {
                val code = onlineResponse.code()
                if (code in 400..499 && code != 429) {
                    val msg = when (code) {
                        400, 422 -> "Bài nộp chưa hợp lệ ($code). Vui lòng kiểm tra nội dung."
                        401 -> "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                        403 -> "Bạn không có quyền nộp bài tập này."
                        404 -> "Bài tập không còn tồn tại trên máy chủ."
                        else -> "Không thể nộp bài ($code). Vui lòng thử lại."
                    }
                    error(msg)
                }
                networkFailure = true
            }

            val finalId = if (onlineResponse != null && onlineResponse.isSuccessful && onlineResponse.body() != null) {
                onlineResponse.body()!!.submissionId
            } else {
                localId
            }
            val synced = !networkFailure && onlineResponse != null && onlineResponse.isSuccessful

            val entity = SubmissionEntity(
                submissionId = finalId,
                userId = userId,
                assignmentId = assignmentId,
                studentAnswer = studentAnswer,
                aiScore = null,
                aiFeedbackJson = "{}",
                lecturerScore = null,
                lecturerFeedback = null,
                reviewedBy = null,
                finalScore = null,
                status = SubmissionStatus.SUBMITTED.name,
                interRaterAgreement = null,
                submittedAt = nowIso,
                approvedAt = null,
                isSynced = synced,
            )
            assignmentDao.upsertSubmission(entity)

            if (!synced) {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val req = OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(
                    "ailang_offline_sync",
                    ExistingWorkPolicy.KEEP,
                    req,
                )
            }

            Submission(
                submissionId = entity.submissionId,
                userId = entity.userId,
                assignmentId = entity.assignmentId,
                studentAnswer = entity.studentAnswer,
                status = SubmissionStatus.SUBMITTED,
                submittedAt = entity.submittedAt,
                isSynced = synced,
            )
        }
    }
}
