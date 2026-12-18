package com.dnc.ailang.domain.model

import com.google.gson.JsonParser

data class User(
    val userId: String,
    val email: String,
    val fullName: String,
    val role: UserRole,
    val currentLevel: String,
    val fcmToken: String? = null,
    val isActive: Boolean = true,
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
)

data class AgreementAnalytics(
    val totalApproved: Int,
    val meanAbsoluteError: Double,
    val meanSignedBias: Double,
    val agreementRatePercent: Double,
    val thresholdPoints: Double = 15.0,
)
