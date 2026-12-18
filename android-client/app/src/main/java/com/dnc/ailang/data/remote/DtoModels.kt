package com.dnc.ailang.data.remote

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName

data class RegisterRequestDto(
    val email: String,
    val password: String,
    @SerializedName("full_name") val fullName: String,
    @SerializedName("current_level") val currentLevel: String = "A1",
)

data class LoginRequestDto(
    val email: String,
    val password: String,
)

data class UserDto(
    @SerializedName("user_id") val userId: String,
    val email: String,
    @SerializedName("full_name") val fullName: String,
    val role: String,
    @SerializedName("current_level") val currentLevel: String,
    @SerializedName("fcm_token") val fcmToken: String? = null,
    @SerializedName("is_active") val isActive: Boolean = true,
)

data class TokenResponseDto(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("token_type") val tokenType: String,
    val user: UserDto,
)

data class FcmTokenRequestDto(
    @SerializedName("fcm_token") val fcmToken: String,
)

data class LearningItemDto(
    @SerializedName("item_id") val itemId: String,
    @SerializedName("content_text") val contentText: String,
    @SerializedName("ipa_transcription") val ipaTranscription: String,
    @SerializedName("sample_audio_url") val sampleAudioUrl: String? = null,
    @SerializedName("difficulty_level") val difficultyLevel: String,
    @SerializedName("topic_tag") val topicTag: String,
)

data class MemoryStateDto(
    @SerializedName("state_id") val stateId: String,
    @SerializedName("user_id") val userId: String,
    @SerializedName("item_id") val itemId: String,
    val difficulty: Double,
    val stability: Double,
    val retrievability: Double,
    @SerializedName("due_date") val dueDate: String,
    @SerializedName("fsrs_weights") val fsrsWeights: List<Double> = emptyList(),
    @SerializedName("updated_at") val updatedAt: String,
)

data class DailyPlanItemDto(
    val item: LearningItemDto,
    @SerializedName("memory_state") val memoryState: MemoryStateDto? = null,
)

data class ReviewRequestDto(
    @SerializedName("item_id") val itemId: String,
    val rating: Int,
    @SerializedName("reviewed_at") val reviewedAt: String? = null,
)

data class ReviewResponseDto(
    @SerializedName("log_id") val logId: String,
    @SerializedName("state_id") val stateId: String,
    @SerializedName("item_id") val itemId: String,
    val rating: Int,
    val difficulty: Double,
    val stability: Double,
    val retrievability: Double,
    @SerializedName("due_date") val dueDate: String,
    @SerializedName("elapsed_days") val elapsedDays: Double,
    @SerializedName("fsrs_weights") val fsrsWeights: List<Double>,
)

data class BatchSyncReviewItemDto(
    @SerializedName("log_id") val logId: String,
    @SerializedName("item_id") val itemId: String,
    val rating: Int,
    @SerializedName("elapsed_days") val elapsedDays: Double,
    @SerializedName("reviewed_at") val reviewedAt: String,
)

data class BatchSyncSubmissionItemDto(
    @SerializedName("submission_id") val submissionId: String,
    @SerializedName("assignment_id") val assignmentId: String,
    @SerializedName("student_answer") val studentAnswer: String,
    @SerializedName("submitted_at") val submittedAt: String,
)

data class BatchSyncRequestDto(
    @SerializedName("review_logs") val reviewLogs: List<BatchSyncReviewItemDto>,
    val submissions: List<BatchSyncSubmissionItemDto>,
)

data class BatchSyncResponseDto(
    @SerializedName("synced_log_ids") val syncedLogIds: List<String>,
    @SerializedName("synced_submission_ids") val syncedSubmissionIds: List<String>,
    @SerializedName("updated_states") val updatedStates: List<MemoryStateDto>,
)

data class AssignmentDto(
    @SerializedName("assignment_id") val assignmentId: String,
    @SerializedName("created_by") val createdBy: String,
    @SerializedName("skill_type") val skillType: String,
    val title: String,
    @SerializedName("content_prompt") val contentPrompt: String,
    @SerializedName("media_url") val mediaUrl: String? = null,
    @SerializedName("reference_answers") val referenceAnswers: JsonElement? = null,
)

data class SubmissionCreateDto(
    @SerializedName("assignment_id") val assignmentId: String,
    @SerializedName("student_answer") val studentAnswer: String,
)

data class SubmissionAcceptedDto(
    @SerializedName("submission_id") val submissionId: String,
    val status: String,
    val message: String,
)

data class SubmissionDto(
    @SerializedName("submission_id") val submissionId: String,
    @SerializedName("user_id") val userId: String,
    @SerializedName("assignment_id") val assignmentId: String,
    @SerializedName("student_answer") val studentAnswer: String,
    @SerializedName("ai_score") val aiScore: Double? = null,
    @SerializedName("ai_feedback") val aiFeedback: JsonElement? = null,
    @SerializedName("lecturer_score") val lecturerScore: Double? = null,
    @SerializedName("lecturer_feedback") val lecturerFeedback: String? = null,
    @SerializedName("reviewed_by") val reviewedBy: String? = null,
    @SerializedName("final_score") val finalScore: Double? = null,
    val status: String,
    @SerializedName("inter_rater_agreement") val interRaterAgreement: Double? = null,
    @SerializedName("submitted_at") val submittedAt: String,
    @SerializedName("approved_at") val approvedAt: String? = null,
)

data class ApproveSubmissionRequestDto(
    @SerializedName("lecturer_score") val lecturerScore: Double,
    @SerializedName("lecturer_feedback") val lecturerFeedback: String,
)

data class AgreementAnalyticsDto(
    @SerializedName("total_approved") val totalApproved: Int,
    @SerializedName("mean_absolute_error") val meanAbsoluteError: Double,
    @SerializedName("mean_signed_bias") val meanSignedBias: Double,
    @SerializedName("agreement_rate_percent") val agreementRatePercent: Double,
    @SerializedName("threshold_points") val thresholdPoints: Double = 15.0,
)

data class AssignmentCreateDto(
    @SerializedName("skill_type") val skillType: String,
    val title: String,
    @SerializedName("content_prompt") val contentPrompt: String,
    @SerializedName("media_url") val mediaUrl: String? = null,
    @SerializedName("reference_answers") val referenceAnswers: Map<String, Any>,
)

data class LearningItemCreateDto(
    @SerializedName("content_text") val contentText: String,
    @SerializedName("ipa_transcription") val ipaTranscription: String,
    @SerializedName("sample_audio_url") val sampleAudioUrl: String? = null,
    @SerializedName("difficulty_level") val difficultyLevel: String,
    @SerializedName("topic_tag") val topicTag: String,
)

data class UserAdminUpdateDto(
    val role: String? = null,
    @SerializedName("is_active") val isActive: Boolean? = null,
    @SerializedName("current_level") val currentLevel: String? = null,
)
