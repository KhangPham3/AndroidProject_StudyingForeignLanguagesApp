# Backend & AI Engine Rules

1. **Separation of Concerns:** Keep all PyTorch, Silero VAD, Faster-Whisper, Wav2Vec 2.0, LightGBM, `fsrs`, `RapidFuzz`, `sentence-transformers`, `language_tool_python`, and `DeBERTa` logic inside `backend-server/app/ai/` behind abstract interfaces (`interfaces.py`).
2. **Lifespan Model Loading:** Load AI models ONCE during FastAPI startup (`lifespan`), never per request or per WebSocket frame.
3. **Mock Mode:** Support `USE_MOCK_AI=true` via `.env` for fast local development and CI tests without GPU or large weights.
4. **Audio Contract:** Real-time WebSocket `/ws/v1/speech/assess/{item_id}` expects PCM 16-bit, Mono, 16kHz, 30ms chunks (960 bytes/frame) and terminates on `{"action": "END_OF_STREAM"}`.
5. **Async Grading:** `POST /api/v1/submissions` persists `SUBMITTED`, dispatches `grade_submission_task` to Celery, and returns HTTP `202 Accepted` immediately.
6. **Verification:** Run `pytest` inside `backend-server/` after every backend modification.
