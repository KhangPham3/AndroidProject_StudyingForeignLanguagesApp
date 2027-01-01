package com.dnc.ailang.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LearningDao {
    @Query("SELECT * FROM learning_items")
    fun observeLearningItems(): Flow<List<LearningItemEntity>>

    @Query("SELECT * FROM user_memory_states")
    fun observeMemoryStates(): Flow<List<UserMemoryStateEntity>>

    @Query("SELECT * FROM user_memory_states WHERE userId = :userId AND itemId = :itemId LIMIT 1")
    suspend fun getMemoryStateByItem(userId: String, itemId: String): UserMemoryStateEntity?

    @Query("SELECT COUNT(*) FROM review_logs WHERE userId = :userId AND isSynced = 0")
    fun observePendingReviewCountForUser(userId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM review_logs WHERE isSynced = 0")
    fun observePendingReviewCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLearningItems(items: List<LearningItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemoryStates(states: List<UserMemoryStateEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReviewLog(log: ReviewLogEntity)

    @Query("SELECT * FROM review_logs WHERE isSynced = 0 ORDER BY reviewedAt ASC")
    suspend fun getUnsyncedReviewLogs(): List<ReviewLogEntity>

    @Query("SELECT * FROM review_logs WHERE userId = :userId AND isSynced = 0 ORDER BY reviewedAt ASC")
    suspend fun getUnsyncedReviewLogsForUser(userId: String): List<ReviewLogEntity>

    @Query("UPDATE review_logs SET isSynced = 1 WHERE logId IN (:logIds)")
    suspend fun markReviewLogsSynced(logIds: List<String>)

    @Query("DELETE FROM user_memory_states")
    suspend fun clearMemoryStates()

    @Query("DELETE FROM review_logs WHERE isSynced = 1")
    suspend fun clearSyncedReviewLogs()

    @Query("DELETE FROM review_logs")
    suspend fun clearReviewLogs()

    @Query("DELETE FROM learning_items WHERE itemId NOT IN (:keepIds)")
    suspend fun deleteLearningItemsNotIn(keepIds: List<String>)

    @Query("DELETE FROM learning_items")
    suspend fun clearLearningItems()
}

@Dao
interface AssignmentDao {
    @Query("SELECT * FROM assignments ORDER BY title ASC")
    fun observeAllAssignments(): Flow<List<AssignmentEntity>>

    @Query("SELECT * FROM assignments WHERE skillType = :skillType ORDER BY title ASC")
    fun observeAssignmentsBySkill(skillType: String): Flow<List<AssignmentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAssignments(assignments: List<AssignmentEntity>)

    @Query("SELECT * FROM submissions ORDER BY submittedAt DESC")
    fun observeSubmissions(): Flow<List<SubmissionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubmissions(submissions: List<SubmissionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubmission(submission: SubmissionEntity)

    @Query("SELECT * FROM submissions WHERE isSynced = 0 ORDER BY submittedAt ASC")
    suspend fun getUnsyncedSubmissions(): List<SubmissionEntity>

    @Query("SELECT * FROM submissions WHERE userId = :userId AND isSynced = 0 ORDER BY submittedAt ASC")
    suspend fun getUnsyncedSubmissionsForUser(userId: String): List<SubmissionEntity>

    @Query("UPDATE submissions SET isSynced = 1 WHERE submissionId IN (:submissionIds)")
    suspend fun markSubmissionsSynced(submissionIds: List<String>)

    @Query("SELECT COUNT(*) FROM submissions WHERE userId = :userId AND isSynced = 0")
    fun observePendingSubmissionCountForUser(userId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM submissions WHERE isSynced = 0")
    fun observePendingSubmissionCount(): Flow<Int>

    @Query("DELETE FROM submissions")
    suspend fun clearSubmissions()

    @Query("DELETE FROM assignments WHERE assignmentId NOT IN (:keepIds)")
    suspend fun deleteAssignmentsNotIn(keepIds: List<String>)

    @Query("DELETE FROM assignments")
    suspend fun clearAssignments()

    @Query("DELETE FROM submissions WHERE isSynced = 1 AND submissionId NOT IN (:keepIds)")
    suspend fun deleteSyncedSubmissionsNotIn(keepIds: List<String>)

    @Query("DELETE FROM submissions WHERE isSynced = 1")
    suspend fun clearSyncedSubmissions()
}
