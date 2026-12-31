from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db
from app.core.deps import require_roles
from app.models.enums import SubmissionStatus, UserRole
from app.models.models import Assignment, LearningItem, Submission, User
from app.schemas.assignment import (
    AgreementAnalyticsOut,
    ApproveSubmissionRequest,
    AssignmentCreate,
    AssignmentOut,
    AssignmentUpdate,
    SubmissionOut,
)
from app.schemas.auth import UserAdminUpdateRequest, UserOut, capitalize_each_word
from app.schemas.study import LearningItemCreate, LearningItemOut, LearningItemUpdate
from app.services.co_grading_service import approve_submission, compute_agreement_analytics
from app.services.placement_service import PLACEMENT_ASSIGNMENT_ID

router = APIRouter(prefix="/admin", tags=["Admin & Lecturer Co-Grading"])


@router.post("/learning-items", response_model=LearningItemOut, status_code=status.HTTP_201_CREATED)
async def create_learning_item(
    payload: LearningItemCreate,
    _: User = Depends(require_roles(UserRole.LECTURER)),
    db: AsyncSession = Depends(get_db),
) -> LearningItem:
    """Create a new pronunciation/vocabulary learning item (LECTURER or ADMIN)."""
    item = LearningItem(
        content_text=payload.content_text,
        ipa_transcription=payload.ipa_transcription,
        sample_audio_url=payload.sample_audio_url,
        difficulty_level=payload.difficulty_level,
        topic_tag=payload.topic_tag,
    )
    db.add(item)
    await db.commit()
    await db.refresh(item)
    return item


@router.put("/learning-items/{item_id}", response_model=LearningItemOut)
async def update_learning_item(
    item_id: UUID,
    payload: LearningItemUpdate,
    _: User = Depends(require_roles(UserRole.LECTURER)),
    db: AsyncSession = Depends(get_db),
) -> LearningItem:
    """Update an existing learning item (LECTURER or ADMIN)."""
    res = await db.execute(select(LearningItem).where(LearningItem.item_id == item_id))
    item = res.scalar_one_or_none()
    if item is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Learning item not found")

    for field_name, value in payload.model_dump(exclude_unset=True).items():
        setattr(item, field_name, value)

    await db.commit()
    await db.refresh(item)
    return item


@router.delete("/learning-items/{item_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_learning_item(
    item_id: UUID,
    _: User = Depends(require_roles(UserRole.LECTURER)),
    db: AsyncSession = Depends(get_db),
) -> None:
    """Delete a learning item (LECTURER or ADMIN)."""
    res = await db.execute(select(LearningItem).where(LearningItem.item_id == item_id))
    item = res.scalar_one_or_none()
    if item is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Learning item not found")
    await db.delete(item)
    await db.commit()


@router.post("/assignments", response_model=AssignmentOut, status_code=status.HTTP_201_CREATED)
async def create_assignment(
    payload: AssignmentCreate,
    current_user: User = Depends(require_roles(UserRole.LECTURER)),
    db: AsyncSession = Depends(get_db),
) -> Assignment:
    """Create a new assignment (LECTURER or ADMIN)."""
    assignment = Assignment(
        created_by=current_user.user_id,
        skill_type=payload.skill_type,
        title=payload.title,
        content_prompt=payload.content_prompt,
        media_url=payload.media_url,
        reference_answers=payload.reference_answers,
    )
    db.add(assignment)
    await db.commit()
    await db.refresh(assignment)
    return assignment


@router.put("/assignments/{assignment_id}", response_model=AssignmentOut)
async def update_assignment(
    assignment_id: UUID,
    payload: AssignmentUpdate,
    _: User = Depends(require_roles(UserRole.LECTURER)),
    db: AsyncSession = Depends(get_db),
) -> Assignment:
    """Update an existing assignment (LECTURER or ADMIN)."""
    res = await db.execute(select(Assignment).where(Assignment.assignment_id == assignment_id))
    assignment = res.scalar_one_or_none()
    if assignment is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Assignment not found")

    for field_name, value in payload.model_dump(exclude_unset=True).items():
        setattr(assignment, field_name, value)

    await db.commit()
    await db.refresh(assignment)
    return assignment


