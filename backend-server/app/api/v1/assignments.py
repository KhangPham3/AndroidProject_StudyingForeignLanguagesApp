from fastapi import APIRouter, Depends, Query
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db
from app.core.deps import get_current_user
from app.models.enums import SkillType
from app.models.models import Assignment, LearningItem, User
from app.schemas.assignment import AssignmentOut
from app.schemas.study import LearningItemOut
from app.services.placement_service import PLACEMENT_ASSIGNMENT_ID

router = APIRouter(tags=["Assignments & Learning Items"])


@router.get("/learning-items", response_model=list[LearningItemOut])
async def list_learning_items(
    difficulty_level: str | None = Query(default=None),
    topic_tag: str | None = Query(default=None),
    limit: int = Query(default=100, ge=1, le=500),
    offset: int = Query(default=0, ge=0),
    _: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[LearningItem]:
    """List paginated learning items optionally filtered by difficulty_level and topic_tag."""
    stmt = select(LearningItem).order_by(LearningItem.created_at.asc())
    if difficulty_level is not None:
        stmt = stmt.where(LearningItem.difficulty_level == difficulty_level)
    if topic_tag is not None:
        stmt = stmt.where(LearningItem.topic_tag == topic_tag)
    res = await db.execute(stmt.offset(offset).limit(limit))
    return list(res.scalars().all())


@router.get("/assignments", response_model=list[AssignmentOut])
async def list_assignments(
    skill_type: SkillType | None = Query(default=None),
    difficulty_level: str | None = Query(default=None),
    tag: str | None = Query(default=None),
    limit: int = Query(default=100, ge=1, le=500),
    offset: int = Query(default=0, ge=0),
    _: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[Assignment]:
    """List paginated assignments optionally filtered by skill_type, difficulty_level, or tag."""
    stmt = (
        select(Assignment)
        .where(Assignment.assignment_id != PLACEMENT_ASSIGNMENT_ID)
        .order_by(Assignment.created_at.desc())
    )
    if skill_type is not None:
        stmt = stmt.where(Assignment.skill_type == skill_type)
    res = await db.execute(stmt)
    items = list(res.scalars().all())

    if difficulty_level is not None:
        target_lvl = difficulty_level.strip().upper()
        items = [
            a
            for a in items
            if str((a.reference_answers or {}).get("difficulty_level") or "B1").upper() == target_lvl
        ]
    if tag is not None:
        target_tag = tag.strip().lower()
        items = [
            a
            for a in items
            if target_tag in [str(t).lower() for t in ((a.reference_answers or {}).get("tags") or [])]
        ]
    return items[offset : offset + limit]
