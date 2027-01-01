"""Pure-Python + SQLAlchemy database backup/restore (.json/.sql) and Excel/CSV reporting."""

from __future__ import annotations

import csv
import enum
import io
import json
import logging
import math
import uuid
from datetime import date, datetime, timezone
from decimal import Decimal
from typing import Any

from fastapi import HTTPException, status
from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
from openpyxl.utils import get_column_letter
from sqlalchemy import Boolean, Date, DateTime, Float, Integer, Uuid, delete, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import Base
from app.models.enums import SkillType, SubmissionStatus, UserRole
from app.models.models import (
    Assignment,
    LearningItem,
    PhonemeDiagnostic,
    ReviewLog,
    SpeechAssessment,
    Submission,
    User,
    UserMemoryState,
)
from app.services.placement_service import PLACEMENT_ASSIGNMENT_ID

# Strict FK topological order (parent tables before children)
TABLE_ORDER: list[str] = [
    "users",
    "learning_items",
    "assignments",
    "user_memory_states",
    "review_logs",
    "submissions",
    "speech_assessments",
    "phoneme_diagnostics",
]

TABLE_MODELS: dict[str, type[Base]] = {
    "users": User,
    "learning_items": LearningItem,
    "assignments": Assignment,
    "user_memory_states": UserMemoryState,
    "review_logs": ReviewLog,
    "submissions": Submission,
    "speech_assessments": SpeechAssessment,
    "phoneme_diagnostics": PhonemeDiagnostic,
}

JSONB_COLUMNS: frozenset[str] = frozenset({"fsrs_weights", "reference_answers", "ai_feedback"})

ENUM_PARSERS: dict[tuple[str, str], type[enum.Enum]] = {
    ("users", "role"): UserRole,
    ("assignments", "skill_type"): SkillType,
    ("submissions", "status"): SubmissionStatus,
}

AGREEMENT_THRESHOLD_POINTS = 15.0

SUBMISSIONS_HEADERS: list[str] = [
    "Mã bài nộp",
    "Họ tên học viên",
    "Email",
    "Tên bài tập",
    "Kỹ năng",
    "Điểm AI",
    "Điểm Giảng viên",
    "Điểm cuối",
    "Độ lệch đồng thuận",
    "Trạng thái",
    "Ngày nộp",
]

LEARNERS_HEADERS: list[str] = [
    "Họ và tên",
    "Email",
    "Trình độ CEFR",
    "Số thẻ FSRS đang học",
    "Tổng lượt ôn tập",
    "Số bài đã nộp",
    "Điểm trung bình cuối cùng",
]

OVERVIEW_HEADERS: list[str] = [
    "Chỉ số",
    "Giá trị",
    "Ghi chú",
]


def _serialize_value(val: Any) -> Any:
    if val is None:
        return None
    if isinstance(val, uuid.UUID):
        return str(val)
    if isinstance(val, enum.Enum):
        return val.value
    if isinstance(val, datetime):
        return val.isoformat()
    if isinstance(val, date):
        return val.isoformat()
    if isinstance(val, Decimal):
        return float(val)
    if isinstance(val, (dict, list, bool, int, float, str)):
        return val
    return str(val)


def _sql_literal(col_name: str, val: Any) -> str:
    if val is None:
        return "NULL"
    # Check bool before int because bool is a subclass of int in Python
    if isinstance(val, bool):
        return "TRUE" if val else "FALSE"
    if col_name in JSONB_COLUMNS or isinstance(val, (dict, list)):
        encoded = json.dumps(val, ensure_ascii=False).replace("\x00", "").replace("'", "''")
        return f"'{encoded}'::jsonb"
    if isinstance(val, (int, float, Decimal)):
        return str(val)
    if isinstance(val, enum.Enum):
        raw = str(val.value)
    elif isinstance(val, (uuid.UUID, datetime, date)):
        raw = val.isoformat() if isinstance(val, (datetime, date)) else str(val)
    else:
        raw = str(val)
    escaped = raw.replace("\x00", "").replace("'", "''")
    return f"'{escaped}'"


def _sanitize_spreadsheet_cell(value: Any) -> Any:
    """Neutralize Excel/CSV formula injection (CWE-1236) for user-controlled text."""
    if isinstance(value, str) and value and value[0] in ("=", "+", "-", "@", "\t", "\r"):
        return f"'{value}"
    return value


