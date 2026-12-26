"""Generate a cached real English speech WAV/PCM fixture (PCM 16-bit, Mono, 16 kHz)."""

from __future__ import annotations

import hashlib
import shutil
import subprocess
import tempfile
import wave
from pathlib import Path

DEFAULT_SPEECH_TEXT = "I think this weather is wonderful today."
DEFAULT_SPEECH_IPA = "/aɪ θɪŋk ðɪs ˈwɛðər ɪz ˈwʌndərfəl təˈdeɪ/"


def get_real_english_speech_pcm(
    text: str = DEFAULT_SPEECH_TEXT,
    wav_path: Path | None = None,
) -> tuple[bytes, float, Path]:
    """Synthesize real English speech via espeak-ng + ffmpeg into 16 kHz mono PCM16 WAV."""
    espeak = shutil.which("espeak-ng") or shutil.which("espeak")
    ffmpeg = shutil.which("ffmpeg")
    if not espeak:
        raise RuntimeError("espeak-ng is required inside ailang-backend to generate real speech WAV fixtures.")
    if not ffmpeg:
        raise RuntimeError("ffmpeg is required inside ailang-backend to resample WAV to 16kHz mono PCM16.")

    if wav_path is None:
        digest = hashlib.sha1(text.strip().encode("utf-8")).hexdigest()[:10]
        wav_path = Path(tempfile.gettempdir()) / f"benchmark_speech_en_16k_{digest}.wav"

    if not wav_path.exists() or wav_path.stat().st_size < 32000:
        raw_wav = Path(tempfile.gettempdir()) / f"_espeak_raw_{wav_path.stem}.wav"
        try:
            subprocess.run(
                [espeak, "-v", "en-us", "-s", "130", "-w", str(raw_wav), text],
                check=True,
                capture_output=True,
            )
            subprocess.run(
                [
                    ffmpeg,
                    "-y",
                    "-loglevel",
                    "error",
                    "-i",
                    str(raw_wav),
                    "-ar",
                    "16000",
                    "-ac",
                    "1",
                    "-sample_fmt",
                    "s16",
                    str(wav_path),
                ],
                check=True,
                capture_output=True,
            )
        finally:
            if raw_wav.exists():
                raw_wav.unlink(missing_ok=True)

    with wave.open(str(wav_path), "rb") as wf:
        assert wf.getnchannels() == 1, f"Expected mono WAV, got {wf.getnchannels()} channels"
        assert wf.getsampwidth() == 2, f"Expected 16-bit PCM WAV, got {wf.getsampwidth() * 8}-bit"
        assert wf.getframerate() == 16000, f"Expected 16 kHz WAV, got {wf.getframerate()} Hz"
        frames = wf.readframes(wf.getnframes())
        duration_s = wf.getnframes() / float(wf.getframerate())

    assert duration_s >= 1.5, f"Expected real speech WAV >= 1.5s, got {duration_s:.2f}s"
    return frames, duration_s, wav_path
