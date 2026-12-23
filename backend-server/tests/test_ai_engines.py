from datetime import datetime, timedelta, timezone

import pytest

from app.ai.fsrs_engine import FSRSv6Engine, compute_retrievability
from app.ai.nlp_pipeline import MockNLPGrader
from app.ai.speech_pipeline import (
    FEATURE_NAMES_40,
    MockSpeechAssessor,
    _edit_ops_rate,
    _normalize_words,
    classify_gop_color,
    compute_content_match,
)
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


def test_fsrs_14_day_simulation_and_lapse():
    engine = FSRSv6Engine()
    now = datetime(2026, 12, 1, 9, 0, tzinfo=timezone.utc)
    d, s, weights = 5.0, 1.0, None
    last_review = None

    # Simulate 14-day schedule with Good/Easy reviews then an Again lapse
    for rating in [3, 3, 4]:
        res = engine.review(d, s, last_review, now, rating=rating, weights=weights)
        assert len(res.weights) == 21
        assert 0.0 <= res.retrievability <= 1.0
        assert res.due_date > now
        d, s, weights = res.difficulty, res.stability, res.weights
        last_review = now
        now = res.due_date

    stable_before_lapse = s
    lapse_res = engine.review(d, s, last_review, last_review + timedelta(days=2), rating=1, weights=weights)
    assert lapse_res.stability <= stable_before_lapse
    assert 1.0 <= lapse_res.difficulty <= 10.0
    # Retrievability decays monotonically as elapsed_days increases
    assert compute_retrievability(1.0, 5.0) > compute_retrievability(5.0, 5.0) > compute_retrievability(14.0, 5.0)


def test_gop_color_classification():
    assert classify_gop_color(-0.3) == ("GREEN", False)
    assert classify_gop_color(-1.2) == ("YELLOW", False)
    assert classify_gop_color(-2.45) == ("RED", True)


def test_mock_speech_assessor_pcm_chunk():
    import math
    import struct

    assessor = MockSpeechAssessor()
    assessor.load()
    # Non-silent 440Hz PCM 16-bit 16kHz sine chunk (480 samples = 960 bytes)
    sine_chunk = b"".join(
        struct.pack("<h", int(12000 * math.sin(2.0 * math.pi * 440.0 * i / 16000.0)))
        for i in range(480)
    )
    partial = assessor.process_chunk(sine_chunk, "I think this is great")
    assert partial is not None
    result = assessor.assess_utterance(sine_chunk * 2, "think", "θ ɪ ŋ k")
    assert result.phonemes[0].color == "RED"
    assert result.phonemes[0].is_error is True
    assert result.overall > 0.0


def test_mock_speech_assessor_silence_returns_zero():
    assessor = MockSpeechAssessor()
    assessor.load()
    result = assessor.assess_utterance(b"\x00" * 9600, "I think this weather is wonderful.", "/aɪ θɪŋk/")
    assert result.overall == 0.0
    assert result.accuracy == 0.0
    assert result.completeness == 0.0
    assert result.fluency == 0.0
    assert result.prosody == 0.0
    assert result.transcript == ""
    assert result.phonemes == []
    assert result.feedback_note is not None


def test_speech_content_match_calibration():
    good_score, good_matched = compute_content_match(
        ["i", "think", "this", "weather", "is", "wonderful"],
        ["i", "think", "this", "weather", "is", "wonderful"],
        whisper_wer=0.0,
        ph_seq_match=0.92,
        non_blank_ratio=0.45,
    )
    assert good_score >= 0.90
    assert len(good_matched) == 6

    wrong_score, wrong_matched = compute_content_match(
        ["i", "think", "this", "weather", "is", "wonderful"],
        ["banana", "elephant", "computer", "mountain"],
        whisper_wer=1.0,
        ph_seq_match=0.08,
        non_blank_ratio=0.40,
    )
    assert wrong_score < 0.20
    assert len(wrong_matched) == 0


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


def test_calibrated_writing_rubric_scoring():
    grader = MockNLPGrader()
    grader.load()
    good_essay = (
        "Spaced repetition is a proven learning strategy that schedules vocabulary reviews right before forgetting. "
        "When learners practice regularly, memory stability increases and recall becomes effortless during daily speaking and writing tasks. "
        "Combining this schedule with real-time pronunciation diagnostics helps students fix phoneme errors early and build lasting confidence."
    )
    bad_essay = "teh cat"
    res_good = grader.grade(SkillType.WRITING, good_essay, {"min_words": 40, "max_words": 200})
    res_bad = grader.grade(SkillType.WRITING, bad_essay, {"min_words": 40, "max_words": 200})
    assert res_good.score > res_bad.score
    assert len(res_bad.feedback["grammar_issues"]) >= 1
    assert res_bad.feedback["grammar_issues"][0]["offset"] == 0


def test_speech_40_feature_schema_and_edit_ops():
    assert len(FEATURE_NAMES_40) == 40
    assert len(set(FEATURE_NAMES_40)) == 40
    assert _normalize_words("We call it, bear & don't think!") == ["we", "call", "it", "bear", "don't", "think"]

    err_eq, sub_eq, del_eq, ins_eq = _edit_ops_rate([1, 2, 3], [1, 2, 3])
    assert (err_eq, sub_eq, del_eq, ins_eq) == (0.0, 0.0, 0.0, 0.0)

    # 2 substitutions over length-4 reference = 0.50 error rate
    per, sub_r, del_r, ins_r = _edit_ops_rate([1, 2, 3, 4], [1, 9, 3, 5])
    assert (per, sub_r, del_r, ins_r) == (pytest.approx(0.5), pytest.approx(0.5), 0.0, 0.0)

    per_del, _, del_r2, _ = _edit_ops_rate([1, 2, 3, 4], [1, 3, 4])
    assert (per_del, del_r2) == (pytest.approx(0.25), pytest.approx(0.25))

    per_ins, _, _, ins_r2 = _edit_ops_rate([1, 2], [1, 2, 3])
    assert (per_ins, ins_r2) == (pytest.approx(0.5), pytest.approx(0.5))
