import os
import tempfile
import time
from pathlib import Path

import pytest

from tests.speech_fixture import DEFAULT_SPEECH_IPA, DEFAULT_SPEECH_TEXT, get_real_english_speech_pcm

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

    # Real English speech WAV (PCM 16-bit, Mono, 16 kHz, 2-3s from espeak-ng)
    pcm_audio, audio_duration_s, _wav_path = get_real_english_speech_pcm(
        text=DEFAULT_SPEECH_TEXT,
        wav_path=Path(tempfile.gettempdir()) / "benchmark_speech_en_16k.wav",
    )

    # Warm-up pass so Whisper/Wav2Vec2 CPU kernels & caches are hot
    ai_registry.speech_assessor.assess_utterance(
        pcm_audio=pcm_audio,
        expected_text=DEFAULT_SPEECH_TEXT,
        ipa_transcription=DEFAULT_SPEECH_IPA,
    )

    t_speech = time.perf_counter()
    speech_res = ai_registry.speech_assessor.assess_utterance(
        pcm_audio=pcm_audio,
        expected_text=DEFAULT_SPEECH_TEXT,
        ipa_transcription=DEFAULT_SPEECH_IPA,
    )
    speech_latency = time.perf_counter() - t_speech
    # Must genuinely pass Silero VAD gate and run full ASR + GOP + LightGBM
    assert speech_res.overall > 15.0, (
        f"Real speech WAV should pass Silero VAD gate, got overall={speech_res.overall}, "
        f"transcript={speech_res.transcript!r}"
    )
    assert 0.0 <= speech_res.overall <= 100.0
    assert speech_latency < 10.0, f"Warm real speech latency too slow: {speech_latency:.3f}s"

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
        f"[Real AI Benchmark] init={first_init_s:.2f}s | "
        f"speech_warm={speech_latency:.3f}s (audio={audio_duration_s:.2f}s, "
        f"overall={speech_res.overall:.1f}, transcript={speech_res.transcript!r}) | "
        f"nlp={nlp_latency:.3f}s (score={nlp_res.score:.1f})"
    )
