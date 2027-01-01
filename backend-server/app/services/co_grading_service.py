import asyncio
from datetime import datetime, timezone
from uuid import UUID

from fastapi import HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.enums import SubmissionStatus
from app.models.models import Assignment, Submission, User
from app.schemas.assignment import AgreementAnalyticsOut
from app.services.fcm_service import send_grade_approved_notification
from app.services.placement_service import PLACEMENT_ASSIGNMENT_ID


async def approve_submission(
    db: AsyncSession,
    submission_id: UUID,
    reviewer: User,
    lecturer_score: float,
    lecturer_feedback: str,
) -> Submission:
    """Approve a submission in co-grading workflow and compute inter-rater agreement."""
    sub_res = await db.execute(select(Submission).where(Submission.submission_id == submission_id))
    submission = sub_res.scalar_one_or_none()
    if submission is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Submission not found")

    if submission.assignment_id == PLACEMENT_ASSIGNMENT_ID:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Không thể duyệt bài kiểm tra trình độ tại hàng đợi bài tập.",
        )

    agreement = (
        round(abs(float(submission.ai_score) - float(lecturer_score)), 2)
        if submission.ai_score is not None
        else None
    )

    submission.lecturer_score = lecturer_score
    submission.lecturer_feedback = lecturer_feedback
    submission.reviewed_by = reviewer.user_id
    submission.final_score = lecturer_score
    submission.inter_rater_agreement = agreement
    submission.status = SubmissionStatus.ADMIN_APPROVED
    submission.approved_at = datetime.now(timezone.utc)

    await db.commit()
    await db.refresh(submission)

    # Notify learner via FCM if token exists
    student_res = await db.execute(select(User).where(User.user_id == submission.user_id))
    student = student_res.scalar_one_or_none()
    assign_res = await db.execute(
        select(Assignment).where(Assignment.assignment_id == submission.assignment_id)
    )
    assignment = assign_res.scalar_one_or_none()
    if student and assignment:
        await asyncio.to_thread(
            send_grade_approved_notification,
            student.fcm_token,
            assignment.title,
            lecturer_score,
        )

    return submission


async def compute_agreement_analytics(
    db: AsyncSession,
    threshold_points: float = 15.0,
) -> AgreementAnalyticsOut:
    """Compute AI vs Lecturer MAE, signed bias, and agreement rate (>= 85% target)."""
    res = await db.execute(
        select(Submission).where(
            Submission.status == SubmissionStatus.ADMIN_APPROVED,
            Submission.assignment_id != PLACEMENT_ASSIGNMENT_ID,
        )
    )
    approved = list(res.scalars().all())
    if not approved:
        return AgreementAnalyticsOut(
            total_approved=0,
            mean_absolute_error=0.0,
            mean_signed_bias=0.0,
            agreement_rate_percent=0.0,
            threshold_points=threshold_points,
        )

    abs_errors: list[float] = []
    signed_diffs: list[float] = []
    within_threshold = 0
    for s in approved:
        if s.ai_score is None or s.lecturer_score is None:
            continue
        diff = float(s.ai_score) - float(s.lecturer_score)
        abs_err = abs(diff)
        abs_errors.append(abs_err)
        signed_diffs.append(diff)
        if abs_err <= threshold_points:
            within_threshold += 1

    count = len(abs_errors)
    if count == 0:
        return AgreementAnalyticsOut(
            total_approved=0,
            mean_absolute_error=0.0,
            mean_signed_bias=0.0,
            agreement_rate_percent=0.0,
            threshold_points=threshold_points,
        )

    return AgreementAnalyticsOut(
        total_approved=count,
        mean_absolute_error=round(sum(abs_errors) / count, 2),
        mean_signed_bias=round(sum(signed_diffs) / count, 2),
        agreement_rate_percent=round((within_threshold / count) * 100.0, 2),
        threshold_points=threshold_points,
    )
