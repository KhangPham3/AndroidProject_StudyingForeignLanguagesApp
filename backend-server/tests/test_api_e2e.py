from datetime import datetime, timezone
import math
import struct
import uuid

import pytest
from httpx import AsyncClient

from app.core.security import hash_password
from app.models.enums import UserRole
from app.models.models import LearningItem, User


def _sine_pcm_chunk_30ms() -> bytes:
    return b"".join(
        struct.pack("<h", int(12000 * math.sin(2.0 * math.pi * 440.0 * i / 16000.0)))
        for i in range(480)
    )


async def _seed_user(session_maker, email: str, role: UserRole, password: str = "Secret123!") -> User:
    async with session_maker() as db:
        uname = email.split("@", 1)[0].lower()
        user = User(
            username=uname,
            email=email,
            password_hash=hash_password(password),
            full_name=f"Test {role.value}",
            role=role,
            current_level="B1",
            target_level="B2",
            occupation="STUDENT",
            learning_goal="IELTS_TOEIC",
            is_active=True,
        )
        db.add(user)
        await db.commit()
        await db.refresh(user)
        return user


async def _seed_learning_item(session_maker, text: str = "I think this is great", ipa: str = "/aɪ θɪŋk ðɪs ɪz ɡreɪt/") -> LearningItem:
    async with session_maker() as db:
        item = LearningItem(
            content_text=text,
            ipa_transcription=ipa,
            difficulty_level="A2",
            topic_tag="daily_conversation",
        )
        db.add(item)
        await db.commit()
        await db.refresh(item)
        return item


async def _login(client: AsyncClient, identifier: str, password: str = "Secret123!") -> dict:
    resp = await client.post("/api/v1/auth/login", json={"username": identifier, "password": password})
    assert resp.status_code == 200, resp.text
    return resp.json()


@pytest.mark.asyncio
async def test_auth_register_login_fcm_and_rbac(client: AsyncClient):
    reg = await client.post(
        "/api/v1/auth/register",
        json={
            "username": "khang_dnc",
            "email": "learner1@dnc.edu.vn",
            "password": "Password123!",
            "full_name": "Nguyen Van A",
            "current_level": "A2",
        },
    )
    assert reg.status_code == 201
    assert reg.json()["role"] == "LEARNER"
    assert reg.json()["username"] == "khang_dnc"

    # Duplicate username returns 409
    dup_user = await client.post(
        "/api/v1/auth/register",
        json={
            "username": "khang_dnc",
            "email": "other@dnc.edu.vn",
            "password": "Password123!",
            "full_name": "Dup User",
        },
    )
    assert dup_user.status_code == 409

    # Duplicate email returns 409
    dup_email = await client.post(
        "/api/v1/auth/register",
        json={
            "username": "another_user",
            "email": "learner1@dnc.edu.vn",
            "password": "Password123!",
            "full_name": "Duplicate",
        },
    )
    assert dup_email.status_code == 409

    # Login by username (primary)
    login_data = await _login(client, "khang_dnc", "Password123!")
    token = login_data["access_token"]
    headers = {"Authorization": f"Bearer {token}"}

    # Login by email (fallback) also succeeds
    login_email = await _login(client, "learner1@dnc.edu.vn", "Password123!")
    assert login_email["user"]["username"] == "khang_dnc"

    me_resp = await client.get("/api/v1/auth/me", headers=headers)
    assert me_resp.status_code == 200
    assert me_resp.json()["email"] == "learner1@dnc.edu.vn"
    assert me_resp.json()["username"] == "khang_dnc"

    # Learner cannot change their own full_name (Admin only)
    blocked_name = await client.put(
        "/api/v1/users/profile",
        headers=headers,
        json={"full_name": "Nguyen Van An"},
    )
    assert blocked_name.status_code == 403

    # Update profile with birth_date (auto-age) & multi-select target_levels / learning_goals
    prof_resp = await client.put(
        "/api/v1/users/profile",
        headers=headers,
        json={
            "birth_date": "2005-06-15",
            "gender": "MALE",
            "occupation": "STUDENT",
            "target_levels": ["B2", "C1"],
            "learning_goals": ["IELTS_TOEIC", "COMMUNICATION"],
        },
    )
    assert prof_resp.status_code == 200
    assert prof_resp.json()["full_name"] == "Nguyen Van A"
    assert prof_resp.json()["occupation"] == "STUDENT"
    assert prof_resp.json()["birth_date"] == "2005-06-15"
    assert prof_resp.json()["age"] == 21
    assert prof_resp.json()["target_levels"] == ["B2", "C1"]
    assert prof_resp.json()["learning_goals"] == ["IELTS_TOEIC", "COMMUNICATION"]

    rec_resp = await client.get("/api/v1/users/recommendations", headers=headers)
    assert rec_resp.status_code == 200
    assert rec_resp.json()["current_level"] == "A2"
    assert rec_resp.json()["target_levels"] == ["B2", "C1"]
    assert rec_resp.json()["learning_goals"] == ["IELTS_TOEIC", "COMMUNICATION"]
    assert rec_resp.json()["target_gap_steps"] == 3
    assert "ai_roadmap_summary" in rec_resp.json()

    fcm_resp = await client.put(
        "/api/v1/users/fcm-token",
        headers=headers,
        json={"fcm_token": "fcm-device-token-abc"},
    )
    assert fcm_resp.status_code == 200
    assert fcm_resp.json()["fcm_token"] == "fcm-device-token-abc"

    # Learner forbidden on lecturer/admin endpoints
    forbidden = await client.get("/api/v1/admin/users", headers=headers)
    assert forbidden.status_code == 403


