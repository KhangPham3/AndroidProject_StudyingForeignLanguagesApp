import asyncio
import json
import uuid

from fastapi import APIRouter, Depends, Query, WebSocket, WebSocketDisconnect, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.ai.factory import ai_registry
from app.core.database import get_db
from app.core.security import decode_access_token
from app.models.enums import SkillType, SubmissionStatus
from app.models.models import Assignment, LearningItem, PhonemeDiagnostic, SpeechAssessment, Submission, User
from app.services.fsrs_service import record_review

router = APIRouter(tags=["Speech WebSocket"])

# Cap buffered PCM 16-bit 16kHz mono stream at 30 seconds (32,000 bytes/sec * 30s)
MAX_PCM_BUFFER_BYTES = 960_000


async def _authenticate_ws_user(websocket: WebSocket, token: str, db: AsyncSession) -> User | None:
    """Validate JWT query token and return active User or close WebSocket."""
    try:
        payload = decode_access_token(token)
        user_id = uuid.UUID(payload["sub"])
    except (ValueError, KeyError):
        await websocket.close(code=status.WS_1008_POLICY_VIOLATION)
        return None

    user_res = await db.execute(select(User).where(User.user_id == user_id))
    user = user_res.scalar_one_or_none()
    if user is None or not user.is_active:
        await websocket.close(code=status.WS_1008_POLICY_VIOLATION)
        return None
    return user


async def _stream_pcm_until_end(
    websocket: WebSocket,
    expected_text: str,
) -> tuple[bytes, str] | None:
    """Stream PCM chunks, push partial transcripts, and return (pcm_bytes, last_partial) on END_OF_STREAM."""
    await websocket.accept()
    ai_registry.init_engines(load_speech=True, load_nlp=False)
    assessor = ai_registry.speech_assessor
    assert assessor is not None

    audio_buffer = bytearray()
    stream_state = assessor.create_stream_state()
    last_partial = ""
    partial_task: asyncio.Task[str | None] | None = None

    async def _flush_partial_if_done() -> None:
        nonlocal partial_task, last_partial
        if partial_task is not None and partial_task.done():
            try:
                text = partial_task.result()
            except Exception:
                text = None
            partial_task = None
            if text and text != last_partial:
                last_partial = text
                await websocket.send_json({"type": "partial", "text": text})

    try:
        while True:
            message = await websocket.receive()
            if message["type"] == "websocket.disconnect":
                return None

            if message.get("bytes") is not None:
                chunk = message["bytes"]
                if len(audio_buffer) + len(chunk) <= MAX_PCM_BUFFER_BYTES:
                    audio_buffer.extend(chunk)
                # Fast non-blocking energy/mock partial check
                partial = assessor.process_chunk(chunk, expected_text, stream_state)
                if partial is not None and partial != last_partial:
                    last_partial = partial
                    await websocket.send_json({"type": "partial", "text": partial})

                await _flush_partial_if_done()
                if partial_task is None:
                    snapshot = assessor.should_run_partial(stream_state)
                    if snapshot is not None:
                        partial_task = asyncio.create_task(
                            asyncio.to_thread(assessor.transcribe_partial, snapshot)
                        )

            elif message.get("text") is not None:
                try:
                    ctrl = json.loads(message["text"])
                except json.JSONDecodeError:
                    ctrl = {}
                if ctrl.get("action") == "END_OF_STREAM":
                    return bytes(audio_buffer), last_partial
    finally:
        if partial_task is not None and not partial_task.done():
            partial_task.cancel()


def _serialize_phonemes(result) -> list[dict]:
    return [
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
    ]