@router.delete("/assignments/{assignment_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_assignment(
    assignment_id: UUID,
    _: User = Depends(require_roles(UserRole.LECTURER)),
    db: AsyncSession = Depends(get_db),
) -> None:
    """Delete an assignment (LECTURER or ADMIN)."""
    res = await db.execute(select(Assignment).where(Assignment.assignment_id == assignment_id))
    assignment = res.scalar_one_or_none()
    if assignment is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Assignment not found")
    await db.delete(assignment)
    await db.commit()


@router.get("/submissions", response_model=list[SubmissionOut])
async def list_submissions_queue(
    submission_status: SubmissionStatus | None = Query(default=SubmissionStatus.AI_PROCESSED, alias="status"),
    limit: int = Query(default=100, ge=1, le=500),
    offset: int = Query(default=0, ge=0),
    _: User = Depends(require_roles(UserRole.LECTURER)),
    db: AsyncSession = Depends(get_db),
) -> list[Submission]:
    """List paginated submissions filtered by status for lecturer/admin co-grading queue."""
    stmt = (
        select(Submission)
        .where(Submission.assignment_id != PLACEMENT_ASSIGNMENT_ID)
        .order_by(Submission.submitted_at.desc())
    )
    if submission_status is not None:
        stmt = stmt.where(Submission.status == submission_status)
    res = await db.execute(stmt.offset(offset).limit(limit))
    return list(res.scalars().all())


@router.put("/submissions/{submission_id}/approve", response_model=SubmissionOut)
async def approve_submission_endpoint(
    submission_id: UUID,
    payload: ApproveSubmissionRequest,
    current_user: User = Depends(require_roles(UserRole.LECTURER)),
    db: AsyncSession = Depends(get_db),
) -> Submission:
    """Approve a submission with lecturer score/feedback and compute inter-rater agreement."""
    return await approve_submission(
        db=db,
        submission_id=submission_id,
        reviewer=current_user,
        lecturer_score=payload.lecturer_score,
        lecturer_feedback=payload.lecturer_feedback,
    )


@router.get("/analytics/agreement", response_model=AgreementAnalyticsOut)
async def get_agreement_analytics(
    _: User = Depends(require_roles(UserRole.LECTURER)),
    db: AsyncSession = Depends(get_db),
) -> AgreementAnalyticsOut:
    """Return MAE, signed bias, and AI-lecturer agreement percentage."""
    return await compute_agreement_analytics(db=db)


@router.get("/users", response_model=list[UserOut])
async def list_users(
    limit: int = Query(default=100, ge=1, le=500),
    offset: int = Query(default=0, ge=0),
    _: User = Depends(require_roles(UserRole.ADMIN)),
    db: AsyncSession = Depends(get_db),
) -> list[User]:
    """List paginated users (ADMIN only)."""
    res = await db.execute(select(User).order_by(User.created_at.desc()).offset(offset).limit(limit))
    return list(res.scalars().all())


@router.put("/users/{user_id}", response_model=UserOut)
async def update_user_admin(
    user_id: UUID,
    payload: UserAdminUpdateRequest,
    current_user: User = Depends(require_roles(UserRole.ADMIN)),
    db: AsyncSession = Depends(get_db),
) -> User:
    """Update user role, level, or active status (ADMIN only)."""
    res = await db.execute(select(User).where(User.user_id == user_id))
    user = res.scalar_one_or_none()
    if user is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="User not found")

    updates = payload.model_dump(exclude_unset=True)
    if user.user_id == current_user.user_id:
        if updates.get("is_active") is False:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Không thể tự vô hiệu hóa tài khoản Admin đang đăng nhập.",
            )
        if "role" in updates and updates["role"] != current_user.role:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Không thể tự hạ quyền tài khoản Admin đang đăng nhập.",
            )

    if "full_name" in updates and updates["full_name"]:
        updates["full_name"] = capitalize_each_word(updates["full_name"])

    for field_name, value in updates.items():
        setattr(user, field_name, value)

    await db.commit()
    await db.refresh(user)
    return user