@pytest.mark.asyncio
async def test_fsrs_daily_plan_review_and_idempotent_sync(client: AsyncClient, test_env):
    _, session_maker = test_env
    await _seed_user(session_maker, "student@dnc.edu.vn", UserRole.LEARNER)
    item = await _seed_learning_item(session_maker)
    login_data = await _login(client, "student@dnc.edu.vn")
    headers = {"Authorization": f"Bearer {login_data['access_token']}"}

    # Unseen card appears in daily plan
    plan_resp = await client.get("/api/v1/study/daily-plan", headers=headers)
    assert plan_resp.status_code == 200
    assert len(plan_resp.json()) == 1
    assert plan_resp.json()[0]["item"]["item_id"] == str(item.item_id)

    # Review card with Good (3)
    rev_resp = await client.post(
        "/api/v1/study/review",
        headers=headers,
        json={"item_id": str(item.item_id), "rating": 3},
    )
    assert rev_resp.status_code == 200
    rev_data = rev_resp.json()
    assert len(rev_data["fsrs_weights"]) == 21
    assert rev_data["stability"] > 0

    # Due date is now in the future -> daily plan should be empty
    plan_after = await client.get("/api/v1/study/daily-plan", headers=headers)
    assert plan_after.status_code == 200
    assert len(plan_after.json()) == 0

    # Idempotent batch sync
    log_id = str(uuid.uuid4())
    batch_payload = {
        "review_logs": [
            {
                "log_id": log_id,
                "item_id": str(item.item_id),
                "rating": 4,
                "elapsed_days": 1.0,
                "reviewed_at": datetime.now(timezone.utc).isoformat(),
            }
        ],
        "submissions": [],
    }
    sync1 = await client.post("/api/v1/sync/batch", headers=headers, json=batch_payload)
    assert sync1.status_code == 200
    assert log_id in sync1.json()["synced_log_ids"]
    stability_after_first = sync1.json()["updated_states"][0]["stability"]

    sync2 = await client.post("/api/v1/sync/batch", headers=headers, json=batch_payload)
    assert sync2.status_code == 200
    assert log_id in sync2.json()["synced_log_ids"]
    assert sync2.json()["updated_states"][0]["stability"] == stability_after_first


