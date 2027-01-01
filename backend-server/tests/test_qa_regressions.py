import uuid
from datetime import datetime, timedelta, timezone

import pytest
from httpx import AsyncClient
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.ai.nlp_pipeline import compute_calibrated_writing_score
from app.core.rate_limit import reset_rate_limit_state
from app.core.security import hash_password, verify_password
from app.models.enums import SkillType, SubmissionStatus, UserRole
from app.models.models import Assignment, LearningItem, ReviewLog, Submission, User
from app.workers.tasks import grade_submission_with_session


async def _register_and_login(client: AsyncClient, username: str, email: str, role: UserRole = UserRole.LEARNER, db_session_maker=None):
    resp = await client.post(
        "/api/v1/auth/register",
        json={
            "username": username,
            "email": email,
            "password": "Password@123",
            "full_name": f"Test {username}",
        },
    )
    assert resp.status_code == 201, resp.text
    user_id = uuid.UUID(resp.json()["user_id"])
    if role != UserRole.LEARNER and db_session_maker is not None:
        async with db_session_maker() as db:
            user = (await db.execute(select(User).where(User.user_id == user_id))).scalar_one()
            user.role = role
            await db.commit()
    login_resp = await client.post(
        "/api/v1/auth/login",
        json={"username": username, "password": "Password@123"},
    )
    assert login_resp.status_code == 200, login_resp.text
    token = login_resp.json()["access_token"]
    return user_id, {"Authorization": f"Bearer {token}"}


@pytest.mark.asyncio
async def test_qa002_password_over_72_bytes_never_500(client: AsyncClient):
    long_pw = "a" * 80
    reg_resp = await client.post(
        "/api/v1/auth/register",
        json={
            "username": "longpwuser",
            "email": "longpw@example.com",
            "password": long_pw,
            "full_name": "Long PW",
        },
    )
    assert reg_resp.status_code == 422

    # Multi-byte UTF-8 password <= 72 chars but > 72 bytes (30 chars * 3 bytes = 90 bytes)
    vi_pw = "ệ" * 30
    assert len(vi_pw) < 72
    assert len(vi_pw.encode("utf-8")) > 72
    vi_reg = await client.post(
        "/api/v1/auth/register",
        json={
            "username": "vipwuser",
            "email": "vipw@example.com",
            "password": vi_pw,
            "full_name": "VI PW",
        },
    )
    assert vi_reg.status_code == 422

    hashed = hash_password("Secret@123")
    assert verify_password("a" * 90, hashed) is False

    login_resp = await client.post(
        "/api/v1/auth/login",
        json={"username": "nonexistent", "password": "x" * 100},
    )
    assert login_resp.status_code == 401


@pytest.mark.asyncio
async def test_qa011_grading_never_overwrites_admin_approved(test_env):
    _, session_maker = test_env
    async with session_maker() as db:
        admin = User(
            username="qa_admin",
            email="qa_admin@example.com",
            password_hash=hash_password("Admin@1234"),
            full_name="QA Admin",
            role=UserRole.ADMIN,
            current_level="C2",
            is_active=True,
        )
        learner = User(
            username="qa_learner",
            email="qa_learner@example.com",
            password_hash=hash_password("Learn@1234"),
            full_name="QA Learner",
            role=UserRole.LEARNER,
            current_level="B1",
            is_active=True,
        )
        db.add_all([admin, learner])
        await db.flush()

        asg = Assignment(
            created_by=admin.user_id,
            skill_type=SkillType.WRITING,
            title="QA Essay",
            content_prompt="Write about technology.",
            reference_answers={"topic": "Technology helps education."},
        )
        db.add(asg)
        await db.flush()

        sub = Submission(
            user_id=learner.user_id,
            assignment_id=asg.assignment_id,
            student_answer="Technology improves learning outcomes significantly across schools.",
            status=SubmissionStatus.ADMIN_APPROVED,
            ai_score=None,
            lecturer_score=91.0,
            final_score=91.0,
            reviewed_by=admin.user_id,
        )
        db.add(sub)
        await db.commit()
        sub_id = sub.submission_id

    import app.workers.tasks as worker_tasks

    with worker_tasks.SyncSessionLocal() as sync_db:
        assert isinstance(sync_db, Session)
        score = grade_submission_with_session(sub_id, sync_db)
        assert score == 91.0

    async with session_maker() as db:
        refreshed = (await db.execute(select(Submission).where(Submission.submission_id == sub_id))).scalar_one()
        assert refreshed.status == SubmissionStatus.ADMIN_APPROVED
        assert refreshed.final_score == 91.0


