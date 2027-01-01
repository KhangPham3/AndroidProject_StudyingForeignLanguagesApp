"""API endpoints for pure-Python database backup/restore and Excel/CSV reporting."""

from __future__ import annotations

import json
from datetime import datetime, timezone
from typing import Literal

from fastapi import APIRouter, Depends, File, HTTPException, Query, UploadFile, status
from fastapi.responses import Response
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db
from app.core.deps import require_roles
from app.models.enums import SkillType, SubmissionStatus, UserRole
from app.models.models import User
from app.services.backup_export_service import (
    export_database_json,
    export_database_sql,
    export_report_csv,
    export_report_excel,
    restore_database_json,
)

MAX_BACKUP_UPLOAD_BYTES = 20 * 1024 * 1024  # 20 MB

router = APIRouter(prefix="/admin", tags=["Backup & Reports"])


def _timestamp() -> str:
    return datetime.now(timezone.utc).strftime("%Y%m%d_%H%M%S")


@router.get("/backup/download")
async def download_backup(
    export_format: Literal["json", "sql"] = Query(default="json", alias="format"),
    current_user: User = Depends(require_roles(UserRole.ADMIN)),
    db: AsyncSession = Depends(get_db),
) -> Response:
    """Download a full 8-table database backup as JSON or PostgreSQL SQL (ADMIN only)."""
    ts = _timestamp()
    exported_by = current_user.username or current_user.email
    if export_format == "sql":
        sql_text = await export_database_sql(db=db, exported_by=exported_by)
        filename = f"ailang_backup_{ts}.sql"
        return Response(
            content=sql_text.encode("utf-8"),
            media_type="application/sql; charset=utf-8",
            headers={"Content-Disposition": f'attachment; filename="{filename}"'},
        )

    backup_dict = await export_database_json(db=db, exported_by=exported_by)
    filename = f"ailang_backup_{ts}.json"
    return Response(
        content=json.dumps(backup_dict, ensure_ascii=False, indent=2).encode("utf-8"),
        media_type="application/json; charset=utf-8",
        headers={"Content-Disposition": f'attachment; filename="{filename}"'},
    )


def _reject_json_constant(token: str) -> None:
    raise ValueError(f"Giá trị số JSON không hợp lệ: {token}")


@router.post("/backup/restore")
async def restore_backup(
    file: UploadFile = File(...),
    _: User = Depends(require_roles(UserRole.ADMIN)),
    db: AsyncSession = Depends(get_db),
) -> dict:
    """Atomically restore all 8 tables from an uploaded JSON backup file (ADMIN only)."""
    raw_bytes = await file.read(MAX_BACKUP_UPLOAD_BYTES + 1)
    if len(raw_bytes) > MAX_BACKUP_UPLOAD_BYTES:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail="Dung lượng file sao lưu vượt quá giới hạn 20 MB.",
        )
    if not raw_bytes:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="File sao lưu trống.",
        )
    try:
        payload = json.loads(raw_bytes.decode("utf-8"), parse_constant=_reject_json_constant)
    except (UnicodeDecodeError, json.JSONDecodeError, ValueError) as exc:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"File backup JSON không hợp lệ: {exc}",
        ) from exc

    return await restore_database_json(db=db, payload=payload)


@router.get("/reports/export")
async def export_reports(
    export_format: Literal["xlsx", "csv"] = Query(default="xlsx", alias="format"),
    report_type: Literal["all", "submissions", "learners"] = Query(default="all"),
    skill_type: SkillType | None = Query(default=None),
    submission_status: SubmissionStatus | None = Query(default=None, alias="status"),
    _: User = Depends(require_roles(UserRole.LECTURER)),
    db: AsyncSession = Depends(get_db),
) -> Response:
    """Export Excel (3-sheet workbook) or UTF-8-SIG CSV reports (ADMIN & LECTURER)."""
    ts = _timestamp()
    if export_format == "csv":
        csv_bytes = await export_report_csv(
            db=db,
            report_type=report_type,
            skill_type=skill_type,
            status_filter=submission_status,
        )
        filename = f"ailang_report_{report_type}_{ts}.csv"
        return Response(
            content=csv_bytes,
            media_type="text/csv; charset=utf-8",
            headers={"Content-Disposition": f'attachment; filename="{filename}"'},
        )

    xlsx_bytes = await export_report_excel(
        db=db,
        skill_type=skill_type,
        status_filter=submission_status,
    )
    filename = f"ailang_report_{report_type}_{ts}.xlsx"
    return Response(
        content=xlsx_bytes,
        media_type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        headers={"Content-Disposition": f'attachment; filename="{filename}"'},
    )
