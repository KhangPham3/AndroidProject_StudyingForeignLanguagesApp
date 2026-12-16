import os
import time

import pytest

pytestmark = pytest.mark.real_ai


@pytest.mark.skipif(
    os.getenv("USE_MOCK_AI", "true").lower() == "true",
    reason="Real AI benchmark runs only when USE_MOCK_AI=false and AI dependencies are installed.",
)
def test_real_ai_singleton_and_latency():
    from app.ai.factory import ai_registry
    from app.models.enums import SkillType

    t_load_start = time.perf_counter()
    ai_registry.init_engines()
    first_init_s = time.perf_counter() - t_load_start

    t_second = time.perf_counter()
    ai_registry.init_engines()
    second_init_s = time.perf_counter() - t_second
    assert second_init_s < 0.05, f"Singleton init should be cached, took {second_init_s:.3f}s"

    assert ai_registry.speech_assessor is not None
    assert ai_registry.nlp_grader is not None

    # 2 seconds of 16kHz Mono PCM audio (64,000 bytes)
    t_speech = time.perf_counter()
    speech_res = ai_registry.speech_assessor.assess_utterance(
        pcm_audio=b"\x00" * 64000,
        expected_text="I think this weather is wonderful.",
        ipa_transcription="/aɪ θɪŋk ðɪs ˈwɛðər ɪz ˈwʌndərfəl/",
    )
    speech_latency = time.perf_counter() - t_speech
    assert speech_latency < 1.0, f"Speech assessment exceeded 1.0s target: {speech_latency:.3f}s"
    assert 0.0 <= speech_res.overall <= 100.0

    t_nlp = time.perf_counter()
    nlp_res = ai_registry.nlp_grader.grade(
        skill_type=SkillType.WRITING,
        student_answer=(
            "Spaced repetition is one of the most effective strategies for learning English vocabulary. "
            "Instead of cramming many words in one night, learners review cards right before forgetting. "
            "Over time, memory stability grows and speaking fluency improves."
        ),
        reference_answers={"topic": "Spaced repetition improves long-term vocabulary retention."},
    )
    nlp_latency = time.perf_counter() - t_nlp
    assert 0.0 <= nlp_res.score <= 100.0
    print(
        f"[Real AI Benchmark] init={first_init_s:.2f}s | speech={speech_latency:.3f}s | nlp={nlp_latency:.3f}s"
    )
