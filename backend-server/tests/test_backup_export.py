import io
import json
import uuid
from datetime import date, datetime, timezone

import openpyxl
import pytest
from httpx import AsyncClient
from sqlalchemy import select

from app.core.security import hash_password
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
from app.services.backup_export_service import TABLE_ORDER


async def _seed_full_dataset(session_maker):
    """Seed all 8 tables so backup/restore and report exports cover every entity."""
    async with session_maker() as db:
        admin_hash = hash_password("AdminPass@1")
        lecturer_hash = hash_password("LecturerPass@1")
        learner_hash = hash_password("LearnerPass@1")

        admin = User(
            username="bak_admin",
            email="bak_admin@example.com",
            password_hash=admin_hash,
            full_name="Backup Admin",
            birth_date=date(1990, 1, 15),
            role=UserRole.ADMIN,
            current_level="C2",
            fcm_token="SECRET_ADMIN_FCM_TOKEN_123",
            is_active=True,
        )
        lecturer = User(
            username="bak_lecturer",
            email="bak_lecturer@example.com",
            password_hash=lecturer_hash,
            full_name="Dr. Backup Lecturer",
            role=UserRole.LECTURER,
            current_level="C2",
            fcm_token="SECRET_LECTURER_FCM_TOKEN_456",
            is_active=True,
        )
        learner = User(
            username="bak_learner",
            email="bak_learner@example.com",
            password_hash=learner_hash,
            full_name="Nguyễn Văn Học Viên",
            birth_date=date(2004, 5, 20),
            role=UserRole.LEARNER,
            current_level="B1",
            fcm_token="SECRET_LEARNER_FCM_TOKEN_789",
            is_active=True,
        )
        db.add_all([admin, lecturer, learner])
        await db.flush()

        item = LearningItem(
            content_text="Think about it",
            ipa_transcription="/θɪŋk əˈbaʊt ɪt/",
            difficulty_level="B1",
            topic_tag="daily",
        )
        db.add(item)
        await db.flush()

        asg_writing = Assignment(
            created_by=lecturer.user_id,
            skill_type=SkillType.WRITING,
            title="Bài viết về AI",
            content_prompt="Write about AI in education.",
            reference_answers={"topic": "AI helps learning", "difficulty_level": "B1"},
        )
        asg_speaking = Assignment(
            created_by=lecturer.user_id,
            skill_type=SkillType.SPEAKING,
            title="Luyện đọc âm /θ/",
            content_prompt="Think about it.",
            reference_answers={"expected_text": "Think about it", "difficulty_level": "B1"},
        )
        db.add_all([asg_writing, asg_speaking])
        await db.flush()

        state = UserMemoryState(
            user_id=learner.user_id,
            item_id=item.item_id,
            difficulty=5.2,
            stability=3.4,
            retrievability=0.92,
            due_date=datetime.now(timezone.utc),
            fsrs_weights=[0.21] * 21,
        )
        db.add(state)
        await db.flush()

        rlog = ReviewLog(
            state_id=state.state_id,
            user_id=learner.user_id,
            rating=3,
            elapsed_days=1.5,
            reviewed_at=datetime.now(timezone.utc),
        )
        db.add(rlog)

        sub_w = Submission(
            user_id=learner.user_id,
            assignment_id=asg_writing.assignment_id,
            student_answer="AI helps students practice English every day.",
            ai_score=84.0,
            ai_feedback={"note": "Good coherence", "grammar_issues": []},
            lecturer_score=88.0,
            lecturer_feedback="Bài viết tốt!",
            reviewed_by=lecturer.user_id,
            final_score=88.0,
            status=SubmissionStatus.ADMIN_APPROVED,
            inter_rater_agreement=4.0,
            approved_at=datetime.now(timezone.utc),
        )
        sub_s = Submission(
            user_id=learner.user_id,
            assignment_id=asg_speaking.assignment_id,
            student_answer="Think about it",
            ai_score=76.5,
            ai_feedback={"method": "speech_gop", "quote": "it's fine"},
            status=SubmissionStatus.AI_PROCESSED,
        )
        db.add_all([sub_w, sub_s])
        await db.flush()

        assessment = SpeechAssessment(
            submission_id=sub_s.submission_id,
            user_id=learner.user_id,
            item_id=item.item_id,
            accuracy_score=78.0,
            fluency_score=75.0,
            completeness_score=80.0,
            prosody_score=73.0,
            overall_score=76.5,
        )
        db.add(assessment)
        await db.flush()

        diag = PhonemeDiagnostic(
            assessment_id=assessment.assessment_id,
            word_text="Think",
            expected_phoneme="θ",
            actual_phoneme="t",
            gop_score=-1.8,
            start_ts=0.05,
            end_ts=0.18,
            is_error=True,
        )
        db.add(diag)
        await db.commit()

        return {
            "admin_hash": admin_hash,
            "lecturer_hash": lecturer_hash,
            "learner_hash": learner_hash,
            "secrets": [
                admin_hash,
                lecturer_hash,
                learner_hash,
                "SECRET_ADMIN_FCM_TOKEN_123",
                "SECRET_LECTURER_FCM_TOKEN_456",
                "SECRET_LEARNER_FCM_TOKEN_789",
            ],
            "expected_counts": {
                "users": 3,
                "learning_items": 1,
                "assignments": 2,
                "user_memory_states": 1,
                "review_logs": 1,
                "submissions": 2,
                "speech_assessments": 1,
                "phoneme_diagnostics": 1,
            },
        }


