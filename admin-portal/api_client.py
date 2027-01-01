import os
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


def auth_headers() -> dict[str, str]:
    token = st.session_state.get("access_token", "")
    return {"Authorization": f"Bearer {token}"} if token else {}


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
        st.session_state["auth_expired"] = True
        st.rerun()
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
    except (httpx.RequestError, httpx.InvalidURL, ValueError) as exc:
        st.error(f"Không thể kết nối tới Backend API ({get_api_base()}): {exc}")
        return None


def require_lecturer_session() -> dict[str, Any]:
    if st.session_state.pop("auth_expired", False):
        st.warning("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại tại trang chủ.")
        st.stop()
    user = st.session_state.get("user")
    if not user or not st.session_state.get("access_token"):
        st.warning("Vui lòng đăng nhập tại trang chủ trước khi thao tác.")
        st.stop()
    if user.get("role") not in ("LECTURER", "ADMIN"):
        st.error("Tài khoản không có quyền Giảng viên hoặc Quản trị viên.")
        st.stop()
    return user
