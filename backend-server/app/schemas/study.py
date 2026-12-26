from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, field_validator

from app.models.enums import ReviewRating


class LearningItemCreate(BaseModel):
    content_text: str = Field(min_length=1)
    ipa_transcription: str = Field(min_length=1)
    sample_audio_url: str | None = None
    difficulty_level: str = Field(default="A1", max_length=50)
    topic_tag: str = Field(default="general", max_length=100)


class LearningItemUpdate(BaseModel):
    content_text: str | None = Field(default=None, min_length=1)
    ipa_transcription: str | None = Field(default=None, min_length=1)
    sample_audio_url: str | None = None
    difficulty_level: str | None = Field(default=None, max_length=50)
    topic_tag: str | None = Field(default=None, max_length=100)


class LearningItemOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    item_id: UUID
    content_text: str
    ipa_transcription: str
    sample_audio_url: str | None = None
    difficulty_level: str
    topic_tag: str
    created_at: datetime


class MemoryStateOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    state_id: UUID
    user_id: UUID
    item_id: UUID
    difficulty: float
    stability: float
    retrievability: float
    due_date: datetime
    fsrs_weights: list[float]
    updated_at: datetime


class DailyPlanItemOut(BaseModel):
    item: LearningItemOut
    memory_state: MemoryStateOut | None = None


class ReviewRequest(BaseModel):
    item_id: UUID
    rating: ReviewRating
    reviewed_at: datetime | None = None
    log_id: UUID | None = None


class ReviewResponse(BaseModel):
    log_id: UUID
    state_id: UUID
    item_id: UUID
    rating: int
    difficulty: float
    stability: float
    retrievability: float
    due_date: datetime
    elapsed_days: float
    fsrs_weights: list[float]


class BatchSyncReviewItem(BaseModel):
    log_id: UUID
    item_id: UUID
    rating: int = Field(ge=1, le=4)
    elapsed_days: float = Field(default=0.0, ge=0.0)
    reviewed_at: datetime


class BatchSyncSubmissionItem(BaseModel):
    submission_id: UUID
    assignment_id: UUID
    student_answer: str = Field(min_length=1, max_length=15000)
    submitted_at: datetime

    @field_validator("student_answer")
    @classmethod
    def validate_non_blank_answer(cls, value: str) -> str:
        if not value.strip():
            raise ValueError("Bài nộp không được chỉ chứa khoảng trắng.")
        return value.strip()


class BatchSyncRequest(BaseModel):
    review_logs: list[BatchSyncReviewItem] = Field(default_factory=list)
    submissions: list[BatchSyncSubmissionItem] = Field(default_factory=list)


class BatchSyncResponse(BaseModel):
    synced_log_ids: list[UUID]
    synced_submission_ids: list[UUID]
    updated_states: list[MemoryStateOut]