def _coerce_value(table_name: str, col_name: str, column: Any, raw_val: Any) -> Any:
    if raw_val is None:
        return None

    enum_cls = ENUM_PARSERS.get((table_name, col_name))
    if enum_cls is not None:
        return enum_cls(raw_val)

    if col_name == "fsrs_weights":
        if not isinstance(raw_val, list) or not all(
            isinstance(x, (int, float)) and not isinstance(x, bool) and math.isfinite(float(x))
            for x in raw_val
        ):
            raise ValueError(f"Cột JSONB '{table_name}.{col_name}' phải là danh sách số hữu hạn.")
        return [float(x) for x in raw_val]

    if col_name in ("reference_answers", "ai_feedback"):
        if not isinstance(raw_val, dict):
            raise ValueError(f"Cột JSONB '{table_name}.{col_name}' phải là JSON object.")
        return raw_val

    col_type = column.type
    if isinstance(col_type, Uuid):
        return uuid.UUID(str(raw_val))
    if isinstance(col_type, DateTime):
        dt = datetime.fromisoformat(str(raw_val).replace("Z", "+00:00"))
        if dt.tzinfo is None:
            dt = dt.replace(tzinfo=timezone.utc)
        return dt
    if isinstance(col_type, Date):
        return date.fromisoformat(str(raw_val).strip())
    if isinstance(col_type, Boolean):
        if isinstance(raw_val, bool):
            return raw_val
        if isinstance(raw_val, str) and raw_val.strip().lower() in ("true", "false", "1", "0"):
            return raw_val.strip().lower() in ("true", "1")
        raise ValueError(f"Giá trị boolean không hợp lệ tại {table_name}.{col_name}: {raw_val!r}")
    if isinstance(col_type, Integer):
        if isinstance(raw_val, bool):
            raise ValueError(f"Giá trị integer không hợp lệ tại {table_name}.{col_name}: {raw_val!r}")
        return int(raw_val)
    if isinstance(col_type, Float):
        if isinstance(raw_val, bool):
            raise ValueError(f"Giá trị float không hợp lệ tại {table_name}.{col_name}: {raw_val!r}")
        val = float(raw_val)
        if not math.isfinite(val):
            raise ValueError(f"Giá trị float không hữu hạn tại {table_name}.{col_name}.")
        return val
    return raw_val


def _coerce_row(table_name: str, model: type[Base], raw_row: Any) -> dict[str, Any]:
    if not isinstance(raw_row, dict):
        raise ValueError(f"Mỗi bản ghi trong bảng '{table_name}' phải là JSON object.")

    valid_columns = model.__table__.columns
    coerced: dict[str, Any] = {}
    for col_name, raw_val in raw_row.items():
        if col_name not in valid_columns:
            raise ValueError(f"Cột không hợp lệ '{col_name}' trong bảng '{table_name}'.")
        coerced[col_name] = _coerce_value(table_name, col_name, valid_columns[col_name], raw_val)
    return coerced


async def export_database_json(db: AsyncSession, exported_by: str) -> dict[str, Any]:
    """Export all 8 tables in FK topological order as a JSON-serializable dict."""
    tables_payload: dict[str, list[dict[str, Any]]] = {}
    table_counts: dict[str, int] = {}

    for table_name in TABLE_ORDER:
        model = TABLE_MODELS[table_name]
        col_names = [col.name for col in model.__table__.columns]
        res = await db.execute(select(model))
        rows: list[dict[str, Any]] = []
        for obj in res.scalars().all():
            rows.append({name: _serialize_value(getattr(obj, name)) for name in col_names})
        tables_payload[table_name] = rows
        table_counts[table_name] = len(rows)

    return {
        "metadata": {
            "exported_at": datetime.now(timezone.utc).isoformat(),
            "exported_by": exported_by,
            "version": "1.0",
            "table_counts": table_counts,
        },
        "tables": tables_payload,
    }


