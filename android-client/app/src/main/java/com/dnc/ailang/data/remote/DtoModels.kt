package com.dnc.ailang.data.remote

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName

data class RegisterRequestDto(
    val username: String,
    val email: String,
    val password: String,
    @SerializedName("full_name") val fullName: String,
    @SerializedName("current_level") val currentLevel: String = "A1",
)

data class LoginRequestDto(
    val username: String,
    val password: String,
)

data class UserProfileUpdateDto(
    @SerializedName("full_name") val fullName: String? = null,
    @SerializedName("birth_date") val birthDate: String? = null,
    val age: Int? = null,
    val gender: String? = null,
    val occupation: String? = null,
    @SerializedName("target_level") val targetLevel: String? = null,
    @SerializedName("target_levels") val targetLevels: List<String>? = null,
    @SerializedName("learning_goal") val learningGoal: String? = null,
    @SerializedName("learning_goals") val learningGoals: List<String>? = null,
)

data class UserDto(
    @SerializedName("user_id") val userId: String,
    val username: String = "",
    val email: String,
    @SerializedName("full_name") val fullName: String,
    @SerializedName("birth_date") val birthDate: String? = null,
    val age: Int? = null,
    val gender: String? = null,
    val occupation: String? = null,
    @SerializedName("target_level") val targetLevel: String = "B2",
    @SerializedName("target_levels") val targetLevels: List<String> = emptyList(),
    @SerializedName("learning_goal") val learningGoal: String? = null,
    @SerializedName("learning_goals") val learningGoals: List<String> = emptyList(),
    val role: String,
    @SerializedName("current_level") val currentLevel: String,
    @SerializedName("fcm_token") val fcmToken: String? = null,
    @SerializedName("is_active") val isActive: Boolean = true,
)

data class UserRecommendationsDto(
    @SerializedName("current_level") val currentLevel: String,
    @SerializedName("target_level") val targetLevel: String,
    @SerializedName("target_levels") val targetLevels: List<String> = emptyList(),
    val occupation: String? = null,
    @SerializedName("learning_goal") val learningGoal: String? = null,
    @SerializedName("learning_goals") val learningGoals: List<String> = emptyList(),
    @SerializedName("target_gap_steps") val targetGapSteps: Int = 0,
    @SerializedName("focus_topics") val focusTopics: List<String> = emptyList(),
    @SerializedName("ai_roadmap_summary") val aiRoadmapSummary: String = "",
    @SerializedName("recommended_assignment_ids") val recommendedAssignmentIds: List<String> = emptyList(),
    @SerializedName("recommended_assignments") val recommendedAssignments: List<AssignmentDto> = emptyList(),
)

data class TokenResponseDto(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("token_type") val tokenType: String,
    val user: UserDto,
)

data class FcmTokenRequestDto(
    @SerializedName("fcm_token") val fcmToken: String,
)

data class ForgotPasswordRequestDto(
    val email: String,
)

data class VerifyOtpRequestDto(
    val email: String,
    val otp: String,
)

data class ResetPasswordRequestDto(
    val email: String,
    val otp: String,
    @SerializedName("new_password") val newPassword: String,
)

