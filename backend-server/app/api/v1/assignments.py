from fastapi import APIRouter, Depends, Query
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db
from app.core.deps import get_current_user
from app.models.enums import SkillType
from app.models.models import Assignment, LearningItem, User
from app.schemas.assignment import AssignmentOut
from app.schemas.study import LearningItemOut

router = APIRouter(tags=["Assignments & Learning Items"])


@router.get("/learning-items", response_model=list[LearningItemOut])
async def list_learning_items(
    difficulty_level: str | None = Query(default=None),
    topic_tag: str | None = Query(default=None),
    _: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[LearningItem]:
    """List learning items optionally filtered by difficulty_level and topic_tag."""
    stmt = select(LearningItem).order_by(LearningItem.created_at.asc())
    if difficulty_level is not None:
        stmt = stmt.where(LearningItem.difficulty_level == difficulty_level)
    if topic_tag is not None:
        stmt = stmt.where(LearningItem.topic_tag == topic_tag)
    res = await db.execute(stmt)
    return list(res.scalars().all())


@router.get("/assignments", response_model=list[AssignmentOut])
async def list_assignments(
    skill_type: SkillType | None = Query(default=None),
    _: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[Assignment]:
    """List assignments optionally filtered by skill_type."""
    stmt = select(Assignment).order_by(Assignment.created_at.desc())
    if skill_type is not None:
        stmt = stmt.where(Assignment.skill_type == skill_type)
    res = await db.execute(stmt)
    return list(res.scalars().all())