@pytest.mark.asyncio
async def test_assignments_submission_202_and_cograding_flow(client: AsyncClient, test_env):
    _, session_maker = test_env
    await _seed_user(session_maker, "lecturer@dnc.edu.vn", UserRole.LECTURER)
    await _seed_user(session_maker, "admin@dnc.edu.vn", UserRole.ADMIN)
    await _seed_user(session_maker, "learner@dnc.edu.vn", UserRole.LEARNER)

    lec_headers = {"Authorization": f"Bearer {(await _login(client, 'lecturer@dnc.edu.vn'))['access_token']}"}
    adm_headers = {"Authorization": f"Bearer {(await _login(client, 'admin@dnc.edu.vn'))['access_token']}"}
    lrn_headers = {"Authorization": f"Bearer {(await _login(client, 'learner@dnc.edu.vn'))['access_token']}"}

    # Lecturer cannot access ADMIN-only users list, ADMIN can
    assert (await client.get("/api/v1/admin/users", headers=lec_headers)).status_code == 403
    assert (await client.get("/api/v1/admin/users", headers=adm_headers)).status_code == 200

    # Lecturer creates Writing & Reading assignments
    w_resp = await client.post(
        "/api/v1/admin/assignments",
        headers=lec_headers,
        json={
            "skill_type": "WRITING",
            "title": "Essay: AI in Education",
            "content_prompt": "Write a short paragraph on how AI helps language learners.",
            "reference_answers": {"topic": "AI helps personalized language learning."},
        },
    )
    assert w_resp.status_code == 201
    w_id = w_resp.json()["assignment_id"]

    r_resp = await client.post(
        "/api/v1/admin/assignments",
        headers=lec_headers,
        json={
            "skill_type": "READING",
            "title": "Gap-fill: Pronunciation",
            "content_prompt": "Complete the word: 'pronunciation'",
            "reference_answers": {"accepted_answers": ["pronunciation"]},
        },
    )
    assert r_resp.status_code == 201
    r_id = r_resp.json()["assignment_id"]

    # Filter assignments
    list_writing = await client.get("/api/v1/assignments?skill_type=WRITING", headers=lrn_headers)
    assert list_writing.status_code == 200
    assert len(list_writing.json()) == 1

    # Submit Writing (returns 202 Accepted; eager Celery grades to AI_PROCESSED)
    sub_w = await client.post(
        "/api/v1/submissions",
        headers=lrn_headers,
        json={
            "assignment_id": w_id,
            "student_answer": "Artificial intelligence personalizes vocabulary review and helps students correct teh pronunciation quickly.",
        },
    )
    assert sub_w.status_code == 202
    sub_w_id = sub_w.json()["submission_id"]

    # Submit Reading with 1-char typo -> RapidFuzz >= 90% -> 100.0
    sub_r = await client.post(
        "/api/v1/submissions",
        headers=lrn_headers,
        json={"assignment_id": r_id, "student_answer": "pronunciaton"},
    )
    assert sub_r.status_code == 202

    # Lecturer inspects AI_PROCESSED queue
    queue_resp = await client.get("/api/v1/admin/submissions?status=AI_PROCESSED", headers=lec_headers)
    assert queue_resp.status_code == 200
    queue = queue_resp.json()
    assert len(queue) == 2

    reading_sub = next(s for s in queue if s["assignment_id"] == r_id)
    assert reading_sub["ai_score"] == 100.0

    writing_sub = next(s for s in queue if s["assignment_id"] == w_id)
    assert writing_sub["ai_score"] is not None

    # Lecturer approves Writing submission
    approve_resp = await client.put(
        f"/api/v1/admin/submissions/{sub_w_id}/approve",
        headers=lec_headers,
        json={"lecturer_score": 80.0, "lecturer_feedback": "Good idea, fix spelling 'teh' -> 'the'."},
    )
    assert approve_resp.status_code == 200
    approved = approve_resp.json()
    assert approved["status"] == "ADMIN_APPROVED"
    assert approved["final_score"] == 80.0
    assert approved["inter_rater_agreement"] == pytest.approx(abs(writing_sub["ai_score"] - 80.0), abs=0.05)

    # Agreement analytics
    analytics = await client.get("/api/v1/admin/analytics/agreement", headers=lec_headers)
    assert analytics.status_code == 200
    assert analytics.json()["total_approved"] == 1

    # Learner views own submissions
    my_subs = await client.get("/api/v1/submissions/me", headers=lrn_headers)
    assert my_subs.status_code == 200
    assert len(my_subs.json()) == 2


