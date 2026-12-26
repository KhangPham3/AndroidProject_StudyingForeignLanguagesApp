import html

import streamlit as st

from api_client import DEFAULT_API_BASE, api_request, safe_api_request
from theme import apply_studio_theme, render_avatar_row, render_kpi_card, render_skill_badge

st.set_page_config(
    page_title="English For Everyone — Cổng Quản trị",
    layout="wide",
)

apply_studio_theme(
    "English For Everyone — Quản trị & Chấm điểm",
    badge="Hệ thống Trực tuyến" if st.session_state.get("access_token") else "Đăng nhập",
)

with st.sidebar:
    if st.session_state.get("user"):
        u = st.session_state["user"]
        subtitle = f"@{u.get('username', '')} • {u['email']}" if u.get("username") else u["email"]
        st.markdown(render_avatar_row(u["full_name"], subtitle, u["role"], u.get("current_level", "C2")), unsafe_allow_html=True)
        st.markdown("<div style='height:10px;'></div>", unsafe_allow_html=True)
        if st.button("Đăng xuất", use_container_width=True):
            st.session_state.pop("access_token", None)
            st.session_state.pop("user", None)
            st.rerun()

    with st.expander("Cấu hình máy chủ", expanded=False):
        api_url = st.text_input("Backend API", value=st.session_state.get("api_base_url", DEFAULT_API_BASE))
        st.session_state["api_base_url"] = api_url

if not st.session_state.get("access_token") or "user" not in st.session_state:
    if st.session_state.pop("auth_expired", False):
        st.warning("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.")
    _, center_col, _ = st.columns([1.2, 1.3, 1.2])
    with center_col:
        with st.container(border=True):
            st.subheader("Đăng nhập Giảng viên / Admin")
            with st.form("login_form"):
                username = st.text_input("Tên đăng nhập (hoặc Email)")
                password = st.text_input("Mật khẩu", type="password")
                submitted = st.form_submit_button("Đăng nhập", type="primary", use_container_width=True)

            if submitted:
                try:
                    resp = api_request(
                        "POST",
                        "/auth/login",
                        json={"username": username.strip(), "password": password},
                        with_auth=False,
                    )
                    if resp.status_code == 200:
                        data = resp.json()
                        role = data["user"]["role"]
                        if role not in ("LECTURER", "ADMIN"):
                            st.error("Chỉ tài khoản LECTURER hoặc ADMIN được phép truy cập.")
                        else:
                            st.session_state["access_token"] = data["access_token"]
                            st.session_state["user"] = data["user"]
                            st.rerun()
                    else:
                        st.error(f"Sai thông tin đăng nhập ({resp.status_code}).")
                except Exception as exc:
                    st.error(f"Lỗi kết nối Backend: {exc}")
else:
    assign_resp = safe_api_request("GET", "/assignments")
    items_resp = safe_api_request("GET", "/learning-items")
    queue_resp = safe_api_request("GET", "/admin/submissions", params={"status": "AI_PROCESSED"})
    analytics_resp = safe_api_request("GET", "/admin/analytics/agreement")

    items_count = len(items_resp.json()) if items_resp and items_resp.status_code == 200 else "—"
    assign_list = assign_resp.json() if assign_resp and assign_resp.status_code == 200 else []
    queue_list = queue_resp.json() if queue_resp and queue_resp.status_code == 200 else []
    stats = analytics_resp.json() if analytics_resp and analytics_resp.status_code == 200 else None

    k1, k2, k3, k4 = st.columns(4)
    k1.markdown(render_kpi_card("Học liệu IPA", items_count, "Thẻ ôn tập FSRS", "#2563EB"), unsafe_allow_html=True)
    k2.markdown(render_kpi_card("Bài tập", len(assign_list), "4 kỹ năng", "#0EA5E9"), unsafe_allow_html=True)
    k3.markdown(render_kpi_card("Chờ duyệt", len(queue_list), "Hàng đợi Co-Grading", "#F59E0B"), unsafe_allow_html=True)
    if stats and stats.get("total_approved", 0) > 0:
        k4.markdown(
            render_kpi_card("Đồng thuận AI–GV", f"{stats['agreement_rate_percent']:.0f}%", f"MAE {stats['mean_absolute_error']:.2f} đ", "#10B981"),
            unsafe_allow_html=True,
        )
    else:
        k4.markdown(render_kpi_card("Đồng thuận AI–GV", "—", "Chưa có bài duyệt", "#10B981"), unsafe_allow_html=True)

    st.markdown("<div style='height:16px;'></div>", unsafe_allow_html=True)

    left_col, right_col = st.columns([1.2, 1])
    assign_map = {a["assignment_id"]: a for a in assign_list}

    with left_col:
        with st.container(border=True):
            st.markdown("**Hàng đợi chấm điểm mới nhất**")
            if not queue_list:
                st.caption("Hiện không có bài nộp nào chờ duyệt.")
            else:
                for sub in queue_list[:4]:
                    a_info = assign_map.get(sub["assignment_id"], {})
                    skill_html = render_skill_badge(a_info.get("skill_type", "WRITING"))
                    title = html.escape(str(a_info.get("title", "Bài nộp")))
                    score = f"{sub['ai_score']:.1f} đ" if sub.get("ai_score") is not None else "—"
                    st.markdown(
                        f"<div style='display:flex;justify-content:space-between;align-items:center;padding:8px 0;border-bottom:1px solid #F1F5F9;'>"
                        f"<div>{skill_html} <span style='font-weight:600;margin-left:6px;'>{title}</span></div>"
                        f"<span style='font-weight:700;color:#2563EB;'>{score}</span></div>",
                        unsafe_allow_html=True,
                    )

    with right_col:
        with st.container(border=True):
            st.markdown("**Phiên làm việc hiện tại**")
            u = st.session_state.get("user")
            if not u:
                st.rerun()
            subtitle = f"@{u.get('username', '')} • {u['email']}" if u.get("username") else u["email"]
            st.markdown(render_avatar_row(u["full_name"], subtitle, u["role"], u.get("current_level", "C2")), unsafe_allow_html=True)
            st.caption("Chọn mục ở thanh bên trái để quản lý Bài tập, Duyệt điểm, Thống kê hoặc Tài khoản.")
