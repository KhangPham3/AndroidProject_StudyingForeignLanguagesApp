import html
import importlib

import httpx
import streamlit as st

from api_client import (
    api_request,
    cached_api_get,
    check_backend_health,
    extract_api_error,
    get_api_base,
    invalidate_api_cache,
    safe_api_request,
    safe_json,
)
from ui_styles import (
    apply_portal_styles,
    flush_toast,
    get_active_page,
    navigate_to,
    push_toast,
    render_brand_logo_svg,
    render_empty_state,
    render_hero_banner,
    render_kpi_card,
    render_mini_progress_bar,
    render_sidebar,
    render_skill_badge,
)

st.set_page_config(
    page_title="English For Everyone — Cổng Quản trị",
    page_icon="🎓",
    layout="wide",
)

PAGE_MODULES: dict[str, str] = {
    "assignments": "pages.1_Assignments",
    "co_grading": "pages.2_Co_Grading",
    "analytics": "pages.3_Analytics",
    "users": "pages.4_Users",
    "backup_export": "pages.5_Backup_Export",
}


def _render_login_screen() -> None:
    if st.session_state.pop("auth_expired", False):
        st.warning("Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.")

    st.markdown("<div style='height:14px;'></div>", unsafe_allow_html=True)
    _, center_col, _ = st.columns([0.7, 1.8, 0.7])
    with center_col:
        with st.container(border=True):
            st.markdown(
                f"<div class='login-hero'>"
                f"<div class='login-logo-wrap'>{render_brand_logo_svg(size=66, uid='login')}</div>"
                f"<h1 class='login-title'>English For Everyone</h1>"
                f"<p class='login-subtitle'>Cổng Quản trị &amp; Chấm điểm Song song dành cho Giảng viên / Admin</p>"
                f"<div class='login-feature-row'>"
                f"<span class='soft-pill' style='background:#EEF2FF;color:#4338CA;'>Chấm điểm AI</span>"
                f"<span class='soft-pill' style='background:#E0F2FE;color:#0369A1;'>Phát âm IPA GOP</span>"
                f"<span class='soft-pill' style='background:#DCFCE7;color:#15803D;'>Ôn tập FSRS v6</span>"
                f"</div></div>",
                unsafe_allow_html=True,
            )

            with st.form("login_form"):
                username = st.text_input(
                    "Tên đăng nhập (hoặc Email)",
                    placeholder="VD: admin1 hoặc lecturer1",
                )
                password = st.text_input(
                    "Mật khẩu",
                    type="password",
                    placeholder="Nhập mật khẩu...",
                )
                submitted = st.form_submit_button(
                    "Đăng nhập hệ thống",
                    type="primary",
                    use_container_width=True,
                )

            if submitted:
                cleaned_id = username.strip()
                if len(cleaned_id) < 3 or len(password) < 6:
                    st.error("Vui lòng nhập tên đăng nhập/email hợp lệ và mật khẩu tối thiểu 6 ký tự.")
                else:
                    try:
                        with st.spinner("Đang xác thực tài khoản..."):
                            resp = api_request(
                                "POST",
                                "/auth/login",
                                json={"username": cleaned_id, "password": password},
                                with_auth=False,
                            )
                        if resp.status_code == 200:
                            data = safe_json(resp, default=None)
                            user_obj = data.get("user") if isinstance(data, dict) else None
                            token = data.get("access_token") if isinstance(data, dict) else None
                            if not isinstance(user_obj, dict) or not token:
                                st.error("Phản hồi đăng nhập từ máy chủ không hợp lệ.")
                            elif user_obj.get("role") not in ("LECTURER", "ADMIN"):
                                st.error("Chỉ tài khoản LECTURER hoặc ADMIN được phép truy cập cổng này.")
                            else:
                                st.session_state["access_token"] = token
                                st.session_state["user"] = user_obj
                                st.session_state["active_page"] = "overview"
                                st.query_params["page"] = "overview"
                                invalidate_api_cache()
                                push_toast(
                                    f"Chào mừng trở lại, {user_obj.get('full_name') or cleaned_id}!",
                                    icon="👋",
                                )
                                st.rerun()
                        elif resp.status_code in (401, 403):
                            st.error(extract_api_error(resp, "Sai thông tin đăng nhập hoặc tài khoản bị khóa."))
                        elif resp.status_code == 429:
                            st.warning(extract_api_error(resp, "Bạn gửi quá nhiều yêu cầu. Vui lòng đợi ít phút."))
                        else:
                            st.error(f"Lỗi máy chủ ({resp.status_code}): {extract_api_error(resp)}")
                    except httpx.TimeoutException:
                        st.error("Kết nối tới Backend quá thời gian chờ. Vui lòng thử lại.")
                    except (httpx.RequestError, httpx.InvalidURL, ValueError) as exc:
                        st.error(f"Lỗi kết nối Backend ({get_api_base()}): {exc}")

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
                        with st.spinner("Đang gửi mã OTP..."):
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
                                msg = (
                                    body.get("message")
                                    if isinstance(body, dict) and body.get("message")
                                    else "Mã OTP 6 chữ số đã được gửi tới email của bạn (hiệu lực 5 phút)."
                                )
                                st.session_state["forgot_flash_ok"] = msg
                                push_toast("Đã gửi mã OTP qua email!", icon="📧")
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
                        with st.spinner("Đang cập nhật mật khẩu mới..."):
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
                                msg = (
                                    body.get("message")
                                    if isinstance(body, dict) and body.get("message")
                                    else "Đặt lại mật khẩu thành công. Bạn có thể đăng nhập."
                                )
                                st.session_state["forgot_flash_ok"] = msg
                                push_toast("Đặt lại mật khẩu thành công!", icon="🔐")
                                st.rerun()
                            else:
                                st.error(extract_api_error(reset_resp, f"Đặt lại mật khẩu thất bại ({reset_resp.status_code})."))


