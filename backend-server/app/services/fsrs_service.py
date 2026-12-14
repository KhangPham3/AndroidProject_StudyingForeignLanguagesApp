from datetime import datetime, timezone
import uuid

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.ai.factory import ai_registry
from app.ai.fsrs_engine import DEFAULT_FSRS_V6_WEIGHTS
from app.models.models import LearningItem, ReviewLog, UserMemoryState
from app.schemas.study import DailyPlanItemOut, LearningItemOut, MemoryStateOut, ReviewResponse


async def get_daily_plan(db: AsyncSession, user_id: uuid.UUID) -> list[DailyPlanItemOut]:
    """Return learning items that are due (due_date <= NOW()) or unseen by the learner."""
    now = datetime.now(timezone.utc)

    items_result = await db.execute(select(LearningItem).order_by(LearningItem.created_at.asc()))
    items = list(items_result.scalars().all())

    states_result = await db.execute(
        select(UserMemoryState).where(UserMemoryState.user_id == user_id)
    )
    states_by_item = {state.item_id: state for state in states_result.scalars().all()}

    plan: list[DailyPlanItemOut] = []
    for item in items:
        state = states_by_item.get(item.item_id)
        if state is None:
            plan.append(
                DailyPlanItemOut(
                    item=LearningItemOut.model_validate(item),
                    memory_state=None,
                )
            )
            continue

        due = state.due_date
        if due.tzinfo is None:
            due = due.replace(tzinfo=timezone.utc)
        if due <= now:
            plan.append(
                DailyPlanItemOut(
                    item=LearningItemOut.model_validate(item),
                    memory_state=MemoryStateOut.model_validate(state),
                )
            )
    return plan


async def record_review(
    db: AsyncSession,
    user_id: uuid.UUID,
    item_id: uuid.UUID,
    rating: int,
    reviewed_at: datetime | None = None,
    log_id: uuid.UUID | None = None,
) -> ReviewResponse:
    """Apply FSRS v6 review update for (user_id, item_id) and persist review_log."""
    review_time = reviewed_at or datetime.now(timezone.utc)
    if review_time.tzinfo is None:
        review_time = review_time.replace(tzinfo=timezone.utc)

    state_res = await db.execute(
        select(UserMemoryState).where(
            UserMemoryState.user_id == user_id,
            UserMemoryState.item_id == item_id,
        )
    )
    state = state_res.scalar_one_or_none()

    last_review_at: datetime | None = None
    if state is None:
        state = UserMemoryState(
            user_id=user_id,
            item_id=item_id,
            difficulty=5.0,
            stability=1.0,
            retrievability=1.0,
            due_date=review_time,
            fsrs_weights=list(DEFAULT_FSRS_V6_WEIGHTS),
        )
        db.add(state)
        await db.flush()
    else:
        last_log_res = await db.execute(
            select(ReviewLog)
            .where(ReviewLog.state_id == state.state_id)
            .order_by(ReviewLog.reviewed_at.desc())
            .limit(1)
        )
        last_log = last_log_res.scalar_one_or_none()
        last_review_at = last_log.reviewed_at if last_log is not None else state.updated_at

    fsrs_out = ai_registry.fsrs_scheduler.review(
        difficulty=state.difficulty,
        stability=state.stability,
        last_review_at=last_review_at,
        reviewed_at=review_time,
        rating=rating,
        weights=state.fsrs_weights,
    )

    state.difficulty = fsrs_out.difficulty
    state.stability = fsrs_out.stability
    state.retrievability = fsrs_out.retrievability
    state.due_date = fsrs_out.due_date
    state.fsrs_weights = fsrs_out.weights
    state.updated_at = review_time

    log = ReviewLog(
        log_id=log_id or uuid.uuid4(),
        state_id=state.state_id,
        user_id=user_id,
        rating=rating,
        elapsed_days=fsrs_out.elapsed_days,
        reviewed_at=review_time,
    )
    db.add(log)
    await db.commit()
    await db.refresh(state)

    return ReviewResponse(
        log_id=log.log_id,
        state_id=state.state_id,
        item_id=item_id,
        rating=rating,
        difficulty=state.difficulty,
        stability=state.stability,
        retrievability=state.retrievability,
        due_date=state.due_date,
        elapsed_days=log.elapsed_days,
        fsrs_weights=state.fsrs_weights,
    )
