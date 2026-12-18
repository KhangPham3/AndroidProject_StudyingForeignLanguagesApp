from concurrent.futures import ThreadPoolExecutor
import difflib
import logging
import re
import warnings
from pathlib import Path
from typing import Any

import numpy as np

from app.ai.interfaces import ISpeechAssessor, PhonemeResult, SpeechAssessmentResult
from app.core.config import get_settings

logger = logging.getLogger(__name__)

FEATURE_NAMES_40: list[str] = [
    "gop_mean",
    "gop_std",
    "gop_min",
    "gop_p10",
    "gop_p25",
    "gop_p50",
    "gop_p75",
    "gop_worst3_mean",
    "lpp_mean",
    "lpp_std",
    "lpp_p10",
    "align_prob_mean",
    "align_prob_min",
    "err_rate_08",
    "err_rate_18",
    "err_rate_30",
    "err_rate_50",
    "neg_ctc_loss_per_ph",
    "neg_ctc_loss_per_frame",
    "per",
    "sub_rate",
    "del_rate",
    "ins_rate",
    "ph_seq_match",
    "pred_target_len_ratio",
    "mean_frame_entropy",
    "non_blank_ratio",
    "active_dur_sec",
    "phonemes_per_sec",
    "pause_ratio",
    "max_pause_sec",
    "long_pause_rate",
    "ph_dur_std",
    "rms_cv",
    "word_count",
    "target_ph_count",
    "whisper_wer",
    "whisper_char_sim",
    "whisper_avg_logprob",
    "whisper_completeness",
]


def _normalize_words(text: str) -> list[str]:
    return re.findall(r"[a-z']+", text.lower())


def _edit_ops_rate(ref: list[Any], hyp: list[Any]) -> tuple[float, float, float, float]:
    n, m = len(ref), len(hyp)
    if n == 0:
        return (0.0 if m == 0 else 1.0), 0.0, 0.0, float(m)
    dp = [[0] * (m + 1) for _ in range(n + 1)]
    op = [[0] * (m + 1) for _ in range(n + 1)]
    for i in range(1, n + 1):
        dp[i][0], op[i][0] = i, 2
    for j in range(1, m + 1):
        dp[0][j], op[0][j] = j, 3
    for i in range(1, n + 1):
        ri = ref[i - 1]
        for j in range(1, m + 1):
            if ri == hyp[j - 1]:
                dp[i][j], op[i][j] = dp[i - 1][j - 1], 0
            else:
                s_c = dp[i - 1][j - 1] + 1
                d_c = dp[i - 1][j] + 1
                i_c = dp[i][j - 1] + 1
                best = min(s_c, d_c, i_c)
                dp[i][j] = best
                op[i][j] = 1 if best == s_c else (2 if best == d_c else 3)
    i, j = n, m
    subs = dels = inss = 0
    while i > 0 or j > 0:
        c = op[i][j]
        if c == 0:
            i -= 1
            j -= 1
        elif c == 1:
            subs += 1
            i -= 1
            j -= 1
        elif c == 2:
            dels += 1
            i -= 1
        else:
            inss += 1
            j -= 1
    return (subs + dels + inss) / n, subs / n, dels / n, inss / n


def classify_gop_color(gop_score: float) -> tuple[str, bool]:
    """Map GOP score to UI phoneme color (GREEN / YELLOW / RED) and error flag."""
    if gop_score >= -0.8:
        return "GREEN", False
    if gop_score >= -1.8:
        return "YELLOW", False
    return "RED", True


