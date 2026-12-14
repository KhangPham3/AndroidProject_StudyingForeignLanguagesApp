from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

from app.models.enums import ReviewRating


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
    student_answer: str
    submitted_at: datetime


class BatchSyncRequest(BaseModel):
    review_logs: list[BatchSyncReviewItem] = Field(default_factory=list)
    submissions: list[BatchSyncSubmissionItem] = Field(default_factory=list)


class BatchSyncResponse(BaseModel):
    synced_log_ids: list[UUID]
    synced_submission_ids: list[UUID]
    updated_states: list[MemoryStateOut]
