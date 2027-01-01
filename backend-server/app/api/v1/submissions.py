import logging
import uuid

from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, Query, status
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import SyncSessionLocal, get_db
from app.core.deps import get_current_user
from app.models.enums import SubmissionStatus
from app.models.models import Assignment, Submission, User
from app.schemas.assignment import SubmissionAcceptedResponse, SubmissionCreate, SubmissionOut
from app.services.placement_service import PLACEMENT_ASSIGNMENT_ID
from app.workers.tasks import grade_submission_task, grade_submission_with_session

logger = logging.getLogger(__name__)
router = APIRouter(tags=["Submissions"])


def _grade_submission_fallback(submission_id_str: str) -> None:
    """In-process fallback when Redis/Celery broker is unavailable."""
    try:
        sub_id = uuid.UUID(submission_id_str)
        with SyncSessionLocal() as sync_db:
            grade_submission_with_session(sub_id, sync_db)
        logger.info("Fallback graded submission %s", submission_id_str)
    except Exception as exc:
        logger.error("Fallback grading failed for %s: %s", submission_id_str, exc)


@router.post(
    "/submissions",
    response_model=SubmissionAcceptedResponse,
    status_code=status.HTTP_202_ACCEPTED,
)
async def create_submission(
    payload: SubmissionCreate,
    background_tasks: BackgroundTasks,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> SubmissionAcceptedResponse:
    """Persist a learner submission idempotently as SUBMITTED and dispatch async Celery grading."""
    if payload.submission_id is not None:
        existing_res = await db.execute(
            select(Submission).where(Submission.submission_id == payload.submission_id)
        )
        existing = existing_res.scalar_one_or_none()
        if existing is not None:
            if existing.user_id != current_user.user_id:
                raise HTTPException(
                    status_code=status.HTTP_403_FORBIDDEN,
                    detail="Submission ID belongs to another user",
                )
            return SubmissionAcceptedResponse(
                submission_id=existing.submission_id,
                status=existing.status,
                message="Submission already recorded",
            )

    if payload.assignment_id == PLACEMENT_ASSIGNMENT_ID:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Vui lòng làm bài kiểm tra trình độ qua mục Kiểm tra.",
        )

    assign_res = await db.execute(
        select(Assignment).where(Assignment.assignment_id == payload.assignment_id)
    )
    if assign_res.scalar_one_or_none() is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Assignment not found")

    sub_kwargs = {
        "user_id": current_user.user_id,
        "assignment_id": payload.assignment_id,
        "student_answer": payload.student_answer,
        "status": SubmissionStatus.SUBMITTED,
    }
    if payload.submission_id is not None:
        sub_kwargs["submission_id"] = payload.submission_id

    submission = Submission(**sub_kwargs)
    db.add(submission)
    try:
        await db.commit()
    except IntegrityError:
        await db.rollback()
        if payload.submission_id is not None:
            dup_res = await db.execute(
                select(Submission).where(Submission.submission_id == payload.submission_id)
            )
            dup = dup_res.scalar_one_or_none()
            if dup is not None:
                if dup.user_id != current_user.user_id:
                    raise HTTPException(
                        status_code=status.HTTP_403_FORBIDDEN,
                        detail="Submission ID belongs to another user",
                    )
                return SubmissionAcceptedResponse(
                    submission_id=dup.submission_id,
                    status=dup.status,
                    message="Submission already recorded",
                )
        raise
    await db.refresh(submission)

    sub_id_str = str(submission.submission_id)
    try:
        grade_submission_task.delay(sub_id_str)
    except Exception as exc:
        logger.warning(
            "Celery dispatch failed for submission %s (%s); scheduling FastAPI background fallback.",
            sub_id_str,
            exc,
        )
        background_tasks.add_task(_grade_submission_fallback, sub_id_str)

    return SubmissionAcceptedResponse(
        submission_id=submission.submission_id,
        status=submission.status,
    )


@router.get("/submissions/me", response_model=list[SubmissionOut])
async def get_my_submissions(
    limit: int = Query(default=100, ge=1, le=500),
    offset: int = Query(default=0, ge=0),
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[Submission]:
    """Return paginated submissions belonging to the authenticated learner."""
    res = await db.execute(
        select(Submission)
        .where(
            Submission.user_id == current_user.user_id,
            Submission.assignment_id != PLACEMENT_ASSIGNMENT_ID,
        )
        .order_by(Submission.submitted_at.desc())
        .offset(offset)
        .limit(limit)
    )
    return list(res.scalars().all())
