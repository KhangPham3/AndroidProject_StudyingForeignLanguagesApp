from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db
from app.core.deps import get_current_user
from app.models.models import LearningItem, ReviewLog, User
from app.schemas.study import (
    BatchSyncRequest,
    BatchSyncResponse,
    DailyPlanItemOut,
    ReviewRequest,
    ReviewResponse,
)
from app.services.fsrs_service import get_daily_plan, record_review
from app.services.sync_service import process_batch_sync

router = APIRouter(tags=["FSRS Study & Offline Sync"])


@router.get("/study/daily-plan", response_model=list[DailyPlanItemOut])
async def daily_plan(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[DailyPlanItemOut]:
    """Return due cards (due_date <= NOW()) and unseen learning items with DSR state."""
    return await get_daily_plan(db=db, user_id=current_user.user_id)


@router.post("/study/review", response_model=ReviewResponse)
async def submit_review(
    payload: ReviewRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> ReviewResponse:
    """Record a spaced repetition review idempotently and compute updated FSRS v6 DSR state."""
    if payload.log_id is not None:
        existing_res = await db.execute(select(ReviewLog).where(ReviewLog.log_id == payload.log_id))
        existing_log = existing_res.scalar_one_or_none()
        if existing_log is not None:
            if existing_log.user_id != current_user.user_id:
                raise HTTPException(
                    status_code=status.HTTP_403_FORBIDDEN,
                    detail="Review log ID belongs to another user",
                )
            from app.models.models import UserMemoryState

            state_res = await db.execute(
                select(UserMemoryState).where(UserMemoryState.state_id == existing_log.state_id)
            )
            state = state_res.scalar_one()
            return ReviewResponse(
                log_id=existing_log.log_id,
                state_id=state.state_id,
                item_id=state.item_id,
                rating=existing_log.rating,
                difficulty=state.difficulty,
                stability=state.stability,
                retrievability=state.retrievability,
                due_date=state.due_date,
                elapsed_days=existing_log.elapsed_days,
                fsrs_weights=state.fsrs_weights,
            )

    item_res = await db.execute(
        select(LearningItem).where(LearningItem.item_id == payload.item_id)
    )
    if item_res.scalar_one_or_none() is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Learning item not found",
        )
    return await record_review(
        db=db,
        user_id=current_user.user_id,
        item_id=payload.item_id,
        rating=int(payload.rating.value),
        reviewed_at=payload.reviewed_at,
        log_id=payload.log_id,
    )


@router.post("/sync/batch", response_model=BatchSyncResponse)
async def sync_batch(
    payload: BatchSyncRequest,
    background_tasks: BackgroundTasks,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> BatchSyncResponse:
    """Idempotently sync offline review logs and draft submissions from Android WorkManager."""
    return await process_batch_sync(
        db=db,
        user_id=current_user.user_id,
        payload=payload,
        background_tasks=background_tasks,
    )
