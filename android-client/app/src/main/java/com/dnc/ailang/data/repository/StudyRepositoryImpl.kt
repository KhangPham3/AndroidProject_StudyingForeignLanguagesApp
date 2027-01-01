package com.dnc.ailang.data.repository

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.dnc.ailang.data.local.LearningDao
import com.dnc.ailang.data.local.LearningItemEntity
import com.dnc.ailang.data.local.ReviewLogEntity
import com.dnc.ailang.data.local.TokenStore
import com.dnc.ailang.data.local.UserMemoryStateEntity
import com.dnc.ailang.data.remote.ApiService
import com.dnc.ailang.data.remote.ReviewRequestDto
import com.dnc.ailang.data.remote.ServerAutoDiscoverer
import com.dnc.ailang.domain.model.DailyPlanItem
import com.dnc.ailang.domain.model.LearningItem
import com.dnc.ailang.domain.model.MemoryState
import com.dnc.ailang.domain.model.ReviewRating
import com.dnc.ailang.domain.repository.StudyRepository
import com.dnc.ailang.worker.SyncWorker
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.util.UUID

class StudyRepositoryImpl(
    private val context: Context,
    private val apiService: ApiService,
    private val learningDao: LearningDao,
    private val tokenStore: TokenStore,
    private val serverAutoDiscoverer: ServerAutoDiscoverer? = null,
    private val gson: Gson = Gson(),
) : StudyRepository {

    override fun observeDailyPlan(): Flow<List<DailyPlanItem>> {
        val listType = object : TypeToken<List<Double>>() {}.type
        return combine(
            learningDao.observeLearningItems(),
            learningDao.observeMemoryStates(),
        ) { items, states ->
            val stateByItem = states.associateBy { it.itemId }
            items.map { entity ->
                val stateEntity = stateByItem[entity.itemId]
                DailyPlanItem(
                    item = LearningItem(
                        itemId = entity.itemId,
                        contentText = entity.contentText,
                        ipaTranscription = entity.ipaTranscription,
                        sampleAudioUrl = entity.sampleAudioUrl,
                        difficultyLevel = entity.difficultyLevel,
                        topicTag = entity.topicTag,
                    ),
                    memoryState = stateEntity?.let { s ->
                        val weights: List<Double> = runCatching {
                            gson.fromJson<List<Double>>(s.fsrsWeightsJson, listType)
                        }.getOrDefault(emptyList())
                        MemoryState(
                            stateId = s.stateId,
                            userId = s.userId,
                            itemId = s.itemId,
                            difficulty = s.difficulty,
                            stability = s.stability,
                            retrievability = s.retrievability,
                            dueDate = s.dueDate,
                            fsrsWeights = weights,
                        )
                    },
                )
            }
        }
    }

    override fun observePendingReviewCount(): Flow<Int> {
        val activeUserId = tokenStore.getUserId()
        return if (activeUserId.isNullOrBlank()) {
            flowOf(0)
        } else {
            learningDao.observePendingReviewCountForUser(activeUserId)
        }
    }

    override suspend fun refreshDailyPlan(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = try {
                apiService.getDailyPlan()
            } catch (ioe: IOException) {
                if (serverAutoDiscoverer?.discoverAndSave() != null) {
                    apiService.getDailyPlan()
                } else {
                    throw ioe
                }
            }
            if (!resp.isSuccessful || resp.body() == null) {
                error("Failed to fetch daily plan (${resp.code()})")
            }
            val list = resp.body()!!
            // Fetch full catalog so reviewed cards (due_date > NOW()) are not deleted from Room
            val catalogResp = runCatching { apiService.getLearningItems() }.getOrNull()
            if (catalogResp != null && catalogResp.isSuccessful && catalogResp.body() != null) {
                val allItems = catalogResp.body()!!
                val keepItemIds = allItems.map { it.itemId }
                if (keepItemIds.isEmpty()) {
                    learningDao.clearLearningItems()
                } else {
                    learningDao.deleteLearningItemsNotIn(keepItemIds)
                }
                learningDao.upsertLearningItems(
                    allItems.map {
                        LearningItemEntity(
                            itemId = it.itemId,
                            contentText = it.contentText,
                            ipaTranscription = it.ipaTranscription,
                            sampleAudioUrl = it.sampleAudioUrl,
                            difficultyLevel = it.difficultyLevel,
                            topicTag = it.topicTag,
                        )
                    }
                )
            }
            learningDao.upsertLearningItems(
                list.map {
                    LearningItemEntity(
                        itemId = it.item.itemId,
                        contentText = it.item.contentText,
                        ipaTranscription = it.item.ipaTranscription,
                        sampleAudioUrl = it.item.sampleAudioUrl,
                        difficultyLevel = it.item.difficultyLevel,
                        topicTag = it.item.topicTag,
                    )
                }
            )
            val states = list.mapNotNull { it.memoryState }.map { s ->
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
            if (states.isNotEmpty()) {
                learningDao.upsertMemoryStates(states)
            }
        }
    }

    override suspend fun recordReviewOfflineFirst(itemId: String, rating: ReviewRating): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val userId = tokenStore.getUserId() ?: "offline-user"
                val nowIso = Instant.now().toString()
                val logId = UUID.randomUUID().toString()
                val existingState = learningDao.getMemoryStateByItem(userId, itemId)

                // 1. Always save locally first (Offline-First)
                val localLog = ReviewLogEntity(
                    logId = logId,
                    stateId = existingState?.stateId,
                    userId = userId,
                    itemId = itemId,
                    rating = rating.value,
                    elapsedDays = 0.0,
                    reviewedAt = nowIso,
                    isSynced = false,
                )
                learningDao.insertReviewLog(localLog)

                // 2. Attempt immediate online sync; if offline, enqueue WorkManager SyncWorker
                val syncedOnline = runCatching {
                    val resp = apiService.submitReview(
                        ReviewRequestDto(
                            itemId = itemId,
                            rating = rating.value,
                            reviewedAt = nowIso,
                            logId = logId,
                        )
                    )
                    if (resp.isSuccessful && resp.body() != null) {
                        val r = resp.body()!!
                        learningDao.markReviewLogsSynced(listOf(logId))
                        learningDao.upsertMemoryStates(
                            listOf(
                                UserMemoryStateEntity(
                                    stateId = r.stateId,
                                    userId = userId,
                                    itemId = r.itemId,
                                    difficulty = r.difficulty,
                                    stability = r.stability,
                                    retrievability = r.retrievability,
                                    dueDate = r.dueDate,
                                    fsrsWeightsJson = gson.toJson(r.fsrsWeights),
                                    updatedAt = nowIso,
                                )
                            )
                        )
                        true
                    } else {
                        false
                    }
                }.getOrDefault(false)

                if (!syncedOnline) {
                    enqueueOfflineSync(context)
                }
            }
        }

    private fun enqueueOfflineSync(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "ailang_offline_sync",
            ExistingWorkPolicy.KEEP,
            request,
        )
    }
}
