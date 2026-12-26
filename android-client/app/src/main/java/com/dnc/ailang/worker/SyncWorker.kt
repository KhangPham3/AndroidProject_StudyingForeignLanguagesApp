package com.dnc.ailang.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.dnc.ailang.AilangApplication
import com.dnc.ailang.data.local.UserMemoryStateEntity
import com.dnc.ailang.data.remote.BatchSyncRequestDto
import com.dnc.ailang.data.remote.BatchSyncReviewItemDto
import com.dnc.ailang.data.remote.BatchSyncSubmissionItemDto
import com.google.gson.Gson

class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as AilangApplication
        val token = app.tokenStore.getToken()
        val userId = app.tokenStore.getUserId()
        if (token.isNullOrBlank() || userId.isNullOrBlank()) {
            return Result.success()
        }

        val learningDao = app.database.learningDao()
        val assignmentDao = app.database.assignmentDao()

        val unsyncedLogs = learningDao.getUnsyncedReviewLogsForUser(userId)
        val unsyncedSubs = assignmentDao.getUnsyncedSubmissionsForUser(userId)
        if (unsyncedLogs.isEmpty() && unsyncedSubs.isEmpty()) {
            return Result.success()
        }

        val payload = BatchSyncRequestDto(
            reviewLogs = unsyncedLogs.map {
                BatchSyncReviewItemDto(
                    logId = it.logId,
                    itemId = it.itemId,
                    rating = it.rating,
                    elapsedDays = it.elapsedDays,
                    reviewedAt = it.reviewedAt,
                )
            },
            submissions = unsyncedSubs.map {
                BatchSyncSubmissionItemDto(
                    submissionId = it.submissionId,
                    assignmentId = it.assignmentId,
                    studentAnswer = it.studentAnswer,
                    submittedAt = it.submittedAt,
                )
            },
        )

        return runCatching {
            val resp = app.apiService.syncBatch(payload)
            if (!resp.isSuccessful || resp.body() == null) {
                val code = resp.code()
                if (code in 400..499 && code != 429) {
                    // Permanent client/auth error: do not spin WorkManager retry loops
                    return Result.failure()
                }
                if (com.dnc.ailang.BuildConfig.DEBUG) {
                    app.serverAutoDiscoverer.discoverAndSave(forceRefresh = true)
                }
                return Result.retry()
            }
            val body = resp.body()!!
            if (body.syncedLogIds.isNotEmpty()) {
                learningDao.markReviewLogsSynced(body.syncedLogIds)
            }
            if (body.syncedSubmissionIds.isNotEmpty()) {
                assignmentDao.markSubmissionsSynced(body.syncedSubmissionIds)
            }
            if (body.updatedStates.isNotEmpty()) {
                val gson = Gson()
                learningDao.upsertMemoryStates(
                    body.updatedStates.map { s ->
                        UserMemoryStateEntity(
                            stateId = s.stateId,
                            userId = s.userId,
                            itemId = s.itemId,
                            difficulty = s.difficulty,
                            stability = s.stability,
                            retrievability = s.retrievability,
                            dueDate = s.dueDate,
                            fsrsWeightsJson = gson.toJson(s.fsrsWeights),
                            updatedAt = s.updatedAt,
                        )
                    }
                )
            }
            // Pull latest AI_PROCESSED / ADMIN_APPROVED statuses & daily plan after sync
            app.assignmentRepository.refreshMySubmissions()
            app.studyRepository.refreshDailyPlan()
            Result.success()
        }.getOrElse {
            if (com.dnc.ailang.BuildConfig.DEBUG) {
                app.serverAutoDiscoverer.discoverAndSave(forceRefresh = true)
            }
            Result.retry()
        }
    }
}
