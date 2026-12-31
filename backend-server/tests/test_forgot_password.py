import base64
import json
import logging
import threading
import time
from email import message_from_bytes
from email.header import decode_header
from unittest.mock import patch

import httpx
import pytest
from httpx import AsyncClient

from app.core.config import get_settings
from app.services.auth_service import clear_otp_redis_override, set_otp_redis_override
from app.services.email_service import (
    GMAIL_SEND_URL,
    GOOGLE_OAUTH_TOKEN_URL,
    reset_email_token_cache,
)


class _FakeRedis:
    """Minimal TTL-aware Redis fake for forgot-password OTP tests."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self.data: dict[str, tuple[str, float]] = {}

    def _purge(self, key: str) -> None:
        item = self.data.get(key)
        if item is not None and item[1] <= time.monotonic():
            del self.data[key]

    def get(self, key: str) -> str | None:
        with self._lock:
            self._purge(key)
            item = self.data.get(key)
            return item[0] if item is not None else None

    def set(self, key: str, value: str, ex: int | None = None, nx: bool = False) -> bool:
        with self._lock:
            self._purge(key)
            if nx and key in self.data:
                return False
            self.data[key] = (value, time.monotonic() + (ex if ex is not None else 3600))
            return True

    def setex(self, key: str, ttl: int, value: str) -> bool:
        return self.set(key, value, ex=ttl, nx=False)

    def delete(self, key: str) -> int:
        with self._lock:
            self._purge(key)
            if key in self.data:
                del self.data[key]
                return 1
            return 0

    def ttl(self, key: str) -> int:
        with self._lock:
            self._purge(key)
            item = self.data.get(key)
            if item is None:
                return -2
            rem = int(item[1] - time.monotonic())
            return rem if rem > 0 else 0


@pytest.fixture
def fake_redis():
    fake = _FakeRedis()
    set_otp_redis_override(fake)
    reset_email_token_cache()
    yield fake
    clear_otp_redis_override()
    reset_email_token_cache()


async def _register_user(client: AsyncClient, username: str, email: str, password: str) -> None:
    resp = await client.post(
        "/api/v1/auth/register",
        json={
            "username": username,
            "email": email,
            "password": password,
            "full_name": "Nguyen Van Reset",
            "current_level": "A1",
        },
    )
    assert resp.status_code == 201


def _decode_mime_header(value: str | None) -> str:
    if not value:
        return ""
    parts = decode_header(value)
    out = []
    for content, charset in parts:
        if isinstance(content, bytes):
            out.append(content.decode(charset or "utf-8"))
        else:
            out.append(content)
    return "".join(out)


@pytest.mark.asyncio
async def test_forgot_password_gmail_api_flow_and_reset(
    client: AsyncClient,
    fake_redis: _FakeRedis,
    monkeypatch: pytest.MonkeyPatch,
):
    email = "reset_user@example.com"
    old_pw = "OldPassword123!"
    new_pw = "NewPassword456!"
    await _register_user(client, "reset_user", email, old_pw)

    monkeypatch.setenv("GMAIL_CLIENT_ID", "fake-client-id")
    monkeypatch.setenv("GMAIL_CLIENT_SECRET", "fake-client-secret")
    monkeypatch.setenv("GMAIL_REFRESH_TOKEN", "fake-refresh-token")
    monkeypatch.setenv("GMAIL_SENDER_EMAIL", "noreply@example.com")
    monkeypatch.setenv("GMAIL_SENDER_NAME", "English For Everyone")
    get_settings.cache_clear()

    recorded_calls: list[tuple[str, dict]] = []
    orig_post = httpx.AsyncClient.post

    async def fake_post(self, url: str, *args, **kwargs):
        if url == GOOGLE_OAUTH_TOKEN_URL:
            recorded_calls.append((url, kwargs))
            req = httpx.Request("POST", url)
            return httpx.Response(200, json={"access_token": "mock-access-token", "expires_in": 3600}, request=req)
        if url == GMAIL_SEND_URL:
            recorded_calls.append((url, kwargs))
            assert kwargs["headers"]["Authorization"] == "Bearer mock-access-token"
            req = httpx.Request("POST", url)
            return httpx.Response(200, json={"id": "msg-123"}, request=req)
        return await orig_post(self, url, *args, **kwargs)

    with patch.object(httpx.AsyncClient, "post", new=fake_post):
        resp = await client.post("/api/v1/auth/forgot-password", json={"email": email})

    assert resp.status_code == 200
    otp_key = f"pwd_reset:{email}"
    cooldown_key = f"pwd_reset_cooldown:{email}"
    raw_stored = fake_redis.get(otp_key)
    assert raw_stored is not None
    assert fake_redis.get(cooldown_key) == "1"
    assert 250 <= fake_redis.ttl(otp_key) <= 300
    assert 10 <= fake_redis.ttl(cooldown_key) <= 30

    stored = json.loads(raw_stored)
    otp = stored["otp"]
    assert len(otp) == 6 and otp.isdigit()
    assert stored["attempts"] == 0

    # Verify both Google OAuth token and Gmail send endpoints were called with UTF-8 RFC 2047 subject
    assert [u for u, _ in recorded_calls] == [GOOGLE_OAUTH_TOKEN_URL, GMAIL_SEND_URL]
    raw_b64 = recorded_calls[1][1]["json"]["raw"]
    raw_bytes = base64.urlsafe_b64decode(raw_b64.encode("ascii"))
    mime_msg = message_from_bytes(raw_bytes)
    assert "English For Everyone" in _decode_mime_header(mime_msg["Subject"])
    assert "OTP" in _decode_mime_header(mime_msg["Subject"])
    decoded_parts = [
        part.get_payload(decode=True).decode("utf-8")
        for part in mime_msg.walk()
        if part.get_content_maintype() == "text"
    ]
    assert len(decoded_parts) == 2
    assert all(otp in body for body in decoded_parts)

    # Resending within 30s returns 429
    too_soon = await client.post("/api/v1/auth/forgot-password", json={"email": email})
    assert too_soon.status_code == 429

    # Step 2: verify-otp rejects wrong OTP (400) and accepts valid OTP (200) while keeping key for step 3
    wrong_otp = "000000" if otp != "000000" else "999999"
    bad_verify = await client.post("/api/v1/auth/verify-otp", json={"email": email, "otp": wrong_otp})
    assert bad_verify.status_code == 400
    ok_verify = await client.post("/api/v1/auth/verify-otp", json={"email": email, "otp": otp})
    assert ok_verify.status_code == 200
    assert fake_redis.get(otp_key) is not None
    assert json.loads(fake_redis.get(otp_key)).get("verified") is True

    # Step 3: Valid OTP resets password and removes Redis key
    reset_resp = await client.post(
        "/api/v1/auth/reset-password",
        json={"email": email, "otp": otp, "new_password": new_pw},
    )
    assert reset_resp.status_code == 200
    assert fake_redis.get(otp_key) is None

    # Old password fails (401), new password succeeds (200)
    old_login = await client.post("/api/v1/auth/login", json={"username": email, "password": old_pw})
    assert old_login.status_code == 401
    new_login = await client.post("/api/v1/auth/login", json={"username": email, "password": new_pw})
    assert new_login.status_code == 200


@pytest.mark.asyncio
async def test_forgot_password_fallback_logs_otp_and_nonexistent_email_is_silent(
    client: AsyncClient,
    fake_redis: _FakeRedis,
    monkeypatch: pytest.MonkeyPatch,
    caplog: pytest.LogCaptureFixture,
):
    email = "fallback_user@example.com"
    await _register_user(client, "fallback_user", email, "Password123!")

    for var in ("GMAIL_CLIENT_ID", "GMAIL_CLIENT_SECRET", "GMAIL_REFRESH_TOKEN", "GMAIL_SENDER_EMAIL"):
        monkeypatch.setenv(var, "")
    get_settings.cache_clear()

    with caplog.at_level(logging.WARNING):
        resp = await client.post("/api/v1/auth/forgot-password", json={"email": email})

    assert resp.status_code == 200
    assert "nếu email tồn tại" not in resp.json()["message"].lower()
    stored = json.loads(fake_redis.get(f"pwd_reset:{email}"))
    assert stored["otp"] in caplog.text
    assert "EMAIL FALLBACK" in caplog.text

    # Non-existent email is rejected directly at step 1 (404) and stores no OTP key
    ghost_email = "nobody_here@example.com"
    ghost_resp = await client.post("/api/v1/auth/forgot-password", json={"email": ghost_email})
    assert ghost_resp.status_code == 404
    assert fake_redis.get(f"pwd_reset:{ghost_email}") is None


@pytest.mark.asyncio
async def test_reset_password_wrong_otp_deletes_key_after_5_attempts(
    client: AsyncClient,
    fake_redis: _FakeRedis,
    monkeypatch: pytest.MonkeyPatch,
):
    email = "brute_user@example.com"
    await _register_user(client, "brute_user", email, "Password123!")

    for var in ("GMAIL_CLIENT_ID", "GMAIL_CLIENT_SECRET", "GMAIL_REFRESH_TOKEN", "GMAIL_SENDER_EMAIL"):
        monkeypatch.setenv(var, "")
    get_settings.cache_clear()

    resp = await client.post("/api/v1/auth/forgot-password", json={"email": email})
    assert resp.status_code == 200
    otp_key = f"pwd_reset:{email}"
    real_otp = json.loads(fake_redis.get(otp_key))["otp"]
    wrong_otp = "000000" if real_otp != "000000" else "999999"

    for attempt in range(1, 5):
        bad = await client.post(
            "/api/v1/auth/reset-password",
            json={"email": email, "otp": wrong_otp, "new_password": "NewPassword999!"},
        )
        assert bad.status_code == 400
        assert json.loads(fake_redis.get(otp_key))["attempts"] == attempt

    # 5th wrong attempt deletes the OTP key
    fifth = await client.post(
        "/api/v1/auth/reset-password",
        json={"email": email, "otp": wrong_otp, "new_password": "NewPassword999!"},
    )
    assert fifth.status_code == 400
    assert fake_redis.get(otp_key) is None

    # Even the original valid OTP is now rejected because key was deleted
    after = await client.post(
        "/api/v1/auth/reset-password",
        json={"email": email, "otp": real_otp, "new_password": "NewPassword999!"},
    )
    assert after.status_code == 400
