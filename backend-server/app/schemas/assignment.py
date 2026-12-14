from datetime import datetime
from typing import Any
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

from app.models.enums import SkillType, SubmissionStatus


class AssignmentCreate(BaseModel):
    skill_type: SkillType
    title: str = Field(min_length=1, max_length=255)
    content_prompt: str = Field(min_length=1)
    media_url: str | None = None
    reference_answers: dict[str, Any] = Field(default_factory=dict)


class AssignmentUpdate(BaseModel):
    skill_type: SkillType | None = None
    title: str | None = Field(default=None, min_length=1, max_length=255)
    content_prompt: str | None = Field(default=None, min_length=1)
    media_url: str | None = None
    reference_answers: dict[str, Any] | None = None


class AssignmentOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    assignment_id: UUID
    created_by: UUID
    skill_type: SkillType
    title: str
    content_prompt: str
    media_url: str | None = None
    reference_answers: dict[str, Any]
    created_at: datetime


class SubmissionCreate(BaseModel):
    assignment_id: UUID
    student_answer: str = Field(min_length=1)


class SubmissionAcceptedResponse(BaseModel):
    submission_id: UUID
    status: SubmissionStatus
    message: str = "Submission queued for AI grading"


class SubmissionOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    submission_id: UUID
    user_id: UUID
    assignment_id: UUID
    student_answer: str
    ai_score: float | None = None
    ai_feedback: dict[str, Any]
    lecturer_score: float | None = None
    lecturer_feedback: str | None = None
    reviewed_by: UUID | None = None
    final_score: float | None = None
    status: SubmissionStatus
    inter_rater_agreement: float | None = None
    submitted_at: datetime
    approved_at: datetime | None = None


class ApproveSubmissionRequest(BaseModel):
    lecturer_score: float = Field(ge=0.0, le=100.0)
    lecturer_feedback: str = Field(default="", max_length=4000)


class AgreementAnalyticsOut(BaseModel):
    total_approved: int
    mean_absolute_error: float
    mean_signed_bias: float
    agreement_rate_percent: float
    threshold_points: float = 15.0