async def export_database_sql(db: AsyncSession, exported_by: str) -> str:
    """Generate a self-contained PostgreSQL SQL backup script without pg_dump."""
    exported_at = datetime.now(timezone.utc).isoformat()
    reverse_tables = ", ".join(reversed(TABLE_ORDER))
    lines: list[str] = [
        "-- English For Everyone — Pure-Python PostgreSQL Backup",
        f"-- Exported at: {exported_at}",
        f"-- Exported by: {exported_by}",
        f"-- Tables ({len(TABLE_ORDER)}): {', '.join(TABLE_ORDER)}",
        "",
        "BEGIN;",
        f"TRUNCATE TABLE {reverse_tables} RESTART IDENTITY CASCADE;",
        "",
    ]

    for table_name in TABLE_ORDER:
        model = TABLE_MODELS[table_name]
        col_names = [col.name for col in model.__table__.columns]
        cols_sql = ", ".join(col_names)
        res = await db.execute(select(model))
        records = list(res.scalars().all())
        lines.append(f"-- Table: {table_name} ({len(records)} rows)")
        for obj in records:
            vals_sql = ", ".join(_sql_literal(name, getattr(obj, name)) for name in col_names)
            lines.append(f"INSERT INTO {table_name} ({cols_sql}) VALUES ({vals_sql});")
        lines.append("")

    lines.append("COMMIT;")
    lines.append("")
    return "\n".join(lines)


async def restore_database_json(db: AsyncSession, payload: Any) -> dict[str, Any]:
    """Validate and atomically restore all 8 tables from a JSON backup inside one transaction."""
    if not isinstance(payload, dict) or not isinstance(payload.get("tables"), dict):
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="Cấu trúc JSON không hợp lệ: thiếu đối tượng 'tables'.",
        )

    raw_tables: dict[str, Any] = payload["tables"]
    expected_set = set(TABLE_ORDER)
    actual_set = set(raw_tables.keys())

    unknown_tables = sorted(actual_set - expected_set)
    if unknown_tables:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail=f"Phát hiện bảng không nằm trong whitelist: {', '.join(unknown_tables)}.",
        )

    missing_tables = [t for t in TABLE_ORDER if t not in raw_tables]
    if missing_tables:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail=f"Thiếu bảng bắt buộc trong file backup: {', '.join(missing_tables)}.",
        )

    # Pre-validate & coerce every row across all 8 tables BEFORE touching live data
    coerced_tables: dict[str, list[dict[str, Any]]] = {}
    try:
        for table_name in TABLE_ORDER:
            raw_rows = raw_tables[table_name]
            if not isinstance(raw_rows, list):
                raise ValueError(f"Dữ liệu bảng '{table_name}' phải là danh sách JSON.")
            model = TABLE_MODELS[table_name]
            coerced_tables[table_name] = [
                _coerce_row(table_name, model, raw_row) for raw_row in raw_rows
            ]
    except Exception as exc:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail=f"Dữ liệu backup không hợp lệ: {exc}",
        ) from exc

    restored_counts: dict[str, int] = {}
    try:
        # Delete in reverse FK order to satisfy RESTRICT constraints (e.g. assignments.created_by)
        for table_name in reversed(TABLE_ORDER):
            await db.execute(delete(TABLE_MODELS[table_name]))
        await db.flush()

        # Insert in forward FK order
        for table_name in TABLE_ORDER:
            model = TABLE_MODELS[table_name]
            rows = coerced_tables[table_name]
            for row_dict in rows:
                db.add(model(**row_dict))
            await db.flush()
            restored_counts[table_name] = len(rows)

        await db.commit()
    except Exception as exc:
        await db.rollback()
        logging.getLogger(__name__).exception("Database restore failed and rolled back: %s", type(exc).__name__)
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="Dữ liệu sao lưu không hợp lệ hoặc vi phạm ràng buộc dữ liệu. Đã hoàn tác toàn bộ thay đổi.",
        ) from exc

    return {
        "status": "restored",
        "restored_at": datetime.now(timezone.utc).isoformat(),
        "restored_counts": restored_counts,
        "total_records": sum(restored_counts.values()),
    }


async def _fetch_filtered_submissions(
    db: AsyncSession,
    skill_type: SkillType | None = None,
    status_filter: SubmissionStatus | None = None,
) -> list[tuple[Submission, User, Assignment]]:
    stmt = (
        select(Submission, User, Assignment)
        .join(User, Submission.user_id == User.user_id)
        .join(Assignment, Submission.assignment_id == Assignment.assignment_id)
        .where(Submission.assignment_id != PLACEMENT_ASSIGNMENT_ID)
        .order_by(Submission.submitted_at.desc())
    )
    if skill_type is not None:
        stmt = stmt.where(Assignment.skill_type == skill_type)
    if status_filter is not None:
        stmt = stmt.where(Submission.status == status_filter)
    res = await db.execute(stmt)
    return list(res.all())