@pytest.mark.asyncio
async def test_qa012_qa013_idempotent_submission_review_and_idor_guard(test_env, client: AsyncClient):
    _, session_maker = test_env
    u1_id, h1 = await _register_and_login(client, "user_one", "u1@example.com")
    _u2_id, h2 = await _register_and_login(client, "user_two", "u2@example.com")

    async with session_maker() as db:
        item = LearningItem(
            content_text="Hello world",
            ipa_transcription="/həˈloʊ wɜːrld/",
            difficulty_level="A1",
            topic_tag="greeting",
        )
        asg = Assignment(
            created_by=u1_id,
            skill_type=SkillType.WRITING,
            title="Test",
            content_prompt="Prompt",
            reference_answers={"topic": "Hello"},
        )
        db.add_all([item, asg])
        await db.commit()
        item_id, asg_id = item.item_id, asg.assignment_id

    client_sub_id = str(uuid.uuid4())
    r1 = await client.post(
        "/api/v1/submissions",
        headers=h1,
        json={"submission_id": client_sub_id, "assignment_id": str(asg_id), "student_answer": "Hello world essay"},
    )
    assert r1.status_code == 202
    r2 = await client.post(
        "/api/v1/submissions",
        headers=h1,
        json={"submission_id": client_sub_id, "assignment_id": str(asg_id), "student_answer": "Hello world essay"},
    )
    assert r2.status_code == 202
    assert r2.json()["submission_id"] == client_sub_id

    # Cross-user submission_id must be rejected on POST /submissions and ignored in /sync/batch
    r_idor = await client.post(
        "/api/v1/submissions",
        headers=h2,
        json={"submission_id": client_sub_id, "assignment_id": str(asg_id), "student_answer": "Steal"},
    )
    assert r_idor.status_code == 403

    client_log_id = str(uuid.uuid4())
    rv1 = await client.post(
        "/api/v1/study/review",
        headers=h1,
        json={"log_id": client_log_id, "item_id": str(item_id), "rating": 3},
    )
    assert rv1.status_code == 200
    rv2 = await client.post(
        "/api/v1/study/review",
        headers=h1,
        json={"log_id": client_log_id, "item_id": str(item_id), "rating": 3},
    )
    assert rv2.status_code == 200
    assert rv2.json()["log_id"] == client_log_id

    sync_idor = await client.post(
        "/api/v1/sync/batch",
        headers=h2,
        json={
            "review_logs": [
                {
                    "log_id": client_log_id,
                    "item_id": str(item_id),
                    "rating": 4,
                    "elapsed_days": 1.0,
                    "reviewed_at": (datetime.now(timezone.utc) - timedelta(hours=1)).isoformat(),
                }
            ],
            "submissions": [
                {
                    "submission_id": client_sub_id,
                    "assignment_id": str(asg_id),
                    "student_answer": "Cross user steal",
                    "submitted_at": datetime.now(timezone.utc).isoformat(),
                }
            ],
        },
    )
    assert sync_idor.status_code == 200
    assert client_log_id not in sync_idor.json()["synced_log_ids"]
    assert client_sub_id not in sync_idor.json()["synced_submission_ids"]