def _render_overview_page(is_online: bool, health_label: str) -> None:
    current_user = st.session_state.get("user") or {}
    is_admin = current_user.get("role") == "ADMIN"
    role_vn = "Quản trị viên" if is_admin else "Giảng viên"

    hero_l, hero_r = st.columns([4.2, 1.25], vertical_alignment="center")
    with hero_l:
        render_hero_banner(
            eyebrow=f"Dashboard • {role_vn}",
            title=f"Xin chào, {current_user.get('full_name') or 'Quản trị viên'}",
            subtitle="Theo dõi tổng quan học liệu, hàng đợi chấm điểm song song (Co-Grading) và mức độ đồng thuận AI–Giảng viên.",
            badge=f"Backend {'Online • ' + health_label if is_online else 'Offline'}",
            badge_online=is_online,
        )
    with hero_r:
        if st.button("Làm mới", icon=":material/refresh:", use_container_width=True, key="overview_refresh_btn"):
            check_backend_health.clear()
            invalidate_api_cache()
            st.toast("Đã làm mới dữ liệu mới nhất!", icon="🔄")
            st.rerun()

    assign_res = cached_api_get("/assignments")
    items_res = cached_api_get("/learning-items")
    queue_res = cached_api_get("/admin/submissions", params={"status": "AI_PROCESSED"})
    analytics_res = cached_api_get("/admin/analytics/agreement")

    items_list = items_res[1] if items_res is not None and items_res[0] == 200 else None
    assign_list = assign_res[1] if assign_res is not None and assign_res[0] == 200 else None
    queue_list = queue_res[1] if queue_res is not None and queue_res[0] == 200 else None
    stats = analytics_res[1] if analytics_res is not None and analytics_res[0] == 200 else None

    if any(x is None for x in (items_list, assign_list, queue_list, stats)):
        st.warning("Một số API Backend đang tạm gián đoạn hoặc phản hồi chưa hợp lệ. Dữ liệu hiển thị có thể chưa đầy đủ.")

    items_count = len(items_list) if isinstance(items_list, list) else "—"
    assign_list = [a for a in (assign_list if isinstance(assign_list, list) else []) if isinstance(a, dict)]
    queue_list = [q for q in (queue_list if isinstance(queue_list, list) else []) if isinstance(q, dict)]
    stats_dict = stats if isinstance(stats, dict) else {}

    k1, k2, k3, k4 = st.columns(4)
    k1.markdown(
        render_kpi_card("Học liệu IPA", items_count, "Thẻ ôn tập FSRS", "#4F46E5", "🗣️", "#EEF2FF", delay_idx=1),
        unsafe_allow_html=True,
    )
    k2.markdown(
        render_kpi_card("Bài tập", len(assign_list), "4 kỹ năng Nghe/Nói/Đọc/Viết", "#0EA5E9", "📚", "#E0F2FE", delay_idx=2),
        unsafe_allow_html=True,
    )
    k3.markdown(
        render_kpi_card("Chờ duyệt", len(queue_list), "Hàng đợi Co-Grading", "#F59E0B", "⏳", "#FEF3C7", delay_idx=3),
        unsafe_allow_html=True,
    )

    total_approved = int(stats_dict.get("total_approved") or 0)
    if total_approved > 0:
        agree_rate = float(stats_dict.get("agreement_rate_percent") or 0.0)
        mae = float(stats_dict.get("mean_absolute_error") or 0.0)
        k4.markdown(
            render_kpi_card(
                "Đồng thuận AI–GV",
                f"{agree_rate:.0f}%",
                f"MAE {mae:.2f} đ ({total_approved} bài)",
                "#10B981",
                "🎯",
                "#DCFCE7",
                delay_idx=4,
            ),
            unsafe_allow_html=True,
        )
    else:
        k4.markdown(
            render_kpi_card("Đồng thuận AI–GV", "—", "Chưa có bài đã duyệt", "#10B981", "🎯", "#DCFCE7", delay_idx=4),
            unsafe_allow_html=True,
        )

    st.markdown("<div style='height:18px;'></div>", unsafe_allow_html=True)

    left_col, right_col = st.columns([1.25, 1], gap="large")
    assign_map = {str(a.get("assignment_id")): a for a in assign_list if a.get("assignment_id")}

    with left_col:
        with st.container(border=True):
            st.markdown("**Hàng đợi chấm điểm mới nhất**")
            st.caption("Các bài đã được AI xử lý và đang chờ Giảng viên đối chiếu.")
            if not queue_list:
                st.markdown(
                    render_empty_state(
                        "Không có bài nộp chờ duyệt",
                        "Tất cả bài AI đã chấm đều đã được xử lý xong.",
                        icon="✨",
                    ),
                    unsafe_allow_html=True,
                )
            else:
                for sub in queue_list[:5]:
                    a_info = assign_map.get(str(sub.get("assignment_id") or ""), {})
                    skill_html = render_skill_badge(str(a_info.get("skill_type") or "WRITING"))
                    title = html.escape(str(a_info.get("title") or f"Bài nộp #{str(sub.get('submission_id') or '')[:6]}"))
                    ai_val = sub.get("ai_score")
                    score = f"{float(ai_val):.1f} đ" if isinstance(ai_val, (int, float)) else "—"
                    st.markdown(
                        f"<div class='queue-row'>"
                        f"<div style='min-width:0;'>{skill_html} "
                        f"<span style='font-weight:600;margin-left:6px;color:#0F172A;'>{title}</span></div>"
                        f"<span style='font-weight:700;color:#4F46E5;white-space:nowrap;'>AI: {score}</span></div>",
                        unsafe_allow_html=True,
                    )
                st.markdown("<div style='height:10px;'></div>", unsafe_allow_html=True)
                if st.button("Mở Co-Grading - Chấm điểm song song →", key="ov_go_cograding", use_container_width=True):
                    navigate_to("co_grading")

    with right_col:
        with st.container(border=True):
            st.markdown("**Phân bố bài tập theo 4 kỹ năng**")
            st.caption(f"Tổng cộng {len(assign_list)} bài tập đang hoạt động.")
            total_a = max(len(assign_list), 1)
            skill_meta = [
                ("SPEAKING", "Speaking - Luyện nói", "#0EA5E9"),
                ("LISTENING", "Listening - Luyện nghe", "#F59E0B"),
                ("READING", "Reading - Đọc hiểu", "#10B981"),
                ("WRITING", "Writing - Luyện viết", "#4F46E5"),
            ]
            bars_html = []
            for key, label, color in skill_meta:
                cnt = sum(1 for a in assign_list if str(a.get("skill_type") or "").upper() == key)
                pct = (cnt / total_a) * 100.0 if assign_list else 0.0
                bars_html.append(render_mini_progress_bar(f"{label} ({cnt})", pct, color=color, suffix="%"))
            st.markdown("".join(bars_html), unsafe_allow_html=True)

        st.markdown("<div style='height:12px;'></div>", unsafe_allow_html=True)
        with st.container(border=True):
            st.markdown("**Lối tắt nhanh**")
            if st.button("Assignments - Bài tập & Học liệu", icon="📚", key="ov_go_assign", use_container_width=True):
                navigate_to("assignments")
            if st.button("Analytics - Thống kê & Đồng thuận", icon="📊", key="ov_go_analytics", use_container_width=True):
                navigate_to("analytics")
            if is_admin:
                if st.button("Users - Quản lý tài khoản", icon="👥", key="ov_go_users", use_container_width=True):
                    navigate_to("users")
            if st.button("Backup & Export - Sao lưu & Báo cáo", icon="💾", key="ov_go_backup", use_container_width=True):
                navigate_to("backup_export")


def main() -> None:
    apply_portal_styles()

    is_logged_in = bool(
        st.session_state.get("access_token")
        and isinstance(st.session_state.get("user"), dict)
    )
    if not is_logged_in:
        render_sidebar(active_page="overview")
        flush_toast()
        _render_login_screen()
        return

    current_user = st.session_state["user"]
    is_admin = current_user.get("role") == "ADMIN"
    active_page = get_active_page(is_admin=is_admin)

    # Sidebar renders once and stays rock-solid during smooth SPA page switches
    is_online, health_label = render_sidebar(active_page=active_page)
    flush_toast()

    # Keyed wrapper triggers crisp slide-fade transition on every SPA route switch
    with st.container(key=f"spa_view_{active_page}"):
        if active_page == "overview":
            _render_overview_page(is_online, health_label)
        else:
            module_name = PAGE_MODULES.get(active_page)
            if module_name:
                mod = importlib.import_module(module_name)
                mod.render_page(is_online, health_label)
            else:
                _render_overview_page(is_online, health_label)


main()
