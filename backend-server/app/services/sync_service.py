import logging
from uuid import UUID

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.enums import SubmissionStatus
from app.models.models import Assignment, LearningItem, ReviewLog, Submission, UserMemoryState
from app.schemas.study import BatchSyncRequest, BatchSyncResponse, MemoryStateOut
from app.services.fsrs_service import record_review
from app.workers.tasks import grade_submission_task

logger = logging.getLogger(__name__)


async def process_batch_sync(
    db: AsyncSession,
    user_id: UUID,
    payload: BatchSyncRequest,
) -> BatchSyncResponse:
    """Idempotently sync offline review_logs and draft submissions from Android WorkManager."""
    synced_log_ids: list[UUID] = []
    synced_submission_ids: list[UUID] = []
    touched_item_ids: set[UUID] = set()

    # Process review logs ordered chronologically
    for item_log in sorted(payload.review_logs, key=lambda x: x.reviewed_at):
        existing = await db.execute(select(ReviewLog).where(ReviewLog.log_id == item_log.log_id))
        if existing.scalar_one_or_none() is not None:
            synced_log_ids.append(item_log.log_id)
            touched_item_ids.add(item_log.item_id)
            continue

        item_exists = await db.execute(
            select(LearningItem.item_id).where(LearningItem.item_id == item_log.item_id)
        )
        if item_exists.scalar_one_or_none() is None:
            continue

        await record_review(
            db=db,
            user_id=user_id,
            item_id=item_log.item_id,
            rating=item_log.rating,
            reviewed_at=item_log.reviewed_at,
            log_id=item_log.log_id,
        )
        synced_log_ids.append(item_log.log_id)
        touched_item_ids.add(item_log.item_id)

    # Process offline draft submissions idempotently by submission_id
    new_submission_ids: list[UUID] = []
    for sub_item in payload.submissions:
        existing_sub = await db.execute(
            select(Submission).where(Submission.submission_id == sub_item.submission_id)
        )
        if existing_sub.scalar_one_or_none() is not None:
            synced_submission_ids.append(sub_item.submission_id)
            continue

        assign_exists = await db.execute(
            select(Assignment.assignment_id).where(Assignment.assignment_id == sub_item.assignment_id)
        )
        if assign_exists.scalar_one_or_none() is None:
            continue

        new_sub = Submission(
            submission_id=sub_item.submission_id,
            user_id=user_id,
            assignment_id=sub_item.assignment_id,
            student_answer=sub_item.student_answer,
            status=SubmissionStatus.SUBMITTED,
            submitted_at=sub_item.submitted_at,
        )
        db.add(new_sub)
        synced_submission_ids.append(sub_item.submission_id)
        new_submission_ids.append(sub_item.submission_id)

    if new_submission_ids:
        await db.commit()
        for sid in new_submission_ids:
            try:
                grade_submission_task.delay(str(sid))
            except Exception as exc:
                logger.warning("Failed to enqueue Celery grading task for synced submission %s: %s", sid, exc)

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
