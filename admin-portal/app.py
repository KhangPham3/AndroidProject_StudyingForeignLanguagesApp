import html

import streamlit as st

from api_client import DEFAULT_API_BASE, api_request, extract_api_error, safe_api_request, safe_json, validate_api_base_url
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
        current_api = st.session_state.get("api_base_url", DEFAULT_API_BASE)
        api_url = st.text_input("Backend API", value=current_api)
        validated_url = validate_api_base_url(api_url)
        if validated_url is None:
            st.error("URL không hợp lệ (chỉ chấp nhận http:// hoặc https://).")
        elif validated_url != current_api.rstrip("/"):
            st.session_state["api_base_url"] = validated_url
            st.session_state.pop("access_token", None)
            st.session_state.pop("user", None)
            st.session_state.pop("portal_dl_store", None)
            st.info("Đã đổi máy chủ API. Vui lòng đăng nhập lại.")
            st.rerun()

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
                        data = safe_json(resp, default=None)
                        if not isinstance(data, dict) or "user" not in data or "access_token" not in data:
                            st.error("Phản hồi đăng nhập từ máy chủ không hợp lệ.")
                        else:
                            role = data["user"]["role"]
                            if role not in ("LECTURER", "ADMIN"):
                                st.error("Chỉ tài khoản LECTURER hoặc ADMIN được phép truy cập.")
                            else:
                                st.session_state["access_token"] = data["access_token"]
                                st.session_state["user"] = data["user"]
                                st.rerun()
                    elif resp.status_code in (401, 403):
                        st.error(extract_api_error(resp, "Sai thông tin đăng nhập hoặc tài khoản bị khóa."))
                    elif resp.status_code == 429:
                        st.warning(extract_api_error(resp, "Bạn gửi quá nhiều yêu cầu. Vui lòng đợi ít phút."))
                    else:
                        st.error(f"Lỗi máy chủ ({resp.status_code}): {extract_api_error(resp)}")
                except Exception as exc:
                    st.error(f"Lỗi kết nối Backend: {exc}")

            with st.expander("Quên mật khẩu?", expanded=False):
                if "forgot_flash_ok" in st.session_state:
                    st.success(st.session_state.pop("forgot_flash_ok"))
                st.caption("Bước 1: Nhập email tài khoản để nhận mã OTP 6 số (hiệu lực 5 phút).")
                with st.form("forgot_otp_form"):
                    reset_email = st.text_input(
                        "Email đăng ký",
                        value=st.session_state.get("forgot_reset_email", ""),
                        key="forgot_email_input",
                    )
                    send_otp_clicked = st.form_submit_button("Gửi mã OTP", use_container_width=True)
                if send_otp_clicked:
                    cleaned_email = reset_email.strip()
                    if not cleaned_email or "@" not in cleaned_email:
                        st.error("Vui lòng nhập địa chỉ email hợp lệ.")
                    else:
                        otp_resp = safe_api_request(
                            "POST",
                            "/auth/forgot-password",
                            json={"email": cleaned_email},
                            with_auth=False,
                        )
                        if otp_resp is not None:
                            if otp_resp.status_code == 200:
                                body = safe_json(otp_resp, default={}) or {}
                                st.session_state["forgot_reset_email"] = cleaned_email
                                st.session_state["reset_email_input"] = cleaned_email
                                st.session_state["forgot_flash_ok"] = body.get(
                                    "message",
                                    "Mã OTP 6 chữ số đã được gửi tới email của bạn (hiệu lực 5 phút).",
                                )
                                st.rerun()
                            elif otp_resp.status_code == 429:
                                st.warning(extract_api_error(otp_resp, "Vui lòng đợi 30 giây trước khi gửi lại mã OTP."))
                            else:
                                st.error(extract_api_error(otp_resp, f"Không thể gửi mã OTP ({otp_resp.status_code})."))

                st.divider()
                st.caption("Bước 2: Nhập mã OTP 6 chữ số và mật khẩu mới.")
                with st.form("reset_password_form"):
                    confirm_email = st.text_input(
                        "Email xác nhận",
                        value=st.session_state.get("forgot_reset_email", ""),
                        key="reset_email_input",
                    )
                    otp_code = st.text_input("Mã OTP (6 chữ số)", max_chars=6, key="reset_otp_input")
                    new_pw = st.text_input("Mật khẩu mới", type="password", key="reset_new_pw_input")
                    confirm_pw = st.text_input("Xác nhận mật khẩu mới", type="password", key="reset_confirm_pw_input")
                    reset_clicked = st.form_submit_button("Đặt lại mật khẩu", type="primary", use_container_width=True)
                if reset_clicked:
                    cleaned_email = confirm_email.strip()
                    cleaned_otp = otp_code.strip()
                    if not cleaned_email or "@" not in cleaned_email:
                        st.error("Vui lòng nhập email hợp lệ.")
                    elif len(cleaned_otp) != 6 or not cleaned_otp.isdigit():
                        st.error("Mã OTP phải gồm đúng 6 chữ số.")
                    elif len(new_pw) < 6:
                        st.error("Mật khẩu mới phải có ít nhất 6 ký tự.")
                    elif new_pw != confirm_pw:
                        st.error("Mật khẩu xác nhận không khớp.")
                    else:
                        reset_resp = safe_api_request(
                            "POST",
                            "/auth/reset-password",
                            json={"email": cleaned_email, "otp": cleaned_otp, "new_password": new_pw},
                            with_auth=False,
                        )
                        if reset_resp is not None:
                            if reset_resp.status_code == 200:
                                body = safe_json(reset_resp, default={}) or {}
                                for k in (
                                    "forgot_reset_email",
                                    "forgot_email_input",
                                    "reset_email_input",
                                    "reset_otp_input",
                                    "reset_new_pw_input",
                                    "reset_confirm_pw_input",
                                ):
                                    st.session_state.pop(k, None)
                                st.session_state["forgot_flash_ok"] = body.get(
                                    "message",
                                    "Đặt lại mật khẩu thành công. Bạn có thể đăng nhập.",
                                )
                                st.rerun()
                            else:
                                st.error(extract_api_error(reset_resp, f"Đặt lại mật khẩu thất bại ({reset_resp.status_code})."))
else:
    assign_resp = safe_api_request("GET", "/assignments")
    items_resp = safe_api_request("GET", "/learning-items")
    queue_resp = safe_api_request("GET", "/admin/submissions", params={"status": "AI_PROCESSED"})
    analytics_resp = safe_api_request("GET", "/admin/analytics/agreement")

    items_list = safe_json(items_resp, default=[]) if items_resp and items_resp.status_code == 200 else None
    assign_list = safe_json(assign_resp, default=[]) if assign_resp and assign_resp.status_code == 200 else None
    queue_list = safe_json(queue_resp, default=[]) if queue_resp and queue_resp.status_code == 200 else None
    stats = safe_json(analytics_resp, default=None) if analytics_resp and analytics_resp.status_code == 200 else None

    if any(x is None for x in (items_list, assign_list, queue_list, stats)):
        st.warning("Một số API Backend đang lỗi hoặc không phản hồi JSON hợp lệ. Dữ liệu hiển thị có thể chưa đầy đủ.")

    items_count = len(items_list) if isinstance(items_list, list) else "—"
    assign_list = assign_list if isinstance(assign_list, list) else []
    queue_list = queue_list if isinstance(queue_list, list) else []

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
