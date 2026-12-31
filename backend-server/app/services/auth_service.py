import json
import logging
import secrets
import threading
import time
from typing import Any

from fastapi import HTTPException, status
from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import get_settings
from app.core.security import hash_password
from app.models.models import User

logger = logging.getLogger(__name__)

OTP_TTL_SECONDS = 300
COOLDOWN_TTL_SECONDS = 30
MAX_OTP_ATTEMPTS = 5


class _InMemoryRedisFallback:
    """Thread-safe TTL-aware Redis subset fallback for local/unit environments without Redis."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._store: dict[str, tuple[str, float]] = {}

    def _purge_expired(self, key: str) -> None:
        entry = self._store.get(key)
        if entry is not None and entry[1] <= time.monotonic():
            del self._store[key]

    def get(self, key: str) -> str | None:
        with self._lock:
            self._purge_expired(key)
            entry = self._store.get(key)
            return entry[0] if entry is not None else None

    def set(self, key: str, value: str, ex: int | None = None, nx: bool = False) -> bool:
        with self._lock:
            self._purge_expired(key)
            if nx and key in self._store:
                return False
            expires_at = time.monotonic() + (ex if ex is not None else 3600)
            self._store[key] = (value, expires_at)
            return True

    def setex(self, key: str, time_seconds: int, value: str) -> bool:
        return self.set(key, value, ex=time_seconds, nx=False)

    def delete(self, key: str) -> int:
        with self._lock:
            self._purge_expired(key)
            if key in self._store:
                del self._store[key]
                return 1
            return 0

    def ttl(self, key: str) -> int:
        with self._lock:
            self._purge_expired(key)
            entry = self._store.get(key)
            if entry is None:
                return -2
            remaining = int(entry[1] - time.monotonic())
            return remaining if remaining > 0 else 0


_redis_override: Any = None
_redis_client: Any = None
_redis_init_attempted = False
_fallback_store = _InMemoryRedisFallback()


def set_otp_redis_override(client: Any) -> None:
    """Inject a mock/fake Redis client for automated tests."""
    global _redis_override
    _redis_override = client


def clear_otp_redis_override() -> None:
    """Remove test Redis override."""
    global _redis_override
    _redis_override = None


def get_otp_redis() -> Any:
    """Return Redis client for OTP storage, falling back cleanly if Redis is unreachable."""
    global _redis_client, _redis_init_attempted
    if _redis_override is not None:
        return _redis_override
    if _redis_client is not None:
        return _redis_client
    if not _redis_init_attempted:
        _redis_init_attempted = True
        try:
            import redis

            settings = get_settings()
            client = redis.from_url(
                settings.REDIS_URL,
                decode_responses=True,
                socket_connect_timeout=1.0,
                socket_timeout=1.0,
            )
            client.ping()
            _redis_client = client
            return _redis_client
        except Exception as exc:
            logger.warning("Redis OTP store unavailable (%s); falling back to in-memory store.", exc)
            _redis_client = None
    return _fallback_store


async def request_password_reset(db: AsyncSession, email: str) -> tuple[str, str]:
    """Verify email exists and is active, enforce 30s resend cooldown, and store 6-digit OTP in Redis.

    Raises HTTP 404 when unregistered, HTTP 403 when disabled, and HTTP 429 within cooldown.
    """
    norm_email = email.strip().lower()
    res = await db.execute(select(User).where(func.lower(User.email) == norm_email))
    user = res.scalar_one_or_none()
    if user is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Email này chưa được đăng ký trong hệ thống.",
        )
    if not user.is_active:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Tài khoản gắn với email này đã bị vô hiệu hóa.",
        )

    r = get_otp_redis()
    cooldown_key = f"pwd_reset_cooldown:{norm_email}"

    acquired = r.set(cooldown_key, "1", ex=COOLDOWN_TTL_SECONDS, nx=True)
    if not acquired:
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="Bạn vừa yêu cầu mã OTP. Vui lòng đợi 30 giây trước khi gửi lại.",
        )

    otp = f"{secrets.randbelow(1000000):06d}"
    otp_key = f"pwd_reset:{norm_email}"
    payload = json.dumps({"otp": otp, "attempts": 0})
    r.setex(otp_key, OTP_TTL_SECONDS, payload)
    return otp, norm_email


async def verify_reset_otp(email: str, otp: str) -> None:
    """Validate 6-digit OTP in Redis without consuming it so step 3 can reset the password."""
    norm_email = email.strip().lower()
    r = get_otp_redis()
    otp_key = f"pwd_reset:{norm_email}"

    raw = r.get(otp_key)
    if not raw:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Mã OTP không tồn tại hoặc đã hết hạn. Vui lòng yêu cầu mã mới.",
        )

    try:
        data = json.loads(raw)
        stored_otp = str(data.get("otp", ""))
        attempts = int(data.get("attempts", 0))
    except Exception:
        r.delete(otp_key)
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Mã OTP không hợp lệ. Vui lòng yêu cầu mã mới.",
        )

    remaining_ttl = r.ttl(otp_key)
    ttl_to_keep = remaining_ttl if isinstance(remaining_ttl, int) and remaining_ttl > 0 else OTP_TTL_SECONDS

    if not secrets.compare_digest(stored_otp, otp.strip()):
        attempts += 1
        if attempts >= MAX_OTP_ATTEMPTS:
            r.delete(otp_key)
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Bạn đã nhập sai mã OTP quá số lần cho phép (5 lần). Vui lòng yêu cầu mã mới.",
            )
        r.setex(otp_key, ttl_to_keep, json.dumps({"otp": stored_otp, "attempts": attempts}))
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Mã OTP không chính xác. Bạn còn {MAX_OTP_ATTEMPTS - attempts} lần thử.",
        )

    r.setex(
        otp_key,
        ttl_to_keep,
        json.dumps({"otp": stored_otp, "attempts": attempts, "verified": True}),
    )


async def reset_password_with_otp(
    db: AsyncSession,
    email: str,
    otp: str,
    new_password: str,
) -> None:
    """Validate OTP in Redis, enforce max 5 wrong attempts, and update Bcrypt password_hash."""
    norm_email = email.strip().lower()
    r = get_otp_redis()
    otp_key = f"pwd_reset:{norm_email}"

    raw = r.get(otp_key)
    if not raw:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Mã OTP không tồn tại hoặc đã hết hạn. Vui lòng yêu cầu mã mới.",
        )

    try:
        data = json.loads(raw)
        stored_otp = str(data.get("otp", ""))
        attempts = int(data.get("attempts", 0))
    except Exception:
        r.delete(otp_key)
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Mã OTP không hợp lệ. Vui lòng yêu cầu mã mới.",
        )

    if not secrets.compare_digest(stored_otp, otp.strip()):
        attempts += 1
        if attempts >= MAX_OTP_ATTEMPTS:
            r.delete(otp_key)
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Bạn đã nhập sai mã OTP quá số lần cho phép (5 lần). Vui lòng yêu cầu mã mới.",
            )
        remaining_ttl = r.ttl(otp_key)
        ttl_to_keep = remaining_ttl if isinstance(remaining_ttl, int) and remaining_ttl > 0 else OTP_TTL_SECONDS
        r.setex(otp_key, ttl_to_keep, json.dumps({"otp": stored_otp, "attempts": attempts}))
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Mã OTP không chính xác. Bạn còn {MAX_OTP_ATTEMPTS - attempts} lần thử.",
        )

    res = await db.execute(
        select(User).where(
            func.lower(User.email) == norm_email,
            User.is_active.is_(True),
        )
    )
    user = res.scalar_one_or_none()
    if user is None:
        r.delete(otp_key)
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Tài khoản không tồn tại hoặc đã bị vô hiệu hóa.",
        )

    user.password_hash = hash_password(new_password)
    await db.commit()
    r.delete(otp_key)