class MockSpeechAssessor(ISpeechAssessor):
    """Fast deterministic speech assessor for dev/testing without GPU weights."""

    def load(self) -> None:
        logger.info("Initialized MockSpeechAssessor (USE_MOCK_AI=true)")

    def process_chunk(
        self,
        pcm_chunk: bytes,
        expected_text: str,
        stream_state: dict[str, Any] | None = None,
    ) -> str | None:
        if not pcm_chunk:
            return None
        words = expected_text.strip().split()
        if not words:
            return ""
        return " ".join(words[: max(1, len(words) // 2)])

    def assess_utterance(
        self,
        pcm_audio: bytes,
        expected_text: str,
        ipa_transcription: str,
    ) -> SpeechAssessmentResult:
        words = expected_text.strip().split() or ["hello"]
        ipa_tokens = [tok for tok in ipa_transcription.strip("/ ").split() if tok]

        if len(pcm_audio) >= 2:
            samples = np.frombuffer(pcm_audio[: len(pcm_audio) - (len(pcm_audio) % 2)], dtype=np.int16)
            _ = float(np.sqrt(np.mean(samples.astype(np.float32) ** 2))) if samples.size else 0.0

        phonemes: list[PhonemeResult] = []
        cursor = 0.08
        for idx, word in enumerate(words):
            expected_ph = ipa_tokens[idx] if idx < len(ipa_tokens) else word[:2].lower()
            if "th" in word.lower():
                gop = -2.45
                actual_ph = "s"
            elif idx % 3 == 1 or (idx == len(words) - 1 and len(words) >= 3):
                gop = -1.35
                actual_ph = expected_ph
            else:
                gop = -0.35
                actual_ph = expected_ph

            color, is_error = classify_gop_color(gop)
            start_ts = round(cursor, 2)
            end_ts = round(cursor + 0.14, 2)
            cursor = end_ts + 0.03
            phonemes.append(
                PhonemeResult(
                    word=word,
                    expected=expected_ph,
                    actual=actual_ph,
                    gop=gop,
                    start_ts=start_ts,
                    end_ts=end_ts,
                    color=color,  # type: ignore[arg-type]
                    is_error=is_error,
                )
            )

        error_count = sum(1 for p in phonemes if p.is_error)
        accuracy = round(max(40.0, 95.0 - error_count * 12.0), 1)
        completeness = 100.0 if len(pcm_audio) > 0 else 0.0
        fluency = round(min(96.0, 82.0 + (4.0 if len(pcm_audio) >= 960 else 0.0)), 1)
        prosody = 84.0
        overall = round(0.45 * accuracy + 0.25 * fluency + 0.15 * completeness + 0.15 * prosody, 1)

        return SpeechAssessmentResult(
            transcript=expected_text,
            accuracy=accuracy,
            fluency=fluency,
            completeness=completeness,
            prosody=prosody,
            overall=overall,
            phonemes=phonemes,
        )


class RealSpeechAssessor(ISpeechAssessor):
    """Production Speech Pipeline: Silero VAD (ONNX) + Faster-Whisper + Wav2Vec2 CTC/GOP + LightGBM."""

    def __init__(self) -> None:
        self._vad_model = None
        self._get_speech_timestamps = None
        self._whisper = None
        self._wav2vec_model = None
        self._wav2vec_processor = None
        self._gop_regressor = None
        self._espeak_backend = None
        self._phoneme_sep = None
        self._phonemizer_fn = None
        self._vocab: dict[str, int] = {}
        self._id_to_token: dict[int, str] = {}
        self._blank_id: int = 0
        self._executor = ThreadPoolExecutor(max_workers=2)
        self._settings = get_settings()

    def load(self) -> None:
        import pickle
        import torch
        from faster_whisper import WhisperModel  # type: ignore
        from transformers import Wav2Vec2ForCTC, Wav2Vec2Processor  # type: ignore

        logging.getLogger("phonemizer").setLevel(logging.ERROR)
        warnings.filterwarnings("ignore", message="X does not have valid feature names")

        device = self._settings.AI_DEVICE
        compute_type = "int8" if device == "cpu" else self._settings.WHISPER_COMPUTE_TYPE

        if device == "cpu":
            torch.set_num_threads(4)

        try:
            from silero_vad import get_speech_timestamps, load_silero_vad  # type: ignore

            self._vad_model = load_silero_vad(onnx=True)
            self._get_speech_timestamps = get_speech_timestamps
            logger.info("Loaded Silero VAD (ONNX)")
        except Exception as exc:
            logger.warning("Silero VAD package unavailable (%s); using RMS energy VAD fallback.", exc)

        logger.info(
            "Loading Faster-Whisper (%s, compute_type=%s on %s)...",
            self._settings.WHISPER_MODEL_SIZE,
            compute_type,
            device,
        )
        self._whisper = WhisperModel(
            self._settings.WHISPER_MODEL_SIZE,
            device=device,
            compute_type=compute_type,
        )

        logger.info("Loading Wav2Vec2 CTC model (%s)...", self._settings.WAV2VEC2_MODEL_NAME)
        self._wav2vec_processor = Wav2Vec2Processor.from_pretrained(self._settings.WAV2VEC2_MODEL_NAME)
        self._wav2vec_model = Wav2Vec2ForCTC.from_pretrained(self._settings.WAV2VEC2_MODEL_NAME).to(device)
        self._wav2vec_model.eval()

        self._vocab = dict(self._wav2vec_processor.tokenizer.get_vocab())
        self._id_to_token = {idx: tok for tok, idx in self._vocab.items()}
        self._blank_id = int(getattr(self._wav2vec_processor.tokenizer, "pad_token_id", 0) or 0)

        try:
            from phonemizer.backend import EspeakBackend  # type: ignore
            from phonemizer.separator import Separator  # type: ignore

            self._espeak_backend = EspeakBackend(
                "en-us",
                preserve_punctuation=False,
                with_stress=False,
                words_mismatch="ignore",
            )
            self._phoneme_sep = Separator(phone=" ", word="|")
            try:
                _ = self._espeak_backend.phonemize(["hello"], separator=self._phoneme_sep, strip=True)
            except Exception as warm_exc:
                logger.warning("EspeakBackend pre-warmup skipped (%s)", warm_exc)
        except Exception as exc:
            logger.warning("EspeakBackend unavailable (%s); trying phonemize fallback.", exc)
            try:
                from phonemizer import phonemize  # type: ignore

                self._phonemizer_fn = phonemize
                try:
                    _ = phonemize("hello", language="en-us", backend="espeak", strip=True)
                except Exception as warm_exc:
                    logger.warning("phonemizer pre-warmup skipped (%s)", warm_exc)
            except Exception as fallback_exc:
                logger.warning("phonemizer unavailable (%s); falling back to IPA string tokens.", fallback_exc)

        lgbm_path = Path(self._settings.GOP_LIGHTGBM_PATH)
        if lgbm_path.exists():
            with lgbm_path.open("rb") as fp:
                self._gop_regressor = pickle.load(fp)
            logger.info("Loaded GOP LightGBM regressor from %s", lgbm_path)
        else:
            logger.warning("GOP LightGBM weights not found at %s; using calibrated GOP formula.", lgbm_path)

        # Warm up Wav2Vec2 + Whisper forward pass once during FastAPI lifespan startup
        try:
            _ = self.assess_utterance(
                pcm_audio=b"\x00" * 16000,
                expected_text="hello",
                ipa_transcription="/həˈloʊ/",
            )
            logger.info("RealSpeechAssessor warm-up pass completed.")
        except Exception as exc:
            logger.warning("RealSpeechAssessor warm-up skipped (%s)", exc)

    def _is_speech_window(self, samples_f32: np.ndarray) -> bool:
        import torch

        if self._vad_model is not None and samples_f32.size >= 512:
            with torch.no_grad():
                prob = float(self._vad_model(torch.from_numpy(samples_f32[:512]), 16000).item())
            return prob >= 0.45
        return float(np.sqrt(np.mean(samples_f32 ** 2))) >= 0.015

    def process_chunk(
        self,
        pcm_chunk: bytes,
        expected_text: str,
        stream_state: dict[str, Any] | None = None,
    ) -> str | None:
        if len(pcm_chunk) < 2:
            return None
        state = stream_state if stream_state is not None else self.create_stream_state()
        pcm_buf: bytearray = state.setdefault("pcm", bytearray())
        pcm_buf.extend(pcm_chunk)

        samples = np.frombuffer(pcm_chunk[: len(pcm_chunk) - (len(pcm_chunk) % 2)], dtype=np.int16)
        samples_f32 = samples.astype(np.float32) / 32768.0
        if float(np.sqrt(np.mean(samples_f32 ** 2))) >= 0.012:
            state["speech_frames"] = int(state.get("speech_frames", 0)) + 1

        # Emit partial transcript every ~0.8s (25,600 bytes) when active speech is detected
        last_bytes = int(state.get("last_partial_bytes", 0))
        if self._whisper is not None and len(pcm_buf) - last_bytes >= 25_600 and state.get("speech_frames", 0) >= 3:
            state["last_partial_bytes"] = len(pcm_buf)
            full_samples = np.frombuffer(bytes(pcm_buf[: len(pcm_buf) - (len(pcm_buf) % 2)]), dtype=np.int16)
            waveform = full_samples.astype(np.float32) / 32768.0
            if self._is_speech_window(waveform[-512:] if waveform.size >= 512 else waveform):
                segments, _ = self._whisper.transcribe(waveform, language="en", beam_size=1, vad_filter=False)
                partial_text = " ".join(seg.text.strip() for seg in segments).strip()
                if partial_text:
                    return partial_text
        return None

    def _trim_with_vad(self, waveform: np.ndarray) -> np.ndarray:
        import torch

        if self._vad_model is not None and self._get_speech_timestamps is not None and waveform.size >= 512:
            ts = self._get_speech_timestamps(torch.from_numpy(waveform), self._vad_model, sampling_rate=16000)
            if ts:
                start = max(0, int(ts[0]["start"]) - 800)
                end = min(waveform.size, int(ts[-1]["end"]) + 800)
                if end > start:
                    return waveform[start:end]
        return waveform

    def _word_to_phonemes(self, word: str, fallback_ipa: str) -> list[str]:
        clean = re.sub(r"[^A-Za-z']", "", word).strip().lower()
        if self._espeak_backend is not None and self._phoneme_sep is not None and clean:
            try:
                ipa_list = self._espeak_backend.phonemize(
                    [clean], separator=self._phoneme_sep, strip=True
                )
                ipa_out = ipa_list[0] if ipa_list else ""
                tokens: list[str] = []
                for tok in ipa_out.replace("|", " ").split():
                    if tok in self._vocab:
                        tokens.append(tok)
                    else:
                        for ch in tok:
                            if ch in self._vocab:
                                tokens.append(ch)
                if tokens:
                    return tokens
            except Exception:
                pass
        if self._phonemizer_fn is not None and clean:
            try:
                ipa_out = self._phonemizer_fn(clean, language="en-us", backend="espeak", strip=True)
                tokens = [ch for ch in ipa_out.strip() if ch in self._vocab and ch not in (" ", "|")]
                if tokens:
                    return tokens
            except Exception:
                pass
        return [ch for ch in fallback_ipa if ch in self._vocab and ch not in (" ", "|", "/")]

    def assess_utterance(
        self,
        pcm_audio: bytes,
        expected_text: str,
        ipa_transcription: str,
    ) -> SpeechAssessmentResult:
        import torch
        import torch.nn.functional as F
        import torchaudio

        if self._whisper is None or self._wav2vec_model is None or self._wav2vec_processor is None:
            raise RuntimeError("Speech models are not loaded. Ensure FastAPI lifespan initialized AI engines.")

        samples = np.frombuffer(pcm_audio[: len(pcm_audio) - (len(pcm_audio) % 2)], dtype=np.int16)
        waveform = samples.astype(np.float32) / 32768.0
        if waveform.size < 400:
            return SpeechAssessmentResult(
                transcript="",
                accuracy=0.0,
                fluency=0.0,
                completeness=0.0,
                prosody=0.0,
                overall=0.0,
                phonemes=[],
            )

        trimmed = self._trim_with_vad(waveform)

        def _run_whisper() -> list[Any]:
            segs, _ = self._whisper.transcribe(
                trimmed,
                language="en",
                beam_size=1,
                vad_filter=True,
                condition_on_previous_text=False,
                without_timestamps=True,
            )
            return list(segs)

        def _run_wav2vec() -> Any:
            inputs = self._wav2vec_processor(trimmed, sampling_rate=16000, return_tensors="pt", padding=True)
            with torch.no_grad():
                logits = self._wav2vec_model(inputs.input_values.to(self._settings.AI_DEVICE)).logits
                return torch.log_softmax(logits, dim=-1).squeeze(0).cpu()  # [T, V]

        whisper_fut = self._executor.submit(_run_whisper)
        log_probs_t = _run_wav2vec()
        seg_list = whisper_fut.result()
        transcript = " ".join(seg.text.strip() for seg in seg_list).strip()

        log_probs = log_probs_t.numpy()
        num_frames, vocab_size = log_probs.shape
        num_frames = max(1, num_frames)
        frame_duration = 0.02

        words = expected_text.strip().split() or ["speech"]
        ipa_words = [tok for tok in ipa_transcription.strip("/ ").split() if tok]
        ref_words = _normalize_words(expected_text)
        word_count = float(max(1, len(ref_words) if ref_words else len(words)))

        # Build aligned target phoneme list across all words (1-to-1 with target_ids)
        word_phoneme_pairs: list[tuple[str, str]] = []
        target_ids: list[int] = []
        for idx, word in enumerate(words):
            fb = ipa_words[idx] if idx < len(ipa_words) else word.lower()
            for ph in self._word_to_phonemes(word, fb):
                if ph in self._vocab:
                    word_phoneme_pairs.append((word, ph))
                    target_ids.append(self._vocab[ph])
        target_ph_count = float(max(1, len(target_ids)))

        # Free CTC greedy decoding -> PER / Sub / Del / Ins
        raw_pred = np.argmax(log_probs, axis=-1).tolist()
        pred_ids: list[int] = []
        prev_tok = None
        for tok in raw_pred:
            if tok != prev_tok and tok != self._blank_id:
                pred_ids.append(tok)
            prev_tok = tok

        per, sub_rate, del_rate, ins_rate = _edit_ops_rate(target_ids, pred_ids)
        ph_seq_match = difflib.SequenceMatcher(None, pred_ids, target_ids).ratio() if target_ids else 0.0
        pred_target_len_ratio = len(pred_ids) / target_ph_count

        # Exact CTC Marginal Loss + Forced Alignment via torchaudio.functional.merge_tokens
        phonemes: list[PhonemeResult] = []
        raw_gops: list[float] = []
        lpps: list[float] = []
        align_probs: list[float] = []
        ph_durs: list[float] = []
        gaps: list[float] = []
        neg_ctc_loss_per_ph = -10.0
        neg_ctc_loss_per_frame = -5.0
        active_start_f, active_end_f = 0, num_frames

        if target_ids and num_frames >= len(target_ids):
            targets_t = torch.tensor(target_ids, dtype=torch.int32)
            try:
                ctc_loss_val = float(
                    F.ctc_loss(
                        log_probs_t.unsqueeze(1),
                        targets_t,
                        torch.tensor([num_frames], dtype=torch.int32),
                        torch.tensor([len(target_ids)], dtype=torch.int32),
                        blank=self._blank_id,
                        reduction="sum",
                        zero_infinity=True,
                    ).item()
                )
                if np.isfinite(ctc_loss_val):
                    neg_ctc_loss_per_ph = -ctc_loss_val / len(target_ids)
                    neg_ctc_loss_per_frame = -ctc_loss_val / num_frames
            except Exception as exc:
                logger.debug("CTC loss fallback due to: %s", exc)

            try:
                aligned_tokens, align_scores = torchaudio.functional.forced_align(
                    log_probs_t.unsqueeze(0),
                    targets_t.unsqueeze(0),
                    blank=self._blank_id,
                )
                spans = torchaudio.functional.merge_tokens(
                    aligned_tokens[0], align_scores[0].exp(), blank=self._blank_id
                )

                if len(spans) == len(target_ids):
                    active_start_f = spans[0].start
                    active_end_f = max(active_start_f + 1, spans[-1].end)
                    for idx_s, ((word, expected_ph), sp) in enumerate(zip(word_phoneme_pairs, spans)):
                        start_f = sp.start
                        end_f = max(start_f + 1, sp.end)
                        tid = sp.token
                        seg = log_probs[start_f:end_f]
                        lpp = float(np.mean(seg[:, tid]))
                        other_mask = np.ones(vocab_size, dtype=bool)
                        other_mask[tid] = False
                        other_mask[self._blank_id] = False
                        best_other = (
                            float(np.mean(np.max(seg[:, other_mask], axis=-1)))
                            if np.any(other_mask)
                            else lpp
                        )
                        raw_gop = lpp - best_other
                        raw_gops.append(raw_gop)
                        lpps.append(lpp)
                        align_probs.append(float(sp.score))
                        ph_durs.append((end_f - start_f) * frame_duration)
                        if idx_s > 0:
                            gaps.append(max(0.0, (sp.start - spans[idx_s - 1].end) * frame_duration))

                        gop = round(raw_gop, 3)
                        seg_no_blank = seg.copy()
                        seg_no_blank[:, self._blank_id] = -1e9
                        pred_id = int(np.argmax(np.mean(seg_no_blank, axis=0)))
                        actual_ph = self._id_to_token.get(pred_id, expected_ph)
                        color, is_error = classify_gop_color(gop)
                        clean_word = word.strip(".,!?;:\"'") or word
                        phonemes.append(
                            PhonemeResult(
                                word=clean_word,
                                expected=expected_ph,
                                actual=actual_ph if is_error else expected_ph,
                                gop=gop,
                                start_ts=round(start_f * frame_duration, 2),
                                end_ts=round(end_f * frame_duration, 2),
                                color=color,  # type: ignore[arg-type]
                                is_error=is_error,
                            )
                        )
            except Exception as exc:
                logger.debug("CTC forced_align fallback due to: %s", exc)
                phonemes = []
                raw_gops = []
                lpps = []
                align_probs = []
                ph_durs = []
                gaps = []

        # Uniform fallback if CTC alignment skipped or mismatched
        if not phonemes:
            frames_per_word = max(1, num_frames // len(words))
            for idx, word in enumerate(words):
                start_f = idx * frames_per_word
                end_f = min(num_frames, (idx + 1) * frames_per_word)
                seg_probs = log_probs[start_f:end_f]
                mean_max_logprob = float(np.mean(np.max(seg_probs, axis=-1))) if seg_probs.size else -1.5
                gop = round(mean_max_logprob, 3)
                color, is_error = classify_gop_color(gop)
                expected_ph = ipa_words[idx] if idx < len(ipa_words) else word.lower()
                clean_word = word.strip(".,!?;:\"'") or word
                phonemes.append(
                    PhonemeResult(
                        word=clean_word,
                        expected=expected_ph,
                        actual=expected_ph if not is_error else "?",
                        gop=gop,
                        start_ts=round(start_f * frame_duration, 2),
                        end_ts=round(end_f * frame_duration, 2),
                        color=color,  # type: ignore[arg-type]
                        is_error=is_error,
                    )
                )

        if not raw_gops:
            raw_gops = [-6.0]
            lpps = [-6.0]
            align_probs = [0.0]
            ph_durs = [0.04]

        gops_arr = np.asarray(raw_gops, dtype=np.float32)
        lpps_arr = np.asarray(lpps, dtype=np.float32)
        sorted_gops = np.sort(gops_arr)

        gop_mean = float(np.mean(gops_arr))
        gop_std = float(np.std(gops_arr))
        gop_min = float(sorted_gops[0])
        gop_p10, gop_p25, gop_p50, gop_p75 = [
            float(x) for x in np.percentile(gops_arr, [10, 25, 50, 75])
        ]
        gop_worst3_mean = float(np.mean(sorted_gops[: min(3, len(sorted_gops))]))

        lpp_mean = float(np.mean(lpps_arr))
        lpp_std = float(np.std(lpps_arr))
        lpp_p10 = float(np.percentile(lpps_arr, 10))
        align_prob_mean = float(np.mean(align_probs))
        align_prob_min = float(np.min(align_probs))

        err_rate_08 = float(np.mean(gops_arr < -0.8))
        err_rate_18 = float(np.mean(gops_arr < -1.8))
        err_rate_30 = float(np.mean(gops_arr < -3.0))
        err_rate_50 = float(np.mean(gops_arr < -5.0))

        act_lp = log_probs[active_start_f:active_end_f]
        act_p = np.exp(act_lp)
        mean_frame_entropy = float(np.mean(-np.sum(act_p * act_lp, axis=-1))) if act_lp.size else 0.0
        non_blank_ratio = float(np.mean(np.argmax(act_lp, axis=-1) != self._blank_id)) if act_lp.size else 0.0

        active_dur_sec = max(0.05, (active_end_f - active_start_f) * frame_duration)
        phonemes_per_sec = len(raw_gops) / active_dur_sec
        pause_ratio = float(np.sum(gaps)) / active_dur_sec if gaps else 0.0
        max_pause_sec = float(np.max(gaps)) if gaps else 0.0
        long_pause_rate = float(sum(1 for g in gaps if g > 0.20)) / word_count
        ph_dur_std = float(np.std(ph_durs))

        frame_len = 320  # 20ms at 16kHz
        n_wf_frames = max(1, len(trimmed) // frame_len)
        wf_chunks = trimmed[: n_wf_frames * frame_len].reshape(n_wf_frames, frame_len)
        rms_frames = np.sqrt(np.mean(wf_chunks ** 2, axis=1) + 1e-10)
        rms_cv = float(np.std(rms_frames) / (np.mean(rms_frames) + 1e-6))

        hyp_words = _normalize_words(transcript)
        whisper_wer, _, _, _ = _edit_ops_rate(ref_words, hyp_words)
        whisper_char_sim = difflib.SequenceMatcher(
            None, " ".join(ref_words), " ".join(hyp_words)
        ).ratio()
        whisper_avg_logprob = (
            float(np.mean([s.avg_logprob for s in seg_list])) if seg_list else -2.5
        )
        whisper_completeness = min(2.0, len(hyp_words) / word_count)

        feats_40 = np.nan_to_num(
            np.asarray(
                [
                    gop_mean, gop_std, gop_min, gop_p10, gop_p25, gop_p50, gop_p75, gop_worst3_mean,
                    lpp_mean, lpp_std, lpp_p10,
                    align_prob_mean, align_prob_min,
                    err_rate_08, err_rate_18, err_rate_30, err_rate_50,
                    neg_ctc_loss_per_ph, neg_ctc_loss_per_frame,
                    per, sub_rate, del_rate, ins_rate,
                    ph_seq_match, pred_target_len_ratio, mean_frame_entropy, non_blank_ratio,
                    active_dur_sec, phonemes_per_sec, pause_ratio, max_pause_sec,
                    long_pause_rate, ph_dur_std, rms_cv, word_count, target_ph_count,
                    whisper_wer, whisper_char_sim, whisper_avg_logprob, whisper_completeness,
                ],
                dtype=np.float32,
            ),
            nan=0.0,
            posinf=0.0,
            neginf=0.0,
        ).tolist()

        phoneme_gops = [p.gop for p in phonemes]
        mean_gop = float(np.mean(phoneme_gops)) if phoneme_gops else -2.0
        std_gop = float(np.std(phoneme_gops)) if phoneme_gops else 0.0
        error_rate = float(sum(1 for p in phonemes if p.is_error) / max(1, len(phonemes)))

        gop_sig = float(1.0 / (1.0 + np.exp(-0.45 * (gop_mean - 0.5))))
        accuracy = round(
            float(
                max(
                    0.0,
                    min(100.0, 45.0 * (1.0 - min(1.0, per)) + 30.0 * (1.0 - err_rate_18) + 25.0 * gop_sig),
                )
            ),
            1,
        )
        completeness = (
            0.0
            if not hyp_words
            else round(
                float(
                    max(
                        0.0,
                        min(
                            100.0,
                            (
                                0.55 * (1.0 - min(1.0, whisper_wer))
                                + 0.30 * whisper_char_sim
                                + 0.15 * min(1.0, whisper_completeness)
                            )
                            * 100.0,
                        ),
                    )
                ),
                1,
            )
        )
        rate_score = float(max(0.2, min(1.0, 1.0 - abs(phonemes_per_sec - 11.5) / 14.0)))
        fluency = round(
            float(
                max(
                    0.0,
                    min(
                        100.0,
                        0.45 * accuracy
                        + 0.25 * completeness
                        + 30.0 * rate_score
                        - pause_ratio * 25.0
                        - long_pause_rate * 10.0,
                    ),
                )
            ),
            1,
        )
        prosody = round(
            float(max(0.0, min(100.0, 0.55 * accuracy + 0.20 * fluency + 25.0 * min(1.0, rms_cv / 0.85)))),
            1,
        )

        if self._gop_regressor is not None:
            booster = getattr(self._gop_regressor, "booster_", self._gop_regressor)
            n_feat = (
                int(booster.num_feature())
                if hasattr(booster, "num_feature")
                else int(getattr(self._gop_regressor, "n_features_in_", 40))
            )
            n_trees = int(booster.num_trees()) if hasattr(booster, "num_trees") else 2
            is_trivial_tree = n_trees <= 1

            if is_trivial_tree:
                overall = round(0.45 * accuracy + 0.25 * fluency + 0.15 * completeness + 0.15 * prosody, 1)
            else:
                if n_feat == 40:
                    feat = [feats_40]
                elif n_feat == 3:
                    feat = [[accuracy, len(words), mean_gop]]
                elif n_feat == 4:
                    feat = [[mean_gop, std_gop, error_rate, len(words)]]
                else:
                    feat = [[accuracy, fluency, completeness, len(words), mean_gop, std_gop, error_rate]]
                pred = float(self._gop_regressor.predict(feat)[0])
                if pred <= 10.5:
                    pred *= 10.0  # Scale SpeechOcean762 0..10 target to 0..100
                overall = round(max(0.0, min(100.0, pred)), 1)
        else:
            overall = round(0.45 * accuracy + 0.25 * fluency + 0.15 * completeness + 0.15 * prosody, 1)

        return SpeechAssessmentResult(
            transcript=transcript or expected_text,
            accuracy=accuracy,
            fluency=fluency,
            completeness=completeness,
            prosody=prosody,
            overall=overall,
            phonemes=phonemes,
        )
