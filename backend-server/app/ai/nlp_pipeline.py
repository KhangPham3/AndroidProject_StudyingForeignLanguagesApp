import logging
import re
import threading
from typing import Any

from rapidfuzz import fuzz

from app.ai.interfaces import INLPGrader, NLPGradingResult
from app.core.config import get_settings
from app.models.enums import SkillType

logger = logging.getLogger(__name__)


def _grade_gap_fill_rapidfuzz(student_answer: str, reference_answers: dict[str, Any]) -> NLPGradingResult:
    """Grade Listening/Reading gap-fill answers using RapidFuzz (Levenshtein >= 90%)."""
    raw_expected = reference_answers.get("accepted_answers")
    if isinstance(raw_expected, str):
        expected_list: list[str] = [raw_expected] if raw_expected.strip() else []
    elif isinstance(raw_expected, list):
        expected_list = [str(x) for x in raw_expected if str(x).strip()]
    else:
        expected_list = []
    if not expected_list and reference_answers.get("expected_text"):
        expected_list = [str(reference_answers["expected_text"])]

    if not expected_list:
        return NLPGradingResult(
            score=75.0,
            feedback={"method": "rapidfuzz", "note": "No reference answers configured", "matches": []},
        )

    student_norm = student_answer.strip().lower()
    best_ratio = 0.0
    best_match = ""
    for ref in expected_list:
        ratio = float(fuzz.ratio(student_norm, str(ref).strip().lower()))
        if ratio > best_ratio:
            best_ratio = ratio
            best_match = str(ref)

    is_correct = best_ratio >= 90.0
    score = 100.0 if is_correct else round(best_ratio, 1)
    return NLPGradingResult(
        score=score,
        feedback={
            "method": "rapidfuzz",
            "similarity_percent": round(best_ratio, 2),
            "threshold_percent": 90.0,
            "is_correct": is_correct,
            "best_reference": best_match,
        },
    )


def compute_calibrated_writing_score(
    student_answer: str,
    semantic_similarity: float,
    grammar_issues: list[dict[str, Any]],
    reference_answers: dict[str, Any],
    aes_norm: float | None = None,
) -> tuple[float, dict[str, Any]]:
    """Compute calibrated Writing rubric score (0..100) from semantics, grammar, lexicon, and length."""
    tokens = re.findall(r"[A-Za-z']+", student_answer.lower())
    word_count = len(tokens)
    if word_count <= 0:
        return 0.0, {
            "word_count": 0,
            "lexical_diversity": 0.0,
            "semantic_score": 0.0,
            "grammar_score": 0.0,
            "length_score": 0.0,
            "lexical_score": 0.0,
            "grammar_penalty": 0.0,
            "non_english_warning": "Không phát hiện từ tiếng Anh hợp lệ trong bài viết.",
        }

    non_space_chars = [ch for ch in student_answer if not ch.isspace()]
    non_ascii_count = sum(1 for ch in non_space_chars if ord(ch) > 127)
    non_ascii_ratio = (non_ascii_count / len(non_space_chars)) if non_space_chars else 0.0
    non_english_warning: str | None = None
    if non_ascii_ratio > 0.25:
        non_english_warning = "Phát hiện nhiều ký tự không phải tiếng Anh/emoji. Điểm số đã được điều chỉnh."

    unique_ratio = len(set(tokens)) / word_count

    try:
        min_words = max(1, int(reference_answers.get("min_words", 60)))
    except (TypeError, ValueError):
        min_words = 60
    try:
        max_words = max(min_words, int(reference_answers.get("max_words", 200)))
    except (TypeError, ValueError):
        max_words = max(min_words, 200)
    if word_count < min_words:
        length_score = max(20.0, (word_count / max(1, min_words)) * 85.0)
    elif word_count <= max_words:
        length_score = 95.0
    else:
        over = word_count - max_words
        length_score = max(70.0, 95.0 - over * 0.15)

    lexical_score = min(100.0, (unique_ratio / 0.58) * 90.0) if word_count >= 10 else 45.0
    semantic_score = max(0.0, min(100.0, ((semantic_similarity + 1.0) / 2.0 if semantic_similarity < 0 else semantic_similarity) * 100.0))

    # Normalize grammar penalty relative to essay length
    error_density = (len(grammar_issues) / max(1.0, word_count / 25.0))
    grammar_penalty = min(30.0, round(len(grammar_issues) * 2.5 + error_density * 1.5, 2))
    grammar_score = max(0.0, 100.0 - grammar_penalty * 2.2)

    if aes_norm is not None:
        raw_score = 0.35 * aes_norm + 0.30 * semantic_score + 0.20 * grammar_score + 0.15 * (0.5 * lexical_score + 0.5 * length_score)
    else:
        raw_score = 0.45 * semantic_score + 0.30 * grammar_score + 0.15 * length_score + 0.10 * lexical_score

    if non_english_warning is not None:
        ascii_scale = max(0.15, 1.0 - non_ascii_ratio)
        raw_score *= ascii_scale

    final_score = round(max(0.0, min(100.0, raw_score)), 1)
    breakdown: dict[str, Any] = {
        "word_count": word_count,
        "lexical_diversity": round(unique_ratio, 3),
        "semantic_score": round(semantic_score, 1),
        "grammar_score": round(grammar_score, 1),
        "length_score": round(length_score, 1),
        "lexical_score": round(lexical_score, 1),
        "grammar_penalty": grammar_penalty,
    }
    if non_english_warning is not None:
        breakdown["non_english_warning"] = non_english_warning
    return final_score, breakdown