@pytest.mark.asyncio
async def test_learning_items_crud_and_offline_submission_sync(client: AsyncClient, test_env):
    _, session_maker = test_env
    await _seed_user(session_maker, "lec_items@dnc.edu.vn", UserRole.LECTURER)
    await _seed_user(session_maker, "lrn_items@dnc.edu.vn", UserRole.LEARNER)

    lec_headers = {"Authorization": f"Bearer {(await _login(client, 'lec_items@dnc.edu.vn'))['access_token']}"}
    lrn_headers = {"Authorization": f"Bearer {(await _login(client, 'lrn_items@dnc.edu.vn'))['access_token']}"}

    # Learner forbidden to create learning items
    assert (
        await client.post(
            "/api/v1/admin/learning-items",
            headers=lrn_headers,
            json={"content_text": "Test", "ipa_transcription": "/tɛst/"},
        )
    ).status_code == 403

    # Lecturer creates, updates, lists, and deletes a learning item
    create_item = await client.post(
        "/api/v1/admin/learning-items",
        headers=lec_headers,
        json={
            "content_text": "Weather forecast",
            "ipa_transcription": "/ˈwɛðər ˈfɔrkæst/",
            "difficulty_level": "A2",
            "topic_tag": "weather",
        },
    )
    assert create_item.status_code == 201
    item_id = create_item.json()["item_id"]

    upd_item = await client.put(
        f"/api/v1/admin/learning-items/{item_id}",
        headers=lec_headers,
        json={"difficulty_level": "B1"},
    )
    assert upd_item.status_code == 200
    assert upd_item.json()["difficulty_level"] == "B1"

    list_items = await client.get("/api/v1/learning-items?difficulty_level=B1", headers=lrn_headers)
    assert list_items.status_code == 200
    assert len(list_items.json()) == 1

    # Offline draft submission synced via /sync/batch triggers grading task
    assign_resp = await client.post(
        "/api/v1/admin/assignments",
        headers=lec_headers,
        json={
            "skill_type": "READING",
            "title": "Offline Reading Sync",
            "content_prompt": "Type: weather",
            "reference_answers": {"accepted_answers": ["weather"]},
        },
    )
    assert assign_resp.status_code == 201
    assign_id = assign_resp.json()["assignment_id"]

    offline_sub_id = str(uuid.uuid4())
    sync_resp = await client.post(
        "/api/v1/sync/batch",
        headers=lrn_headers,
        json={
            "review_logs": [],
            "submissions": [
                {
                    "submission_id": offline_sub_id,
                    "assignment_id": assign_id,
                    "student_answer": "weather",
                    "submitted_at": datetime.now(timezone.utc).isoformat(),
                }
            ],
        },
    )
    assert sync_resp.status_code == 200
    assert offline_sub_id in sync_resp.json()["synced_submission_ids"]

    my_subs = await client.get("/api/v1/submissions/me", headers=lrn_headers)
    assert my_subs.status_code == 200
    synced_sub = next(s for s in my_subs.json() if s["submission_id"] == offline_sub_id)
    assert synced_sub["status"] == "AI_PROCESSED"
    assert synced_sub["ai_score"] == 100.0

    del_item = await client.delete(f"/api/v1/admin/learning-items/{item_id}", headers=lec_headers)
    assert del_item.status_code == 204


