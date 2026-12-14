from datetime import datetime, timezone
import uuid

import pytest
from httpx import AsyncClient

from app.core.security import hash_password
from app.models.enums import UserRole
from app.models.models import LearningItem, User


async def _seed_user(session_maker, email: str, role: UserRole, password: str = "Secret123!") -> User:
    async with session_maker() as db:
        user = User(
            email=email,
            password_hash=hash_password(password),
            full_name=f"Test {role.value}",
            role=role,
            current_level="B1",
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


async def _login(client: AsyncClient, email: str, password: str = "Secret123!") -> dict:
    resp = await client.post("/api/v1/auth/login", json={"email": email, "password": password})
    assert resp.status_code == 200, resp.text
    return resp.json()


@pytest.mark.asyncio
async def test_auth_register_login_fcm_and_rbac(client: AsyncClient):
    reg = await client.post(
        "/api/v1/auth/register",
        json={
            "email": "learner1@dnc.edu.vn",
            "password": "Password123!",
            "full_name": "Nguyen Van A",
            "current_level": "A2",
        },
    )
    assert reg.status_code == 201
    assert reg.json()["role"] == "LEARNER"

    # Duplicate email returns 409
    dup = await client.post(
        "/api/v1/auth/register",
        json={
            "email": "learner1@dnc.edu.vn",
            "password": "Password123!",
            "full_name": "Duplicate",
        },
    )
    assert dup.status_code == 409

    login_data = await _login(client, "learner1@dnc.edu.vn", "Password123!")
    token = login_data["access_token"]
    headers = {"Authorization": f"Bearer {token}"}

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
async def test_speech_websocket_realtime(test_env, sync_test_client):
    _, session_maker = test_env
    await _seed_user(session_maker, "speaker@dnc.edu.vn", UserRole.LEARNER)
    item = await _seed_learning_item(session_maker, text="think thank", ipa="θ ɪ ŋ k")

    login = sync_test_client.post(
        "/api/v1/auth/login",
        json={"email": "speaker@dnc.edu.vn", "password": "Secret123!"},
    )
    assert login.status_code == 200
    token = login.json()["access_token"]

    # Stream 30ms silent PCM chunks (960 bytes each) + END_OF_STREAM
    chunk_30ms = b"\x00" * 960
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
        assert len(final_msg["phonemes"]) == 2
        assert final_msg["phonemes"][0]["color"] in ("GREEN", "YELLOW", "RED")
        assert final_msg["next_due_date"] is not None
