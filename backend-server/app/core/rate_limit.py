import logging
import os
import threading
import time
from collections import defaultdict, deque

from fastapi import HTTPException, Request, status

from app.core.config import get_settings

logger = logging.getLogger(__name__)

_mem_lock = threading.Lock()
_mem_buckets: dict[str, deque[float]] = defaultdict(deque)
_redis_client = None
_redis_init_attempted = False


def reset_rate_limit_state() -> None:
    """Clear in-memory rate limit buckets (intended for automated tests)."""
    with _mem_lock:
        _mem_buckets.clear()


def _get_redis_client():
    global _redis_client, _redis_init_attempted
    if _redis_init_attempted:
        return _redis_client
    _redis_init_attempted = True
    try:
        import redis

        settings = get_settings()
        client = redis.from_url(settings.REDIS_URL, socket_connect_timeout=0.5, socket_timeout=0.5)
        client.ping()
        _redis_client = client
    except Exception as exc:
        logger.warning("Redis rate-limiter unavailable (%s); falling back to in-memory limiter.", exc)
        _redis_client = None
    return _redis_client


def _is_rate_limit_disabled() -> bool:
    env_flag = os.getenv("DISABLE_RATE_LIMIT")
    if env_flag is not None:
        return env_flag.strip().lower() in ("1", "true", "yes", "on")
    return bool(get_settings().DISABLE_RATE_LIMIT)


def _check_memory(key: str, limit: int, window_seconds: int) -> bool:
    now = time.monotonic()
    cutoff = now - window_seconds
    with _mem_lock:
        dq = _mem_buckets[key]
        while dq and dq[0] <= cutoff:
            dq.popleft()
        if len(dq) >= limit:
            return False
        dq.append(now)
        return True


def _check_redis(key: str, limit: int, window_seconds: int) -> bool | None:
    client = _get_redis_client()
    if client is None:
        return None
    try:
        count = client.incr(key)
        if count == 1 or client.ttl(key) == -1:
            client.expire(key, window_seconds)
        return count <= limit
    except Exception as exc:
        logger.warning("Redis rate-limit check failed (%s); using in-memory fallback.", exc)
        return None


def rate_limit(scope: str, limit: int, window_seconds: int = 60):
    """Create a FastAPI dependency enforcing a simple per-client-IP rate limit."""

    async def _dependency(request: Request) -> None:
        if _is_rate_limit_disabled():
            return
        client_host = request.client.host if request.client and request.client.host else "unknown"
        bucket_key = f"rl:{scope}:{client_host}"
        allowed = _check_redis(bucket_key, limit, window_seconds)
        if allowed is None:
            allowed = _check_memory(bucket_key, limit, window_seconds)
        if not allowed:
            raise HTTPException(
                status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                detail="Bạn đã gửi quá nhiều yêu cầu. Vui lòng thử lại sau ít phút.",
            )

    return _dependency