@pytest.mark.asyncio
async def test_speech_websocket_realtime(test_env, sync_test_client):
    _, session_maker = test_env
    await _seed_user(session_maker, "speaker@dnc.edu.vn", UserRole.LEARNER)
    item = await _seed_learning_item(session_maker, text="I think this weather is wonderful.", ipa="/aɪ θɪŋk ðɪs ˈwɛðər ɪz ˈwʌndərfəl/")

    login = sync_test_client.post(
        "/api/v1/auth/login",
        json={"email": "speaker@dnc.edu.vn", "password": "Secret123!"},
    )
    assert login.status_code == 200
    token = login.json()["access_token"]

    # Stream active 30ms PCM sine chunks (960 bytes each) + END_OF_STREAM
    chunk_30ms = _sine_pcm_chunk_30ms()
    with sync_test_client.websocket_connect(f"/ws/v1/speech/assess/{item.item_id}?token={token}") as ws:
        ws.send_bytes(chunk_30ms)
        partial_msg = ws.receive_json()
        assert partial_msg["type"] == "partial"

        ws.send_bytes(chunk_30ms)
        ws.send_json({"action": "END_OF_STREAM"})
        final_msg = ws.receive_json()

        assert final_msg["type"] == "final"
        assert "scores" in final_msg
        assert final_msg["scores"]["overall"] > 0
        assert "transcript" in final_msg
        assert "feedback_note" in final_msg
        colors = {p["color"] for p in final_msg["phonemes"]}
        assert {"GREEN", "YELLOW", "RED"}.issubset(colors)
        assert final_msg["next_due_date"] is not None

    # Stream pure silence -> MUST return 0.0 score
    silent_chunk = b"\x00" * 960
    with sync_test_client.websocket_connect(f"/ws/v1/speech/assess/{item.item_id}?token={token}") as ws:
        ws.send_bytes(silent_chunk)
        _ = ws.receive_json()
        ws.send_bytes(silent_chunk)
        ws.send_json({"action": "END_OF_STREAM"})
        final_silent = ws.receive_json()
        assert final_silent["type"] == "final"
        assert final_silent["scores"]["overall"] == 0.0
        assert final_silent["scores"]["completeness"] == 0.0
        assert final_silent["transcript"] == ""


@pytest.mark.asyncio
async def test_speaking_assignment_websocket_creates_cograding_submission(client: AsyncClient, test_env, sync_test_client):
    _, session_maker = test_env
    await _seed_user(session_maker, "lec_speak@dnc.edu.vn", UserRole.LECTURER)
    await _seed_user(session_maker, "lrn_speak@dnc.edu.vn", UserRole.LEARNER)

    lec_headers = {"Authorization": f"Bearer {(await _login(client, 'lec_speak@dnc.edu.vn'))['access_token']}"}
    lrn_token = sync_test_client.post(
        "/api/v1/auth/login",
        json={"email": "lrn_speak@dnc.edu.vn", "password": "Secret123!"},
    ).json()["access_token"]
    lrn_headers = {"Authorization": f"Bearer {lrn_token}"}

    assign_resp = await client.post(
        "/api/v1/admin/assignments",
        headers=lec_headers,
        json={
            "skill_type": "SPEAKING",
            "title": "Speaking: Dental Fricatives",
            "content_prompt": "Read aloud: I think this weather is wonderful.",
            "reference_answers": {"expected_text": "I think this weather is wonderful."},
        },
    )
    assert assign_resp.status_code == 201
    assign_id = assign_resp.json()["assignment_id"]

    chunk_30ms = _sine_pcm_chunk_30ms()
    with sync_test_client.websocket_connect(f"/ws/v1/speech/assess-assignment/{assign_id}?token={lrn_token}") as ws:
        ws.send_bytes(chunk_30ms)
        partial_msg = ws.receive_json()
        assert partial_msg["type"] == "partial"

        ws.send_bytes(chunk_30ms)
        ws.send_json({"action": "END_OF_STREAM"})
        final_msg = ws.receive_json()

        assert final_msg["type"] == "final"
        assert final_msg["submission_id"]
        assert final_msg["assessment_id"]
        assert final_msg["next_due_date"] is None
        sub_id = final_msg["submission_id"]

    my_subs = await client.get("/api/v1/submissions/me", headers=lrn_headers)
    assert my_subs.status_code == 200
    matched_me = next(s for s in my_subs.json() if s["submission_id"] == sub_id)
    assert matched_me["status"] == "AI_PROCESSED"
    assert matched_me["ai_feedback"]["method"] == "speech_gop"

    queue_resp = await client.get("/api/v1/admin/submissions?status=AI_PROCESSED", headers=lec_headers)
    assert queue_resp.status_code == 200
    assert any(s["submission_id"] == sub_id and s["ai_feedback"]["method"] == "speech_gop" for s in queue_resp.json())