@pytest.mark.asyncio
async def test_qa018_qa027_qa019_qa036_validations_and_pagination(test_env, client: AsyncClient):
    _, session_maker = test_env
    admin_id, admin_h = await _register_and_login(
        client, "adm_qa", "adm_qa@example.com", role=UserRole.ADMIN, db_session_maker=session_maker
    )
    # QA-027: empty DB -> agreement_rate_percent must be 0.0 (not misleading 100.0)
    ag = await client.get("/api/v1/admin/analytics/agreement", headers=admin_h)
    assert ag.status_code == 200
    assert ag.json()["total_approved"] == 0
    assert ag.json()["agreement_rate_percent"] == 0.0

    # QA-019: invalid CEFR level & self-disable/demote blocked
    bad_lvl = await client.put(
        f"/api/v1/admin/users/{admin_id}",
        headers=admin_h,
        json={"current_level": "XYZ"},
    )
    assert bad_lvl.status_code == 422

    self_disable = await client.put(
        f"/api/v1/admin/users/{admin_id}",
        headers=admin_h,
        json={"is_active": False},
    )
    assert self_disable.status_code == 400

    self_demote = await client.put(
        f"/api/v1/admin/users/{admin_id}",
        headers=admin_h,
        json={"role": "LEARNER"},
    )
    assert self_demote.status_code == 400

    # QA-018: blank or overly long answer rejected; emoji-only Writing gets 0.0
    blank_sub = await client.post(
        "/api/v1/submissions",
        headers=admin_h,
        json={"assignment_id": str(uuid.uuid4()), "student_answer": "     "},
    )
    assert blank_sub.status_code == 422

    long_sub = await client.post(
        "/api/v1/submissions",
        headers=admin_h,
        json={"assignment_id": str(uuid.uuid4()), "student_answer": "a" * 16000},
    )
    assert long_sub.status_code == 422

    score_emoji, bd_emoji = compute_calibrated_writing_score("😀😀😀 !!!", 0.9, [], {})
    assert score_emoji == 0.0
    assert "non_english_warning" in bd_emoji

    # QA-036: pagination limit/offset supported
    paged = await client.get("/api/v1/admin/users?limit=1&offset=0", headers=admin_h)
    assert paged.status_code == 200
    assert len(paged.json()) == 1


@pytest.mark.asyncio
async def test_qa034_rate_limit_enforced_when_enabled(client: AsyncClient, monkeypatch: pytest.MonkeyPatch):
    monkeypatch.setenv("DISABLE_RATE_LIMIT", "false")
    reset_rate_limit_state()
    statuses: list[int] = []
    for _ in range(32):
        r = await client.post(
            "/api/v1/auth/login",
            json={"username": "nobody", "password": "wrongpassword"},
        )
        statuses.append(r.status_code)
    assert 429 in statuses


@pytest.mark.asyncio
async def test_qa021_silence_ws_does_not_create_fsrs_review(test_env, sync_test_client):
    _, session_maker = test_env
    reg = sync_test_client.post(
        "/api/v1/auth/register",
        json={
            "username": "ws_silence",
            "email": "ws_silence@example.com",
            "password": "Password@123",
            "full_name": "WS Silence",
        },
    )
    assert reg.status_code == 201
    token = sync_test_client.post(
        "/api/v1/auth/login",
        json={"username": "ws_silence", "password": "Password@123"},
    ).json()["access_token"]

    async with session_maker() as db:
        item = LearningItem(
            content_text="Silence test card",
            ipa_transcription="/ˈsaɪləns/",
            difficulty_level="A1",
            topic_tag="general",
        )
        db.add(item)
        await db.commit()
        item_id = item.item_id

    with sync_test_client.websocket_connect(f"/ws/v1/speech/assess/{item_id}?token={token}") as ws:
        ws.send_bytes(b"\x00" * 6400)
        ws.send_json({"action": "END_OF_STREAM"})
        final_msg = None
        for _ in range(10):
            msg = ws.receive_json()
            if msg.get("type") == "final":
                final_msg = msg
                break
        assert final_msg is not None
        assert final_msg["scores"]["overall"] == 0.0
        assert final_msg["next_due_date"] is None

    async with session_maker() as db:
        rows = (await db.execute(select(ReviewLog))).scalars().all()
        assert len(rows) == 0


