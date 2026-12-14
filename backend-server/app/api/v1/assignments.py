from fastapi import APIRouter, Depends, Query
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db
from app.core.deps import get_current_user
from app.models.enums import SkillType
from app.models.models import Assignment, User
from app.schemas.assignment import AssignmentOut

router = APIRouter(tags=["Assignments"])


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