@router.websocket("/ws/v1/speech/assess/{item_id}")
async def speech_assess_ws(
    websocket: WebSocket,
    item_id: uuid.UUID,
    token: str = Query(...),
    db: AsyncSession = Depends(get_db),
) -> None:
    """Real-time PCM 16-bit Mono 16kHz (30ms / 960B chunks) pronunciation assessment for FSRS flashcards."""
    user = await _authenticate_ws_user(websocket, token, db)
    if user is None:
        return

    item_res = await db.execute(select(LearningItem).where(LearningItem.item_id == item_id))
    learning_item = item_res.scalar_one_or_none()
    if learning_item is None:
        await websocket.close(code=status.WS_1008_POLICY_VIOLATION)
        return

    try:
        stream_out = await _stream_pcm_until_end(websocket, learning_item.content_text)
        if stream_out is None:
            return
        pcm_bytes, _last_partial = stream_out

        assessor = ai_registry.speech_assessor
        assert assessor is not None
        result = await asyncio.to_thread(
            assessor.assess_utterance,
            pcm_bytes,
            learning_item.content_text,
            learning_item.ipa_transcription,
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
                "transcript": result.transcript,
                "feedback_note": result.feedback_note,
                "scores": {
                    "accuracy": result.accuracy,
                    "fluency": result.fluency,
                    "completeness": result.completeness,
                    "prosody": result.prosody,
                    "overall": result.overall,
                },
                "phonemes": _serialize_phonemes(result),
                "next_due_date": fsrs_resp.due_date.isoformat(),
            }
        )
    except WebSocketDisconnect:
        return


@router.websocket("/ws/v1/speech/assess-assignment/{assignment_id}")
async def speech_assess_assignment_ws(
    websocket: WebSocket,
    assignment_id: uuid.UUID,
    token: str = Query(...),
    db: AsyncSession = Depends(get_db),
) -> None:
    """Real-time Speaking assignment assessment creating an AI_PROCESSED Co-Grading submission."""
    user = await _authenticate_ws_user(websocket, token, db)
    if user is None:
        return

    assign_res = await db.execute(select(Assignment).where(Assignment.assignment_id == assignment_id))
    assignment = assign_res.scalar_one_or_none()
    if assignment is None or assignment.skill_type != SkillType.SPEAKING:
        await websocket.close(code=status.WS_1008_POLICY_VIOLATION)
        return

    ref = assignment.reference_answers or {}
    expected_text = str(ref.get("expected_text") or assignment.content_prompt)

    try:
        stream_out = await _stream_pcm_until_end(websocket, expected_text)
        if stream_out is None:
            return
        pcm_bytes, last_partial = stream_out

        assessor = ai_registry.speech_assessor
        assert assessor is not None
        result = await asyncio.to_thread(
            assessor.assess_utterance,
            pcm_bytes,
            expected_text,
            "",
        )

        phoneme_dicts = _serialize_phonemes(result)
        scores_dict = {
            "accuracy": result.accuracy,
            "fluency": result.fluency,
            "completeness": result.completeness,
            "prosody": result.prosody,
            "overall": result.overall,
        }
        actual_transcript = result.transcript.strip()
        transcript_answer = actual_transcript or "[Không phát hiện giọng nói]"

        submission = Submission(
            user_id=user.user_id,
            assignment_id=assignment.assignment_id,
            student_answer=transcript_answer,
            ai_score=result.overall,
            ai_feedback={
                "method": "speech_gop",
                "transcript": actual_transcript,
                "feedback_note": result.feedback_note,
                "expected_text": expected_text,
                "scores": scores_dict,
                "phonemes": [
                    {
                        "word": ph["word"],
                        "expected": ph["expected"],
                        "actual": ph["actual"],
                        "gop": ph["gop"],
                        "color": ph["color"],
                        "is_error": ph["is_error"],
                    }
                    for ph in phoneme_dicts
                ],
            },
            status=SubmissionStatus.AI_PROCESSED,
        )
        db.add(submission)
        await db.flush()

        assessment = SpeechAssessment(
            submission_id=submission.submission_id,
            user_id=user.user_id,
            item_id=None,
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

        await websocket.send_json(
            {
                "type": "final",
                "submission_id": str(submission.submission_id),
                "assessment_id": str(assessment.assessment_id),
                "transcript": result.transcript,
                "feedback_note": result.feedback_note,
                "scores": scores_dict,
                "phonemes": phoneme_dicts,
                "next_due_date": None,
            }
        )
    except WebSocketDisconnect:
        return