@pytest.mark.asyncio
async def test_qa015_out_of_order_review_preserves_newer_dsr(test_env, client: AsyncClient):
    _, session_maker = test_env
    _, headers = await _register_and_login(client, "ooo_user", "ooo@example.com")
    async with session_maker() as db:
        item = LearningItem(
            content_text="Order test",
            ipa_transcription="/ˈɔːrdər/",
            difficulty_level="A1",
            topic_tag="general",
        )
        db.add(item)
        await db.commit()
        item_id = str(item.item_id)

    now = datetime.now(timezone.utc)
    r_new = await client.post(
        "/api/v1/study/review",
        headers=headers,
        json={"item_id": item_id, "rating": 4, "reviewed_at": now.isoformat()},
    )
    assert r_new.status_code == 200
    newer_stability = r_new.json()["stability"]
    newer_due = r_new.json()["due_date"]

    # Sync an older offline review (rating=1 AGAIN, 2 days earlier)
    older_log_id = str(uuid.uuid4())
    r_sync = await client.post(
        "/api/v1/sync/batch",
        headers=headers,
        json={
            "review_logs": [
                {
                    "log_id": older_log_id,
                    "item_id": item_id,
                    "rating": 1,
                    "elapsed_days": 1.0,
                    "reviewed_at": (now - timedelta(days=2)).isoformat(),
                }
            ],
            "submissions": [],
        },
    )
    assert r_sync.status_code == 200
    assert older_log_id in r_sync.json()["synced_log_ids"]
    state_after = r_sync.json()["updated_states"][0]
    assert state_after["stability"] == pytest.approx(newer_stability)
    assert state_after["due_date"][:19] == newer_due[:19]


@pytest.mark.asyncio
async def test_full_name_capitalization_and_admin_only_edit(test_env, client: AsyncClient):
    _, session_maker = test_env
    _, admin_headers = await _register_and_login(
        client, "adm_name_test", "adm_name_test@example.com", role=UserRole.ADMIN, db_session_maker=session_maker
    )

    reg = await client.post(
        "/api/v1/auth/register",
        json={
            "username": "vn_learner_name",
            "email": "vn_learner_name@example.com",
            "password": "Password@123",
            "full_name": "  nguyễn   văn  khang ",
            "current_level": "A1",
        },
    )
    assert reg.status_code == 201
    learner_data = reg.json()
    learner_id = learner_data["user_id"]
    assert learner_data["full_name"] == "Nguyễn Văn Khang"

    login = await client.post(
        "/api/v1/auth/login",
        json={"username": "vn_learner_name", "password": "Password@123"},
    )
    assert login.status_code == 200
    learner_headers = {"Authorization": f"Bearer {login.json()['access_token']}"}

    # Learner cannot change their own full_name
    blocked = await client.put(
        "/api/v1/users/profile",
        headers=learner_headers,
        json={"full_name": "ten khac"},
    )
    assert blocked.status_code == 403

    # Learner can update other profile fields without changing full_name
    allowed_omit = await client.put(
        "/api/v1/users/profile",
        headers=learner_headers,
        json={"occupation": "STUDENT", "target_levels": ["B2"]},
    )
    assert allowed_omit.status_code == 200
    assert allowed_omit.json()["full_name"] == "Nguyễn Văn Khang"

    # Learner sending unchanged full_name also succeeds
    allowed_same = await client.put(
        "/api/v1/users/profile",
        headers=learner_headers,
        json={"full_name": "nguyễn văn khang", "occupation": "STUDENT"},
    )
    assert allowed_same.status_code == 200
    assert allowed_same.json()["full_name"] == "Nguyễn Văn Khang"

    # ADMIN can update learner's full_name and it is capitalized per word
    adm_upd = await client.put(
        f"/api/v1/admin/users/{learner_id}",
        headers=admin_headers,
        json={"full_name": "trần   minh   khang"},
    )
    assert adm_upd.status_code == 200
    assert adm_upd.json()["full_name"] == "Trần Minh Khang"


