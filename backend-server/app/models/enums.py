import enum


class UserRole(str, enum.Enum):
    """User role hierarchy: CommonUser -> Learner | Lecturer -> Admin."""

    LEARNER = "LEARNER"
    LECTURER = "LECTURER"
    ADMIN = "ADMIN"


class SkillType(str, enum.Enum):
    """Four core language skills."""

    SPEAKING = "SPEAKING"
    LISTENING = "LISTENING"
    READING = "READING"
    WRITING = "WRITING"


class SubmissionStatus(str, enum.Enum):
    """Co-grading submission lifecycle status."""

    SUBMITTED = "SUBMITTED"
    AI_PROCESSED = "AI_PROCESSED"
    ADMIN_APPROVED = "ADMIN_APPROVED"


class ReviewRating(int, enum.Enum):
    """FSRS v6 review rating scale."""

    AGAIN = 1
    HARD = 2
    GOOD = 3
    EASY = 4
