package com.dnc.ailang.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "learning_items")
data class LearningItemEntity(
    @PrimaryKey val itemId: String,
    val contentText: String,
    val ipaTranscription: String,
    val sampleAudioUrl: String?,
    val difficultyLevel: String,
    val topicTag: String,
)

@Entity(tableName = "user_memory_states")
data class UserMemoryStateEntity(
    @PrimaryKey val stateId: String,
    val userId: String,
    val itemId: String,
    val difficulty: Double,
    val stability: Double,
    val retrievability: Double,
    val dueDate: String,
    val fsrsWeightsJson: String,
    val updatedAt: String,
)

@Entity(tableName = "review_logs")
data class ReviewLogEntity(
    @PrimaryKey val logId: String,
    val stateId: String? = null,
    val userId: String,
    val itemId: String,
    val rating: Int,
    val elapsedDays: Double,
    val reviewedAt: String,
    val isSynced: Boolean = false,
)

@Entity(tableName = "assignments")
data class AssignmentEntity(
    @PrimaryKey val assignmentId: String,
    val createdBy: String,
    val skillType: String,
    val title: String,
    val contentPrompt: String,
    val mediaUrl: String?,
    val referenceAnswersJson: String,
)

@Entity(tableName = "submissions")
data class SubmissionEntity(
    @PrimaryKey val submissionId: String,
    val userId: String,
    val assignmentId: String,
    val studentAnswer: String,
    val aiScore: Double?,
    val aiFeedbackJson: String,
    val lecturerScore: Double?,
    val lecturerFeedback: String?,
    val reviewedBy: String? = null,
    val finalScore: Double?,
    val status: String,
    val interRaterAgreement: Double?,
    val submittedAt: String,
    val approvedAt: String?,
    val isSynced: Boolean = false,
)
