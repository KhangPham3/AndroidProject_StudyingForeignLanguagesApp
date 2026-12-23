import uuid
from datetime import date, datetime, timezone

from sqlalchemy import (
    Boolean,
    CheckConstraint,
    Date,
    DateTime,
    Enum as SAEnum,
    Float,
    ForeignKey,
    Integer,
    JSON,
    String,
    Text,
    UniqueConstraint,
    Uuid,
)
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.database import Base
from app.models.enums import SkillType, SubmissionStatus, UserRole

JSONType = JSON().with_variant(JSONB(), "postgresql")


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


class User(Base):
    """1. users table."""

    __tablename__ = "users"

    user_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4)
    username: Mapped[str] = mapped_column(String(64), nullable=False, unique=True, index=True)
    email: Mapped[str] = mapped_column(String(255), nullable=False, unique=True, index=True)
    password_hash: Mapped[str] = mapped_column(String(255), nullable=False)
    full_name: Mapped[str] = mapped_column(String(255), nullable=False)
    birth_date: Mapped[date | None] = mapped_column(Date, nullable=True)
    age: Mapped[int | None] = mapped_column(Integer, nullable=True)
    gender: Mapped[str | None] = mapped_column(String(20), nullable=True)
    occupation: Mapped[str | None] = mapped_column(String(50), nullable=True)
    target_level: Mapped[str] = mapped_column(String(100), nullable=False, default="B2")
    learning_goal: Mapped[str | None] = mapped_column(String(255), nullable=True)
    role: Mapped[UserRole] = mapped_column(
        SAEnum(UserRole, name="user_role", create_type=False),
        nullable=False,
        default=UserRole.LEARNER,
    )
    current_level: Mapped[str] = mapped_column(String(50), nullable=False, default="A1")
    fcm_token: Mapped[str | None] = mapped_column(Text, nullable=True)
    is_active: Mapped[bool] = mapped_column(Boolean, nullable=False, default=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False, default=utcnow)

    memory_states: Mapped[list["UserMemoryState"]] = relationship(back_populates="user", cascade="all, delete-orphan")
    submissions: Mapped[list["Submission"]] = relationship(
        back_populates="student",
        foreign_keys="Submission.user_id",
        cascade="all, delete-orphan",
    )


class LearningItem(Base):
    """2. learning_items table."""

    __tablename__ = "learning_items"

    item_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4)
    content_text: Mapped[str] = mapped_column(Text, nullable=False)
    ipa_transcription: Mapped[str] = mapped_column(Text, nullable=False)
    sample_audio_url: Mapped[str | None] = mapped_column(Text, nullable=True)
    difficulty_level: Mapped[str] = mapped_column(String(50), nullable=False, default="A1")
    topic_tag: Mapped[str] = mapped_column(String(100), nullable=False, default="general")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False, default=utcnow)

    memory_states: Mapped[list["UserMemoryState"]] = relationship(back_populates="learning_item", cascade="all, delete-orphan")


class UserMemoryState(Base):
    """3. user_memory_states table (FSRS v6 DSR + 21 weights)."""

    __tablename__ = "user_memory_states"
    __table_args__ = (UniqueConstraint("user_id", "item_id", name="uq_user_memory_states_user_item"),)

    state_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), ForeignKey("users.user_id", ondelete="CASCADE"), nullable=False)
    item_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), ForeignKey("learning_items.item_id", ondelete="CASCADE"), nullable=False)
    difficulty: Mapped[float] = mapped_column(Float, nullable=False, default=5.0)
    stability: Mapped[float] = mapped_column(Float, nullable=False, default=1.0)
    retrievability: Mapped[float] = mapped_column(Float, nullable=False, default=1.0)
    due_date: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False, default=utcnow)
    fsrs_weights: Mapped[list] = mapped_column(JSONType, nullable=False, default=list)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False, default=utcnow, onupdate=utcnow)

    user: Mapped["User"] = relationship(back_populates="memory_states")
    learning_item: Mapped["LearningItem"] = relationship(back_populates="memory_states")
    review_logs: Mapped[list["ReviewLog"]] = relationship(back_populates="memory_state", cascade="all, delete-orphan")


class ReviewLog(Base):
    """4. review_logs table."""

    __tablename__ = "review_logs"
    __table_args__ = (CheckConstraint("rating BETWEEN 1 AND 4", name="ck_review_logs_rating"),)

    log_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4)
    state_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), ForeignKey("user_memory_states.state_id", ondelete="CASCADE"), nullable=False)
    user_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), ForeignKey("users.user_id", ondelete="CASCADE"), nullable=False)
    rating: Mapped[int] = mapped_column(Integer, nullable=False)
    elapsed_days: Mapped[float] = mapped_column(Float, nullable=False, default=0.0)
    reviewed_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False, default=utcnow)

    memory_state: Mapped["UserMemoryState"] = relationship(back_populates="review_logs")


