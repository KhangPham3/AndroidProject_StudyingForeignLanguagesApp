package com.dnc.ailang.domain.model

enum class UserRole {
    LEARNER,
    LECTURER,
    ADMIN
}

enum class SkillType {
    SPEAKING,
    LISTENING,
    READING,
    WRITING
}

enum class SubmissionStatus {
    SUBMITTED,
    AI_PROCESSED,
    ADMIN_APPROVED
}

enum class ReviewRating(val value: Int, val label: String) {
    AGAIN(1, "Again"),
    HARD(2, "Hard"),
    GOOD(3, "Good"),
    EASY(4, "Easy")
}

enum class PhonemeColor {
    GREEN,
    YELLOW,
    RED
}

enum class DifficultyTier(val label: String, val rangeLabel: String) {
    EASY("Easy", "A1–A2"),
    NORMAL("Normal", "B1–B2"),
    HARD("Hard", "C1–C2");

    companion object {
        fun fromCefr(level: String): DifficultyTier = when (level.trim().uppercase()) {
            "A1", "A2", "EASY" -> EASY
            "C1", "C2", "HARD" -> HARD
            else -> NORMAL
        }
    }
}