async def _build_submissions_rows(
    db: AsyncSession,
    skill_type: SkillType | None = None,
    status_filter: SubmissionStatus | None = None,
) -> tuple[list[list[Any]], list[tuple[Submission, User, Assignment]]]:
    joined = await _fetch_filtered_submissions(db, skill_type=skill_type, status_filter=status_filter)
    rows: list[list[Any]] = []
    for sub, student, assignment in joined:
        rows.append(
            [
                str(sub.submission_id),
                student.full_name,
                student.email,
                assignment.title,
                assignment.skill_type.value,
                round(float(sub.ai_score), 2) if sub.ai_score is not None else "",
                round(float(sub.lecturer_score), 2) if sub.lecturer_score is not None else "",
                round(float(sub.final_score), 2) if sub.final_score is not None else "",
                round(float(sub.inter_rater_agreement), 2) if sub.inter_rater_agreement is not None else "",
                sub.status.value,
                sub.submitted_at.isoformat() if sub.submitted_at else "",
            ]
        )
    return rows, joined


async def _build_learners_rows(db: AsyncSession) -> list[list[Any]]:
    learners_res = await db.execute(
        select(User).where(User.role == UserRole.LEARNER).order_by(User.created_at.asc())
    )
    learners = list(learners_res.scalars().all())

    mem_res = await db.execute(
        select(UserMemoryState.user_id, func.count(UserMemoryState.state_id)).group_by(UserMemoryState.user_id)
    )
    mem_counts = {uid: int(cnt) for uid, cnt in mem_res.all()}

    log_res = await db.execute(
        select(ReviewLog.user_id, func.count(ReviewLog.log_id)).group_by(ReviewLog.user_id)
    )
    log_counts = {uid: int(cnt) for uid, cnt in log_res.all()}

    sub_res = await db.execute(
        select(
            Submission.user_id,
            func.count(Submission.submission_id),
            func.avg(Submission.final_score),
        )
        .where(Submission.assignment_id != PLACEMENT_ASSIGNMENT_ID)
        .group_by(Submission.user_id)
    )
    sub_stats = {
        uid: (int(cnt), round(float(avg_final), 2) if avg_final is not None else "")
        for uid, cnt, avg_final in sub_res.all()
    }

    rows: list[list[Any]] = []
    for learner in learners:
        submitted_cnt, avg_final_score = sub_stats.get(learner.user_id, (0, ""))
        rows.append(
            [
                learner.full_name,
                learner.email,
                learner.current_level,
                mem_counts.get(learner.user_id, 0),
                log_counts.get(learner.user_id, 0),
                submitted_cnt,
                avg_final_score,
            ]
        )
    return rows


async def _build_overview_rows(
    db: AsyncSession,
    joined_submissions: list[tuple[Submission, User, Assignment]],
    skill_type: SkillType | None = None,
    status_filter: SubmissionStatus | None = None,
) -> list[list[Any]]:
    learners_count_res = await db.execute(
        select(func.count(User.user_id)).where(User.role == UserRole.LEARNER)
    )
    total_learners = int(learners_count_res.scalar_one() or 0)

    subs = [sub for sub, _, _ in joined_submissions]
    total_subs = len(subs)
    approved_subs = [s for s in subs if s.status == SubmissionStatus.ADMIN_APPROVED]
    ai_scores = [float(s.ai_score) for s in subs if s.ai_score is not None]
    lecturer_scores = [float(s.lecturer_score) for s in approved_subs if s.lecturer_score is not None]

    abs_errors: list[float] = []
    within_threshold = 0
    for s in approved_subs:
        if s.ai_score is not None and s.lecturer_score is not None:
            err = abs(float(s.ai_score) - float(s.lecturer_score))
            abs_errors.append(err)
            if err <= AGREEMENT_THRESHOLD_POINTS:
                within_threshold += 1

    mae = round(sum(abs_errors) / len(abs_errors), 2) if abs_errors else 0.0
    agreement_pct = round((within_threshold / len(abs_errors)) * 100.0, 2) if abs_errors else 0.0
    avg_ai = round(sum(ai_scores) / len(ai_scores), 2) if ai_scores else ""
    avg_lecturer = round(sum(lecturer_scores) / len(lecturer_scores), 2) if lecturer_scores else ""

    filter_note = (
        f"Kỹ năng={skill_type.value if skill_type else 'Tất cả'}, "
        f"Trạng thái={status_filter.value if status_filter else 'Tất cả'}"
    )
    return [
        ["Thời điểm xuất báo cáo", datetime.now(timezone.utc).isoformat(), "UTC ISO-8601"],
        ["Bộ lọc áp dụng", filter_note, "Không bao gồm bài Placement Test"],
        ["Tổng số học viên", total_learners, "Vai trò LEARNER"],
        ["Tổng bài nộp", total_subs, "Theo bộ lọc hiện tại"],
        ["Số bài đã duyệt", len(approved_subs), "Trạng thái ADMIN_APPROVED"],
        ["Điểm AI trung bình", avg_ai, "Thang 0–100"],
        ["Điểm Giảng viên trung bình", avg_lecturer, "Thang 0–100 (bài đã duyệt)"],
        ["MAE (|AI - Giảng viên|)", mae, "Sai số tuyệt đối trung bình"],
        [
            f"Tỷ lệ đồng thuận (≤ {AGREEMENT_THRESHOLD_POINTS:.1f} điểm)",
            f"{agreement_pct:.2f}%" if abs_errors else "Chưa có dữ liệu",
            f"Dựa trên {len(abs_errors)} bài đã duyệt có đủ 2 điểm",
        ],
    ]