data class MessageResponseDto(
    val message: String = "",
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
    @SerializedName("log_id") val logId: String? = null,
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
    @SerializedName("submission_id") val submissionId: String? = null,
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

data class LearningItemUpdateDto(
    @SerializedName("content_text") val contentText: String? = null,
    @SerializedName("ipa_transcription") val ipaTranscription: String? = null,
    @SerializedName("sample_audio_url") val sampleAudioUrl: String? = null,
    @SerializedName("difficulty_level") val difficultyLevel: String? = null,
    @SerializedName("topic_tag") val topicTag: String? = null,
)

data class UserAdminCreateDto(
    val username: String,
    val email: String,
    val password: String,
    @SerializedName("full_name") val fullName: String,
    val role: String,
    @SerializedName("current_level") val currentLevel: String,
    @SerializedName("birth_date") val birthDate: String? = null,
    val gender: String? = null,
    @SerializedName("is_active") val isActive: Boolean = true,
)

data class UserAdminUpdateDto(
    val username: String? = null,
    val email: String? = null,
    val password: String? = null,
    @SerializedName("full_name") val fullName: String? = null,
    val role: String? = null,
    @SerializedName("is_active") val isActive: Boolean? = null,
    @SerializedName("current_level") val currentLevel: String? = null,
    @SerializedName("birth_date") val birthDate: String? = null,
    val gender: String? = null,
)

data class AssignmentUpdateDto(
    @SerializedName("skill_type") val skillType: String? = null,
    val title: String? = null,
    @SerializedName("content_prompt") val contentPrompt: String? = null,
    @SerializedName("media_url") val mediaUrl: String? = null,
    @SerializedName("reference_answers") val referenceAnswers: Map<String, Any>? = null,
)

data class PlacementQuestionDto(
    @SerializedName("question_id") val questionId: String,
    @SerializedName("skill_type") val skillType: String,
    @SerializedName("cefr_level") val cefrLevel: String,
    val prompt: String,
    val options: List<String>,
)

data class PlacementSubmitRequestDto(
    val answers: Map<String, Int>,
)

data class PlacementQuestionResultDto(
    @SerializedName("question_id") val questionId: String,
    @SerializedName("skill_type") val skillType: String,
    @SerializedName("cefr_level") val cefrLevel: String,
    val prompt: String,
    val options: List<String>,
    @SerializedName("selected_index") val selectedIndex: Int? = null,
    @SerializedName("correct_index") val correctIndex: Int,
    @SerializedName("is_correct") val isCorrect: Boolean,
    val explanation: String,
)

data class PlacementResultDto(
    @SerializedName("submission_id") val submissionId: String,
    @SerializedName("user_id") val userId: String,
    @SerializedName("score_percent") val scorePercent: Double,
    @SerializedName("correct_count") val correctCount: Int,
    @SerializedName("total_questions") val totalQuestions: Int,
    @SerializedName("ai_recommended_level") val aiRecommendedLevel: String,
    @SerializedName("effective_level") val effectiveLevel: String,
    @SerializedName("effective_tier") val effectiveTier: String,
    @SerializedName("lecturer_adjusted_level") val lecturerAdjustedLevel: String? = null,
    @SerializedName("lecturer_note") val lecturerNote: String? = null,
    @SerializedName("skill_scores") val skillScores: Map<String, Double> = emptyMap(),
    @SerializedName("question_results") val questionResults: List<PlacementQuestionResultDto> = emptyList(),
    @SerializedName("recommended_assignments") val recommendedAssignments: List<AssignmentDto> = emptyList(),
    @SerializedName("submitted_at") val submittedAt: String,
    @SerializedName("approved_at") val approvedAt: String? = null,
)

data class PlacementAdminRecordDto(
    @SerializedName("submission_id") val submissionId: String,
    @SerializedName("user_id") val userId: String,
    @SerializedName("full_name") val fullName: String,
    val email: String,
    @SerializedName("current_level") val currentLevel: String,
    @SerializedName("score_percent") val scorePercent: Double,
    @SerializedName("correct_count") val correctCount: Int,
    @SerializedName("total_questions") val totalQuestions: Int,
    @SerializedName("ai_recommended_level") val aiRecommendedLevel: String,
    @SerializedName("lecturer_adjusted_level") val lecturerAdjustedLevel: String? = null,
    @SerializedName("lecturer_note") val lecturerNote: String? = null,
    @SerializedName("skill_scores") val skillScores: Map<String, Double> = emptyMap(),
    @SerializedName("recommended_assignment_ids") val recommendedAssignmentIds: List<String> = emptyList(),
    @SerializedName("question_results") val questionResults: List<PlacementQuestionResultDto> = emptyList(),
    @SerializedName("submitted_at") val submittedAt: String,
    @SerializedName("approved_at") val approvedAt: String? = null,
)

data class PlacementAdjustRequestDto(
    @SerializedName("adjusted_level") val adjustedLevel: String,
    @SerializedName("lecturer_note") val lecturerNote: String = "",
    @SerializedName("recommended_assignment_ids") val recommendedAssignmentIds: List<String>? = null,
)
