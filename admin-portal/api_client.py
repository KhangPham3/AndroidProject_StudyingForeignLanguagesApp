import os
from typing import Any

import httpx
import streamlit as st

DEFAULT_API_BASE = os.getenv("API_BASE_URL", "http://localhost:8000/api/v1")


def get_api_base() -> str:
    return st.session_state.get("api_base_url", DEFAULT_API_BASE).rstrip("/")


def auth_headers() -> dict[str, str]:
    token = st.session_state.get("access_token", "")
    return {"Authorization": f"Bearer {token}"} if token else {}


def api_request(
    method: str,
    path: str,
    json: dict[str, Any] | None = None,
    params: dict[str, Any] | None = None,
    with_auth: bool = True,
) -> httpx.Response:
    url = f"{get_api_base()}{path}"
    headers = auth_headers() if with_auth else {}
    with httpx.Client(timeout=15.0) as client:
        return client.request(method, url, json=json, params=params, headers=headers)


def require_lecturer_session() -> dict[str, Any]:
    user = st.session_state.get("user")
    if not user or not st.session_state.get("access_token"):
        st.warning("Vui lòng đăng nhập tại trang chủ trước khi thao tác.")
        st.stop()
    if user.get("role") not in ("LECTURER", "ADMIN"):
        st.error("Tài khoản không có quyền Giảng viên hoặc Quản trị viên.")
        st.stop()
    return user