def _style_sheet(ws: Any, headers: list[str], rows: list[list[Any]]) -> None:
    header_fill = PatternFill(start_color="2563EB", end_color="2563EB", fill_type="solid")
    header_font = Font(bold=True, color="FFFFFF")
    header_align = Alignment(horizontal="center", vertical="center")

    ws.append(headers)
    for col_idx in range(1, len(headers) + 1):
        cell = ws.cell(row=1, column=col_idx)
        cell.font = header_font
        cell.fill = header_fill
        cell.alignment = header_align

    for row in rows:
        ws.append([_sanitize_spreadsheet_cell(cell_val) for cell_val in row])

    ws.freeze_panes = "A2"
    for col_idx, header in enumerate(headers, start=1):
        max_len = len(str(header))
        for row_idx in range(2, len(rows) + 2):
            val = ws.cell(row=row_idx, column=col_idx).value
            if val is not None:
                max_len = max(max_len, len(str(val)))
        ws.column_dimensions[get_column_letter(col_idx)].width = min(max(max_len + 3, 12), 48)


async def export_report_csv(
    db: AsyncSession,
    report_type: str = "submissions",
    skill_type: SkillType | None = None,
    status_filter: SubmissionStatus | None = None,
) -> bytes:
    """Export submissions or learner progress as UTF-8 with BOM CSV for Microsoft Excel."""
    buf = io.StringIO()
    writer = csv.writer(buf)
    if report_type == "learners":
        writer.writerow(LEARNERS_HEADERS)
        for row in await _build_learners_rows(db):
            writer.writerow([_sanitize_spreadsheet_cell(c) for c in row])
    else:
        sub_rows, _ = await _build_submissions_rows(db, skill_type=skill_type, status_filter=status_filter)
        writer.writerow(SUBMISSIONS_HEADERS)
        for row in sub_rows:
            writer.writerow([_sanitize_spreadsheet_cell(c) for c in row])
    return buf.getvalue().encode("utf-8-sig")


async def export_report_excel(
    db: AsyncSession,
    skill_type: SkillType | None = None,
    status_filter: SubmissionStatus | None = None,
) -> bytes:
    """Export a formatted 3-sheet Excel (.xlsx) workbook."""
    sub_rows, joined_subs = await _build_submissions_rows(db, skill_type=skill_type, status_filter=status_filter)
    learner_rows = await _build_learners_rows(db)
    overview_rows = await _build_overview_rows(
        db,
        joined_submissions=joined_subs,
        skill_type=skill_type,
        status_filter=status_filter,
    )

    wb = Workbook()
    ws_overview = wb.active
    ws_overview.title = "Tong_Quan_He_Thong"
    _style_sheet(ws_overview, OVERVIEW_HEADERS, overview_rows)

    ws_subs = wb.create_sheet(title="Chi_Tiet_Bai_Nop")
    _style_sheet(ws_subs, SUBMISSIONS_HEADERS, sub_rows)

    ws_learners = wb.create_sheet(title="Tien_Do_Hoc_Vien")
    _style_sheet(ws_learners, LEARNERS_HEADERS, learner_rows)

    out = io.BytesIO()
    wb.save(out)
    return out.getvalue()
