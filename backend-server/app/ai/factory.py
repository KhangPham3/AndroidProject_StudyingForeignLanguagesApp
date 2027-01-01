import threading

from app.ai.fsrs_engine import FSRSv6Engine
from app.ai.interfaces import IFSRSScheduler, INLPGrader, ISpeechAssessor
from app.ai.nlp_pipeline import MockNLPGrader, RealNLPGrader
from app.ai.speech_pipeline import MockSpeechAssessor, RealSpeechAssessor
from app.core.config import get_settings


class AIEngineRegistry:
    """Thread-safe singleton registry holding preloaded AI engines."""

    def __init__(self) -> None:
        self.speech_assessor: ISpeechAssessor | None = None
        self.nlp_grader: INLPGrader | None = None
        self.fsrs_scheduler: IFSRSScheduler = FSRSv6Engine()
        self._speech_initialized = False
        self._nlp_initialized = False
        self._lock = threading.Lock()

    def init_engines(self, load_speech: bool = True, load_nlp: bool = True) -> None:
        if (not load_speech or self._speech_initialized) and (not load_nlp or self._nlp_initialized):
            return
        with self._lock:
            settings = get_settings()
            if load_speech and not self._speech_initialized:
                assessor: ISpeechAssessor = MockSpeechAssessor() if settings.USE_MOCK_AI else RealSpeechAssessor()
                assessor.load()
                self.speech_assessor = assessor
                self._speech_initialized = True

            if load_nlp and not self._nlp_initialized:
                grader: INLPGrader = MockNLPGrader() if settings.USE_MOCK_AI else RealNLPGrader()
                grader.load()
                self.nlp_grader = grader
                self._nlp_initialized = True

    def reset(self) -> None:
        with self._lock:
            if self.speech_assessor is not None and hasattr(self.speech_assessor, "close"):
                try:
                    self.speech_assessor.close()
                except Exception:
                    pass
            self.speech_assessor = None
            self.nlp_grader = None
            self._speech_initialized = False
            self._nlp_initialized = False


ai_registry = AIEngineRegistry()