class MockNLPGrader(INLPGrader):
    """Fast local grader using RapidFuzz for Reading/Listening and heuristic AES for Writing."""

    def load(self) -> None:
        logger.info("Initialized MockNLPGrader (USE_MOCK_AI=true)")

    def grade(
        self,
        skill_type: SkillType,
        student_answer: str,
        reference_answers: dict[str, Any],
    ) -> NLPGradingResult:
        if skill_type in (SkillType.LISTENING, SkillType.READING):
            return _grade_gap_fill_rapidfuzz(student_answer, reference_answers)

        if skill_type == SkillType.WRITING:
            grammar_issues: list[dict[str, Any]] = []
            lowered = student_answer.lower()
            if "teh " in lowered:
                offset = lowered.index("teh ")
                grammar_issues.append(
                    {
                        "message": "Possible spelling mistake found.",
                        "offset": offset,
                        "length": 3,
                        "replacements": ["the"],
                    }
                )
            score, breakdown = compute_calibrated_writing_score(
                student_answer=student_answer,
                semantic_similarity=0.84,
                grammar_issues=grammar_issues,
                reference_answers=reference_answers,
            )
            return NLPGradingResult(
                score=score,
                feedback={
                    "method": "mock_aes_writing",
                    "word_count": breakdown["word_count"],
                    "semantic_similarity": 0.84,
                    "grammar_issues": grammar_issues,
                    "grammar_penalty": breakdown["grammar_penalty"],
                    "rubric_breakdown": breakdown,
                },
            )

        return NLPGradingResult(
            score=85.0,
            feedback={"method": "mock_speaking_assignment", "note": "Audio queued/evaluated"},
        )


class RealNLPGrader(INLPGrader):
    """Production NLP Grader: RapidFuzz + Sentence-Transformers + LanguageTool + Calibrated Rubric/DeBERTa."""

    def __init__(self) -> None:
        self._embedder = None
        self._lang_tool = None
        self._deberta_tokenizer = None
        self._deberta_model = None
        self._settings = get_settings()
        self._lock = threading.Lock()

    def load(self) -> None:
        from sentence_transformers import SentenceTransformer  # type: ignore
        import language_tool_python  # type: ignore

        logger.info("Loading SentenceTransformer (%s)...", self._settings.SENTENCE_TRANSFORMER_MODEL)
        self._embedder = SentenceTransformer(
            self._settings.SENTENCE_TRANSFORMER_MODEL,
            device=self._settings.AI_DEVICE,
        )

        logger.info("Loading LanguageTool (en-US)...")
        self._lang_tool = language_tool_python.LanguageTool("en-US")

        if self._settings.ENABLE_DEBERTA_AES and self._settings.DEBERTA_AES_CHECKPOINT:
            from transformers import AutoModelForSequenceClassification, AutoTokenizer  # type: ignore

            logger.info("Loading fine-tuned DeBERTa AES (%s)...", self._settings.DEBERTA_AES_CHECKPOINT)
            self._deberta_tokenizer = AutoTokenizer.from_pretrained(self._settings.DEBERTA_AES_CHECKPOINT)
            self._deberta_model = AutoModelForSequenceClassification.from_pretrained(
                self._settings.DEBERTA_AES_CHECKPOINT,
            ).to(self._settings.AI_DEVICE)
            self._deberta_model.eval()

    def grade(
        self,
        skill_type: SkillType,
        student_answer: str,
        reference_answers: dict[str, Any],
    ) -> NLPGradingResult:
        if skill_type in (SkillType.LISTENING, SkillType.READING):
            return _grade_gap_fill_rapidfuzz(student_answer, reference_answers)

        if skill_type == SkillType.WRITING:
            import numpy as np
            import torch

            if self._lang_tool is None or self._embedder is None:
                raise RuntimeError("NLP models not loaded.")

            with self._lock:
                matches = self._lang_tool.check(student_answer)
                grammar_issues = [
                    {
                        "message": m.message,
                        "offset": int(m.offset),
                        "length": int(getattr(m, "errorLength", getattr(m, "error_length", 0))),
                        "replacements": list(m.replacements[:3]),
                    }
                    for m in matches
                ]

                prompt_ref = str(reference_answers.get("sample_essay") or reference_answers.get("topic") or "")
                semantic_sim = 0.78
                if prompt_ref:
                    with torch.no_grad():
                        embs = self._embedder.encode([student_answer, prompt_ref], normalize_embeddings=True)
                    semantic_sim = float(np.dot(embs[0], embs[1]))

                aes_norm: float | None = None
                if self._deberta_model is not None and self._deberta_tokenizer is not None:
                    enc = self._deberta_tokenizer(
                        student_answer,
                        truncation=True,
                        max_length=512,
                        return_tensors="pt",
                    )
                    with torch.no_grad():
                        raw_logit = float(self._deberta_model(**{k: v.to(self._settings.AI_DEVICE) for k, v in enc.items()}).logits.squeeze().item())
                    aes_norm = 100.0 / (1.0 + float(np.exp(-raw_logit)))

            final_score, breakdown = compute_calibrated_writing_score(
                student_answer=student_answer,
                semantic_similarity=semantic_sim,
                grammar_issues=grammar_issues,
                reference_answers=reference_answers,
                aes_norm=aes_norm,
            )

            return NLPGradingResult(
                score=final_score,
                feedback={
                    "method": "deberta_aes_calibrated" if aes_norm is not None else "minilm_languagetool_rubric",
                    "word_count": breakdown["word_count"],
                    "semantic_similarity": round(semantic_sim, 4),
                    "grammar_issues": grammar_issues,
                    "grammar_penalty": breakdown["grammar_penalty"],
                    "rubric_breakdown": breakdown,
                },
            )

        return NLPGradingResult(score=85.0, feedback={"method": "speaking_async"})
