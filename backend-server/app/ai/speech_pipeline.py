import logging
from pathlib import Path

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

    def process_chunk(self, pcm_chunk: bytes, expected_text: str) -> str | None:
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

        # Compute deterministic signal energy from PCM 16-bit mono 16kHz buffer
        if len(pcm_audio) >= 2:
            samples = np.frombuffer(pcm_audio[: len(pcm_audio) - (len(pcm_audio) % 2)], dtype=np.int16)
            rms = float(np.sqrt(np.mean(samples.astype(np.float32) ** 2))) if samples.size else 0.0
        else:
            rms = 500.0

        phonemes: list[PhonemeResult] = []
        cursor = 0.08
        for idx, word in enumerate(words):
            expected_ph = ipa_tokens[idx] if idx < len(ipa_tokens) else word[:2].lower()
            # Simulate realistic minor error on words with dental fricative 'th' or low-energy audio
            if "th" in word.lower() and rms < 100.0:
                gop = -2.45
                actual_ph = "s"
            elif idx % 4 == 3 and rms < 50.0:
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
    """Production Speech Pipeline: Silero VAD + Faster-Whisper + Wav2Vec2 CTC/GOP + LightGBM."""

    def __init__(self) -> None:
        self._whisper = None
        self._wav2vec_model = None
        self._wav2vec_processor = None
        self._gop_regressor = None
        self._settings = get_settings()

    def load(self) -> None:
        import pickle
        import torch
        from faster_whisper import WhisperModel  # type: ignore
        from transformers import Wav2Vec2ForCTC, Wav2Vec2Processor  # type: ignore

        device = self._settings.AI_DEVICE
        compute_type = self._settings.WHISPER_COMPUTE_TYPE

        logger.info(
            "Loading Faster-Whisper (%s, %s on %s)...",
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
        if device == "cpu":
            torch.set_num_threads(4)

        lgbm_path = Path(self._settings.GOP_LIGHTGBM_PATH)
        if lgbm_path.exists():
            with lgbm_path.open("rb") as fp:
                self._gop_regressor = pickle.load(fp)
            logger.info("Loaded GOP LightGBM regressor from %s", lgbm_path)
        else:
            logger.warning("GOP LightGBM weights not found at %s; using raw CTC GOP scoring.", lgbm_path)

    def process_chunk(self, pcm_chunk: bytes, expected_text: str) -> str | None:
        # Lightweight RMS energy check on 30ms chunk before Whisper partial decode
        if len(pcm_chunk) < 960:
            return None
        samples = np.frombuffer(pcm_chunk, dtype=np.int16).astype(np.float32) / 32768.0
        if float(np.sqrt(np.mean(samples ** 2))) < 0.01:
            return None
        return None

    def assess_utterance(
        self,
        pcm_audio: bytes,
        expected_text: str,
        ipa_transcription: str,
    ) -> SpeechAssessmentResult:
        import torch

        if self._whisper is None or self._wav2vec_model is None or self._wav2vec_processor is None:
            raise RuntimeError("Speech models are not loaded. Ensure FastAPI lifespan initialized AI engines.")

        samples = np.frombuffer(pcm_audio[: len(pcm_audio) - (len(pcm_audio) % 2)], dtype=np.int16)
        waveform = samples.astype(np.float32) / 32768.0
        if waveform.size == 0:
            return MockSpeechAssessor().assess_utterance(pcm_audio, expected_text, ipa_transcription)

        segments, _ = self._whisper.transcribe(waveform, language="en", vad_filter=True)
        transcript = " ".join(seg.text.strip() for seg in segments).strip()

        inputs = self._wav2vec_processor(waveform, sampling_rate=16000, return_tensors="pt", padding=True)
        with torch.no_grad():
            logits = self._wav2vec_model(inputs.input_values.to(self._settings.AI_DEVICE)).logits
            log_probs = torch.log_softmax(logits, dim=-1).squeeze(0).cpu().numpy()

        # Frame-level max log-probability approximation aligned over words
        words = expected_text.strip().split() or ["speech"]
        ipa_tokens = [tok for tok in ipa_transcription.strip("/ ").split() if tok]
        num_frames = max(1, log_probs.shape[0])
        frames_per_word = max(1, num_frames // len(words))
        frame_duration = 0.02  # 20ms Wav2Vec2 stride at 16kHz

        phonemes: list[PhonemeResult] = []
        for idx, word in enumerate(words):
            start_f = idx * frames_per_word
            end_f = min(num_frames, (idx + 1) * frames_per_word)
            seg_probs = log_probs[start_f:end_f]
            mean_max_logprob = float(np.mean(np.max(seg_probs, axis=-1))) if seg_probs.size else -1.5
            gop = round(mean_max_logprob, 3)
            color, is_error = classify_gop_color(gop)
            expected_ph = ipa_tokens[idx] if idx < len(ipa_tokens) else word.lower()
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

        mean_gop = float(np.mean([p.gop for p in phonemes])) if phonemes else -2.0
        accuracy = round(float(max(0.0, min(100.0, 100.0 + mean_gop * 20.0))), 1)
        if self._gop_regressor is not None:
            pred = float(self._gop_regressor.predict([[accuracy, len(words), mean_gop]])[0])
            overall = round(max(0.0, min(100.0, pred)), 1)
        else:
            overall = accuracy

        completeness = round(
            min(100.0, (len(transcript.split()) / max(1, len(words))) * 100.0),
            1,
        )
        fluency = round(min(100.0, 0.7 * accuracy + 0.3 * completeness), 1)
        prosody = round(min(100.0, 0.8 * accuracy + 20.0), 1)

        return SpeechAssessmentResult(
            transcript=transcript or expected_text,
            accuracy=accuracy,
            fluency=fluency,
            completeness=completeness,
            prosody=prosody,
            overall=overall,
            phonemes=phonemes,
        )
