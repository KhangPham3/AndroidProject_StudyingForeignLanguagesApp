import logging
from typing import Any

from rapidfuzz import fuzz

from app.ai.interfaces import INLPGrader, NLPGradingResult
from app.core.config import get_settings
from app.models.enums import SkillType

logger = logging.getLogger(__name__)


def _grade_gap_fill_rapidfuzz(student_answer: str, reference_answers: dict[str, Any]) -> NLPGradingResult:
    """Grade Listening/Reading gap-fill answers using RapidFuzz (Levenshtein >= 90%)."""
    expected_list: list[str] = reference_answers.get("accepted_answers") or []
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
            words = student_answer.strip().split()
            word_count = len(words)
            grammar_issues: list[dict[str, Any]] = []
            if "teh " in student_answer.lower():
                offset = student_answer.lower().index("teh ")
                grammar_issues.append(
                    {
                        "message": "Possible spelling mistake found.",
                        "offset": offset,
                        "length": 3,
                        "replacements": ["the"],
                    }
                )
            if word_count < 10:
                score = max(35.0, word_count * 6.0)
            else:
                score = min(94.0, 68.0 + min(26.0, word_count * 0.6) - len(grammar_issues) * 5.0)
            return NLPGradingResult(
                score=round(score, 1),
                feedback={
                    "method": "mock_aes_writing",
                    "word_count": word_count,
                    "semantic_similarity": 0.84,
                    "grammar_issues": grammar_issues,
                    "summary": "Evaluated coherence, vocabulary breadth, and grammar.",
                },
            )

        # Speaking fallback when submitted via async REST assignment
        return NLPGradingResult(
            score=85.0,
            feedback={"method": "mock_speaking_assignment", "note": "Audio queued/evaluated"},
        )


class RealNLPGrader(INLPGrader):
    """Production NLP Grader: RapidFuzz + Sentence-Transformers + LanguageTool + DeBERTa-v3-small."""

    def __init__(self) -> None:
        self._embedder = None
        self._lang_tool = None
        self._deberta_tokenizer = None
        self._deberta_model = None
        self._settings = get_settings()

    def load(self) -> None:
        from sentence_transformers import SentenceTransformer  # type: ignore
        import language_tool_python  # type: ignore
        from transformers import AutoModelForSequenceClassification, AutoTokenizer  # type: ignore

        logger.info("Loading SentenceTransformer (%s)...", self._settings.SENTENCE_TRANSFORMER_MODEL)
        self._embedder = SentenceTransformer(self._settings.SENTENCE_TRANSFORMER_MODEL)

        logger.info("Loading LanguageTool (en-US)...")
        self._lang_tool = language_tool_python.LanguageTool("en-US")

        logger.info("Loading DeBERTa AES (%s)...", self._settings.DEBERTA_MODEL_NAME)
        self._deberta_tokenizer = AutoTokenizer.from_pretrained(self._settings.DEBERTA_MODEL_NAME)
        self._deberta_model = AutoModelForSequenceClassification.from_pretrained(
            self._settings.DEBERTA_MODEL_NAME,
            num_labels=1,
        )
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

            if self._lang_tool is None or self._embedder is None or self._deberta_model is None:
                raise RuntimeError("NLP models not loaded.")

            matches = self._lang_tool.check(student_answer)
            grammar_issues = [
                {
                    "message": m.message,
                    "offset": m.offset,
                    "length": m.errorLength,
                    "replacements": m.replacements[:3],
                }
                for m in matches
            ]

            prompt_ref = str(reference_answers.get("sample_essay") or reference_answers.get("topic") or "")
            semantic_sim = 0.75
            if prompt_ref:
                embs = self._embedder.encode([student_answer, prompt_ref], normalize_embeddings=True)
                semantic_sim = float(np.dot(embs[0], embs[1]))

            enc = self._deberta_tokenizer(
                student_answer,
                truncation=True,
                max_length=512,
                return_tensors="pt",
            )
            with torch.no_grad():
                raw_logit = float(self._deberta_model(**enc).logits.squeeze().item())
            aes_norm = 100.0 / (1.0 + float(np.exp(-raw_logit)))
            grammar_penalty = min(25.0, len(grammar_issues) * 2.5)
            final_score = max(0.0, min(100.0, 0.55 * aes_norm + 0.45 * (semantic_sim * 100.0) - grammar_penalty))

            return NLPGradingResult(
                score=round(final_score, 1),
                feedback={
                    "method": "deberta_minilm_languagetool",
                    "semantic_similarity": round(semantic_sim, 4),
                    "grammar_issues": grammar_issues,
                    "grammar_penalty": grammar_penalty,
                },
            )

        return NLPGradingResult(score=85.0, feedback={"method": "speaking_async"})
