import logging
import re
from pathlib import Path
from typing import Any

import numpy as np

from app.ai.interfaces import ISpeechAssessor, PhonemeResult, SpeechAssessmentResult
from app.core.config import get_settings

logger = logging.getLogger(__name__)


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
        self._phonemizer_fn = None
        self._vocab: dict[str, int] = {}
        self._id_to_token: dict[int, str] = {}
        self._blank_id: int = 0
        self._settings = get_settings()

    def load(self) -> None:
        import pickle
        import torch
        from faster_whisper import WhisperModel  # type: ignore
        from transformers import Wav2Vec2ForCTC, Wav2Vec2Processor  # type: ignore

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
            from phonemizer import phonemize  # type: ignore

            self._phonemizer_fn = phonemize
            # Pre-warm espeak-ng subprocess/library so first live WebSocket request pays 0ms init cost
            try:
                _ = phonemize("hello", language="en-us", backend="espeak", strip=True)
            except Exception as warm_exc:
                logger.warning("phonemizer pre-warmup skipped (%s)", warm_exc)
        except Exception as exc:
            logger.warning("phonemizer unavailable (%s); falling back to IPA string tokens.", exc)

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
        clean = re.sub(r"[^A-Za-z']", "", word).strip()
        if self._phonemizer_fn is not None and clean:
            try:
                ipa_out = self._phonemizer_fn(clean, language="en-us", backend="espeak", strip=True)
                tokens = [ch for ch in ipa_out.strip() if ch in self._vocab and ch not in (" ", "|")]
                if tokens:
                    return tokens
            except Exception:
                pass
        fallback_tokens = [ch for ch in fallback_ipa if ch in self._vocab and ch not in (" ", "|", "/")]
        return fallback_tokens

    def assess_utterance(
        self,
        pcm_audio: bytes,
        expected_text: str,
        ipa_transcription: str,
    ) -> SpeechAssessmentResult:
        import torch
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
        segments, _ = self._whisper.transcribe(trimmed, language="en", beam_size=1, vad_filter=True)
        transcript = " ".join(seg.text.strip() for seg in segments).strip()

        inputs = self._wav2vec_processor(trimmed, sampling_rate=16000, return_tensors="pt", padding=True)
        with torch.no_grad():
            logits = self._wav2vec_model(inputs.input_values.to(self._settings.AI_DEVICE)).logits
            log_probs_t = torch.log_softmax(logits, dim=-1).squeeze(0).cpu()  # [T, V]

        log_probs = log_probs_t.numpy()
        num_frames = max(1, log_probs.shape[0])
        frame_duration = 0.02

        words = expected_text.strip().split() or ["speech"]
        ipa_words = [tok for tok in ipa_transcription.strip("/ ").split() if tok]

        # Build aligned target phoneme list across all words
        word_phoneme_pairs: list[tuple[str, str]] = []
        target_ids: list[int] = []
        for idx, word in enumerate(words):
            fb = ipa_words[idx] if idx < len(ipa_words) else word.lower()
            phs = self._word_to_phonemes(word, fb)
            if not phs:
                word_phoneme_pairs.append((word, fb))
            else:
                for ph in phs:
                    word_phoneme_pairs.append((word, ph))
                    target_ids.append(self._vocab[ph])

        phonemes: list[PhonemeResult] = []
        use_forced_align = bool(target_ids) and num_frames >= len(target_ids)

        if use_forced_align:
            try:
                targets_t = torch.tensor(target_ids, dtype=torch.int32).unsqueeze(0)
                aligned_tokens, _ = torchaudio.functional.forced_align(
                    log_probs_t.unsqueeze(0),
                    targets_t,
                    blank=self._blank_id,
                )
                path = aligned_tokens.squeeze(0).tolist()
                # Collapse contiguous non-blank spans corresponding to target_ids
                spans: list[tuple[int, int]] = []
                cur_start = 0
                cur_tok = None
                for t_idx, tok in enumerate(path):
                    if tok != self._blank_id and tok != cur_tok:
                        if cur_tok is not None:
                            spans.append((cur_start, t_idx))
                        cur_tok = tok
                        cur_start = t_idx
                if cur_tok is not None:
                    spans.append((cur_start, len(path)))

                if len(spans) == len(target_ids):
                    t_cursor = 0
                    for (word, expected_ph), tid in zip(word_phoneme_pairs, target_ids):
                        start_f, end_f = spans[t_cursor]
                        t_cursor += 1
                        seg = log_probs[start_f:max(start_f + 1, end_f)]
                        target_mean = float(np.mean(seg[:, tid]))
                        other_mask = np.ones(seg.shape[1], dtype=bool)
                        other_mask[tid] = False
                        other_mask[self._blank_id] = False
                        best_other = float(np.mean(np.max(seg[:, other_mask], axis=-1))) if np.any(other_mask) else target_mean
                        gop = round(target_mean - best_other, 3)

                        # Dominant non-blank predicted phoneme
                        seg_no_blank = seg.copy()
                        seg_no_blank[:, self._blank_id] = -1e9
                        pred_id = int(np.argmax(np.mean(seg_no_blank, axis=0)))
                        actual_ph = self._id_to_token.get(pred_id, expected_ph)
                        color, is_error = classify_gop_color(gop)
                        phonemes.append(
                            PhonemeResult(
                                word=word,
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
                phonemes.append(
                    PhonemeResult(
                        word=word,
                        expected=expected_ph,
                        actual=expected_ph if not is_error else "?",
                        gop=gop,
                        start_ts=round(start_f * frame_duration, 2),
                        end_ts=round(end_f * frame_duration, 2),
                        color=color,  # type: ignore[arg-type]
                        is_error=is_error,
                    )
                )

        gop_vals = [p.gop for p in phonemes]
        mean_gop = float(np.mean(gop_vals)) if gop_vals else -2.0
        std_gop = float(np.std(gop_vals)) if gop_vals else 0.0
        error_rate = float(sum(1 for p in phonemes if p.is_error) / max(1, len(phonemes)))

        accuracy = round(float(max(0.0, min(100.0, 100.0 + mean_gop * 18.0 - error_rate * 20.0))), 1)
        completeness = round(
            min(100.0, (len(transcript.split()) / max(1, len(words))) * 100.0),
            1,
        )
        fluency = round(min(100.0, 0.7 * accuracy + 0.3 * completeness), 1)
        prosody = round(min(100.0, max(0.0, 0.8 * accuracy + 18.0 - std_gop * 5.0)), 1)

        if self._gop_regressor is not None:
            if hasattr(self._gop_regressor, "num_feature"):
                n_feat = int(self._gop_regressor.num_feature())
                is_trivial_tree = hasattr(self._gop_regressor, "num_trees") and int(self._gop_regressor.num_trees()) <= 1
            else:
                n_feat = int(getattr(self._gop_regressor, "n_features_in_", 7))
                is_trivial_tree = False

            if is_trivial_tree:
                # Uploaded single-leaf LightGBM stub: preserve calibrated GOP score instead of constant output
                overall = round(0.45 * accuracy + 0.25 * fluency + 0.15 * completeness + 0.15 * prosody, 1)
            else:
                if n_feat == 3:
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
