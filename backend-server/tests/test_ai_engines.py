from datetime import datetime, timedelta, timezone

import pytest

from app.ai.fsrs_engine import FSRSv6Engine, compute_retrievability
from app.ai.nlp_pipeline import MockNLPGrader
from app.ai.speech_pipeline import MockSpeechAssessor, classify_gop_color
from app.models.enums import SkillType


def test_fsrs_retrievability_formula():
    # R(t=S, S) == 0.9 by definition: 0.9^(S/S) = 0.9
    assert compute_retrievability(5.0, 5.0) == pytest.approx(0.9, rel=1e-5)
    assert compute_retrievability(0.0, 5.0) == 1.0


def test_fsrs_v6_progression():
    engine = FSRSv6Engine()
    t0 = datetime(2026, 12, 1, 10, 0, tzinfo=timezone.utc)
    res1 = engine.review(5.0, 1.0, None, t0, rating=3)
    assert len(res1.weights) == 21
    assert res1.due_date > t0

    t1 = t0 + timedelta(days=2)
    res2 = engine.review(res1.difficulty, res1.stability, t0, t1, rating=4, weights=res1.weights)
    assert res2.stability >= res1.stability


def test_gop_color_classification():
    assert classify_gop_color(-0.3) == ("GREEN", False)
    assert classify_gop_color(-1.2) == ("YELLOW", False)
    assert classify_gop_color(-2.45) == ("RED", True)


def test_mock_speech_assessor_pcm_chunk():
    assessor = MockSpeechAssessor()
    assessor.load()
    partial = assessor.process_chunk(b"\x00" * 960, "I think this is great")
    assert partial is not None
    result = assessor.assess_utterance(b"\x00" * 1920, "think", "θ ɪ ŋ k")
    assert result.phonemes[0].color == "RED"
    assert result.phonemes[0].is_error is True


def test_rapidfuzz_90_percent_threshold():
    grader = MockNLPGrader()
    grader.load()
    exact_like = grader.grade(
        SkillType.LISTENING,
        "pronunciaton",
        {"accepted_answers": ["pronunciation"]},
    )
    assert exact_like.score == 100.0
    assert exact_like.feedback["is_correct"] is True

    wrong = grader.grade(
        SkillType.READING,
        "completely different",
        {"accepted_answers": ["pronunciation"]},
    )
    assert wrong.score < 90.0
    assert wrong.feedback["is_correct"] is False
