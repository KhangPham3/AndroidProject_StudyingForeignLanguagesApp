from app.ai.fsrs_engine import FSRSv6Engine
from app.ai.interfaces import IFSRSScheduler, INLPGrader, ISpeechAssessor
from app.ai.nlp_pipeline import MockNLPGrader, RealNLPGrader
from app.ai.speech_pipeline import MockSpeechAssessor, RealSpeechAssessor
from app.core.config import get_settings


class AIEngineRegistry:
    """Singleton registry holding preloaded AI engines (initialized once on Lifespan)."""

    def __init__(self) -> None:
        self.speech_assessor: ISpeechAssessor | None = None
        self.nlp_grader: INLPGrader | None = None
        self.fsrs_scheduler: IFSRSScheduler = FSRSv6Engine()
        self._initialized = False

    def init_engines(self) -> None:
        if self._initialized:
            return
        settings = get_settings()
        if settings.USE_MOCK_AI:
            self.speech_assessor = MockSpeechAssessor()
            self.nlp_grader = MockNLPGrader()
        else:
            self.speech_assessor = RealSpeechAssessor()
            self.nlp_grader = RealNLPGrader()

        self.speech_assessor.load()
        self.nlp_grader.load()
        self._initialized = True

    def reset(self) -> None:
        self.speech_assessor = None
        self.nlp_grader = None
        self._initialized = False


ai_registry = AIEngineRegistry()
