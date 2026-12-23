from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db
from app.core.deps import get_current_user
from app.models.enums import SubmissionStatus
from app.models.models import Assignment, Submission, User
from app.schemas.assignment import SubmissionAcceptedResponse, SubmissionCreate, SubmissionOut
from app.services.placement_service import PLACEMENT_ASSIGNMENT_ID
from app.workers.tasks import grade_submission_task

router = APIRouter(tags=["Submissions"])


@router.post(
    "/submissions",
    response_model=SubmissionAcceptedResponse,
    status_code=status.HTTP_202_ACCEPTED,
)
async def create_submission(
    payload: SubmissionCreate,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> SubmissionAcceptedResponse:
    """Persist a learner submission as SUBMITTED and dispatch async Celery grading."""
    assign_res = await db.execute(
        select(Assignment).where(Assignment.assignment_id == payload.assignment_id)
    )
    if assign_res.scalar_one_or_none() is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Assignment not found")

    submission = Submission(
        user_id=current_user.user_id,
        assignment_id=payload.assignment_id,
        student_answer=payload.student_answer,
        status=SubmissionStatus.SUBMITTED,
    )
    db.add(submission)
    await db.commit()
    await db.refresh(submission)

    grade_submission_task.delay(str(submission.submission_id))

    return SubmissionAcceptedResponse(
        submission_id=submission.submission_id,
        status=submission.status,
    )


@router.get("/submissions/me", response_model=list[SubmissionOut])
async def get_my_submissions(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[Submission]:
    """Return submissions belonging to the authenticated learner."""
    res = await db.execute(
        select(Submission)
        .where(
            Submission.user_id == current_user.user_id,
            Submission.assignment_id != PLACEMENT_ASSIGNMENT_ID,
        )
        .order_by(Submission.submitted_at.desc())
    )
    return list(res.scalars().all())