async def _login_headers(client: AsyncClient, username: str, password: str) -> dict[str, str]:
    resp = await client.post("/api/v1/auth/login", json={"username": username, "password": password})
    assert resp.status_code == 200, resp.text
    return {"Authorization": f"Bearer {resp.json()['access_token']}"}


@pytest.mark.asyncio
async def test_backup_export_rbac(test_env, client: AsyncClient):
    _, session_maker = test_env
    await _seed_full_dataset(session_maker)

    admin_h = await _login_headers(client, "bak_admin", "AdminPass@1")
    lec_h = await _login_headers(client, "bak_lecturer", "LecturerPass@1")
    lrn_h = await _login_headers(client, "bak_learner", "LearnerPass@1")

    dummy_file = {"file": ("backup.json", b"{}", "application/json")}

    # LEARNER -> 403 on everything
    assert (await client.get("/api/v1/admin/backup/download?format=json", headers=lrn_h)).status_code == 403
    assert (await client.get("/api/v1/admin/backup/download?format=sql", headers=lrn_h)).status_code == 403
    assert (await client.post("/api/v1/admin/backup/restore", headers=lrn_h, files=dummy_file)).status_code == 403
    assert (await client.get("/api/v1/admin/reports/export?format=xlsx", headers=lrn_h)).status_code == 403
    assert (await client.get("/api/v1/admin/reports/export?format=csv", headers=lrn_h)).status_code == 403

    # LECTURER -> 403 on backup/restore, 200 on reports
    assert (await client.get("/api/v1/admin/backup/download?format=json", headers=lec_h)).status_code == 403
    assert (await client.get("/api/v1/admin/backup/download?format=sql", headers=lec_h)).status_code == 403
    assert (await client.post("/api/v1/admin/backup/restore", headers=lec_h, files=dummy_file)).status_code == 403
    assert (await client.get("/api/v1/admin/reports/export?format=xlsx", headers=lec_h)).status_code == 200
    assert (await client.get("/api/v1/admin/reports/export?format=csv&report_type=submissions", headers=lec_h)).status_code == 200

    # ADMIN -> 200 on all downloads & reports
    assert (await client.get("/api/v1/admin/backup/download?format=json", headers=admin_h)).status_code == 200
    assert (await client.get("/api/v1/admin/backup/download?format=sql", headers=admin_h)).status_code == 200
    assert (await client.get("/api/v1/admin/reports/export?format=xlsx", headers=admin_h)).status_code == 200