@pytest.mark.asyncio
async def test_admin_create_and_edit_staff_accounts(test_env, client: AsyncClient):
    _, session_maker = test_env
    _, admin_h = await _register_and_login(
        client, "adm_creator", "adm_creator@example.com", role=UserRole.ADMIN, db_session_maker=session_maker
    )
    _, lec_h = await _register_and_login(
        client, "lec_blocked", "lec_blocked@example.com", role=UserRole.LECTURER, db_session_maker=session_maker
    )
    _, lrn_h = await _register_and_login(
        client, "lrn_blocked", "lrn_blocked@example.com", role=UserRole.LEARNER, db_session_maker=session_maker
    )

    payload_lec = {
        "username": "gv_moi_1",
        "email": "gv_moi_1@example.com",
        "password": "Password123!",
        "full_name": "  nguyễn thị  giảng viên ",
        "role": "LECTURER",
        "current_level": "C2",
        "gender": "FEMALE",
        "is_active": True,
    }
    assert (await client.post("/api/v1/admin/users", headers=lec_h, json=payload_lec)).status_code == 403
    assert (await client.post("/api/v1/admin/users", headers=lrn_h, json=payload_lec)).status_code == 403

    r_lec = await client.post("/api/v1/admin/users", headers=admin_h, json=payload_lec)
    assert r_lec.status_code == 201
    lec_created = r_lec.json()
    assert lec_created["full_name"] == "Nguyễn Thị Giảng Viên"
    assert lec_created["role"] == "LECTURER"
    assert lec_created["current_level"] == "C2"

    # Duplicate username or email -> 409
    dup_u = await client.post(
        "/api/v1/admin/users",
        headers=admin_h,
        json={**payload_lec, "email": "unique_other@example.com"},
    )
    assert dup_u.status_code == 409
    dup_e = await client.post(
        "/api/v1/admin/users",
        headers=admin_h,
        json={**payload_lec, "username": "unique_other_u"},
    )
    assert dup_e.status_code == 409

    # Create a second ADMIN account
    r_adm2 = await client.post(
        "/api/v1/admin/users",
        headers=admin_h,
        json={
            "username": "adm_moi_2",
            "email": "adm_moi_2@example.com",
            "password": "AdminPassword1!",
            "full_name": "trần quản trị",
            "role": "ADMIN",
            "current_level": "C2",
        },
    )
    assert r_adm2.status_code == 201
    adm2_id = r_adm2.json()["user_id"]
    assert r_adm2.json()["full_name"] == "Trần Quản Trị"

    # Both newly created accounts can log in
    assert (await client.post("/api/v1/auth/login", json={"username": "gv_moi_1", "password": "Password123!"})).status_code == 200
    assert (await client.post("/api/v1/auth/login", json={"username": "adm_moi_2", "password": "AdminPassword1!"})).status_code == 200

    # Admin updates LECTURER full info including username, email, level, gender, birth_date, password
    upd_lec = await client.put(
        f"/api/v1/admin/users/{lec_created['user_id']}",
        headers=admin_h,
        json={
            "full_name": "lê  thị  cập nhật",
            "username": "gv_updated_1",
            "email": "gv_updated_1@example.com",
            "current_level": "C1",
            "gender": "FEMALE",
            "birth_date": "1990-04-12",
            "password": "NewLecPassword9!",
        },
    )
    assert upd_lec.status_code == 200
    body_lec = upd_lec.json()
    assert body_lec["full_name"] == "Lê Thị Cập Nhật"
    assert body_lec["username"] == "gv_updated_1"
    assert body_lec["email"] == "gv_updated_1@example.com"
    assert body_lec["current_level"] == "C1"
    assert body_lec["birth_date"] == "1990-04-12"

    # Old password fails (401), new password succeeds (200)
    assert (await client.post("/api/v1/auth/login", json={"username": "gv_updated_1", "password": "Password123!"})).status_code == 401
    assert (await client.post("/api/v1/auth/login", json={"username": "gv_updated_1", "password": "NewLecPassword9!"})).status_code == 200

    # Admin updates another ADMIN's info
    upd_adm2 = await client.put(
        f"/api/v1/admin/users/{adm2_id}",
        headers=admin_h,
        json={"full_name": "phạm quản trị hai", "current_level": "C2"},
    )
    assert upd_adm2.status_code == 200
    assert upd_adm2.json()["full_name"] == "Phạm Quản Trị Hai"


