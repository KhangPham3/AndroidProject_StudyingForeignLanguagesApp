from datetime import datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel


class SpeechScoresOut(BaseModel):
    accuracy: float
    fluency: float
    completeness: float
    prosody: float
    overall: float


class PhonemeDiagnosticOut(BaseModel):
    word: str
    expected: str
    actual: str
    gop: float
    start_ts: float
    end_ts: float
    color: Literal["GREEN", "YELLOW", "RED"]
    is_error: bool


class SpeechFinalResultOut(BaseModel):
    type: Literal["final"] = "final"
    assessment_id: UUID
    scores: SpeechScoresOut
    phonemes: list[PhonemeDiagnosticOut]
    next_due_date: datetime | None = None