class Assignment(Base):
    """5. assignments table."""

    __tablename__ = "assignments"

    assignment_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4)
    created_by: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), ForeignKey("users.user_id", ondelete="RESTRICT"), nullable=False)
    skill_type: Mapped[SkillType] = mapped_column(
        SAEnum(SkillType, name="skill_type", create_type=False),
        nullable=False,
    )
    title: Mapped[str] = mapped_column(String(255), nullable=False)
    content_prompt: Mapped[str] = mapped_column(Text, nullable=False)
    media_url: Mapped[str | None] = mapped_column(Text, nullable=True)
    reference_answers: Mapped[dict] = mapped_column(JSONType, nullable=False, default=dict)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False, default=utcnow)

    submissions: Mapped[list["Submission"]] = relationship(back_populates="assignment", cascade="all, delete-orphan")


class Submission(Base):
    """6. submissions table (Co-Grading AI + Lecturer/Admin)."""

    __tablename__ = "submissions"

    submission_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), ForeignKey("users.user_id", ondelete="CASCADE"), nullable=False)
    assignment_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), ForeignKey("assignments.assignment_id", ondelete="CASCADE"), nullable=False)
    student_answer: Mapped[str] = mapped_column(Text, nullable=False)
    ai_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    ai_feedback: Mapped[dict] = mapped_column(JSONType, nullable=False, default=dict)
    lecturer_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    lecturer_feedback: Mapped[str | None] = mapped_column(Text, nullable=True)
    reviewed_by: Mapped[uuid.UUID | None] = mapped_column(Uuid(as_uuid=True), ForeignKey("users.user_id", ondelete="SET NULL"), nullable=True)
    final_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    status: Mapped[SubmissionStatus] = mapped_column(
        SAEnum(SubmissionStatus, name="submission_status", create_type=False),
        nullable=False,
        default=SubmissionStatus.SUBMITTED,
    )
    inter_rater_agreement: Mapped[float | None] = mapped_column(Float, nullable=True)
    submitted_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False, default=utcnow)
    approved_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)

    student: Mapped["User"] = relationship(back_populates="submissions", foreign_keys=[user_id])
    assignment: Mapped["Assignment"] = relationship(back_populates="submissions")
    speech_assessment: Mapped["SpeechAssessment | None"] = relationship(back_populates="submission", uselist=False)


class SpeechAssessment(Base):
    """7. speech_assessments table."""

    __tablename__ = "speech_assessments"

    assessment_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4)
    submission_id: Mapped[uuid.UUID | None] = mapped_column(Uuid(as_uuid=True), ForeignKey("submissions.submission_id", ondelete="SET NULL"), unique=True, nullable=True)
    user_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), ForeignKey("users.user_id", ondelete="CASCADE"), nullable=False)
    item_id: Mapped[uuid.UUID | None] = mapped_column(Uuid(as_uuid=True), ForeignKey("learning_items.item_id", ondelete="SET NULL"), nullable=True)
    accuracy_score: Mapped[float] = mapped_column(Float, nullable=False, default=0.0)
    fluency_score: Mapped[float] = mapped_column(Float, nullable=False, default=0.0)
    completeness_score: Mapped[float] = mapped_column(Float, nullable=False, default=0.0)
    prosody_score: Mapped[float] = mapped_column(Float, nullable=False, default=0.0)
    overall_score: Mapped[float] = mapped_column(Float, nullable=False, default=0.0)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False, default=utcnow)

    submission: Mapped["Submission | None"] = relationship(back_populates="speech_assessment")
    phonemes: Mapped[list["PhonemeDiagnostic"]] = relationship(back_populates="assessment", cascade="all, delete-orphan")


class PhonemeDiagnostic(Base):
    """8. phoneme_diagnostics table."""

    __tablename__ = "phoneme_diagnostics"

    diagnostic_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4)
    assessment_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), ForeignKey("speech_assessments.assessment_id", ondelete="CASCADE"), nullable=False)
    word_text: Mapped[str] = mapped_column(String(255), nullable=False)
    expected_phoneme: Mapped[str] = mapped_column(String(64), nullable=False)
    actual_phoneme: Mapped[str] = mapped_column(String(64), nullable=False)
    gop_score: Mapped[float] = mapped_column(Float, nullable=False)
    start_ts: Mapped[float] = mapped_column(Float, nullable=False)
    end_ts: Mapped[float] = mapped_column(Float, nullable=False)
    is_error: Mapped[bool] = mapped_column(Boolean, nullable=False, default=False)

    assessment: Mapped["SpeechAssessment"] = relationship(back_populates="phonemes")
