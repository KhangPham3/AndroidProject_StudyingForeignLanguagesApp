from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db
from app.core.deps import get_current_user, require_roles
from app.core.rate_limit import rate_limit
from app.models.enums import UserRole
from app.models.models import User
from app.schemas.placement import (
    PlacementAdjustRequest,
    PlacementAdminRecordOut,
    PlacementQuestionOut,
    PlacementResultOut,
    PlacementSubmitRequest,
)
from app.services.placement_service import (
    adjust_placement_result,
    get_latest_placement_for_user,
    get_placement_questions,
    grade_and_persist_placement,
    list_all_placement_results,
)

router = APIRouter(tags=["Placement Test & Level Classification"])


@router.get("/placement/test", response_model=list[PlacementQuestionOut])
async def fetch_placement_test(_: User = Depends(get_current_user)) -> list[PlacementQuestionOut]:
    """Return the CEFR A1-C2 4-skill placement test questions."""
    return get_placement_questions()


@router.post(
    "/placement/submit",
    response_model=PlacementResultOut,
    dependencies=[Depends(rate_limit("placement_submit", limit=15, window_seconds=60))],
)
async def submit_placement_test(
    payload: PlacementSubmitRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> PlacementResultOut:
    """Grade placement test, classify CEFR level via AI weighted scoring, and recommend assignments."""
    return await grade_and_persist_placement(db=db, user=current_user, answers=payload.answers)


@router.get("/placement/me", response_model=PlacementResultOut)
async def fetch_my_latest_placement(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> PlacementResultOut:
    """Return the authenticated learner's latest placement result and suggested assignments."""
    result = await get_latest_placement_for_user(db=db, user=current_user)
    if result is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="No placement test completed yet",
        )
    return result


@router.get("/admin/placement-results", response_model=list[PlacementAdminRecordOut])
async def list_placement_results_admin(
    limit: int = Query(default=100, ge=1, le=500),
    offset: int = Query(default=0, ge=0),
    _: User = Depends(require_roles(UserRole.LECTURER)),
    db: AsyncSession = Depends(get_db),
) -> list[PlacementAdminRecordOut]:
    """List learner placement test results for LECTURER or ADMIN review and adjustment."""
    return await list_all_placement_results(db=db, limit=limit, offset=offset)


@router.put("/admin/placement-results/{submission_id}/adjust", response_model=PlacementAdminRecordOut)
async def adjust_placement_result_admin(
    submission_id: UUID,
    payload: PlacementAdjustRequest,
    current_user: User = Depends(require_roles(UserRole.LECTURER)),
    db: AsyncSession = Depends(get_db),
) -> PlacementAdminRecordOut:
    """Allow LECTURER or ADMIN to adjust learner CEFR level and recommended assignments."""
    return await adjust_placement_result(
        db=db,
        submission_id=submission_id,
        reviewer=current_user,
        payload=payload,
    )
