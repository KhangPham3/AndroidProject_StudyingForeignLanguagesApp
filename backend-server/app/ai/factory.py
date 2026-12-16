from app.ai.fsrs_engine import FSRSv6Engine
from app.ai.interfaces import IFSRSScheduler, INLPGrader, ISpeechAssessor
from app.ai.nlp_pipeline import MockNLPGrader, RealNLPGrader
from app.ai.speech_pipeline import MockSpeechAssessor, RealSpeechAssessor
from app.core.config import get_settings


class AIEngineRegistry:
    """Singleton registry holding preloaded AI engines (initialized once on Lifespan/Worker)."""

    def __init__(self) -> None:
        self.speech_assessor: ISpeechAssessor | None = None
        self.nlp_grader: INLPGrader | None = None
        self.fsrs_scheduler: IFSRSScheduler = FSRSv6Engine()
        self._speech_initialized = False
        self._nlp_initialized = False

    def init_engines(self, load_speech: bool = True, load_nlp: bool = True) -> None:
        settings = get_settings()

        if load_speech and not self._speech_initialized:
            self.speech_assessor = MockSpeechAssessor() if settings.USE_MOCK_AI else RealSpeechAssessor()
            self.speech_assessor.load()
            self._speech_initialized = True

        if load_nlp and not self._nlp_initialized:
            self.nlp_grader = MockNLPGrader() if settings.USE_MOCK_AI else RealNLPGrader()
            self.nlp_grader.load()
            self._nlp_initialized = True

    def reset(self) -> None:
        self.speech_assessor = None
        self.nlp_grader = None
        self._speech_initialized = False
        self._nlp_initialized = False


ai_registry = AIEngineRegistry()
