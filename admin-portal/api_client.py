import os
import time
from typing import Any
from urllib.parse import urlparse

import httpx
import streamlit as st

DEFAULT_API_BASE = os.getenv("API_BASE_URL", "http://localhost:8000/api/v1")


def validate_api_base_url(raw_url: str) -> str | None:
    """Allow only valid http/https backend base URLs with a non-empty host."""
    cleaned = (raw_url or "").strip().rstrip("/")
    parsed = urlparse(cleaned)
    if parsed.scheme not in ("http", "https") or not parsed.netloc:
        return None
    return cleaned


def get_api_base() -> str:
    return st.session_state.get("api_base_url", DEFAULT_API_BASE).rstrip("/")


def get_health_url(api_base: str | None = None) -> str:
    """Derive FastAPI root /health URL from the configured /api/v1 base URL."""
    base = (api_base or get_api_base()).strip().rstrip("/")
    if base.endswith("/api/v1"):
        base = base[: -len("/api/v1")]
    return f"{base}/health"


@st.cache_data(ttl=15, show_spinner=False)
def check_backend_health(api_base: str) -> tuple[bool, str]:
    """Lightweight cached healthcheck (no auth token, safe across sessions)."""
    url = get_health_url(api_base)
    try:
        with httpx.Client(timeout=2.5) as client:
            resp = client.get(url, headers={"Bypass-Tunnel-Reminder": "true"})
        if resp.status_code == 200:
            data = safe_json(resp, default={})
            if isinstance(data, dict):
                mock_flag = str(data.get("mock_ai", "")).lower()
                if mock_flag == "false":
                    return True, "Real AI"
                if mock_flag == "true":
                    return True, "Mock AI"
            return True, "Online"
        return False, f"HTTP {resp.status_code}"
    except (httpx.RequestError, httpx.InvalidURL, ValueError):
        return False, "Mất kết nối"


def auth_headers() -> dict[str, str]:
    token = st.session_state.get("access_token", "")
    return {"Authorization": f"Bearer {token}"} if token else {}


def invalidate_api_cache() -> None:
    """Clear session-scoped GET response cache so mutations reflect fresh DB data."""
    st.session_state.pop("_api_get_cache", None)


def safe_json(resp: httpx.Response | None, default: Any = None) -> Any:
    """Safely parse JSON response body without crashing on HTML/proxy/empty replies."""
    if resp is None:
        return default
    try:
        return resp.json()
    except (ValueError, TypeError):
        return default


def extract_api_error(resp: httpx.Response | None, fallback: str = "") -> str:
    """Format FastAPI error details (both string and Pydantic list[dict]) cleanly."""
    if resp is None:
        return fallback or "Không thể kết nối tới Backend API."
    body = safe_json(resp, default=None)
    if isinstance(body, dict) and "detail" in body:
        detail = body["detail"]
        if isinstance(detail, str):
            return detail
        if isinstance(detail, list) and detail:
            first = detail[0]
            if isinstance(first, dict):
                return str(first.get("msg") or fallback or resp.text)
            return str(first)
    return fallback or resp.text[:240] or f"Lỗi HTTP ({resp.status_code})."


def api_request(
    method: str,
    path: str,
    json: dict[str, Any] | None = None,
    params: dict[str, Any] | None = None,
    files: Any = None,
    timeout: float = 15.0,
    with_auth: bool = True,
) -> httpx.Response:
    url = f"{get_api_base()}{path}"
    headers = {"Bypass-Tunnel-Reminder": "true"}
    if with_auth:
        headers.update(auth_headers())
    with httpx.Client(timeout=timeout) as client:
        resp = client.request(method, url, json=json, params=params, files=files, headers=headers)
    if with_auth and resp.status_code == 401:
        st.session_state.pop("access_token", None)
        st.session_state.pop("user", None)
        st.session_state.pop("portal_dl_store", None)
        invalidate_api_cache()
        st.session_state["auth_expired"] = True
        st.rerun()
    if method.upper() in ("POST", "PUT", "PATCH", "DELETE") and 200 <= resp.status_code < 300:
        invalidate_api_cache()
    return resp


def safe_api_request(
    method: str,
    path: str,
    json: dict[str, Any] | None = None,
    params: dict[str, Any] | None = None,
    files: Any = None,
    timeout: float = 15.0,
    with_auth: bool = True,
) -> httpx.Response | None:
    try:
        return api_request(
            method,
            path,
            json=json,
            params=params,
            files=files,
            timeout=timeout,
            with_auth=with_auth,
        )
    except httpx.TimeoutException:
        st.error(
            f"Yêu cầu tới Backend API ({get_api_base()}) quá thời gian chờ ({timeout:.0f}s). "
            "Vui lòng kiểm tra dịch vụ Backend hoặc thử lại."
        )
        return None
    except (httpx.RequestError, httpx.InvalidURL, ValueError) as exc:
        st.error(f"Không thể kết nối tới Backend API ({get_api_base()}): {exc}")
        return None


def cached_api_get(
    path: str,
    params: dict[str, Any] | None = None,
    ttl: float = 15.0,
    timeout: float = 15.0,
) -> tuple[int, Any] | None:
    """Session-scoped GET cache keyed by (user_id, api_base, path, sorted_params).

    Never shared across users; automatically invalidated on any mutating request.
    Returns (status_code, parsed_json_or_detail) or None on network error.
    """
    user = st.session_state.get("user") or {}
    user_id = str(user.get("user_id") or "")
    sorted_params = tuple(sorted((str(k), str(v)) for k, v in (params or {}).items()))
    cache_key = (user_id, get_api_base(), path, sorted_params)

    cache: dict[Any, tuple[float, int, Any]] = st.session_state.get("_api_get_cache") or {}
    now = time.monotonic()
    hit = cache.get(cache_key)
    if hit is not None:
        expires_at, status_code, payload = hit
        if now < expires_at:
            return status_code, payload

    resp = safe_api_request("GET", path, params=params, timeout=timeout, with_auth=True)
    if resp is None:
        return None
    if resp.status_code == 200:
        payload = safe_json(resp, default=None)
        cache = dict(st.session_state.get("_api_get_cache") or {})
        cache[cache_key] = (now + ttl, resp.status_code, payload)
        st.session_state["_api_get_cache"] = cache
        return resp.status_code, payload
    return resp.status_code, extract_api_error(resp, f"Lỗi HTTP ({resp.status_code}).")


def require_lecturer_session() -> dict[str, Any]:
    if st.session_state.pop("auth_expired", False):
        st.warning("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại tại trang chủ.")
        if st.button("← Quay về trang Đăng nhập", key="req_auth_expired_back"):
            st.session_state["active_page"] = "overview"
            st.query_params["page"] = "overview"
            st.rerun()
        st.stop()
    user = st.session_state.get("user")
    if not isinstance(user, dict) or not st.session_state.get("access_token"):
        st.warning("Vui lòng đăng nhập tại trang chủ trước khi thao tác.")
        if st.button("← Quay về trang Đăng nhập", key="req_auth_missing_back"):
            st.session_state["active_page"] = "overview"
            st.query_params["page"] = "overview"
            st.rerun()
        st.stop()
    if user.get("role") not in ("LECTURER", "ADMIN"):
        st.error("403 — Tài khoản không có quyền Giảng viên hoặc Quản trị viên.")
        if st.button("← Quay về trang Đăng nhập", key="req_auth_role_back"):
            st.session_state["active_page"] = "overview"
            st.query_params["page"] = "overview"
            st.rerun()
        st.stop()
    return user
