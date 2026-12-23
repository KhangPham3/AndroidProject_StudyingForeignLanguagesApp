package com.dnc.ailang.domain.model

import com.google.gson.JsonParser

data class User(
    val userId: String,
    val username: String = "",
    val email: String,
    val fullName: String,
    val birthDate: String? = null,
    val age: Int? = null,
    val gender: String? = null,
    val occupation: String? = null,
    val targetLevel: String = "B2",
    val targetLevels: List<String> = listOf("B2"),
    val learningGoal: String? = null,
    val learningGoals: List<String> = emptyList(),
    val role: UserRole,
    val currentLevel: String,
    val fcmToken: String? = null,
    val isActive: Boolean = true,
)

data class UserRecommendations(
    val currentLevel: String,
    val targetLevel: String,
    val targetLevels: List<String> = listOf("B2"),
    val occupation: String? = null,
    val learningGoal: String? = null,
    val learningGoals: List<String> = emptyList(),
    val targetGapSteps: Int = 0,
    val focusTopics: List<String> = emptyList(),
    val aiRoadmapSummary: String = "",
    val recommendedAssignmentIds: List<String> = emptyList(),
    val recommendedAssignments: List<Assignment> = emptyList(),
)

data class LearningItem(
    val itemId: String,
    val contentText: String,
    val ipaTranscription: String,
    val sampleAudioUrl: String? = null,
    val difficultyLevel: String,
    val topicTag: String,
)

data class MemoryState(
    val stateId: String,
    val userId: String,
    val itemId: String,
    val difficulty: Double,
    val stability: Double,
    val retrievability: Double,
    val dueDate: String,
    val fsrsWeights: List<Double> = emptyList(),
)

data class DailyPlanItem(
    val item: LearningItem,
    val memoryState: MemoryState? = null,
)

data class Assignment(
    val assignmentId: String,
    val createdBy: String,
    val skillType: SkillType,
    val title: String,
    val contentPrompt: String,
    val mediaUrl: String? = null,
    val referenceAnswersJson: String = "{}",
) {
    val difficultyLevel: String
        get() = runCatching {
            val obj = JsonParser.parseString(referenceAnswersJson).asJsonObject
            obj.get("difficulty_level")?.takeIf { !it.isJsonNull }?.asString?.uppercase()
        }.getOrNull() ?: if (title.contains("Hard", ignoreCase = true)) "C1" else "B1"

    val difficultyTier: DifficultyTier
        get() = DifficultyTier.fromCefr(difficultyLevel)

    val exerciseType: String
        get() = runCatching {
            val obj = JsonParser.parseString(referenceAnswersJson).asJsonObject
            obj.get("exercise_type")?.takeIf { !it.isJsonNull }?.asString?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull() ?: when (skillType) {
            SkillType.LISTENING -> "Nghe chép / Hiểu"
            SkillType.READING -> "Đọc hiểu & Điền từ"
            SkillType.WRITING -> "Viết luận / Đoạn văn"
            SkillType.SPEAKING -> "Luyện nói & Phát âm"
        }

    val tags: List<String>
        get() = runCatching {
            val obj = JsonParser.parseString(referenceAnswersJson).asJsonObject
            val arr = obj.getAsJsonArray("tags") ?: return@runCatching emptyList<String>()
            arr.mapNotNull { el -> el.takeIf { !it.isJsonNull }?.asString?.trim()?.takeIf { it.isNotEmpty() } }
        }.getOrDefault(emptyList()).ifEmpty {
            listOf(skillType.name.lowercase(), difficultyLevel, difficultyTier.label)
        }
}

data class Submission(
    val submissionId: String,
    val userId: String,
    val assignmentId: String,
    val studentAnswer: String,
    val aiScore: Double? = null,
    val aiFeedbackJson: String = "{}",
    val lecturerScore: Double? = null,
    val lecturerFeedback: String? = null,
    val reviewedBy: String? = null,
    val finalScore: Double? = null,
    val status: SubmissionStatus = SubmissionStatus.SUBMITTED,
    val interRaterAgreement: Double? = null,
    val submittedAt: String,
    val approvedAt: String? = null,
    val isSynced: Boolean = true,
)

data class SpeechScores(
    val accuracy: Double,
    val fluency: Double,
    val completeness: Double,
    val prosody: Double,
    val overall: Double,
)

data class PhonemeDiagnostic(
    val word: String,
    val expected: String,
    val actual: String,
    val gop: Double,
    val startTs: Double,
    val endTs: Double,
    val color: PhonemeColor,
    val isError: Boolean,
)

data class SpeechAssessmentResult(
    val assessmentId: String,
    val scores: SpeechScores,
    val phonemes: List<PhonemeDiagnostic>,
    val nextDueDate: String? = null,
    val submissionId: String? = null,
    val transcript: String = "",
    val feedbackNote: String? = null,
)

data class AgreementAnalytics(
    val totalApproved: Int,
    val meanAbsoluteError: Double,
    val meanSignedBias: Double,
    val agreementRatePercent: Double,
    val thresholdPoints: Double = 15.0,
)

data class PlacementQuestion(
    val questionId: String,
    val skillType: SkillType,
    val cefrLevel: String,
    val prompt: String,
    val options: List<String>,
)

data class PlacementQuestionResult(
    val questionId: String,
    val skillType: SkillType,
    val cefrLevel: String,
    val prompt: String,
    val options: List<String>,
    val selectedIndex: Int?,
    val correctIndex: Int,
    val isCorrect: Boolean,
    val explanation: String,
)

data class PlacementResult(
    val submissionId: String,
    val userId: String,
    val scorePercent: Double,
    val correctCount: Int,
    val totalQuestions: Int,
    val aiRecommendedLevel: String,
    val effectiveLevel: String,
    val effectiveTier: String,
    val lecturerAdjustedLevel: String? = null,
    val lecturerNote: String? = null,
    val skillScores: Map<String, Double> = emptyMap(),
    val questionResults: List<PlacementQuestionResult> = emptyList(),
    val recommendedAssignments: List<Assignment> = emptyList(),
    val submittedAt: String,
    val approvedAt: String? = null,
)

data class PlacementAdminRecord(
    val submissionId: String,
    val userId: String,
    val fullName: String,
    val email: String,
    val currentLevel: String,
    val scorePercent: Double,
    val correctCount: Int,
    val totalQuestions: Int,
    val aiRecommendedLevel: String,
    val lecturerAdjustedLevel: String? = null,
    val lecturerNote: String? = null,
    val skillScores: Map<String, Double> = emptyMap(),
    val recommendedAssignmentIds: List<String> = emptyList(),
    val questionResults: List<PlacementQuestionResult> = emptyList(),
    val submittedAt: String,
    val approvedAt: String? = null,
)

enum class ReminderPreset(val label: String, val defaultHours: Int) {
    EVERY_1H("Mỗi 1 giờ", 1),
    EVERY_4H("Mỗi 4 giờ", 4),
    EVERY_8H("Mỗi 8 giờ", 8),
    CUSTOM("Tùy chỉnh", 2),
}

data class ReminderConfig(
    val enabled: Boolean = false,
    val preset: ReminderPreset = ReminderPreset.EVERY_4H,
    val customHours: Int = 2,
    val customStartTime: String = "",
)
