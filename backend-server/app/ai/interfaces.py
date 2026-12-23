from abc import ABC, abstractmethod
from dataclasses import dataclass, field
from datetime import datetime
from typing import Any, Literal

from app.models.enums import SkillType


@dataclass
class PhonemeResult:
    word: str
    expected: str
    actual: str
    gop: float
    start_ts: float
    end_ts: float
    color: Literal["GREEN", "YELLOW", "RED"]
    is_error: bool


@dataclass
class SpeechAssessmentResult:
    transcript: str
    accuracy: float
    fluency: float
    completeness: float
    prosody: float
    overall: float
    phonemes: list[PhonemeResult] = field(default_factory=list)
    feedback_note: str | None = None


@dataclass
class NLPGradingResult:
    score: float
    feedback: dict[str, Any]


@dataclass
class FSRSUpdateResult:
    difficulty: float
    stability: float
    retrievability: float
    due_date: datetime
    elapsed_days: float
    weights: list[float]


class ISpeechAssessor(ABC):
    """Interface for real-time PCM 16-bit 16kHz Mono speech assessment."""

    @abstractmethod
    def load(self) -> None:
        """Load models into memory once during application startup."""

    def create_stream_state(self) -> dict[str, Any]:
        """Create per-connection mutable streaming state (thread-safe across concurrent clients)."""
        return {
            "pcm": bytearray(),
            "speech_frames": 0,
            "last_partial_bytes": 0,
            "active_rms_frames": 0,
        }

    def should_run_partial(self, stream_state: dict[str, Any]) -> bytes | None:
        """Optionally return a PCM snapshot for non-blocking background partial ASR."""
        return None

    def transcribe_partial(self, pcm_snapshot: bytes) -> str | None:
        """Run lightweight partial transcription on a snapshot outside the receive loop."""
        return None

    @abstractmethod
    def process_chunk(
        self,
        pcm_chunk: bytes,
        expected_text: str,
        stream_state: dict[str, Any] | None = None,
    ) -> str | None:
        """Process a 30ms PCM chunk (960 bytes) and return partial transcript if available."""

    @abstractmethod
    def assess_utterance(
        self,
        pcm_audio: bytes,
        expected_text: str,
        ipa_transcription: str,
    ) -> SpeechAssessmentResult:
        """Run full VAD + ASR + CTC/GOP + LightGBM assessment on complete PCM utterance."""


class INLPGrader(ABC):
    """Interface for automated grading of Listening, Reading, Writing, and Speaking."""

    @abstractmethod
    def load(self) -> None:
        """Load NLP models once during startup."""

    @abstractmethod
    def grade(
        self,
        skill_type: SkillType,
        student_answer: str,
        reference_answers: dict[str, Any],
    ) -> NLPGradingResult:
        """Grade a student submission and return score (0..100) + structured feedback."""


class IFSRSScheduler(ABC):
    """Interface for FSRS v6 DSR spaced repetition scheduling."""

    @abstractmethod
    def review(
        self,
        difficulty: float,
        stability: float,
        last_review_at: datetime | None,
        reviewed_at: datetime,
        rating: int,
        weights: list[float] | None = None,
    ) -> FSRSUpdateResult:
        """Compute updated DSR memory state and next due_date."""
