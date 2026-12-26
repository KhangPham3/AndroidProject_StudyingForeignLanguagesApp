from datetime import datetime, timezone
import uuid

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.ai.factory import ai_registry
from app.ai.fsrs_engine import DEFAULT_FSRS_V6_WEIGHTS
from app.models.models import LearningItem, ReviewLog, User, UserMemoryState
from app.schemas.study import DailyPlanItemOut, LearningItemOut, MemoryStateOut, ReviewResponse
from app.services.placement_service import (
    CEFR_ORDER,
    GOAL_TOPIC_MAP,
    OCCUPATION_TOPIC_MAP,
    compute_bridge_levels,
    parse_multi_values,
)


async def get_daily_plan(db: AsyncSession, user_id: uuid.UUID) -> list[DailyPlanItemOut]:
    """Return due FSRS cards first, followed by unseen items ranked by user profile."""
    now = datetime.now(timezone.utc)

    user_res = await db.execute(select(User).where(User.user_id == user_id))
    user = user_res.scalar_one_or_none()
    current_lvl = (user.current_level if user and user.current_level else "A1").upper()
    target_lvl = (user.target_level if user and user.target_level else "B2").upper()
    bridge_levels, _ = compute_bridge_levels(current_lvl, target_lvl)
    occ = (user.occupation or "").upper() if user else ""
    goals = parse_multi_values(user.learning_goal) if user else []
    preferred_topics = set(OCCUPATION_TOPIC_MAP.get(occ, set()))
    for g in goals:
        preferred_topics |= GOAL_TOPIC_MAP.get(g, set())
    user_age = user.age if user else None

    items_result = await db.execute(select(LearningItem).order_by(LearningItem.created_at.asc()))
    items = list(items_result.scalars().all())

    states_result = await db.execute(
        select(UserMemoryState).where(UserMemoryState.user_id == user_id)
    )
    states_by_item = {state.item_id: state for state in states_result.scalars().all()}

    due_entries: list[tuple[datetime, DailyPlanItemOut]] = []
    unseen_entries: list[tuple[int, int, int, str, DailyPlanItemOut]] = []

    for item in items:
        state = states_by_item.get(item.item_id)
        if state is None:
            lvl = (item.difficulty_level or "A1").upper()
            topic = (item.topic_tag or "").lower()
            if lvl in bridge_levels:
                lvl_rank = 0 if lvl == current_lvl else 1
            else:
                cur_i = CEFR_ORDER.index(current_lvl) if current_lvl in CEFR_ORDER else 0
                item_i = CEFR_ORDER.index(lvl) if lvl in CEFR_ORDER else 0
                lvl_rank = 2 + abs(item_i - cur_i)
            age_penalty = (
                1
                if (user_age is not None and user_age <= 17 and topic in ("methodology", "neuroscience", "academia"))
                else 0
            )
            topic_rank = 0 if topic in preferred_topics else 1
            unseen_entries.append(
                (
                    age_penalty,
                    lvl_rank,
                    topic_rank,
                    str(item.item_id),
                    DailyPlanItemOut(
                        item=LearningItemOut.model_validate(item),
                        memory_state=None,
                    ),
                )
            )
            continue

        due = state.due_date
        if due.tzinfo is None:
            due = due.replace(tzinfo=timezone.utc)
        if due <= now:
            due_entries.append(
                (
                    due,
                    DailyPlanItemOut(
                        item=LearningItemOut.model_validate(item),
                        memory_state=MemoryStateOut.model_validate(state),
                    ),
                )
            )

    due_entries.sort(key=lambda x: x[0])
    unseen_entries.sort(key=lambda x: (x[0], x[1], x[2], x[3]))
    return [entry for _, entry in due_entries] + [entry for *_, entry in unseen_entries]


async def record_review(
    db: AsyncSession,
    user_id: uuid.UUID,
    item_id: uuid.UUID,
    rating: int,
    reviewed_at: datetime | None = None,
    log_id: uuid.UUID | None = None,
    client_elapsed_days: float | None = None,
    commit: bool = True,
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
    is_new_state = state is None
    if is_new_state:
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
            .where(
                ReviewLog.state_id == state.state_id,
                ReviewLog.reviewed_at <= review_time,
            )
            .order_by(ReviewLog.reviewed_at.desc())
            .limit(1)
        )
        last_log = last_log_res.scalar_one_or_none()
        if last_log is not None:
            last_review_at = last_log.reviewed_at
        elif client_elapsed_days is None:
            last_review_at = state.updated_at

    fsrs_out = ai_registry.fsrs_scheduler.review(
        difficulty=state.difficulty,
        stability=state.stability,
        last_review_at=last_review_at,
        reviewed_at=review_time,
        rating=rating,
        weights=state.fsrs_weights,
    )
    effective_elapsed = (
        round(float(client_elapsed_days), 4)
        if (last_review_at is None and client_elapsed_days is not None and client_elapsed_days > 0.0)
        else fsrs_out.elapsed_days
    )

    is_latest = is_new_state
    if not is_new_state:
        if state.updated_at is None:
            is_latest = True
        else:
            existing_updated = state.updated_at
            if existing_updated.tzinfo is None:
                existing_updated = existing_updated.replace(tzinfo=timezone.utc)
            is_latest = review_time >= existing_updated

    # Never overwrite newer DSR state when an older offline review arrives out-of-order
    if is_latest:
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
        elapsed_days=effective_elapsed,
        reviewed_at=review_time,
    )
    db.add(log)
    if commit:
        await db.commit()
        await db.refresh(state)
    else:
        await db.flush()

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