@pytest.mark.asyncio
async def test_backup_json_sql_and_reports_content(test_env, client: AsyncClient):
    _, session_maker = test_env
    seeded = await _seed_full_dataset(session_maker)
    admin_h = await _login_headers(client, "bak_admin", "AdminPass@1")

    # 1. JSON backup
    json_resp = await client.get("/api/v1/admin/backup/download?format=json", headers=admin_h)
    assert json_resp.status_code == 200
    assert "attachment; filename=\"ailang_backup_" in json_resp.headers["content-disposition"]
    backup_data = json_resp.json()
    assert set(backup_data["tables"].keys()) == set(TABLE_ORDER)
    assert backup_data["metadata"]["table_counts"] == seeded["expected_counts"]
    assert backup_data["metadata"]["exported_by"] == "bak_admin"

    # 2. SQL backup
    sql_resp = await client.get("/api/v1/admin/backup/download?format=sql", headers=admin_h)
    assert sql_resp.status_code == 200
    assert ".sql" in sql_resp.headers["content-disposition"]
    sql_text = sql_resp.text
    assert "BEGIN;" in sql_text
    assert "COMMIT;" in sql_text
    assert (
        "TRUNCATE TABLE phoneme_diagnostics, speech_assessments, submissions, "
        "review_logs, user_memory_states, assignments, learning_items, users "
        "RESTART IDENTITY CASCADE;"
    ) in sql_text
    assert "::jsonb" in sql_text
    for tbl in TABLE_ORDER:
        assert f"INSERT INTO {tbl} (" in sql_text

    # 3. Excel report (3 sheets, no password_hash or fcm_token leaked)
    xlsx_resp = await client.get("/api/v1/admin/reports/export?format=xlsx&report_type=all", headers=admin_h)
    assert xlsx_resp.status_code == 200
    wb = openpyxl.load_workbook(io.BytesIO(xlsx_resp.content))
    assert wb.sheetnames == ["Tong_Quan_He_Thong", "Chi_Tiet_Bai_Nop", "Tien_Do_Hoc_Vien"]
    assert wb["Chi_Tiet_Bai_Nop"].max_row == 3  # header + 2 submissions
    assert wb["Tien_Do_Hoc_Vien"].max_row == 2  # header + 1 learner

    for sheet_name in wb.sheetnames:
        ws = wb[sheet_name]
        for row in ws.iter_rows(values_only=True):
            joined = " ".join("" if v is None else str(v) for v in row)
            assert "password_hash" not in joined
            assert "fcm_token" not in joined
            for secret_val in seeded["secrets"]:
                assert secret_val not in joined

    # 4. CSV report (UTF-8 BOM, filtered submissions, learners)
    csv_sub_resp = await client.get(
        "/api/v1/admin/reports/export?format=csv&report_type=submissions&skill_type=WRITING&status=ADMIN_APPROVED",
        headers=admin_h,
    )
    assert csv_sub_resp.status_code == 200
    assert csv_sub_resp.content.startswith(b"\xef\xbb\xbf")
    csv_sub_text = csv_sub_resp.content.decode("utf-8-sig")
    assert "Bài viết về AI" in csv_sub_text
    assert "Luyện đọc âm" not in csv_sub_text
    assert "password_hash" not in csv_sub_text
    assert "fcm_token" not in csv_sub_text

    csv_lrn_resp = await client.get(
        "/api/v1/admin/reports/export?format=csv&report_type=learners",
        headers=admin_h,
    )
    assert csv_lrn_resp.status_code == 200
    assert csv_lrn_resp.content.startswith(b"\xef\xbb\xbf")
    csv_lrn_text = csv_lrn_resp.content.decode("utf-8-sig")
    assert "Nguyễn Văn Học Viên" in csv_lrn_text
    assert "password_hash" not in csv_lrn_text


@pytest.mark.asyncio
async def test_restore_invalid_rolls_back_and_valid_round_trip(test_env, client: AsyncClient):
    _, session_maker = test_env
    seeded = await _seed_full_dataset(session_maker)
    admin_h = await _login_headers(client, "bak_admin", "AdminPass@1")

    # Export clean snapshot
    backup_bytes = (await client.get("/api/v1/admin/backup/download?format=json", headers=admin_h)).content
    backup_obj = json.loads(backup_bytes.decode("utf-8"))

    # 1. Invalid JSON syntax -> 400
    bad_json = await client.post(
        "/api/v1/admin/backup/restore",
        headers=admin_h,
        files={"file": ("bad.json", b"{not-valid-json", "application/json")},
    )
    assert bad_json.status_code == 400

    # 2. Unknown table -> 422, DB preserved
    bad_table_obj = {"metadata": {}, "tables": {**backup_obj["tables"], "evil_table": []}}
    bad_table = await client.post(
        "/api/v1/admin/backup/restore",
        headers=admin_h,
        files={"file": ("bad_tbl.json", json.dumps(bad_table_obj).encode("utf-8"), "application/json")},
    )
    assert bad_table.status_code == 422

    # 3. Malformed UUID row -> 422, DB preserved
    corrupt_obj = json.loads(backup_bytes.decode("utf-8"))
    corrupt_obj["tables"]["users"][0]["user_id"] = "not-a-valid-uuid"
    bad_uuid = await client.post(
        "/api/v1/admin/backup/restore",
        headers=admin_h,
        files={"file": ("bad_uuid.json", json.dumps(corrupt_obj).encode("utf-8"), "application/json")},
    )
    assert bad_uuid.status_code == 422

    async with session_maker() as db:
        users_after_fail = list((await db.execute(select(User))).scalars().all())
        assert len(users_after_fail) == 3

    # 4. Mutate DB (add an extra learning item), then restore snapshot -> exact original counts
    async with session_maker() as db:
        db.add(
            LearningItem(
                item_id=uuid.uuid4(),
                content_text="Temporary extra card",
                ipa_transcription="/ˈɛkstrə/",
                difficulty_level="A1",
                topic_tag="temp",
            )
        )
        await db.commit()

    restore_ok = await client.post(
        "/api/v1/admin/backup/restore",
        headers=admin_h,
        files={"file": ("restore.json", backup_bytes, "application/json")},
    )
    assert restore_ok.status_code == 200, restore_ok.text
    assert restore_ok.json()["restored_counts"] == seeded["expected_counts"]

    async with session_maker() as db:
        items_restored = list((await db.execute(select(LearningItem))).scalars().all())
        assert len(items_restored) == 1
        assert items_restored[0].content_text == "Think about it"
