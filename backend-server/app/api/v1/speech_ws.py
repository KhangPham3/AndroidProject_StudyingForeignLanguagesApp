import json
import uuid

from fastapi import APIRouter, Depends, Query, WebSocket, WebSocketDisconnect, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.ai.factory import ai_registry
from app.core.database import get_db
from app.core.security import decode_access_token
from app.models.models import LearningItem, PhonemeDiagnostic, SpeechAssessment, User
from app.services.fsrs_service import record_review

router = APIRouter(tags=["Speech WebSocket"])


@router.websocket("/ws/v1/speech/assess/{item_id}")
async def speech_assess_ws(
    websocket: WebSocket,
    item_id: uuid.UUID,
    token: str = Query(...),
    db: AsyncSession = Depends(get_db),
) -> None:
    """Real-time PCM 16-bit Mono 16kHz (30ms / 960B chunks) pronunciation assessment."""
    try:
        payload = decode_access_token(token)
        user_id = uuid.UUID(payload["sub"])
    except (ValueError, KeyError):
        await websocket.close(code=status.WS_1008_POLICY_VIOLATION)
        return

    user_res = await db.execute(select(User).where(User.user_id == user_id))
    user = user_res.scalar_one_or_none()
    if user is None or not user.is_active:
        await websocket.close(code=status.WS_1008_POLICY_VIOLATION)
        return

    item_res = await db.execute(select(LearningItem).where(LearningItem.item_id == item_id))
    learning_item = item_res.scalar_one_or_none()
    if learning_item is None:
        await websocket.close(code=status.WS_1008_POLICY_VIOLATION)
        return

    await websocket.accept()
    ai_registry.init_engines()
    assessor = ai_registry.speech_assessor
    assert assessor is not None

    audio_buffer = bytearray()
    last_partial = ""

    try:
        while True:
            message = await websocket.receive()
            if message["type"] == "websocket.disconnect":
                break

            if message.get("bytes") is not None:
                chunk = message["bytes"]
                audio_buffer.extend(chunk)
                partial = assessor.process_chunk(chunk, learning_item.content_text)
                if partial is not None and partial != last_partial:
                    last_partial = partial
                    await websocket.send_json({"type": "partial", "text": partial})

            elif message.get("text") is not None:
                try:
                    ctrl = json.loads(message["text"])
                except json.JSONDecodeError:
                    ctrl = {}
                if ctrl.get("action") == "END_OF_STREAM":
                    result = assessor.assess_utterance(
                        pcm_audio=bytes(audio_buffer),
                        expected_text=learning_item.content_text,
                        ipa_transcription=learning_item.ipa_transcription,
                    )

                    assessment = SpeechAssessment(
                        user_id=user.user_id,
                        item_id=learning_item.item_id,
                        accuracy_score=result.accuracy,
                        fluency_score=result.fluency,
                        completeness_score=result.completeness,
                        prosody_score=result.prosody,
                        overall_score=result.overall,
                    )
                    db.add(assessment)
                    await db.flush()

                    for ph in result.phonemes:
                        db.add(
                            PhonemeDiagnostic(
                                assessment_id=assessment.assessment_id,
                                word_text=ph.word,
                                expected_phoneme=ph.expected,
                                actual_phoneme=ph.actual,
                                gop_score=ph.gop,
                                start_ts=ph.start_ts,
                                end_ts=ph.end_ts,
                                is_error=ph.is_error,
                            )
                        )
                    await db.commit()

                    # Automatically update FSRS v6 memory state based on overall score
                    rating = 4 if result.overall >= 90 else (3 if result.overall >= 75 else (2 if result.overall >= 55 else 1))
                    fsrs_resp = await record_review(
                        db=db,
                        user_id=user.user_id,
                        item_id=learning_item.item_id,
                        rating=rating,
                    )

                    await websocket.send_json(
                        {
                            "type": "final",
                            "assessment_id": str(assessment.assessment_id),
                            "scores": {
                                "accuracy": result.accuracy,
                                "fluency": result.fluency,
                                "completeness": result.completeness,
                                "prosody": result.prosody,
                                "overall": result.overall,
                            },
                            "phonemes": [
                                {
                                    "word": ph.word,
                                    "expected": ph.expected,
                                    "actual": ph.actual,
                                    "gop": ph.gop,
                                    "start_ts": ph.start_ts,
                                    "end_ts": ph.end_ts,
                                    "color": ph.color,
                                    "is_error": ph.is_error,
                                }
                                for ph in result.phonemes
                            ],
                            "next_due_date": fsrs_resp.due_date.isoformat(),
                        }
                    )
                    break
    except WebSocketDisconnect:
        return
