from datetime import datetime
from typing import Any
from uuid import UUID

from pydantic import BaseModel, Field

from app.schemas.assignment import AssignmentOut


class PlacementQuestionOut(BaseModel):
    question_id: str
    skill_type: str
    cefr_level: str
    prompt: str
    options: list[str]


class PlacementSubmitRequest(BaseModel):
    answers: dict[str, int] = Field(default_factory=dict)


class PlacementQuestionResultOut(BaseModel):
    question_id: str
    skill_type: str
    cefr_level: str
    prompt: str
    options: list[str]
    selected_index: int | None = None
    correct_index: int
    is_correct: bool
    explanation: str


class PlacementResultOut(BaseModel):
    submission_id: UUID
    user_id: UUID
    score_percent: float
    correct_count: int
    total_questions: int
    ai_recommended_level: str
    effective_level: str
    effective_tier: str
    lecturer_adjusted_level: str | None = None
    lecturer_note: str | None = None
    skill_scores: dict[str, float]
    question_results: list[PlacementQuestionResultOut]
    recommended_assignments: list[AssignmentOut]
    submitted_at: datetime
    approved_at: datetime | None = None


class PlacementAdminRecordOut(BaseModel):
    submission_id: UUID
    user_id: UUID
    full_name: str
    email: str
    current_level: str
    score_percent: float
    correct_count: int
    total_questions: int
    ai_recommended_level: str
    lecturer_adjusted_level: str | None = None
    lecturer_note: str | None = None
    skill_scores: dict[str, float]
    recommended_assignment_ids: list[str]
    question_results: list[PlacementQuestionResultOut]
    submitted_at: datetime
    approved_at: datetime | None = None


class PlacementAdjustRequest(BaseModel):
    adjusted_level: str = Field(min_length=2, max_length=2)
    lecturer_note: str = Field(default="", max_length=2000)
    recommended_assignment_ids: list[UUID] | None = None
