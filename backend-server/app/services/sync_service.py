from datetime import datetime, timezone
import logging
from typing import Any
from uuid import UUID

from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import SyncSessionLocal
from app.models.enums import SubmissionStatus
from app.models.models import Assignment, LearningItem, ReviewLog, Submission, UserMemoryState
from app.schemas.study import BatchSyncRequest, BatchSyncResponse, MemoryStateOut
from app.services.fsrs_service import record_review
from app.services.placement_service import PLACEMENT_ASSIGNMENT_ID
from app.workers.tasks import grade_submission_task, grade_submission_with_session


def _to_utc(dt: datetime) -> datetime:
    if dt.tzinfo is None:
        return dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(timezone.utc)

logger = logging.getLogger(__name__)


def _grade_synced_submission_fallback(submission_id_str: str) -> None:
    """In-process fallback when Celery/Redis broker is down during /sync/batch."""
    try:
        sub_id = UUID(submission_id_str)
        with SyncSessionLocal() as sync_db:
            grade_submission_with_session(sub_id, sync_db)
        logger.info("Fallback graded synced submission %s", submission_id_str)
    except Exception as exc:
        logger.error("Fallback grading failed for synced submission %s: %s", submission_id_str, exc)


async def process_batch_sync(
    db: AsyncSession,
    user_id: UUID,
    payload: BatchSyncRequest,
    background_tasks: Any = None,
) -> BatchSyncResponse:
    """Idempotently sync offline review_logs and draft submissions from Android WorkManager."""
    synced_log_ids: list[UUID] = []
    synced_submission_ids: list[UUID] = []
    touched_item_ids: set[UUID] = set()

    # Process review logs ordered chronologically (UTC-normalized to prevent naive/aware TypeError)
    for item_log in sorted(payload.review_logs, key=lambda x: _to_utc(x.reviewed_at)):
        norm_reviewed_at = _to_utc(item_log.reviewed_at)
        existing_res = await db.execute(select(ReviewLog).where(ReviewLog.log_id == item_log.log_id))
        existing_log = existing_res.scalar_one_or_none()
        if existing_log is not None:
            if existing_log.user_id == user_id:
                if item_log.log_id not in synced_log_ids:
                    synced_log_ids.append(item_log.log_id)
                touched_item_ids.add(item_log.item_id)
            else:
                logger.warning("Ignoring cross-user review log_id=%s for user=%s", item_log.log_id, user_id)
            continue

        item_exists = await db.execute(
            select(LearningItem.item_id).where(LearningItem.item_id == item_log.item_id)
        )
        if item_exists.scalar_one_or_none() is None:
            continue

        try:
            async with db.begin_nested():
                await record_review(
                    db=db,
                    user_id=user_id,
                    item_id=item_log.item_id,
                    rating=item_log.rating,
                    reviewed_at=norm_reviewed_at,
                    log_id=item_log.log_id,
                    client_elapsed_days=item_log.elapsed_days,
                    commit=False,
                )
            if item_log.log_id not in synced_log_ids:
                synced_log_ids.append(item_log.log_id)
            touched_item_ids.add(item_log.item_id)
        except IntegrityError:
            logger.info("Concurrent duplicate review log_id=%s ignored cleanly", item_log.log_id)
            dup_res = await db.execute(select(ReviewLog).where(ReviewLog.log_id == item_log.log_id))
            dup = dup_res.scalar_one_or_none()
            if dup is not None and dup.user_id == user_id:
                if item_log.log_id not in synced_log_ids:
                    synced_log_ids.append(item_log.log_id)
                touched_item_ids.add(item_log.item_id)

    # Process offline draft submissions idempotently by submission_id
    new_submission_ids: list[UUID] = []
    for sub_item in payload.submissions:
        if sub_item.assignment_id == PLACEMENT_ASSIGNMENT_ID:
            logger.warning("Ignoring direct sync submission to PLACEMENT_ASSIGNMENT_ID for user=%s", user_id)
            continue
        existing_res = await db.execute(
            select(Submission).where(Submission.submission_id == sub_item.submission_id)
        )
        existing_sub = existing_res.scalar_one_or_none()
        if existing_sub is not None:
            if existing_sub.user_id == user_id:
                if sub_item.submission_id not in synced_submission_ids:
                    synced_submission_ids.append(sub_item.submission_id)
            else:
                logger.warning(
                    "Ignoring cross-user submission_id=%s for user=%s",
                    sub_item.submission_id,
                    user_id,
                )
            continue

        assign_exists = await db.execute(
            select(Assignment.assignment_id).where(Assignment.assignment_id == sub_item.assignment_id)
        )
        if assign_exists.scalar_one_or_none() is None:
            continue

        try:
            async with db.begin_nested():
                new_sub = Submission(
                    submission_id=sub_item.submission_id,
                    user_id=user_id,
                    assignment_id=sub_item.assignment_id,
                    student_answer=sub_item.student_answer,
                    status=SubmissionStatus.SUBMITTED,
                    submitted_at=_to_utc(sub_item.submitted_at),
                )
                db.add(new_sub)
                await db.flush()
            if sub_item.submission_id not in synced_submission_ids:
                synced_submission_ids.append(sub_item.submission_id)
            new_submission_ids.append(sub_item.submission_id)
        except IntegrityError:
            logger.info("Concurrent duplicate submission_id=%s ignored cleanly", sub_item.submission_id)
            dup_res = await db.execute(
                select(Submission).where(Submission.submission_id == sub_item.submission_id)
            )
            dup = dup_res.scalar_one_or_none()
            if dup is not None and dup.user_id == user_id:
                if sub_item.submission_id not in synced_submission_ids:
                    synced_submission_ids.append(sub_item.submission_id)

    if synced_log_ids or new_submission_ids:
        await db.commit()
        for sid in new_submission_ids:
            try:
                grade_submission_task.delay(str(sid))
            except Exception as exc:
                logger.warning(
                    "Failed to enqueue Celery grading task for synced submission %s (%s); scheduling fallback.",
                    sid,
                    exc,
                )
                if background_tasks is not None:
                    background_tasks.add_task(_grade_synced_submission_fallback, str(sid))

    # Return latest server states for user
    states_query = select(UserMemoryState).where(UserMemoryState.user_id == user_id)
    if touched_item_ids:
        states_query = states_query.where(UserMemoryState.item_id.in_(touched_item_ids))
    states_res = await db.execute(states_query)
    updated_states = [MemoryStateOut.model_validate(s) for s in states_res.scalars().all()]

    return BatchSyncResponse(
        synced_log_ids=synced_log_ids,
        synced_submission_ids=synced_submission_ids,
        updated_states=updated_states,
    )