@pytest.mark.asyncio
async def test_qa_audit_round2_backend_security_and_edge_cases(test_env, client: AsyncClient):
    """Regression coverage for QA round-2 P0/P1/P2 backend fixes."""
    _, session_maker = test_env
    adm_id, adm_h = await _register_and_login(
        client, "adm_r2", "adm_r2@example.com", role=UserRole.ADMIN, db_session_maker=session_maker
    )
    lrn_id, lrn_h = await _register_and_login(client, "lrn_r2", "lrn_r2@example.com")

    # 1. Explicit null on NOT NULL columns in Admin PUT must return 422 (never 500)
    assert (await client.put(f"/api/v1/admin/users/{lrn_id}", headers=adm_h, json={"username": None})).status_code == 422
    assert (await client.put(f"/api/v1/admin/users/{adm_id}", headers=adm_h, json={"is_active": None})).status_code == 422

    asg = await client.post(
        "/api/v1/admin/assignments",
        headers=adm_h,
        json={
            "skill_type": "WRITING",
            "title": "QA R2 Essay",
            "content_prompt": "Write about tech",
            "reference_answers": {"topic": "tech", "min_words": "", "max_words": "bad"},
        },
    )
    assert asg.status_code == 201
    asg_id = asg.json()["assignment_id"]
    assert (await client.put(f"/api/v1/admin/assignments/{asg_id}", headers=adm_h, json={"title": None})).status_code == 422

    li = await client.post(
        "/api/v1/admin/learning-items",
        headers=adm_h,
        json={"content_text": "Apple", "ipa_transcription": "/ˈæpəl/", "difficulty_level": "A1", "topic_tag": "food"},
    )
    assert li.status_code == 201
    li_id = li.json()["item_id"]
    assert (await client.put(f"/api/v1/admin/learning-items/{li_id}", headers=adm_h, json={"content_text": None})).status_code == 422

    # 2. Out-of-range birth_date on register returns 422 (never 500 CheckViolationError)
    bad_reg = await client.post(
        "/api/v1/auth/register",
        json={
            "username": "baby_user",
            "email": "baby@example.com",
            "password": "Password123!",
            "full_name": "Baby Test",
            "birth_date": "2025-01-01",
        },
    )
    assert bad_reg.status_code == 422

    # 3. Mixed naive + UTC-aware reviewed_at in /sync/batch succeeds (200) and deduplicates IDs
    dup_log_id = str(uuid.uuid4())
    naive_log_id = str(uuid.uuid4())
    sync_r = await client.post(
        "/api/v1/sync/batch",
        headers=lrn_h,
        json={
            "review_logs": [
                {"log_id": dup_log_id, "item_id": li_id, "rating": 3, "elapsed_days": 1.0, "reviewed_at": "2026-05-01T10:00:00Z"},
                {"log_id": dup_log_id, "item_id": li_id, "rating": 3, "elapsed_days": 1.0, "reviewed_at": "2026-05-01T10:00:00Z"},
                {"log_id": naive_log_id, "item_id": li_id, "rating": 4, "elapsed_days": 1.0, "reviewed_at": "2026-05-01T10:05:00"},
            ],
            "submissions": [],
        },
    )
    assert sync_r.status_code == 200
    assert len(sync_r.json()["synced_log_ids"]) == 2

    # 4. Submitting directly to PLACEMENT_ASSIGNMENT_ID is rejected (400)
    from app.services.placement_service import PLACEMENT_ASSIGNMENT_ID
    fake_pl = await client.post(
        "/api/v1/submissions",
        headers=lrn_h,
        json={"assignment_id": str(PLACEMENT_ASSIGNMENT_ID), "student_answer": "fake"},
    )
    assert fake_pl.status_code == 400

    # 5. CSV formula injection neutralization
    inj_reg = await client.post(
        "/api/v1/auth/register",
        json={
            "username": "formula_u",
            "email": "formula@example.com",
            "password": "Password123!",
            "full_name": "=HYPERLINK(\"http://evil\",\"Click\")",
        },
    )
    assert inj_reg.status_code == 201
    csv_r = await client.get("/api/v1/admin/reports/export?format=csv&report_type=learners", headers=adm_h)
    assert csv_r.status_code == 200
    csv_text = csv_r.content.decode("utf-8-sig")
    assert "'=HYPERLINK" in csv_text or "'=hyperlink" in csv_text.lower()

    # 6. Restore rejects NaN constants and invalid JSONB types without leaking SQL
    nan_payload = b'{"metadata": {}, "tables": {"users": [{"ai_score": NaN}]}}'
    nan_r = await client.post(
        "/api/v1/admin/backup/restore",
        headers=adm_h,
        files={"file": ("bad.json", nan_payload, "application/json")},
    )
    assert nan_r.status_code == 400

    bad_jsonb_payload = await client.get("/api/v1/admin/backup/download?format=json", headers=adm_h)
    assert bad_jsonb_payload.status_code == 200
    bdata = bad_jsonb_payload.json()
    bdata["tables"]["assignments"][0]["reference_answers"] = ["not-a-dict"]
    import json as _json
    bad_jb = await client.post(
        "/api/v1/admin/backup/restore",
        headers=adm_h,
        files={"file": ("bad_jb.json", _json.dumps(bdata).encode("utf-8"), "application/json")},
    )
    assert bad_jb.status_code == 422

    # 7. OTP fallback TTL check never resurrects expired key to 300s
    from app.services.auth_service import _InMemoryRedisFallback, clear_otp_redis_override, set_otp_redis_override, verify_reset_otp
    class _ZeroTtlRedis(_InMemoryRedisFallback):
        def ttl(self, key: str) -> int:
            return 0
    zfake = _ZeroTtlRedis()
    zfake.setex("pwd_reset:ttltest@example.com", 300, '{"otp":"123456","attempts":0}')
    set_otp_redis_override(zfake)
    try:
        with pytest.raises(Exception) as exc_info:
            await verify_reset_otp("ttltest@example.com", "123456")
        assert getattr(exc_info.value, "status_code", None) == 400
        assert zfake.get("pwd_reset:ttltest@example.com") is None
    finally:
        clear_otp_redis_override()

    # 8. RapidFuzz tolerates string accepted_answers & writing rubric tolerates invalid min_words/max_words
    from app.ai.nlp_pipeline import _grade_gap_fill_rapidfuzz, compute_calibrated_writing_score
    rf = _grade_gap_fill_rapidfuzz("hello", {"accepted_answers": "hello"})
    assert rf.score == 100.0
    w_score, _ = compute_calibrated_writing_score("This is a sample English sentence for testing rubric safety.", 0.8, [], {"min_words": "", "max_words": "bad"})
    assert 0.0 <= w_score <= 100.0
